package icestudio.icecore.common.system;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Thông tin hệ thống lấy nhanh, không cần thư viện ngoài. Mọi thứ đều "cố gắng hết sức", lỗi thì bỏ qua. */
public final class SystemInfo {
    /** tempCelsius là NaN nếu không đọc được; loadAverage là NaN nếu hệ điều hành không hỗ trợ. */
    public record Snapshot(long heapUsedMb, long heapMaxMb, long gcCount, long gcTimeMs,
                           double loadAverage, int cpuCores, double tempCelsius) {}

    private static final Path THERMAL_DIR = Path.of("/sys/class/thermal");

    private SystemInfo() {}

    public static Snapshot capture() {
        Runtime rt = Runtime.getRuntime();
        long used = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
        long max = rt.maxMemory() / (1024 * 1024);
        long gcCount = 0;
        long gcTime = 0;
        double load = Double.NaN;
        try {
            for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                if (gc.getCollectionCount() > 0) gcCount += gc.getCollectionCount();
                if (gc.getCollectionTime() > 0) gcTime += gc.getCollectionTime();
            }
            double l = ManagementFactory.getOperatingSystemMXBean().getSystemLoadAverage();
            if (l >= 0) load = l;
        } catch (LinkageError | RuntimeException ignored) {
            // thiếu module quản lý: bỏ qua
        }
        return new Snapshot(used, max, gcCount, gcTime, load, rt.availableProcessors(), readTemperature());
    }

    /** Nhiệt độ cao nhất trong các vùng nhiệt đọc được, hoặc NaN. Trên Android có thể bị chặn quyền đọc. */
    private static double readTemperature() {
        double best = Double.NaN;
        if (!Files.isDirectory(THERMAL_DIR)) {
            return best;
        }
        try (DirectoryStream<Path> zones = Files.newDirectoryStream(THERMAL_DIR, "thermal_zone*")) {
            for (Path zone : zones) {
                try {
                    double t = parseMilliCelsius(Files.readString(zone.resolve("temp")));
                    if (!Double.isNaN(t) && (Double.isNaN(best) || t > best)) {
                        best = t;
                    }
                } catch (java.io.IOException | RuntimeException ignored) {
                    // vùng này không đọc được
                }
            }
        } catch (java.io.IOException | RuntimeException ignored) {
            // không liệt kê được
        }
        return best;
    }

    /** "45000" -> 45.0 (độ C). Giá trị ngoài khoảng 1..150 hoặc không phải số trả NaN. */
    public static double parseMilliCelsius(String raw) {
        try {
            double c = Long.parseLong(raw.trim()) / 1000.0;
            return c >= 1.0 && c <= 150.0 ? c : Double.NaN;
        } catch (NumberFormatException | NullPointerException e) {
            return Double.NaN;
        }
    }
}
