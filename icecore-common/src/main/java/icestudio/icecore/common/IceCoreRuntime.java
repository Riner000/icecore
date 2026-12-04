package icestudio.icecore.common;

import icestudio.icecore.common.antilag.AntiLagController;
import icestudio.icecore.common.async.IceAsyncPool;
import icestudio.icecore.common.bench.TickBench;
import icestudio.icecore.common.config.IceConfig;
import icestudio.icecore.common.config.IceOptions;
import icestudio.icecore.common.profiler.PluginProfiler;
import icestudio.icecore.common.watchdog.StallWatchdog;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Điểm vào duy nhất của lõi dùng chung. Phần riêng từng phiên bản chỉ cần:
 *   IceCoreRuntime.init(dataDir, logger::info) lúc khởi động,
 *   IceCoreRuntime.get().onTickEnd(msptCuaTick) cuối mỗi tick,
 *   IceCoreRuntime.shutdown() lúc tắt server.
 */
public final class IceCoreRuntime {
    private static volatile IceCoreRuntime instance;

    private final Path configFile;
    private final Consumer<String> log;
    private final IceAsyncPool asyncPool;
    private final PluginProfiler profiler = new PluginProfiler();
    private final TickBench bench = new TickBench();
    private final int poolThreads;
    private final StallWatchdog watchdog;
    private volatile AntiLagController antiLag;
    private volatile Consumer<AntiLagController.Change> effectListener = c -> {};
    private volatile List<PluginProfiler.Entry> lastWindow = List.of();
    private int windowCounter;

    private IceCoreRuntime(Path dataDir, Consumer<String> log) throws IOException {
        this.log = log;
        this.configFile = dataDir.resolve(Branding.CONFIG_FILE);
        IceConfig.load(configFile, log);
        int cfgThreads = IceOptions.ASYNC_THREADS.integer();
        this.poolThreads = cfgThreads > 0 ? cfgThreads : IceAsyncPool.autoThreads(Runtime.getRuntime().availableProcessors());
        this.asyncPool = new IceAsyncPool(poolThreads, IceOptions.ASYNC_QUEUE_LIMIT.integer(),
                t -> log.accept("[IceCore] Lỗi trong tác vụ async: " + t));
        this.watchdog = new StallWatchdog(log);
        applyDynamicConfig();
        watchdog.start(250);
        log.accept("[IceCore] Khởi động lõi: async=" + poolThreads + " luồng, anti-lag="
                + (IceOptions.ANTILAG_ENABLED.bool() ? "bật" : "tắt"));
    }

    public static synchronized IceCoreRuntime init(Path dataDir, Consumer<String> log) throws IOException {
        if (instance == null) instance = new IceCoreRuntime(dataDir, log);
        return instance;
    }

    public static IceCoreRuntime get() {
        IceCoreRuntime r = instance;
        if (r == null) throw new IllegalStateException("IceCoreRuntime chưa được init()");
        return r;
    }

    public static synchronized void shutdown() {
        IceCoreRuntime r = instance;
        if (r != null) {
            r.watchdog.stop();
            r.asyncPool.shutdown(5000);
            instance = null;
        }
    }

    public synchronized void reload() throws IOException {
        IceConfig.load(configFile, log);
        applyDynamicConfig();
        int cfgThreads = IceOptions.ASYNC_THREADS.integer();
        int wanted = cfgThreads > 0 ? cfgThreads : IceAsyncPool.autoThreads(Runtime.getRuntime().availableProcessors());
        if (wanted != poolThreads) log.accept("[IceCore] async.threads đổi cần khởi động lại mới có hiệu lực.");
        log.accept("[IceCore] Đã nạp lại cấu hình.");
    }

    private void applyDynamicConfig() {
        profiler.setEnabled(IceOptions.PROFILER_ENABLED.bool());
        watchdog.configure(IceOptions.WATCHDOG_ENABLED.bool(), IceOptions.WATCHDOG_STALL_MS.integer());
        AntiLagController previous = antiLag;
        int previousLevel = previous == null ? 0 : previous.level();
        if (IceOptions.ANTILAG_ENABLED.bool()) {
            AntiLagController c = AntiLagController.fromConfig();
            c.setListener(ch -> {
                log.accept("[IceCore] Anti-lag: mức " + ch.from() + " -> " + ch.to()
                        + " (MSPT trung bình " + String.format("%.1f", ch.avgMspt()) + ")");
                effectListener.accept(ch);
            });
            antiLag = c;
        } else {
            antiLag = null;
        }
        // Bộ điều khiển mới luôn bắt đầu ở mức 0: báo để nơi áp dụng hiệu ứng trả mọi thứ về bình thường.
        if (previousLevel > 0) effectListener.accept(new AntiLagController.Change(previousLevel, 0, 0.0));
    }

    /** Đăng ký nơi áp dụng hiệu ứng thật (giảm simulation distance, mob cap...) khi anti-lag đổi mức. */
    public void setEffectListener(Consumer<AntiLagController.Change> listener) {
        this.effectListener = listener == null ? c -> {} : listener;
    }

    public IceAsyncPool asyncPool() { return asyncPool; }

    public PluginProfiler profiler() { return profiler; }

    public TickBench bench() { return bench; }

    public StallWatchdog watchdog() { return watchdog; }

    /** null khi anti-lag tắt. */
    public AntiLagController antiLag() { return antiLag; }

    public List<PluginProfiler.Entry> lastProfilerWindow() { return lastWindow; }

    /** Gọi cuối mỗi tick trên luồng chính, truyền thời gian xử lý tick đó (ms). */
    public void onTickEnd(double msptThisTick) {
        watchdog.tickCompleted();
        profiler.tick();
        bench.onTick(msptThisTick);
        if (++windowCounter >= IceOptions.PROFILER_WINDOW_TICKS.integer()) {
            windowCounter = 0;
            List<PluginProfiler.Entry> snap = profiler.snapshotAndReset();
            lastWindow = snap;
            double warn = IceOptions.PROFILER_WARN_MS.dbl();
            for (PluginProfiler.Entry e : snap) {
                if (e.msPerTick() >= warn) {
                    log.accept("[IceCore] Plugin " + e.plugin() + " dùng trung bình "
                            + String.format("%.2f", e.msPerTick()) + " ms/tick trên luồng chính.");
                }
            }
        }
        AntiLagController c = antiLag;
        if (c != null) c.onTick(msptThisTick);
    }
}
