package icestudio.icecore.common.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class IceConfig {
    private IceConfig() {}

    /**
     * Nạp icecore.yml. Thiếu file thì tạo mới. Giá trị sai thì dùng mặc định và báo log.
     * Sau khi nạp, file được ghi lại ở dạng chuẩn (thêm tùy chọn mới và chú thích),
     * giữ nguyên giá trị người dùng. Chú thích tự viết trong file sẽ bị thay bằng chú thích chuẩn.
     */
    public static void load(Path file, Consumer<String> log) throws IOException {
        Map<String, String> raw = Map.of();
        if (Files.exists(file)) {
            raw = MiniYaml.parse(Files.readAllLines(file, StandardCharsets.UTF_8));
        }
        Set<String> known = new HashSet<>();
        for (ConfigOption o : IceOptions.all()) {
            known.add(o.path());
            o.reset();
            String r = raw.get(o.path());
            if (r == null) continue;
            try {
                o.setFromRaw(r);
            } catch (IllegalArgumentException e) {
                o.reset();
                log.accept("[IceCore] Giá trị không hợp lệ ở '" + o.path() + "': " + r
                        + " (" + e.getMessage() + "). Dùng mặc định: " + o.render());
            }
        }
        for (String key : raw.keySet()) {
            if (!known.contains(key)) log.accept("[IceCore] Khóa không xác định trong cấu hình: " + key);
        }
        String rendered = render();
        boolean same = Files.exists(file) && rendered.equals(Files.readString(file, StandardCharsets.UTF_8));
        if (!same) {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Files.writeString(file, rendered, StandardCharsets.UTF_8);
        }
    }

    static String render() {
        StringBuilder sb = new StringBuilder();
        sb.append("# IceCore - cấu hình\n");
        sb.append("# Sửa giá trị rồi khởi động lại (hoặc reload nếu có lệnh). Giá trị sai sẽ dùng mặc định.\n");
        List<String> prev = List.of();
        for (ConfigOption o : IceOptions.all()) {
            String[] seg = o.path().split("\\.");
            int sections = seg.length - 1;
            int common = 0;
            while (common < sections && common < prev.size() && prev.get(common).equals(seg[common])) common++;
            for (int i = common; i < sections; i++) {
                if (i == 0) sb.append('\n');
                indent(sb, i);
                sb.append(seg[i]).append(":\n");
            }
            prev = Arrays.asList(seg).subList(0, sections);
            indent(sb, sections);
            sb.append("# ").append(o.comment()).append('\n');
            indent(sb, sections);
            sb.append(seg[seg.length - 1]).append(": ").append(o.render()).append('\n');
        }
        return sb.toString();
    }

    private static void indent(StringBuilder sb, int level) {
        for (int i = 0; i < level; i++) sb.append("  ");
    }
}
