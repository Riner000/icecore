package icestudio.icecore.common.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bộ đọc YAML tối giản (không phụ thuộc thư viện ngoài).
 * Hỗ trợ: khóa lồng nhau theo thụt lề, giá trị đơn, danh sách một dòng [a, b], chú thích #.
 * Kết quả là map phẳng: "antilag.scale.mob-cap" -> "[1.0, 0.85]".
 */
public final class MiniYaml {
    private MiniYaml() {}

    public static Map<String, String> parse(List<String> lines) {
        Map<String, String> out = new LinkedHashMap<>();
        List<Integer> indents = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (String line : lines) {
            String expanded = line.replace("\t", "  ");
            String trimmed = expanded.strip();
            if (trimmed.isEmpty() || trimmed.charAt(0) == '#') continue;
            int indent = expanded.length() - expanded.stripLeading().length();
            while (!indents.isEmpty() && indents.get(indents.size() - 1) >= indent) {
                indents.remove(indents.size() - 1);
                keys.remove(keys.size() - 1);
            }
            int colon = trimmed.indexOf(':');
            if (colon <= 0) continue;
            String key = trimmed.substring(0, colon).strip();
            String rest = stripComment(trimmed.substring(colon + 1).strip());
            if (rest.isEmpty()) {
                indents.add(indent);
                keys.add(key);
            } else {
                out.put(join(keys, key), unquote(rest));
            }
        }
        return out;
    }

    private static String join(List<String> keys, String last) {
        if (keys.isEmpty()) return last;
        return String.join(".", keys) + "." + last;
    }

    private static String stripComment(String s) {
        if (s.isEmpty()) return s;
        char c = s.charAt(0);
        if (c == '#') return "";
        if (c == '"' || c == '\'') {
            int end = s.indexOf(c, 1);
            return end < 0 ? s : s.substring(0, end + 1);
        }
        int hash = s.indexOf(" #");
        return hash >= 0 ? s.substring(0, hash).strip() : s;
    }

    private static String unquote(String s) {
        if (s.length() >= 2) {
            char a = s.charAt(0);
            char b = s.charAt(s.length() - 1);
            if ((a == '"' || a == '\'') && a == b) return s.substring(1, s.length() - 1);
        }
        return s;
    }
}
