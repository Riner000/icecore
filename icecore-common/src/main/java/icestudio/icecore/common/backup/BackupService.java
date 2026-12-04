package icestudio.icecore.common.backup;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Nén thư mục thành file zip và dọn các bản sao lưu cũ. Chỉ làm việc với file, không biết gì về Minecraft:
 * việc tạm dừng lưu thế giới (save-off, save-all flush) do nơi gọi đảm nhiệm.
 */
public final class BackupService {
    public static final String PREFIX = "icecore-backup-";
    private static final String SUFFIX = ".zip";
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    public record Result(long zipBytes, int files, int skipped) {}

    private BackupService() {}

    public static String fileName(LocalDateTime time) {
        return PREFIX + STAMP.format(time) + SUFFIX;
    }

    /**
     * Nén các nguồn (thư mục hoặc file) vào target. Tên mục trong zip tính theo baseDir; nguồn nằm ngoài baseDir
     * thì dùng tên thư mục của nó. Bỏ qua session.lock và mọi thứ nằm trong excludeDir (thường là thư mục sao lưu).
     * Ghi vào file tạm rồi đổi tên, nên không bao giờ để lại file zip dang dở với tên thật.
     */
    public static Result zip(Path baseDir, List<Path> sources, Path target, Path excludeDir) throws IOException {
        Path base = baseDir.toAbsolutePath().normalize();
        Path exclude = excludeDir == null ? null : excludeDir.toAbsolutePath().normalize();
        Path part = target.resolveSibling(target.getFileName() + ".part");
        int[] counters = new int[2]; // files, skipped
        try (OutputStream out = Files.newOutputStream(part, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
             ZipOutputStream zos = new ZipOutputStream(out)) {
            zos.setLevel(Deflater.BEST_SPEED); // ưu tiên ít CPU hơn dung lượng nhỏ
            for (Path source : sources) {
                Path src = source.toAbsolutePath().normalize();
                if (!Files.exists(src)) {
                    continue;
                }
                Path root = src.startsWith(base) && !src.equals(base) ? base : src.getParent();
                Files.walkFileTree(src, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                        Path d = dir.toAbsolutePath().normalize();
                        return exclude != null && d.startsWith(exclude) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                        if (file.getFileName().toString().equals("session.lock") || !attrs.isRegularFile()) {
                            return FileVisitResult.CONTINUE;
                        }
                        String name = root.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
                        ZipEntry entry = new ZipEntry(name);
                        entry.setTime(attrs.lastModifiedTime().toMillis());
                        zos.putNextEntry(entry);
                        Files.copy(file, zos);
                        zos.closeEntry();
                        counters[0]++;
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path file, IOException exc) {
                        counters[1]++;
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(part);
            throw e;
        }
        try {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return new Result(Files.size(target), counters[0], counters[1]);
    }

    /** Giữ lại {@code keep} bản mới nhất (theo tên, vì tên chứa mốc thời gian), xóa phần còn lại. */
    public static int prune(Path dir, int keep) throws IOException {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        List<Path> backups = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, PREFIX + "*" + SUFFIX)) {
            for (Path p : ds) {
                if (Files.isRegularFile(p)) {
                    backups.add(p);
                }
            }
        }
        Collections.sort(backups, Collections.reverseOrder());
        int deleted = 0;
        for (int i = Math.max(0, keep); i < backups.size(); i++) {
            Files.delete(backups.get(i));
            deleted++;
        }
        return deleted;
    }
}
