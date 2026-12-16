package com.example.mockwalk;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

/** 主界面：配置起点、方向、距离、配速，并启动/停止模拟行进。 */
public class MainActivity extends Activity {

    private EditText etLat, etLng, etBearing, etDistance, etPace, etStep;
    private TextView tvStatus;
    private Button btnStart, btnStop;

    private final BroadcastReceiver progressReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!MockLocationService.ACTION_PROGRESS.equals(intent.getAction())) return;
            double done = intent.getDoubleExtra(MockLocationService.EXTRA_DONE_M, 0);
            double total = intent.getDoubleExtra(MockLocationService.EXTRA_TOTAL_M, 0);
            boolean finished = intent.getBooleanExtra(MockLocationService.EXTRA_FINISHED, false);
            if (finished) {
                tvStatus.setText("完成：已行进 " + (int) total + " m");
                btnStart.setEnabled(true);
                btnStop.setEnabled(false);
            } else {
                tvStatus.setText("行进中… " + (int) done + " / " + (int) total + " m");
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        etLat = findViewById(R.id.etLat);
        etLng = findViewById(R.id.etLng);
        etBearing = findViewById(R.id.etBearing);
        etDistance = findViewById(R.id.etDistance);
        etPace = findViewById(R.id.etPace);
        etStep = findViewById(R.id.etStep);
        tvStatus = findViewById(R.id.tvStatus);
        btnStart = findViewById(R.id.btnStart);
        btnStop = findViewById(R.id.btnStop);

        btnStop.setEnabled(false);
        btnStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startWalk();
            }
        });
        btnStop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopWalk();
            }
        });

        TextView tvHint = findViewById(R.id.tvHint);
        tvHint.setText("首次使用：系统设置 → 开发者选项 → 选择模拟位置信息应用 → 选中本 App（MockWalk）。未设置将无法注入位置。");

        requestPermissionsIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(MockLocationService.ACTION_PROGRESS);
        filter.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(progressReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(progressReceiver, filter);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        unregisterReceiver(progressReceiver);
    }

    private void requestPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1001);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1002);
        }
    }

    private void startWalk() {
        double lat, lng, bearing, distance, paceSec, step;
        try {
            lat = Double.parseDouble(etLat.getText().toString().trim());
            lng = Double.parseDouble(etLng.getText().toString().trim());
            bearing = Double.parseDouble(etBearing.getText().toString().trim());
            distance = Double.parseDouble(etDistance.getText().toString().trim());
            paceSec = GeoUtils.parsePace(etPace.getText().toString().trim());
            String stepStr = etStep.getText().toString().trim();
            step = TextUtils.isEmpty(stepStr) ? 5 : Double.parseDouble(stepStr);
        } catch (Exception e) {
            Toast.makeText(this, "参数填写有误，请检查输入", Toast.LENGTH_SHORT).show();
            return;
        }

        if (Math.abs(lat) > 90 || Math.abs(lng) > 180 || distance <= 0 || paceSec <= 0 || step <= 0) {
            Toast.makeText(this, "参数不合法：纬度±90、经度±180，距离/配速/步长需为正", Toast.LENGTH_LONG).show();
            return;
        }

        if (!isMockLocationEnabled()) {
            Toast.makeText(this, "请先在开发者选项中把本 App 设为模拟位置信息应用", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS));
            } catch (Exception ignored) {
            }
            return;
        }

        Intent i = new Intent(this, MockLocationService.class);
        i.setAction(MockLocationService.ACTION_START);
        i.putExtra(MockLocationService.EXTRA_LAT, lat);
        i.putExtra(MockLocationService.EXTRA_LNG, lng);
        i.putExtra(MockLocationService.EXTRA_BEARING, bearing);
        i.putExtra(MockLocationService.EXTRA_DISTANCE, distance);
        i.putExtra(MockLocationService.EXTRA_PACE_SEC, paceSec);
        i.putExtra(MockLocationService.EXTRA_STEP, step);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        tvStatus.setText("已启动，请在通知栏或目标 App 中观察位置变化");
        btnStart.setEnabled(false);
        btnStop.setEnabled(true);
    }

    private void stopWalk() {
        Intent i = new Intent(this, MockLocationService.class);
        i.setAction(MockLocationService.ACTION_STOP);
        startService(i);
        tvStatus.setText("已停止");
        btnStart.setEnabled(true);
        btnStop.setEnabled(false);
    }

    /** 判断本应用是否被允许提供模拟位置：尝试 add/remove 测试提供器 */
    private boolean isMockLocationEnabled() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false,
                    true, true, true,
                    android.location.Criteria.POWER_LOW,
                    android.location.Criteria.ACCURACY_FINE);
            lm.removeTestProvider(LocationManager.GPS_PROVIDER);
            return true;
        } catch (SecurityException e) {
            return false;
        } catch (Exception e) {
            // 提供器可能已存在，视为已启用
            return true;
        }
    }
}
