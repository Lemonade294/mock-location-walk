# MockWalk — Android 虚拟位置轨迹模拟工具

> 在 Android 设备上模拟「从某个起点按指定方向和配速行进一段距离」的连续位置轨迹，让正在测试的 App 读到平滑移动的 GPS 坐标。

**用途边界**：本工具仅用于**自己或公司 App 的开发与测试**——定位、地图、轨迹记录、运动统计等功能的验证。
**请勿用于**考勤打卡作弊、刷步数骗补贴、游戏作弊等违反平台规则的行为。

---

## 功能特性

- 按**起点 + 方位角 + 距离**生成大圆航线轨迹，坐标按步长平滑推进
- 支持**步行速度**与**跑步配速**（`4:30`、`4.5` 等格式）两种速度表达方式
- 支持指定**终点坐标**自动反算方位角与距离
- 可导出 **GPX 1.1** 轨迹文件供其他工具回放
- 提供**模拟器**（Python + ADB）与**真机**（Android App）两套方案

---

## 方案对比

| 方案 | 目录 | 环境 | 优点 | 限制 |
|---|---|---|---|---|
| **A. 模拟器 + ADB**（推荐入门） | 仓库根目录 `mock_walk.py` | Android Studio 模拟器 | 官方支持、免 root、命令即改即生效 | 只能在模拟器上跑 |
| **B. 真机 Mock Location App** | [`android-app/`](android-app/) | 实体 Android 手机 | 可在真机验证，App 自带轨迹推送 | 需在开发者选项中授权，部分 App 会检测模拟位置 |
| C. App 内注入 | 见 [附录](#附录c--在自己-app-内注入) | 自己的 App 代码 | 最干净、可写进自动化测试 | 需要能改 App 代码 |

---

## 方案 A：模拟器 + ADB

### 1. 环境准备

1. 安装 **Android Studio**，创建一个 Android 虚拟设备（AVD，Pixel 系列即可）并启动。
2. 把 Android SDK 的 `platform-tools` 目录加入系统 `PATH`，验证：

   ```bash
   adb devices
   ```
   应看到类似 `emulator-5554  device`（状态必须是 `device`）。

> 脚本通过 `adb emu geo fix <经度> <纬度>` 推送位置，**仅模拟器支持**该命令；真机请用方案 B。

### 2. 快速开始

```bash
# 先 dry-run 检查轨迹（不会改动任何位置）
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --dry-run

# 正式推送：从天安门附近向东走 1km，步行速度
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000

# 按 4 分半配速跑 1km（约 4.5 分钟）
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --pace 4:30
```

默认步长 5 米、速度 1.4 m/s（约步行），1km 约 201 个点、耗时约 12 分钟。脚本实时打印进度，`Ctrl+C` 可随时中止。

### 3. 参数说明

| 参数 | 说明 | 默认值 |
|---|---|---|
| `--lat` / `--lng` | **必填**，起点纬度 / 经度 | — |
| `--bearing` | 行进方位角：0=北，90=东，180=南，270=西 | — |
| `--to-lat` / `--to-lng` | 终点坐标（与 `--bearing` 二选一），自动算方位角和距离 | — |
| `--distance` | 行进距离（米） | 1000 |
| `--speed` | 速度（米/秒）：1.4≈步行，3≈慢跑，10≈驾车（与 `--pace` 二选一） | 1.4 |
| `--pace` | 跑步配速：`4:30`（4分30秒/公里）或 `4.5`（4.5分钟/公里），自动换算速度 | — |
| `--step` | 位置更新步长（米），越小越平滑 | 5 |
| `--interval` | 自定义每步间隔秒数（覆盖 `--speed` 计算） | 步长 ÷ 速度 |
| `--loop` | 轨迹重复次数 | 1 |
| `--serial` | 多设备时指定 adb 序列号（如 `emulator-5554`） | — |
| `--dry-run` | 只打印坐标，不推送 | 关闭 |
| `--gpx` | 导出 GPX 1.1 轨迹文件 | 不导出 |

### 4. 更多示例

```bash
# 指定起终点，自动走完这段距离
python mock_walk.py --lat 39.9087 --lng 116.3975 --to-lat 39.9180 --to-lng 116.3975

# 快速演示：每步 0.2 秒，约 10 秒走完
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 180 --distance 1000 --interval 0.2

# 导出 GPX 供其他工具回放
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --gpx track.gpx

# 重复走 3 次（压力测试）
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --loop 3
```

---

## 方案 B：真机 Mock Location App

[`android-app/`](android-app/) 是一个完整的 Android App，它本身就是一个**模拟位置提供器**，装到手机后可按配速自动走完指定轨迹。

详细步骤见 **[真机使用说明.md](android-app/真机使用说明.md)**。简要流程：

1. 用 Android Studio 打开 `android-app/` 并运行到手机（需开启 USB 调试）。
2. 手机 **设置 → 开发者选项 → 选择模拟位置信息应用 → 选中 MockWalk**（关键一步）。
3. 在 App 中填写起点、方向、距离、配速，点「开始行走」，通知栏显示实时进度。

核心实现：`MockLocationService.java` 用 `LocationManager.addTestProvider` 注入 GPS 坐标，配合 WakeLock 防止息屏中断；4:30 配速 ≈ 3.704 m/s，步长 5m 时每 1.35 秒推进一步。

> 位置是系统级的，目标 App 会读到移动轨迹；但地图/社交/运动类大厂 App 常会**检测并拒绝模拟位置**，这属正常，本工具无法绕过。

---

## 目录结构

```
mock-location-walk/
├── README.md                 本文件
├── mock_walk.py              方案 A：模拟器脚本
└── android-app/              方案 B：真机 App 项目
    ├── settings.gradle
    ├── build.gradle
    ├── app/
    │   ├── build.gradle
    │   └── src/main/
    │       ├── AndroidManifest.xml
    │       ├── java/com/example/mockwalk/
    │       │   ├── MainActivity.java         配置界面
    │       │   ├── MockLocationService.java  前台服务，注入位置
    │       │   └── GeoUtils.java             坐标与配速计算
    │       └── res/layout/activity_main.xml
    └── 真机使用说明.md
```

---

## 常见问题

- **`adb devices` 看不到设备 / offline**：重启模拟器或执行 `adb kill-server && adb start-server`。
- **`adb: command not found`**：把 Android SDK 的 `platform-tools` 目录加入系统 PATH。
- **真机提示「未授权模拟位置」**：确认已在开发者选项中把 MockWalk 选为模拟位置应用；部分国产 ROM 需单独打开「允许模拟位置」开关。
- **App 读不到位置**：确认目标 App 已获取定位权限；部分 App 会识别模拟位置并拒绝，属正常现象。
- **想沿真实道路走曲线**：当前是直线大圆轨迹。可用地图 API（高德/百度路径规划）取沿途经纬度序列，把 `generate_points`（Python）或 `GeoUtils.destinationPoint`（Java）换成读取路径点列表即可。
- **配速格式**：`4:30` = 4 分 30 秒/公里；`4.5` = 4.5 分钟/公里，两者等价。

---

## 附录：C — 在自己 App 内注入

适合写进仪器化测试（需 `android.permission.ACCESS_MOCK_LOCATION` 并在开发者选项中启用模拟位置）：

```java
LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false,
                   true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);

Location loc = new Location(LocationManager.GPS_PROVIDER);
loc.setLatitude(39.9087);
loc.setLongitude(116.3975);
loc.setTime(System.currentTimeMillis());
loc.setElapsedRealtimeNanos(System.nanoTime());
lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc);
```

在循环里逐步更新 `loc` 的经纬度即可产生连续移动的位置。

---

## 免责声明

本工具仅供合法的开发与测试使用。使用者应自行确保其使用方式符合所在平台的服务条款与当地法律法规。作者不对任何滥用行为负责。
