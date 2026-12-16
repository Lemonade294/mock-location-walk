# Android 位置轨迹模拟工具（开发 / 测试用途）

在 Android 模拟器上模拟「从一个点沿指定方向行进 1km」的轨迹，让 App 以为设备正在真实移动。

**适用**：自己或公司 App 的定位、地图、轨迹记录、运动统计等功能的开发/测试。
**不适用**：考勤打卡作弊、刷步数骗补贴、游戏作弊等违反平台规则的行为——这类用途请绕道。

---

## 一、方案对比

| 方案 | 环境 | 优点 | 缺点 |
|---|---|---|---|
| **A. 模拟器 + ADB**（本文主推） | Android Studio 模拟器 | 官方支持、免 root、命令即改即生效 | 只能在模拟器上跑 |
| B. 真机 + 模拟位置 App | 实体 Android 手机 | 可在真机验证 | 需装第三方 App、部分 App 会检测模拟位置 |
| C. App 内注入测试位置 | 自己的 App 代码 | 最干净、可写进自动化测试 | 需要能改 App 代码 |

脚本 `mock_walk.py` 对应方案 A（也可稍作改造用于方案 B/C，见文末附录）。

---

## 二、环境准备（方案 A）

1. **安装 Android Studio**，并创建一个 Android 虚拟设备（AVD，Pixel 系列即可）。
2. **启动模拟器**，确保它正在运行。
3. **配置 adb**：Android Studio 自带 adb，路径一般在
   `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`。
   把该目录加入系统 `PATH`，验证：
   ```bash
   adb devices
   ```
   应看到类似 `emulator-5554  device`（状态必须是 `device`）。

> 脚本通过 `adb emu geo fix <经度> <纬度>` 推送位置，**仅模拟器支持**该命令。

---

## 三、快速开始（3 步）

### 第 1 步：先 dry-run 检查轨迹（不会改动任何位置）

```bash
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --dry-run
```

输出会打印起点、终点、方位角、点数，以及每隔几米的坐标。确认轨迹符合预期再进行下一步。

### 第 2 步：正式推送轨迹

```bash
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000
```

默认：步长 5 米、速度 1.4 m/s（约步行 5 km/h），1km 约 200 个点、耗时约 12 分钟。
想按跑步配速跑，加 `--pace 4:30`（4分半/公里，1km 约 4.5 分钟）。
脚本会实时打印进度，按 `Ctrl+C` 可随时中止。

### 第 3 步：在 App 里观察

打开你的 App 的定位/地图页面，就能看到位置沿轨迹平滑移动。

---

## 四、参数说明

| 参数 | 说明 | 默认值 |
|---|---|---|
| `--lat` / `--lng` | **必填**，起点纬度 / 经度 | — |
| `--bearing` | 行进方位角：0=北，90=东，180=南，270=西 | — |
| `--to-lat` / `--to-lng` | 终点坐标（与 `--bearing` 二选一），脚本自动算方位角和距离 | — |
| `--distance` | 行进距离（米） | 1000 |
| `--speed` | 模拟速度（米/秒），1.4≈步行，3≈慢跑，10≈驾车（与 `--pace` 二选一） | 1.4 |
| `--pace` | 跑步配速，如 `4:30`（4分30秒/公里）或 `4.5`（4.5分钟/公里），自动换算速度 | — |
| `--step` | 位置更新步长（米），越小轨迹越平滑、点越多 | 5 |
| `--interval` | 自定义每步间隔秒数（覆盖 `--speed` 的计算） | 步长÷速度 |
| `--loop` | 轨迹重复次数 | 1 |
| `--serial` | 多设备时指定 adb 序列号（如 `emulator-5554`） | — |
| `--dry-run` | 只打印坐标，不推送 | 关闭 |
| `--gpx` | 导出 GPX 1.1 轨迹文件（如 `track.gpx`） | 不导出 |

---

## 五、典型示例

**1. 指定起终点，自动走完这段距离**
```bash
python mock_walk.py --lat 39.9087 --lng 116.3975 --to-lat 39.9180 --to-lng 116.3975
```

**2. 模拟跑步（速度 3 m/s），1km 约 5.5 分钟**
```bash
python mock_walk.py --lat 31.2304 --lng 121.4737 --bearing 45 --distance 1000 --speed 3
```

**按配速跑：4分半/公里（≈3.704 m/s），1km 约 4.5 分钟**
```bash
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --pace 4:30
```

**3. 快速演示：每步固定间隔 0.2 秒，10 秒左右走完**
```bash
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 180 --distance 1000 --interval 0.2
```

**4. 导出 GPX 给其他工具/App 回放**
```bash
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --gpx track.gpx
```

**5. 重复走 3 次（压力测试）**
```bash
python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --loop 3
```

---

## 六、常见问题

- **`adb devices` 看不到设备 / 状态是 offline**：重启模拟器或执行 `adb kill-server && adb start-server`。
- **`adb: command not found`**：把 Android SDK 的 `platform-tools` 目录加入系统 PATH。
- **推送报错 `device not found`**：确认模拟器已启动；多设备时用 `--serial` 指定。
- **App 读不到位置**：确认 App 已获取定位权限；模拟器位置是模拟的，部分 App 会识别并拒绝（真机方案也可能如此）。
- **想要沿真实道路走曲线**：当前是直线大圆轨迹。可先用地图 API（如高德/百度路径规划）拿到沿途经纬度序列，再把 `generate_points` 换成读取你的路径点列表即可。

---

## 七、附录：真机 / App 内注入方案（方案 B / C）

**方案 B — 真机 + 模拟位置 App**
1. 手机开启「开发者选项」→「选择模拟位置信息应用」，选中一个 Mock Location App。
2. 该 App 设置起点后，用脚本按类似逻辑持续更新坐标（需该 App 支持外部广播或自行编写）。
3. 注意：真机上的 `adb emu geo fix` **不可用**，需改用对应 App 的注入方式。

**方案 C — 在自己 App 里注入（适合自动化测试）**
使用 Android 官方测试 API（需 `android.permission.ACCESS_MOCK_LOCATION`，并在开发者选项中启用模拟位置）：
```java
LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false,
                   false, false, false, 0, 1);
lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);

Location loc = new Location(LocationManager.GPS_PROVIDER);
loc.setLatitude(39.9087);
loc.setLongitude(116.3975);
loc.setTime(System.currentTimeMillis());
loc.setElapsedRealtimeNanos(System.nanoTime());
lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, loc);
```
在循环里逐步更新 `loc` 的经纬度，即可在 App 内部产生连续移动的位置，适合写进 Espresso / 仪器化测试。

---

*本工具仅用于合法的开发与测试场景。请确保你的 usage 符合所在平台的服务条款。*
