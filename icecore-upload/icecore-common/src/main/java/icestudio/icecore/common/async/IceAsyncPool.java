package icestudio.icecore.common.async;

import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Consumer;

/**
 * Pool bất đồng bộ có giới hạn hàng đợi và ba mức ưu tiên. Dành cho việc KHÔNG đụng trạng thái thế giới
 * (ghi file, nén, tìm đường trên bản sao dữ liệu...). trySubmit trả false khi đầy: nơi gọi tự quyết định
 * (thường là chạy ngay trên luồng hiện tại), nên pool không bao giờ làm nghẽn luồng chính.
 */
public final class IceAsyncPool {
    public enum Priority { HIGH, NORMAL, LOW }

    private final ThreadPoolExecutor executor;
    private final int queueLimit;
    private final AtomicInteger pending = new AtomicInteger();
    private final AtomicLong sequence = new AtomicLong();
    private final LongAdder submitted = new LongAdder();
    private final LongAdder completed = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final Consumer<Throwable> errorHandler;

    public IceAsyncPool(int threads, int queueLimit, Consumer<Throwable> errorHandler) {
        if (threads < 1) throw new IllegalArgumentException("threads < 1");
        this.queueLimit = queueLimit;
        this.errorHandler = errorHandler;
        AtomicInteger n = new AtomicInteger(1);
        this.executor = new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS,
                new PriorityBlockingQueue<Runnable>(64, (a, b) -> ((Task) a).compareTo((Task) b)),
                r -> {
                    Thread t = new Thread(r, "IceCore-Async-" + n.getAndIncrement());
                    t.setDaemon(true);
                    t.setPriority(Thread.NORM_PRIORITY - 1);
                    return t;
                });
    }

    /** Số luồng tự chọn: một nửa số nhân, tối thiểu 2, tối đa 6 (chừa nhân cho luồng chính và GC). */
    public static int autoThreads(int cores) {
        return Math.max(2, Math.min(6, cores / 2));
    }

    public boolean trySubmit(Priority priority, Runnable task) {
        if (pending.incrementAndGet() > queueLimit) {
            pending.decrementAndGet();
            rejected.increment();
            return false;
        }
        try {
            executor.execute(new Task(priority, sequence.getAndIncrement(), task));
            submitted.increment();
            return true;
        } catch (RejectedExecutionException e) {
            pending.decrementAndGet();
            rejected.increment();
            return false;
        }
    }

    public int pending() { return pending.get(); }
    public long submitted() { return submitted.sum(); }
    public long completed() { return completed.sum(); }
    public long rejected() { return rejected.sum(); }

    public void shutdown(long timeoutMillis) {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(timeoutMillis, TimeUnit.MILLISECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private final class Task implements Runnable, Comparable<Task> {
        private final Priority priority;
        private final long seq;
        private final Runnable delegate;

        Task(Priority priority, long seq, Runnable delegate) {
            this.priority = priority;
            this.seq = seq;
            this.delegate = delegate;
        }

        @Override
        public void run() {
            try {
                delegate.run();
            } catch (Throwable t) {
                try {
                    errorHandler.accept(t);
                } catch (Throwable ignored) {
                    // bộ xử lý lỗi không được làm chết luồng
                }
            } finally {
                pending.decrementAndGet();
                completed.increment();
            }
        }

        @Override
        public int compareTo(Task o) {
            int c = priority.compareTo(o.priority);
            return c != 0 ? c : Long.compare(seq, o.seq);
        }
    }
}
