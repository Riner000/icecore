package icestudio.icecore.common.config;

public final class ConfigOption {
    public enum Kind { BOOL, INT, DOUBLE, STRING, DOUBLE_LIST }

    private final String path;
    private final Kind kind;
    private final Object defaultValue;
    private final String comment;
    private double min = Double.NEGATIVE_INFINITY;
    private double max = Double.POSITIVE_INFINITY;
    private int listLength = -1;
    private volatile Object value;

    ConfigOption(String path, Kind kind, Object defaultValue, String comment) {
        this.path = path;
        this.kind = kind;
        this.defaultValue = defaultValue;
        this.comment = comment;
        this.value = defaultValue;
    }

    ConfigOption range(double min, double max) {
        this.min = min;
        this.max = max;
        return this;
    }

    ConfigOption length(int n) {
        this.listLength = n;
        return this;
    }

    public String path() { return path; }
    public String comment() { return comment; }

    public boolean bool() { return (Boolean) value; }
    public int integer() { return (Integer) value; }
    public double dbl() { return (Double) value; }
    public String string() { return (String) value; }
    public double[] doubles() { return ((double[]) value).clone(); }

    void reset() { value = defaultValue; }

    void setFromRaw(String raw) {
        String s = raw.trim();
        switch (kind) {
            case BOOL -> {
                if (s.equalsIgnoreCase("true")) value = Boolean.TRUE;
                else if (s.equalsIgnoreCase("false")) value = Boolean.FALSE;
                else throw new IllegalArgumentException("cần true hoặc false");
            }
            case INT -> {
                int v;
                try {
                    v = Integer.parseInt(s);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("cần số nguyên");
                }
                checkRange(v);
                value = v;
            }
            case DOUBLE -> {
                double v = parseDouble(s);
                checkRange(v);
                value = v;
            }
            case STRING -> value = s;
            case DOUBLE_LIST -> {
                if (!s.startsWith("[") || !s.endsWith("]")) {
                    throw new IllegalArgumentException("cần danh sách dạng [a, b, c]");
                }
                String inner = s.substring(1, s.length() - 1).strip();
                String[] parts = inner.isEmpty() ? new String[0] : inner.split(",");
                if (listLength >= 0 && parts.length != listLength) {
                    throw new IllegalArgumentException("cần đúng " + listLength + " phần tử");
                }
                double[] arr = new double[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    arr[i] = parseDouble(parts[i].trim());
                    checkRange(arr[i]);
                }
                value = arr;
            }
        }
    }

    private static double parseDouble(String s) {
        double v;
        try {
            v = Double.parseDouble(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("cần số");
        }
        if (Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("số không hợp lệ");
        return v;
    }

    private void checkRange(double v) {
        if (v < min || v > max) {
            throw new IllegalArgumentException("ngoài khoảng [" + fmt(min) + ", " + fmt(max) + "]");
        }
    }

    private static String fmt(double d) {
        if (Double.isInfinite(d)) return d > 0 ? "+vô cực" : "-vô cực";
        if (d == Math.rint(d) && Math.abs(d) < 1e9) return Long.toString((long) d);
        return Double.toString(d);
    }

    String render() {
        Object v = value;
        return switch (kind) {
            case BOOL, INT -> String.valueOf(v);
            case DOUBLE -> Double.toString((Double) v);
            case STRING -> quoteIfNeeded((String) v);
            case DOUBLE_LIST -> {
                double[] arr = (double[]) v;
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < arr.length; i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(Double.toString(arr[i]));
                }
                yield sb.append(']').toString();
            }
        };
    }

    private static String quoteIfNeeded(String s) {
        boolean plain = !s.isEmpty() && s.equals(s.strip()) && s.indexOf('#') < 0 && s.indexOf(':') < 0
                && s.indexOf('"') < 0 && s.indexOf('[') < 0 && s.indexOf('\'') < 0;
        return plain ? s : "\"" + s.replace("\"", "") + "\"";
    }
}
