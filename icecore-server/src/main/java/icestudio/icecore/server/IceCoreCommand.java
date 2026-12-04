package icestudio.icecore.server;

import icestudio.icecore.common.IceCoreRuntime;
import icestudio.icecore.common.antilag.AntiLagController;
import icestudio.icecore.common.async.IceAsyncPool;
import icestudio.icecore.common.bench.TickBench;
import icestudio.icecore.common.profiler.PluginProfiler;
import icestudio.icecore.common.system.SystemInfo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.EntityType;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Lệnh /icecore: status, profiler [n], reload. Quyền icecore.command (mặc định OP). */
public final class IceCoreCommand extends Command {
    private static final String PERMISSION = "icecore.command";
    private static final List<String> SUBCOMMANDS = List.of("status", "profiler", "bench", "backup", "reload");
    private static final List<String> BENCH_SUBCOMMANDS = List.of("start", "stop", "spawn", "clear");
    private static final List<String> BENCH_TYPES = List.of("zombie", "villager", "cow");
    private static final int BENCH_DEFAULT_SECONDS = 60;
    private static final int DEFAULT_TOP = 8;
    private static final int MAX_TOP = 30;

    public IceCoreCommand() {
        super("icecore");
        this.description = "IceCore status, profiler and reload";
        this.usageMessage = "/icecore <status|profiler [n]|bench|backup now|reload>";
        this.setPermission(PERMISSION);
        if (Bukkit.getPluginManager().getPermission(PERMISSION) == null) {
            Bukkit.getPluginManager().addPermission(new Permission(PERMISSION, PermissionDefault.OP));
        }
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        if (!this.testPermission(sender)) {
            return true;
        }
        IceCoreRuntime rt = IceCoreHooks.runtime();
        if (rt == null) {
            send(sender, "IceCore: lõi chưa chạy, xem log lúc khởi động server.", NamedTextColor.RED);
            return true;
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> status(sender, rt);
            case "profiler" -> profiler(sender, rt, args);
            case "bench" -> bench(sender, rt, args);
            case "backup" -> backup(sender, rt, args);
            case "reload" -> reload(sender, rt);
            default -> send(sender, "Dùng: " + this.usageMessage, NamedTextColor.YELLOW);
        }
        return true;
    }

    private static void status(CommandSender sender, IceCoreRuntime rt) {
        double[] tps = Bukkit.getTPS();
        send(sender, "IceCore by IceStudio", NamedTextColor.AQUA);
        send(sender, String.format(Locale.ROOT, "TPS (1 phút): %.2f | MSPT trung bình: %.2f ms",
                tps.length > 0 ? tps[0] : 0.0, Bukkit.getAverageTickTime()), NamedTextColor.GRAY);
        AntiLagController antiLag = rt.antiLag();
        send(sender, antiLag == null ? "Anti-lag: tắt"
                : "Anti-lag: bật, mức " + antiLag.level() + "/" + AntiLagController.MAX_LEVEL, NamedTextColor.GRAY);
        IceAsyncPool pool = rt.asyncPool();
        send(sender, "Async: đang chờ " + pool.pending() + ", đã gửi " + pool.submitted()
                + ", xong " + pool.completed() + ", từ chối " + pool.rejected(), NamedTextColor.GRAY);
        send(sender, "Profiler: " + (rt.profiler().isEnabled() ? "bật" : "tắt"), NamedTextColor.GRAY);
        SystemInfo.Snapshot info = SystemInfo.capture();
        send(sender, String.format(Locale.ROOT, "Bộ nhớ heap: %d/%d MB | GC: %d lần, %d ms | %d nhân CPU%s%s",
                info.heapUsedMb(), info.heapMaxMb(), info.gcCount(), info.gcTimeMs(), info.cpuCores(),
                Double.isNaN(info.loadAverage()) ? "" : String.format(Locale.ROOT, ", tải %.2f", info.loadAverage()),
                Double.isNaN(info.tempCelsius()) ? "" : String.format(Locale.ROOT, ", nhiệt %.0f°C", info.tempCelsius())),
                NamedTextColor.GRAY);
        for (World world : Bukkit.getWorlds()) {
            send(sender, String.format(Locale.ROOT, "World %s: %d người, %d entity, %d chunk, %d block entity",
                    world.getName(), world.getPlayerCount(), world.getEntityCount(), world.getChunkCount(),
                    world.getTileEntityCount()), NamedTextColor.GRAY);
        }
        send(sender, "Sao lưu: " + (BackupJob.isRunning() ? "đang chạy" : "rảnh") + " | lần gần nhất: "
                + BackupJob.lastResult(), NamedTextColor.GRAY);
    }

    private static void backup(CommandSender sender, IceCoreRuntime rt, String[] args) {
        if (args.length > 1 && args[1].equalsIgnoreCase("now")) {
            send(sender, BackupJob.requestNow(rt), NamedTextColor.AQUA);
        } else {
            send(sender, "Dùng: /icecore backup now. Lần gần nhất: " + BackupJob.lastResult(), NamedTextColor.YELLOW);
        }
    }

    private static void profiler(CommandSender sender, IceCoreRuntime rt, String[] args) {
        int n = DEFAULT_TOP;
        if (args.length > 1) {
            try {
                n = Math.max(1, Math.min(MAX_TOP, Integer.parseInt(args[1])));
            } catch (NumberFormatException e) {
                send(sender, "Số lượng không hợp lệ: " + args[1], NamedTextColor.RED);
                return;
            }
        }
        if (!rt.profiler().isEnabled()) {
            send(sender, "Profiler đang tắt (profiler.enabled trong icecore.yml).", NamedTextColor.YELLOW);
            return;
        }
        List<PluginProfiler.Entry> top = rt.profiler().top(n);
        if (top.isEmpty()) {
            send(sender, "Chưa có số liệu, chờ thêm vài giây.", NamedTextColor.YELLOW);
            return;
        }
        send(sender, "Plugin chiếm nhiều thời gian nhất trên luồng chính (gồm cả sự kiện lồng nhau):", NamedTextColor.AQUA);
        int rank = 1;
        for (PluginProfiler.Entry e : top) {
            send(sender, String.format(Locale.ROOT, "#%d %s: %.3f ms/tick, tối đa %.2f ms, %d lần gọi",
                    rank++, e.plugin(), e.msPerTick(), e.maxMs(), e.calls()), NamedTextColor.GRAY);
        }
    }

    private static void bench(CommandSender sender, IceCoreRuntime rt, String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "start" -> {
                int seconds = BENCH_DEFAULT_SECONDS;
                if (args.length > 2) {
                    try {
                        seconds = Math.max(10, Math.min(600, Integer.parseInt(args[2])));
                    } catch (NumberFormatException e) {
                        send(sender, "Số giây không hợp lệ: " + args[2], NamedTextColor.RED);
                        return;
                    }
                }
                boolean started = rt.bench().start(seconds * 20, report -> sendReport(sender, rt, report));
                if (started) {
                    send(sender, "Bắt đầu đo " + seconds + " giây. Giữ nguyên điều kiện server trong lúc đo.", NamedTextColor.AQUA);
                } else {
                    send(sender, "Đang có phiên đo chạy, dùng /icecore bench stop để hủy.", NamedTextColor.YELLOW);
                }
            }
            case "stop" -> send(sender, rt.bench().cancel() ? "Đã hủy phiên đo." : "Không có phiên đo nào đang chạy.",
                    NamedTextColor.YELLOW);
            case "spawn" -> benchSpawn(sender, args);
            case "clear" -> send(sender, "Đã xóa " + BenchLoad.clear() + " sinh vật thử tải.", NamedTextColor.GREEN);
            default -> {
                TickBench b = rt.bench();
                send(sender, "Dùng: /icecore bench <start [giây]|stop|spawn <số lượng> [zombie|villager|cow]|clear>",
                        NamedTextColor.YELLOW);
                if (b.isRunning()) {
                    send(sender, "Đang đo: " + b.progressTicks() + "/" + b.targetTicks() + " tick", NamedTextColor.GRAY);
                }
                send(sender, "Sinh vật thử tải đang tồn tại: " + BenchLoad.active(), NamedTextColor.GRAY);
            }
        }
    }

    private static void benchSpawn(CommandSender sender, String[] args) {
        if (args.length < 3) {
            send(sender, "Dùng: /icecore bench spawn <số lượng 1-" + BenchLoad.MAX_COUNT + "> [zombie|villager|cow]",
                    NamedTextColor.YELLOW);
            return;
        }
        int count;
        try {
            count = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            send(sender, "Số lượng không hợp lệ: " + args[2], NamedTextColor.RED);
            return;
        }
        count = Math.max(1, Math.min(BenchLoad.MAX_COUNT, count));
        String typeName = args.length > 3 ? args[3].toLowerCase(Locale.ROOT) : "zombie";
        EntityType type = switch (typeName) {
            case "zombie" -> EntityType.ZOMBIE;
            case "villager" -> EntityType.VILLAGER;
            case "cow" -> EntityType.COW;
            default -> null;
        };
        if (type == null) {
            send(sender, "Loại không hỗ trợ: " + typeName + " (chọn zombie, villager hoặc cow)", NamedTextColor.RED);
            return;
        }
        int created = BenchLoad.spawn(count, type);
        send(sender, "Đã tạo " + created + "/" + count + " " + typeName
                + " quanh điểm spawn (không lưu). Xóa bằng /icecore bench clear.", NamedTextColor.GREEN);
    }

    private static void sendReport(CommandSender sender, IceCoreRuntime rt, TickBench.Report r) {
        send(sender, String.format(Locale.ROOT, "Kết quả đo %d tick (khoảng %d giây):", r.ticks(), r.ticks() / 20),
                NamedTextColor.AQUA);
        send(sender, String.format(Locale.ROOT, "MSPT trung bình %.2f | p50 %.2f | p95 %.2f | p99 %.2f | tối đa %.2f ms",
                r.avgMs(), r.p50Ms(), r.p95Ms(), r.p99Ms(), r.maxMs()), NamedTextColor.GRAY);
        send(sender, String.format(Locale.ROOT, "Tick vượt 50 ms: %.1f%% | sinh vật thử tải: %d",
                r.lagTickPercent(), BenchLoad.active()), NamedTextColor.GRAY);
        AntiLagController antiLag = rt.antiLag();
        if (antiLag != null && antiLag.level() > 0) {
            send(sender, "Lưu ý: anti-lag đang ở mức " + antiLag.level()
                    + ", kết quả không còn so sánh công bằng được. Tắt antilag.enabled khi đo so sánh.",
                    NamedTextColor.YELLOW);
        }
    }

    private static void reload(CommandSender sender, IceCoreRuntime rt) {
        try {
            rt.reload();
            send(sender, "Đã nạp lại icecore.yml.", NamedTextColor.GREEN);
        } catch (IOException e) {
            send(sender, "Nạp lại thất bại: " + e.getMessage(), NamedTextColor.RED);
        }
    }

    private static void send(CommandSender sender, String text, NamedTextColor color) {
        sender.sendMessage(Component.text(text, color));
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) throws IllegalArgumentException {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return SUBCOMMANDS.stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("backup")) {
            return "now".startsWith(args[1].toLowerCase(Locale.ROOT)) ? List.of("now") : List.of();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("bench")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return BENCH_SUBCOMMANDS.stream().filter(s -> s.startsWith(prefix)).toList();
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("bench") && args[1].equalsIgnoreCase("spawn")) {
            String prefix = args[3].toLowerCase(Locale.ROOT);
            return BENCH_TYPES.stream().filter(s -> s.startsWith(prefix)).toList();
        }
        return List.of();
    }
}
