package com.example.mockwalk;

/** 大圆航线坐标计算：根据起点、方位角、距离计算终点坐标。 */
final class GeoUtils {
    private static final double EARTH_RADIUS_M = 6371000.0;
    private static final double DEG2RAD = Math.PI / 180.0;
    private static final double RAD2DEG = 180.0 / Math.PI;

    private GeoUtils() {}

    /** bearing: 0=北, 90=东, 180=南, 270=西 */
    static double[] destinationPoint(double lat, double lng, double bearingDeg, double distanceM) {
        double brg = bearingDeg * DEG2RAD;
        double lat1 = lat * DEG2RAD;
        double lng1 = lng * DEG2RAD;
        double dRad = distanceM / EARTH_RADIUS_M;

        double sinLat1 = Math.sin(lat1), cosLat1 = Math.cos(lat1);
        double sinD = Math.sin(dRad), cosD = Math.cos(dRad);

        double lat2 = Math.asin(sinLat1 * cosD + cosLat1 * sinD * Math.cos(brg));
        double lng2 = lng1 + Math.atan2(
                Math.sin(brg) * sinD * cosLat1,
                cosD - sinLat1 * Math.sin(lat2));
        return new double[]{lat2 * RAD2DEG, lng2 * RAD2DEG};
    }

    /** 解析配速字符串：支持 "4:30" 与 "4.5"，返回 秒/公里 */
    static double parsePace(String s) {
        s = s.trim();
        if (s.contains(":")) {
            String[] parts = s.split(":");
            double min = Double.parseDouble(parts[0]);
            double sec = Double.parseDouble(parts[1]);
            return min * 60 + sec;
        }
        return Double.parseDouble(s) * 60;
    }
}
