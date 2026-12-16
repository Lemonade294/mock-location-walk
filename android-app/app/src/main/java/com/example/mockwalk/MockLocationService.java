package com.example.mockwalk;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/** 前台服务：作为模拟位置提供器，按配速沿轨迹持续推送坐标。 */
public class MockLocationService extends Service {

    public static final String ACTION_START = "com.example.mockwalk.START";
    public static final String ACTION_STOP = "com.example.mockwalk.STOP";
    public static final String EXTRA_LAT = "lat";
    public static final String EXTRA_LNG = "lng";
    public static final String EXTRA_BEARING = "bearing";
    public static final String EXTRA_DISTANCE = "distance";
    public static final String EXTRA_PACE_SEC = "paceSec";
    public static final String EXTRA_STEP = "step";

    /** 进度广播，供界面显示 */
    public static final String ACTION_PROGRESS = "com.example.mockwalk.PROGRESS";
    public static final String EXTRA_DONE_M = "doneM";
    public static final String EXTRA_TOTAL_M = "totalM";
    public static final String EXTRA_FINISHED = "finished";

    private static final String TAG = "MockWalk";
    private static final String CHANNEL_ID = "mockwalk_channel";
    private static final int NOTIFICATION_ID = 1;

    private LocationManager locationManager;
    private PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable walkRunnable;

    private volatile boolean running = false;
    private boolean providerAdded = false;

    @Override
    public void onCreate() {
        super.onCreate();
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        createChannel();
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MockWalk:walk");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_STICKY;
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopWalk();
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(action)) return START_STICKY;

        // 前台服务必须先于任何耗时操作启动
        startForeground(NOTIFICATION_ID, buildNotification("准备中…"));

        final double startLat = intent.getDoubleExtra(EXTRA_LAT, 0);
        final double startLng = intent.getDoubleExtra(EXTRA_LNG, 0);
        final double bearing = intent.getDoubleExtra(EXTRA_BEARING, 90);
        final double distance = intent.getDoubleExtra(EXTRA_DISTANCE, 1000);
        final double paceSec = intent.getDoubleExtra(EXTRA_PACE_SEC, 270);
        final double step = intent.getDoubleExtra(EXTRA_STEP, 5);

        if (!acquireMockProvider()) {
            updateNotification("无法启用模拟位置，请检查开发者选项");
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        final double speedMps = 1000.0 / paceSec;   // 米/秒
        final long intervalMs = (long) Math.max(1, Math.round(step / speedMps * 1000));
        final int totalSteps = (int) Math.ceil(distance / step);

        running = true;
        if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire();

        walkRunnable = new Runnable() {
            int i = 0;

            @Override
            public void run() {
                if (!running) return;
                double done = Math.min(distance, i * step);
                double[] p = GeoUtils.destinationPoint(startLat, startLng, bearing, done);
                pushLocation(p[0], p[1], speedMps, bearing);

                int pct = (int) (done / distance * 100);
                updateNotification("行进中 " + pct + "%  " + (int) done + " / " + (int) distance + " m");
                broadcastProgress(done, distance, false);

                i++;
                if (done >= distance || i > totalSteps) {
                    broadcastProgress(distance, distance, true);
                    stopWalk();
                    return;
                }
                handler.postDelayed(this, intervalMs);
            }
        };
        handler.post(walkRunnable);
        return START_STICKY;
    }

    private boolean acquireMockProvider() {
        try {
            locationManager.addTestProvider(
                    LocationManager.GPS_PROVIDER,
                    false, false, false, false,
                    true, true, true,
                    android.location.Criteria.POWER_LOW,
                    android.location.Criteria.ACCURACY_FINE);
            locationManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);
            providerAdded = true;
            return true;
        } catch (SecurityException e) {
            Log.e(TAG, "未授权模拟位置", e);
            return false;
        } catch (Exception e) {
            Log.e(TAG, "addTestProvider 失败", e);
            return false;
        }
    }

    private void pushLocation(double lat, double lng, double speedMps, double bearing) {
        Location loc = new Location(LocationManager.GPS_PROVIDER);
        loc.setLatitude(lat);
        loc.setLongitude(lng);
        loc.setAltitude(0);
        loc.setAccuracy(3.0f);
        loc.setSpeed((float) speedMps);
        loc.setBearing((float) bearing);
        loc.setTime(System.currentTimeMillis());
        loc.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        try {
            locationManager.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc);
        } catch (Exception e) {
            Log.e(TAG, "setTestProviderLocation 失败", e);
        }
    }

    private void stopWalk() {
        running = false;
        if (walkRunnable != null) handler.removeCallbacks(walkRunnable);
        if (providerAdded) {
            try {
                locationManager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, false);
                locationManager.removeTestProvider(LocationManager.GPS_PROVIDER);
            } catch (Exception ignored) {
            }
            providerAdded = false;
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        stopForeground(true);
        stopSelf();
    }

    private void broadcastProgress(double doneM, double totalM, boolean finished) {
        Intent i = new Intent(ACTION_PROGRESS);
        i.putExtra(EXTRA_DONE_M, doneM);
        i.putExtra(EXTRA_TOTAL_M, totalM);
        i.putExtra(EXTRA_FINISHED, finished);
        i.setPackage(getPackageName());
        sendBroadcast(i);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "模拟位置服务", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String text) {
        Intent open = new Intent(this, MainActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("MockWalk 模拟行进")
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification(text));
    }

    @Override
    public void onDestroy() {
        running = false;
        if (walkRunnable != null) handler.removeCallbacks(walkRunnable);
        if (providerAdded) {
            try {
                locationManager.removeTestProvider(LocationManager.GPS_PROVIDER);
            } catch (Exception ignored) {
            }
        }
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
