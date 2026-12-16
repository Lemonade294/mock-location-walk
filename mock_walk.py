#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Android 位置轨迹模拟工具（开发 / 测试用途）

在 Android 模拟器上模拟「从一个起点沿指定方向行进一段距离」的轨迹，
通过 adb emu geo fix 持续推送坐标，供 App 的定位 / 地图 / 轨迹功能测试使用。

用法示例：
  python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000
  python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --pace 4:30
  python mock_walk.py --lat 39.9087 --lng 116.3975 --to-lat 39.9180 --to-lng 116.3975
  python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 0 --distance 1000 --dry-run
"""

import argparse
import math
import subprocess
import sys
import time
from datetime import datetime, timezone

EARTH_RADIUS_M = 6371000.0
DEG_TO_RAD = math.pi / 180.0
RAD_TO_DEG = 180.0 / math.pi


def destination_point(lat, lng, bearing_deg, distance_m):
    """
    大圆航线：根据起点、真方位角、距离计算终点坐标。
    bearing: 0=正北, 90=正东, 180=正南, 270=正西
    """
    brg = bearing_deg * DEG_TO_RAD
    lat1 = lat * DEG_TO_RAD
    lng1 = lng * DEG_TO_RAD
    d_rad = distance_m / EARTH_RADIUS_M

    sin_lat1 = math.sin(lat1)
    cos_lat1 = math.cos(lat1)
    sin_d = math.sin(d_rad)
    cos_d = math.cos(d_rad)

    lat2 = math.asin(sin_lat1 * cos_d + cos_lat1 * sin_d * math.cos(brg))
    lng2 = lng1 + math.atan2(
        math.sin(brg) * sin_d * cos_lat1,
        cos_d - sin_lat1 * math.sin(lat2),
    )
    return lat2 * RAD_TO_DEG, lng2 * RAD_TO_DEG


def bearing_between(lat1, lng1, lat2, lng2):
    """计算从点 1 到点 2 的真方位角（度）"""
    p1, p2 = lat1 * DEG_TO_RAD, lat2 * DEG_TO_RAD
    dlng = (lng2 - lng1) * DEG_TO_RAD
    y = math.sin(dlng) * math.cos(p2)
    x = math.cos(p1) * math.sin(p2) - math.sin(p1) * math.cos(p2) * math.cos(dlng)
    return (math.atan2(y, x) * RAD_TO_DEG + 360.0) % 360.0


def distance_between(lat1, lng1, lat2, lng2):
    """Haversine 距离（米）"""
    p1, p2 = lat1 * DEG_TO_RAD, lat2 * DEG_TO_RAD
    dlat = (lat2 - lat1) * DEG_TO_RAD
    dlng = (lng2 - lng1) * DEG_TO_RAD
    a = math.sin(dlat / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dlng / 2) ** 2
    return 2 * EARTH_RADIUS_M * math.asin(min(1.0, math.sqrt(a)))


def parse_pace(value):
    """解析配速字符串，返回 (速度 m/s, 配速秒/公里)。
    支持 '4:30'（4分30秒/公里）或 '4.5'（4.5分钟/公里）。"""
    v = str(value).strip()
    if ":" in v:
        parts = v.split(":")
        if len(parts) != 2:
            raise ValueError(f"配速格式错误: {value}，应形如 4:30")
        mins, secs = float(parts[0]), float(parts[1])
        total = mins * 60 + secs
    else:
        total = float(v) * 60
    if total <= 0:
        raise ValueError("配速必须大于 0")
    return 1000.0 / total, total


def generate_points(lat, lng, bearing_deg, distance_m, step_m):
    """生成沿途坐标点，返回 [(lat, lng, traveled_m), ...]，含起点与终点"""
    if distance_m <= 0:
        raise ValueError("distance 必须大于 0")
    if step_m <= 0:
        raise ValueError("step 必须大于 0")

    n = max(1, int(math.ceil(distance_m / step_m)))
    points = []
    for i in range(n + 1):
        d = min(distance_m, i * step_m)
        p_lat, p_lng = destination_point(lat, lng, bearing_deg, d)
        points.append((p_lat, p_lng, d))

    # 确保最后一个点精确落在终点
    end_lat, end_lng = destination_point(lat, lng, bearing_deg, distance_m)
    points[-1] = (end_lat, end_lng, distance_m)
    return points


def adb_push(lat, lng, serial=None):
    """通过 adb emu geo fix 推送位置到模拟器（注意：经度在前，纬度在后）"""
    cmd = ["adb"]
    if serial:
        cmd += ["-s", serial]
    cmd += ["emu", "geo", "fix", f"{lng:.7f}", f"{lat:.7f}"]
    result = subprocess.run(cmd, capture_output=True, text=True, timeout=15)
    if result.returncode != 0:
        err = (result.stderr.strip() or result.stdout.strip())
        raise RuntimeError(f"adb 推送失败: {err}")


def write_gpx(points, path, speed_mps):
    """导出 GPX 1.1 轨迹文件"""
    base = datetime.now(timezone.utc)
    lines = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<gpx version="1.1" creator="mock_walk.py" xmlns="http://www.topografix.com/GPX/1/1">',
        '  <trk>',
        '    <name>mock_walk_track</name>',
        '    <trkseg>',
    ]
    t = 0.0
    for i, (lat, lng, d) in enumerate(points):
        if i > 0:
            t += (points[i][2] - points[i - 1][2]) / speed_mps
        ts = datetime.fromtimestamp(base.timestamp() + t, tz=timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        lines.append(f'      <trkpt lat="{lat:.7f}" lon="{lng:.7f}"><time>{ts}</time></trkpt>')
    lines += ['    </trkseg>', '  </trk>', '</gpx>', '']
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))


def print_summary(bearing, distance, points, args, interval, pace_sec=None):
    end_lat, end_lng, _ = points[-1]
    check_dist = distance_between(args.lat, args.lng, end_lat, end_lng)
    total_s = interval * (len(points) - 1) * args.loop
    print(f"[信息] 起点: ({args.lat:.6f}, {args.lng:.6f})")
    if pace_sec is not None:
        mins = int(pace_sec // 60)
        secs = int(round(pace_sec - mins * 60))
        print(f"[信息] 配速: {mins}分{secs:02d}秒/公里  速度: {args.speed:.3f} m/s")
    else:
        print(f"[信息] 速度: {args.speed:.3f} m/s")
    print(f"[信息] 方位角: {bearing:.2f}°  目标距离: {distance:.1f} m  实际终点距离: {check_dist:.1f} m")
    print(f"[信息] 终点: ({end_lat:.7f}, {end_lng:.7f})")
    print(f"[信息] 轨迹点数: {len(points)}  步长: {args.step} m  每步间隔: {interval:.2f} s")
    print(f"[信息] 预计总时长: {total_s / 60:.1f} 分钟  循环: {args.loop} 次")
    print("-" * 60)


def main():
    parser = argparse.ArgumentParser(
        description="Android 模拟器位置轨迹模拟：从起点沿指定方向行进指定距离",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""示例:
  # 从天安门向东走 1km，步行速度
  python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000

  # 4分半配速跑 1km
  python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 90 --distance 1000 --pace 4:30

  # 指定起终点坐标（自动算方位角和距离）
  python mock_walk.py --lat 39.9087 --lng 116.3975 --to-lat 39.9180 --to-lng 116.3975

  # 只打印坐标，不推送（检查用）
  python mock_walk.py --lat 39.9087 --lng 116.3975 --bearing 0 --distance 1000 --dry-run
""",
    )
    parser.add_argument("--lat", type=float, required=True, help="起点纬度")
    parser.add_argument("--lng", type=float, required=True, help="起点经度")
    g = parser.add_mutually_exclusive_group()
    g.add_argument("--bearing", type=float, help="行进方位角：0=北 90=东 180=南 270=西")
    g.add_argument("--to-lat", type=float, help="终点纬度（与 --to-lng 配合，自动算方位角和距离）")
    parser.add_argument("--to-lng", type=float, help="终点经度")
    parser.add_argument("--distance", type=float, default=1000.0, help="行进距离，米（默认 1000）")
    sg = parser.add_mutually_exclusive_group()
    sg.add_argument("--speed", type=float, default=1.4, help="模拟速度，米/秒（默认 1.4 约步行；与 --pace 二选一）")
    sg.add_argument("--pace", help="跑步配速，如 4:30（4分30秒/公里）或 4.5（4.5分钟/公里），自动换算速度")
    parser.add_argument("--step", type=float, default=5.0, help="位置更新步长，米（默认 5）")
    parser.add_argument("--serial", help="adb 设备序列号（多设备时指定）")
    parser.add_argument("--dry-run", action="store_true", help="只打印坐标，不推送到模拟器")
    parser.add_argument("--gpx", help="导出 GPX 轨迹文件（如 track.gpx）")
    parser.add_argument("--loop", type=int, default=1, help="轨迹循环次数（默认 1）")
    parser.add_argument("--interval", type=float, help="自定义每步推送间隔秒数（覆盖 speed 计算）")

    args = parser.parse_args()

    pace_sec = None
    if args.pace is not None:
        try:
            args.speed, pace_sec = parse_pace(args.pace)
        except ValueError as e:
            parser.error(str(e))
    if args.speed <= 0:
        parser.error("速度必须大于 0")
    if args.loop < 1:
        parser.error("--loop 必须至少为 1")
    if args.to_lat is not None and args.to_lng is None:
        parser.error("使用 --to-lat 时必须同时提供 --to-lng")

    # 确定方位角与距离
    if args.to_lat is not None:
        bearing = bearing_between(args.lat, args.lng, args.to_lat, args.to_lng)
        distance = distance_between(args.lat, args.lng, args.to_lat, args.to_lng)
        print(f"[信息] 根据起终点计算：方位角 {bearing:.2f}°，距离 {distance:.1f} m")
    elif args.bearing is not None:
        bearing = args.bearing
        distance = args.distance
    else:
        parser.error("请提供 --bearing 或 --to-lat / --to-lng 来指定行进方向")

    if distance <= 0:
        parser.error("行进距离必须大于 0")

    interval = args.interval if args.interval is not None else args.step / args.speed
    if interval <= 0:
        parser.error("推送间隔必须大于 0")

    points = generate_points(args.lat, args.lng, bearing, distance, args.step)
    print_summary(bearing, distance, points, args, interval, pace_sec)

    if args.dry_run:
        for lat, lng, d in points:
            print(f"  {d:7.1f} m -> ({lat:.7f}, {lng:.7f})")
        print("-" * 60)
        print("[完成] dry-run 结束，未推送任何位置。")
        return

    if args.gpx:
        write_gpx(points, args.gpx, args.speed)
        print(f"[信息] 已导出 GPX: {args.gpx}")

    try:
        for loop_i in range(args.loop):
            if args.loop > 1:
                print(f"[信息] 第 {loop_i + 1}/{args.loop} 轮")
            for idx, (lat, lng, d) in enumerate(points):
                adb_push(lat, lng, args.serial)
                report_every = max(1, len(points) // 10)
                if idx % report_every == 0 or idx == len(points) - 1:
                    print(f"  进度 {d:7.1f}/{distance:.1f} m  ({lat:.7f}, {lng:.7f})")
                if idx < len(points) - 1:
                    time.sleep(interval)
    except KeyboardInterrupt:
        print("\n[中断] 用户停止，轨迹推送已中止。")
        return
    except Exception as e:
        print(f"[错误] {e}", file=sys.stderr)
        sys.exit(1)

    print("-" * 60)
    print("[完成] 轨迹推送结束。")


if __name__ == "__main__":
    main()
