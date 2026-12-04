package icestudio.icecore.server;

import icestudio.icecore.common.IceCoreRuntime;
import icestudio.icecore.common.antilag.AntiLagController;
import icestudio.icecore.common.config.IceOptions;
import icestudio.icecore.common.profiler.PluginProfiler;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.event.Event;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Cầu nối giữa server (CraftServer, scheduler, event manager) và lõi dùng chung {@link IceCoreRuntime}.
 * Mọi hàm đều an toàn khi lõi chưa chạy: không làm gì và không ném lỗi, để server không bao giờ
 * hỏng vì IceCore.
 */
public final class IceCoreHooks {
    /** Mã "không đo", dùng để so sánh với giá trị {@link #begin()} trả về. */
    public static final long NOT_STARTED = PluginProfiler.NOT_STARTED;

    private static final Logger LOGGER = LogManager.getLogger("IceCore");
    private static final int MIN_SIMULATION_DISTANCE = 2;

    private static volatile IceCoreRuntime runtime;

    /** Chỉ dùng trên luồng chính. Lưu giá trị gốc của từng world trước khi anti-lag thay đổi. */
    private static final Map<UUID, Baseline> BASELINES = new HashMap<>();

    private record Baseline(int simulationDistance, Map<SpawnCategory, Integer> spawnLimits) {}

    private IceCoreHooks() {}

    /** Gọi một lần khi CraftServer được tạo. */
    public static synchronized void init() {
        if (runtime != null) {
            return;
        }
        try {
            IceCoreRuntime r = IceCoreRuntime.init(Path.of("config"), msg -> LOGGER.info(msg));
            r.setEffectListener(IceCoreHooks::applyAntiLag);
            Runtime.getRuntime().addShutdownHook(new Thread(IceCoreRuntime::shutdown, "IceCore-Shutdown"));
            runtime = r;
        } catch (IOException | RuntimeException e) {
            LOGGER.error("IceCore: không khởi tạo được lõi, server vẫn chạy nhưng không có tối ưu IceCore", e);
        }
    }

    public static IceCoreRuntime runtime() {
        return runtime;
    }

    /** Bắt đầu đo một lần gọi vào plugin. Sự kiện bất đồng bộ không được đo (không chạy trên luồng chính). */
    public static long begin(Event event) {
        return event.isAsynchronous() ? NOT_STARTED : begin();
    }

    public static long begin() {
        IceCoreRuntime r = runtime;
        return r == null ? NOT_STARTED : r.profiler().begin();
    }

    public static void end(Plugin plugin, long token) {
        if (token == NOT_STARTED) {
            return;
        }
        IceCoreRuntime r = runtime;
        if (r != null && plugin != null) {
            r.profiler().end(plugin.getName(), token);
        }
    }

    /** Gọi cuối mỗi tick từ ServerTickEndEvent, truyền thời gian xử lý tick (ms). */
    public static void onTickEnd(double tickMs) {
        IceCoreRuntime r = runtime;
        if (r != null) {
            r.onTickEnd(tickMs);
        }
    }

    /**
     * Áp dụng mức anti-lag lên mọi world: giảm simulation distance và giới hạn mob.
     * Luôn tính từ giá trị gốc (không cộng dồn), mức 0 khôi phục lại giá trị gốc.
     * Chạy trên luồng chính.
     */
    private static void applyAntiLag(AntiLagController.Change change) {
        int level = change.to();
        double[] simReduction = IceOptions.SCALE_SIM_DISTANCE.doubles();
        double[] mobCap = IceOptions.SCALE_MOB_CAP.doubles();
        for (World world : Bukkit.getWorlds()) {
            UUID id = world.getUID();
            Baseline base = BASELINES.get(id);
            if (level == 0) {
                if (base != null) {
                    restore(world, base);
                    BASELINES.remove(id);
                }
                continue;
            }
            if (base == null) {
                base = capture(world);
                BASELINES.put(id, base);
            }
            int reduction = (int) Math.round(simReduction[level]);
            world.setSimulationDistance(Math.max(MIN_SIMULATION_DISTANCE, base.simulationDistance() - reduction));
            for (Map.Entry<SpawnCategory, Integer> e : base.spawnLimits().entrySet()) {
                int scaled = (int) Math.floor(e.getValue() * mobCap[level]);
                world.setSpawnLimit(e.getKey(), Math.max(1, scaled));
            }
        }
    }

    private static Baseline capture(World world) {
        Map<SpawnCategory, Integer> limits = new EnumMap<>(SpawnCategory.class);
        for (SpawnCategory category : SpawnCategory.values()) {
            if (category == SpawnCategory.MISC) {
                continue; // MISC không có giới hạn mob
            }
            int limit = world.getSpawnLimit(category);
            if (limit > 0) {
                limits.put(category, limit);
            }
        }
        return new Baseline(world.getSimulationDistance(), limits);
    }

    private static void restore(World world, Baseline base) {
        world.setSimulationDistance(base.simulationDistance());
        for (Map.Entry<SpawnCategory, Integer> e : base.spawnLimits().entrySet()) {
            world.setSpawnLimit(e.getKey(), e.getValue());
        }
    }
}
