package icestudio.icecore.common;

import icestudio.icecore.common.antilag.AntiLagController;
import icestudio.icecore.common.async.IceAsyncPool;
import icestudio.icecore.common.async.IceAsyncPool.Priority;
import icestudio.icecore.common.bench.TickBench;
import icestudio.icecore.common.config.IceConfig;
import icestudio.icecore.common.config.IceOptions;
import icestudio.icecore.common.config.MiniYaml;
import icestudio.icecore.common.profiler.PluginProfiler;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Kiểm thử không cần thư viện ngoài. Chạy: java -cp out icestudio.icecore.common.SelfTest */
public final class SelfTest {
    private static int failures = 0;
    private static int checks = 0;

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    public static void main(String[] args) throws Exception {
        testMiniYaml();
        testConfig();
        testAntiLag();
        testProfiler();
        testPool();
        testBench();
        testRuntime();
        System.out.println(checks + " kiểm tra, " + failures + " lỗi");
        if (failures > 0) System.exit(1);
    }

    private static void testMiniYaml() {
        Map<String, String> m = MiniYaml.parse(List.of(
                "# chu thich",
                "a:",
                "  b: 5   # inline",
                "  c:",
                "    d: [1.0, 2.0]",
                "e: \"x # y\"",
                "f:    ",
                "  g: true"));
        check("5".equals(m.get("a.b")), "yaml a.b");
        check("[1.0, 2.0]".equals(m.get("a.c.d")), "yaml a.c.d");
        check("x # y".equals(m.get("e")), "yaml quoted with #");
        check("true".equals(m.get("f.g")), "yaml f.g sau khi thoát nhóm sâu");
        check(m.size() == 4, "yaml số khóa = " + m.size());
    }

    private static void testConfig() throws Exception {
        Path dir = Files.createTempDirectory("icecore-test");
        Path f = dir.resolve("icecore.yml");
        List<String> logs = new ArrayList<>();

        IceConfig.load(f, logs::add);
        check(Files.exists(f), "tạo file mặc định");
        String text = Files.readString(f);
        check(text.contains("enter-mspt: [45.0, 55.0, 70.0]"), "mặc định enter-mspt");
        check(text.contains("  scale:"), "nhóm con scale");

        String edited = text.replaceFirst("enabled: true", "enabled: false").replaceFirst("threads: 0", "threads: 3");
        Files.writeString(f, edited);
        IceConfig.load(f, logs::add);
        check(!IceOptions.ANTILAG_ENABLED.bool(), "antilag.enabled = false sau khi sửa");
        check(IceOptions.ASYNC_THREADS.integer() == 3, "async.threads = 3");
        check(IceOptions.PROFILER_ENABLED.bool(), "profiler.enabled giữ mặc định");

        String t1 = Files.readString(f);
        IceConfig.load(f, logs::add);
        check(t1.equals(Files.readString(f)), "ghi lại file là idempotent");

        Files.writeString(f, "antilag:\n  sustain-ticks: -5\n  bogus: 1\n  enter-mspt: [1, 2]\n");
        logs.clear();
        IceConfig.load(f, logs::add);
        check(IceOptions.ANTILAG_SUSTAIN_TICKS.integer() == 40, "giá trị ngoài khoảng -> mặc định");
        check(IceOptions.ANTILAG_ENTER_MSPT.doubles().length == 3, "danh sách sai độ dài -> mặc định");
        boolean warnedRange = false, warnedUnknown = false, warnedList = false;
        for (String l : logs) {
            if (l.contains("antilag.sustain-ticks")) warnedRange = true;
            if (l.contains("antilag.bogus")) warnedUnknown = true;
            if (l.contains("antilag.enter-mspt")) warnedList = true;
        }
        check(warnedRange && warnedUnknown && warnedList, "đủ cảnh báo: " + logs);

        IceConfig.load(dir.resolve("fresh.yml"), logs::add);
        check(IceOptions.ANTILAG_ENABLED.bool(), "nạp file mới -> trở về mặc định");
    }

    private static void testAntiLag() {
        AntiLagController c = new AntiLagController(new double[]{45, 55, 70}, 8, 40, 200);
        List<AntiLagController.Change> changes = new ArrayList<>();
        c.setListener(changes::add);

        for (int i = 0; i < 39; i++) c.onTick(80);
        check(c.level() == 0, "chưa đủ 40 tick thì chưa tăng mức");
        for (int i = 0; i < 200; i++) c.onTick(80);
        check(c.level() == 3, "MSPT cao kéo dài -> mức 3, thực tế " + c.level());
        check(c.mobCapScale() == 0.5, "mob cap ở mức 3");
        check(c.simulationDistanceReduction() == 3, "giảm simulation distance ở mức 3");

        for (int i = 0; i < 600; i++) c.onTick(20);
        check(c.level() == 0, "MSPT thấp kéo dài -> về mức 0, thực tế " + c.level());
        check(changes.size() == 6, "chỉ 6 lần đổi mức (3 lên, 3 xuống), thực tế " + changes.size());

        AntiLagController spike = new AntiLagController(new double[]{45, 55, 70}, 8, 40, 200);
        for (int i = 0; i < 1000; i++) spike.onTick(i % 100 == 0 ? 300 : 20);
        check(spike.level() == 0, "đỉnh lẻ (GC) không làm tăng mức");

        for (int i = 0; i < 50; i++) spike.onTick(Double.NaN);
        check(spike.level() == 0, "bỏ qua mẫu không hợp lệ");
    }

    private static void spin(long nanos) {
        long end = System.nanoTime() + nanos;
        while (System.nanoTime() < end) { /* chờ bận */ }
    }

    private static void testProfiler() {
        PluginProfiler p = new PluginProfiler();
        for (int i = 0; i < 3; i++) {
            long t = p.begin();
            spin(2_000_000);
            p.end("PluginA", t);
        }
        long t = p.begin();
        p.end("PluginB", t);
        for (int i = 0; i < 10; i++) p.tick();
        List<PluginProfiler.Entry> top = p.top(2);
        check(top.size() == 2 && top.get(0).plugin().equals("PluginA"), "PluginA đứng đầu");
        check(top.get(0).calls() == 3, "đếm số lần gọi");
        check(top.get(0).totalMs() >= 5.5, "tổng ms hợp lý: " + top.get(0).totalMs());
        check(Math.abs(top.get(0).msPerTick() - top.get(0).totalMs() / 10) < 1e-9, "ms/tick = tổng / số tick");

        p.setEnabled(false);
        long off = p.begin();
        p.end("X", off);
        check(p.top(10).stream().noneMatch(e -> e.plugin().equals("X")), "tắt profiler thì không ghi");

        p.setEnabled(true);
        List<PluginProfiler.Entry> snap = p.snapshotAndReset();
        check(snap.size() == 2 && p.top(10).isEmpty(), "snapshotAndReset xóa số liệu");
    }

    private static void testPool() throws Exception {
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        IceAsyncPool pool = new IceAsyncPool(1, 10, errors::add);
        CountDownLatch gate = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        List<String> order = Collections.synchronizedList(new ArrayList<>());

        check(pool.trySubmit(Priority.NORMAL, () -> {
            started.countDown();
            try { gate.await(); } catch (InterruptedException ignored) { }
            order.add("blocker");
        }), "nhận tác vụ chặn");
        started.await();
        check(pool.trySubmit(Priority.LOW, () -> order.add("low")), "nhận low");
        check(pool.trySubmit(Priority.HIGH, () -> order.add("high")), "nhận high");
        check(pool.trySubmit(Priority.NORMAL, () -> order.add("normal")), "nhận normal");
        check(pool.trySubmit(Priority.NORMAL, () -> { throw new IllegalStateException("thử lỗi"); }), "nhận tác vụ lỗi");
        gate.countDown();
        long deadline = System.currentTimeMillis() + 3000;
        while (pool.completed() < 5 && System.currentTimeMillis() < deadline) Thread.sleep(5);
        check(order.equals(List.of("blocker", "high", "normal", "low")), "thứ tự ưu tiên: " + order);
        check(errors.size() == 1, "lỗi tác vụ được báo, pool vẫn sống");
        check(pool.pending() == 0, "pending về 0");
        pool.shutdown(1000);

        IceAsyncPool small = new IceAsyncPool(1, 2, errors::add);
        CountDownLatch g2 = new CountDownLatch(1);
        CountDownLatch s2 = new CountDownLatch(1);
        check(small.trySubmit(Priority.NORMAL, () -> { s2.countDown(); try { g2.await(); } catch (InterruptedException ignored) { } }), "small 1");
        s2.await();
        check(small.trySubmit(Priority.NORMAL, () -> { }), "small 2");
        check(!small.trySubmit(Priority.NORMAL, () -> { }), "small 3 bị từ chối vì đầy");
        check(small.rejected() == 1, "đếm số bị từ chối");
        g2.countDown();
        small.shutdown(1000);

        check(IceAsyncPool.autoThreads(8) == 4 && IceAsyncPool.autoThreads(2) == 2 && IceAsyncPool.autoThreads(32) == 6,
                "autoThreads");
    }

    private static void testBench() {
        TickBench b = new TickBench();
        List<TickBench.Report> got = new ArrayList<>();
        check(!b.start(0, got::add), "không nhận số tick = 0");
        check(b.start(100, got::add), "bắt đầu phiên đo");
        check(!b.start(10, got::add), "không bắt đầu phiên thứ hai khi đang chạy");
        for (int i = 1; i <= 99; i++) b.onTick(i);
        check(b.isRunning() && b.progressTicks() == 99, "đang đo 99/100");
        b.onTick(Double.NaN);
        check(b.progressTicks() == 99, "bỏ qua mẫu không hợp lệ");
        b.onTick(100);
        check(got.size() == 1 && !b.isRunning(), "xong thì báo đúng một lần và về trạng thái rảnh");
        TickBench.Report r = got.get(0);
        check(r.ticks() == 100 && Math.abs(r.avgMs() - 50.5) < 1e-9, "trung bình 50.5");
        check(r.p50Ms() == 50 && r.p95Ms() == 95 && r.p99Ms() == 99 && r.maxMs() == 100, "phân vị nearest-rank");
        check(Math.abs(r.lagTickPercent() - 50.0) < 1e-9, "50% tick vượt 50 ms");
        check(b.start(5, got::add) && b.cancel() && !b.isRunning(), "hủy phiên đo");
        b.onTick(1);
        check(got.size() == 1, "đã hủy thì không báo cáo");
    }

    private static void testRuntime() throws Exception {
        Path dir = Files.createTempDirectory("icecore-rt");
        List<String> logs = Collections.synchronizedList(new ArrayList<>());
        IceCoreRuntime rt = IceCoreRuntime.init(dir, logs::add);
        List<AntiLagController.Change> effects = Collections.synchronizedList(new ArrayList<>());
        rt.setEffectListener(effects::add);
        check(rt == IceCoreRuntime.get(), "get() trả về cùng thể hiện");
        check(rt.antiLag() != null, "anti-lag bật theo mặc định");
        for (int i = 0; i < 300; i++) rt.onTickEnd(90);
        check(rt.antiLag().level() >= 1, "runtime đẩy MSPT vào anti-lag");
        check(logs.stream().anyMatch(l -> l.contains("Anti-lag")), "có log đổi mức anti-lag");
        Files.writeString(dir.resolve("icecore.yml"), "antilag:\n  enabled: false\n");
        rt.reload();
        check(rt.antiLag() == null, "reload tắt anti-lag");
        check(!effects.isEmpty() && effects.get(effects.size() - 1).to() == 0, "tắt anti-lag thì báo trả hiệu ứng về mức 0");
        IceCoreRuntime.shutdown();
        boolean threw = false;
        try { IceCoreRuntime.get(); } catch (IllegalStateException e) { threw = true; }
        check(threw, "get() báo lỗi sau shutdown");
    }
}
