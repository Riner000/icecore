package icestudio.icecore.common.profiler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAccumulator;
import java.util.concurrent.atomic.LongAdder;

/**
 * Đo thời gian từng plugin chiếm trên luồng chính. Cách dùng ở nơi gọi vào plugin:
 *   long t = profiler.begin(); try { ... } finally { profiler.end(pluginName, t); }
 * Gọi tick() một lần mỗi tick để tính ms/tick.
 */
public final class PluginProfiler {
    public record Entry(String plugin, double msPerTick, double totalMs, long calls, double maxMs) {}

    /** Mã thông báo trả về khi không đo (profiler tắt hoặc không phải luồng chính). */
    public static final long NOT_STARTED = Long.MIN_VALUE;

    private static final class Stat {
        final LongAdder nanos = new LongAdder();
        final LongAdder calls = new LongAdder();
        final LongAccumulator maxNanos = new LongAccumulator(Long::max, 0L);
    }

    private final ConcurrentHashMap<String, Stat> stats = new ConcurrentHashMap<>();
    private final LongAdder ticks = new LongAdder();
    private volatile boolean enabled = true;

    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public boolean isEnabled() { return enabled; }

    public long begin() { return enabled ? System.nanoTime() : NOT_STARTED; }

    public void end(String plugin, long startToken) {
        if (startToken == NOT_STARTED) return;
        long d = System.nanoTime() - startToken;
        Stat s = stats.computeIfAbsent(plugin, k -> new Stat());
        s.nanos.add(d);
        s.calls.increment();
        s.maxNanos.accumulate(d);
    }

    public void tick() { ticks.increment(); }

    public List<Entry> top(int n) {
        long t = Math.max(1L, ticks.sum());
        List<Entry> list = new ArrayList<>(stats.size());
        for (var e : stats.entrySet()) {
            Stat s = e.getValue();
            double totalMs = s.nanos.sum() / 1_000_000.0;
            list.add(new Entry(e.getKey(), totalMs / t, totalMs, s.calls.sum(), s.maxNanos.get() / 1_000_000.0));
        }
        list.sort(Comparator.comparingDouble(Entry::msPerTick).reversed());
        return list.size() > n ? new ArrayList<>(list.subList(0, n)) : list;
    }

    public List<Entry> snapshotAndReset() {
        List<Entry> snap = top(Integer.MAX_VALUE);
        stats.clear();
        ticks.reset();
        return snap;
    }
}
