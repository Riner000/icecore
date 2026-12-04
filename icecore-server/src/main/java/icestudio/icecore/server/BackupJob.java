package icestudio.icecore.server;

import icestudio.icecore.common.IceCoreRuntime;
import icestudio.icecore.common.async.IceAsyncPool;
import icestudio.icecore.common.backup.BackupService;
import icestudio.icecore.common.config.IceOptions;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.bukkit.Bukkit;
import org.bukkit.World;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Sao lưu tự động. Luồng chính chỉ làm phần ngắn: tắt lưu tự động, ép ghi toàn bộ xuống đĩa (save-all flush),
 * chọn thư mục cần nén. Việc nén chạy ở luồng async. Khi xong, luồng chính bật lại lưu (save-on).
 * "save-on" luôn được chạy lại, kể cả khi nén lỗi, bị từ chối hoặc quá thời gian chờ.
 * Chỉ dùng trên luồng chính, trừ phần nén.
 */
final class BackupJob {
    private static final Logger LOGGER = LogManager.getLogger("IceCore");
    private static final long TIMEOUT_NANOS = 30L * 60L * 1_000_000_000L;
    private static final long TICKS_PER_MINUTE = 20L * 60L;

    private static long ticksSinceLast;
    private static boolean running;
    private static long startedNanos;
    private static final AtomicReference<String> RESULT = new AtomicReference<>();
    private static volatile String lastResult = "chưa chạy lần nào";

    private BackupJob() {}

    static String lastResult() {
        return lastResult;
    }

    static boolean isRunning() {
        return running;
    }

    /** Gọi mỗi tick trên luồng chính. */
    static void tick(IceCoreRuntime rt) {
        if (running) {
            finishIfDone(rt);
            return;
        }
        if (!IceOptions.BACKUP_ENABLED.bool()) {
            ticksSinceLast = 0;
            return;
        }
        if (++ticksSinceLast >= IceOptions.BACKUP_INTERVAL_MINUTES.integer() * TICKS_PER_MINUTE) {
            ticksSinceLast = 0;
            start(rt);
        }
    }

    /** Chạy ngay một lần sao lưu (lệnh /icecore backup now). @return thông báo cho người gõ lệnh */
    static String requestNow(IceCoreRuntime rt) {
        if (running) {
            return "Đang có một lần sao lưu chạy, chờ nó xong.";
        }
        ticksSinceLast = 0;
        start(rt);
        return running ? "Đã bắt đầu sao lưu, kết quả sẽ ghi vào log và hiện ở /icecore status."
                : "Sao lưu không bắt đầu được: " + lastResult;
    }

    private static void start(IceCoreRuntime rt) {
        running = true;
        startedNanos = System.nanoTime();
        RESULT.set(null);
        rt.watchdog().pause(); // save-all flush có thể chặn luồng chính vài giây, đó là chủ ý
        try {
            runConsole("save-off");
            runConsole("save-all flush");
        } finally {
            rt.watchdog().resume();
        }
        Path container = Bukkit.getWorldContainer().toPath();
        List<Path> sources = collectSources();
        Path dir = Path.of(IceOptions.BACKUP_DIRECTORY.string());
        int keep = IceOptions.BACKUP_KEEP.integer();
        boolean queued = rt.asyncPool().trySubmit(IceAsyncPool.Priority.LOW,
                () -> RESULT.set(runBackup(container, sources, dir, keep)));
        if (!queued) {
            finish("Hàng đợi async đang đầy, bỏ qua lần sao lưu này.");
        }
    }

    private static void finishIfDone(IceCoreRuntime rt) {
        String result = RESULT.get();
        if (result != null) {
            finish(result);
        } else if (System.nanoTime() - startedNanos > TIMEOUT_NANOS) {
            finish("Quá 30 phút vẫn chưa xong, tự bật lại lưu thế giới.");
        }
    }

    private static void finish(String message) {
        runConsole("save-on");
        running = false;
        lastResult = LocalDateTime.now().withNano(0) + " - " + message;
        LOGGER.info("[IceCore] Sao lưu: " + message);
    }

    private static void runConsole(String command) {
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        } catch (RuntimeException e) {
            LOGGER.error("[IceCore] Không chạy được lệnh '" + command + "'", e);
        }
    }

    /** Thư mục các world (bỏ cái nằm trong cái khác), cộng plugins/config nếu được bật. */
    private static List<Path> collectSources() {
        List<Path> all = new ArrayList<>();
        for (World world : Bukkit.getWorlds()) {
            all.add(world.getWorldFolder().toPath().toAbsolutePath().normalize());
        }
        if (IceOptions.BACKUP_INCLUDE_PLUGINS.bool()) {
            all.add(Path.of("plugins").toAbsolutePath().normalize());
        }
        if (IceOptions.BACKUP_INCLUDE_CONFIG.bool()) {
            all.add(Path.of("config").toAbsolutePath().normalize());
            all.add(Path.of("server.properties").toAbsolutePath().normalize());
        }
        List<Path> roots = new ArrayList<>();
        for (Path candidate : all) {
            boolean nested = false;
            for (Path other : all) {
                if (!other.equals(candidate) && candidate.startsWith(other)) {
                    nested = true;
                    break;
                }
            }
            if (!nested && !roots.contains(candidate)) {
                roots.add(candidate);
            }
        }
        return roots;
    }

    /** Chạy ở luồng async. */
    private static String runBackup(Path container, List<Path> sources, Path dir, int keep) {
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(BackupService.fileName(LocalDateTime.now()));
            long begin = System.nanoTime();
            BackupService.Result result = BackupService.zip(container, sources, target, dir);
            int deleted = BackupService.prune(dir, keep);
            return String.format(Locale.ROOT, "xong %s (%.1f MB, %d file, bỏ qua %d, mất %.1f giây, xóa %d bản cũ)",
                    target.getFileName(), result.zipBytes() / 1048576.0, result.files(), result.skipped(),
                    (System.nanoTime() - begin) / 1e9, deleted);
        } catch (IOException | RuntimeException e) {
            return "THẤT BẠI: " + e;
        }
    }
}
