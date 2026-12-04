package icestudio.icecore.common.watchdog;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Phát hiện luồng chính bị đứng: nếu một tick không hoàn thành quá ngưỡng, ghi log kèm vị trí mã
 * mà luồng chính đang chạy (thường chỉ ra plugin hoặc thao tác gây giật). Mỗi lần đứng chỉ báo một lần.
 * Không dừng hay ngắt server, chỉ quan sát.
 */
public final class StallWatchdog {
    private static final int MAX_FRAMES = 30;

    private final Consumer<String> log;
    private final LongSupplier clockNanos;

    private volatile boolean enabled = true;
    private volatile long stallNanos = 2_000_000_000L;
    private volatile BooleanSupplier suppress = () -> false;
    private volatile long lastTickNanos;
    private volatile Thread mainThread;
    private volatile boolean reported;
    private volatile boolean paused;

    private Thread thread;
    private volatile boolean running;

    public StallWatchdog(Consumer<String> log) {
        this(log, System::nanoTime);
    }

    /** Cho phép tiêm đồng hồ giả khi kiểm thử. */
    public StallWatchdog(Consumer<String> log, LongSupplier clockNanos) {
        this.log = log;
        this.clockNanos = clockNanos;
    }

    public void configure(boolean enabled, long stallMillis) {
        this.enabled = enabled;
        this.stallNanos = Math.max(1L, stallMillis) * 1_000_000L;
    }

    /** Khi trả true (ví dụ server đang tắt), không báo cáo. */
    public void setSuppressWhen(BooleanSupplier suppress) {
        this.suppress = suppress == null ? () -> false : suppress;
    }

    /** Gọi trên luồng chính mỗi khi hoàn thành một tick. */
    public void tickCompleted() {
        mainThread = Thread.currentThread();
        lastTickNanos = clockNanos.getAsLong();
        reported = false;
    }

    /** Tạm ngưng theo dõi khi chủ động chặn luồng chính (ví dụ lưu thế giới trước khi sao lưu). */
    public void pause() {
        paused = true;
    }

    public void resume() {
        lastTickNanos = clockNanos.getAsLong();
        reported = false;
        paused = false;
    }

    public synchronized void start(long intervalMillis) {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(() -> {
            while (running) {
                try {
                    Thread.sleep(intervalMillis);
                } catch (InterruptedException e) {
                    return;
                }
                try {
                    check();
                } catch (RuntimeException ignored) {
                    // bộ theo dõi không được tự làm chết
                }
            }
        }, "IceCore-Watchdog");
        thread.setDaemon(true);
        thread.start();
    }

    public synchronized void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
            thread = null;
        }
    }

    /** Kiểm tra một lần (luồng nền gọi định kỳ). @return true nếu vừa ghi một báo cáo */
    public boolean check() {
        if (!enabled || paused || reported) {
            return false;
        }
        Thread t = mainThread;
        if (t == null || suppress.getAsBoolean()) {
            return false;
        }
        long stalled = clockNanos.getAsLong() - lastTickNanos;
        if (stalled < stallNanos) {
            return false;
        }
        reported = true;
        StackTraceElement[] stack = t.getStackTrace();
        StringBuilder sb = new StringBuilder();
        sb.append("[IceCore] Luồng chính chưa hoàn thành tick sau ").append(stalled / 1_000_000L)
                .append(" ms. Đang chạy ở:");
        int n = Math.min(stack.length, MAX_FRAMES);
        for (int i = 0; i < n; i++) {
            sb.append("\n    at ").append(stack[i]);
        }
        if (stack.length > n) {
            sb.append("\n    ... còn ").append(stack.length - n).append(" dòng");
        }
        log.accept(sb.toString());
        return true;
    }
}
