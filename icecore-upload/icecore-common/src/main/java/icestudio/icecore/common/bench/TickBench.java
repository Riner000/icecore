package icestudio.icecore.common.bench;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * Đo thời gian xử lý tick trong một khoảng cố định rồi báo cáo trung bình, phân vị và tỉ lệ tick lag.
 * Dùng để so sánh trước/sau mỗi tối ưu và so với server khác trên cùng điều kiện tải.
 * onTick() gọi từ luồng chính; hàm callback cũng chạy trên luồng đó.
 */
public final class TickBench {
    /** Một tick được coi là lag khi xử lý lâu hơn 50 ms (ngân sách của 20 TPS). */
    public static final double LAG_TICK_MS = 50.0;

    public record Report(int ticks, double avgMs, double p50Ms, double p95Ms, double p99Ms,
                         double maxMs, double lagTickPercent) {}

    private double[] samples = new double[0];
    private int count;
    private int target;
    private boolean running;
    private Consumer<Report> callback;

    /** @return false nếu đang có phiên đo khác hoặc số tick không hợp lệ */
    public synchronized boolean start(int ticks, Consumer<Report> onDone) {
        if (running || ticks < 1 || onDone == null) {
            return false;
        }
        samples = new double[ticks];
        count = 0;
        target = ticks;
        callback = onDone;
        running = true;
        return true;
    }

    /** Hủy phiên đang chạy mà không báo cáo. */
    public synchronized boolean cancel() {
        if (!running) {
            return false;
        }
        reset();
        return true;
    }

    public synchronized boolean isRunning() { return running; }

    public synchronized int progressTicks() { return count; }

    public synchronized int targetTicks() { return target; }

    public void onTick(double ms) {
        Consumer<Report> done = null;
        Report report = null;
        synchronized (this) {
            if (!running || !(ms >= 0) || Double.isInfinite(ms)) {
                return;
            }
            samples[count++] = ms;
            if (count >= target) {
                report = compute(samples, count);
                done = callback;
                reset();
            }
        }
        if (done != null) {
            done.accept(report);
        }
    }

    private void reset() {
        running = false;
        callback = null;
        samples = new double[0];
        count = 0;
        target = 0;
    }

    static Report compute(double[] source, int n) {
        double[] s = Arrays.copyOf(source, n);
        Arrays.sort(s);
        double sum = 0;
        int lag = 0;
        for (double v : s) {
            sum += v;
            if (v > LAG_TICK_MS) lag++;
        }
        return new Report(n, sum / n, percentile(s, 50), percentile(s, 95), percentile(s, 99),
                s[n - 1], 100.0 * lag / n);
    }

    /** Phân vị theo cách "nearest-rank" trên mảng đã sắp xếp. */
    private static double percentile(double[] sorted, double p) {
        int rank = (int) Math.ceil(p / 100.0 * sorted.length);
        return sorted[Math.max(1, Math.min(sorted.length, rank)) - 1];
    }
}
