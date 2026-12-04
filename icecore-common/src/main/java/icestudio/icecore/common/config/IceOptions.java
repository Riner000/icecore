package icestudio.icecore.common.config;

import icestudio.icecore.common.Branding;
import icestudio.icecore.common.config.ConfigOption.Kind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Danh sách mọi tùy chọn của icecore.yml. Thứ tự khai báo = thứ tự trong file.
 * Các tùy chọn cùng nhóm phải đứng liền nhau; khóa trực tiếp của một nhóm đứng trước nhóm con.
 * Chỉ thêm tùy chọn khi đã có mã dùng nó.
 */
public final class IceOptions {
    private static final List<ConfigOption> REGISTRY = new ArrayList<>();

    public static List<ConfigOption> all() { return Collections.unmodifiableList(REGISTRY); }

    private static ConfigOption reg(ConfigOption o) {
        REGISTRY.add(o);
        return o;
    }

    public static final ConfigOption CONFIG_VERSION = reg(new ConfigOption(
            "general.config-version", Kind.INT, Branding.CONFIG_VERSION,
            "Phiên bản file cấu hình. Không sửa."));

    public static final ConfigOption ASYNC_THREADS = reg(new ConfigOption(
            "async.threads", Kind.INT, 0,
            "Số luồng bất đồng bộ. 0 = tự chọn theo số nhân CPU (đổi cần khởi động lại).").range(0, 64));
    public static final ConfigOption ASYNC_QUEUE_LIMIT = reg(new ConfigOption(
            "async.queue-limit", Kind.INT, 4096,
            "Số tác vụ tối đa chờ trong hàng đợi. Đầy thì tác vụ chạy lại trên luồng gọi.").range(16, 1_000_000));

    public static final ConfigOption ANTILAG_ENABLED = reg(new ConfigOption(
            "antilag.enabled", Kind.BOOL, true,
            "Bật anti-lag tự động: giảm tải theo mức khi MSPT cao kéo dài."));
    public static final ConfigOption ANTILAG_ENTER_MSPT = reg(new ConfigOption(
            "antilag.enter-mspt", Kind.DOUBLE_LIST, new double[]{45.0, 55.0, 70.0},
            "MSPT trung bình để vào mức 1, 2, 3 (20 TPS ứng với 50 MSPT, nên 45 là bắt đầu sát giới hạn).")
            .length(3).range(1, 1000));
    public static final ConfigOption ANTILAG_RECOVER_MARGIN = reg(new ConfigOption(
            "antilag.recover-margin-mspt", Kind.DOUBLE, 8.0,
            "Phải thấp hơn ngưỡng vào mức một khoảng này mới được hạ mức (tránh nhảy qua lại).").range(0, 100));
    public static final ConfigOption ANTILAG_SUSTAIN_TICKS = reg(new ConfigOption(
            "antilag.sustain-ticks", Kind.INT, 40,
            "Số tick MSPT phải cao liên tục để tăng mức (20 tick = 1 giây).").range(5, 6000));
    public static final ConfigOption ANTILAG_RECOVER_TICKS = reg(new ConfigOption(
            "antilag.recover-ticks", Kind.INT, 200,
            "Số tick MSPT phải thấp liên tục để giảm mức.").range(5, 100000));
    public static final ConfigOption SCALE_ENTITY_RANGE = reg(new ConfigOption(
            "antilag.scale.entity-activation-range", Kind.DOUBLE_LIST, new double[]{1.0, 0.8, 0.6, 0.4},
            "Hệ số tầm kích hoạt entity cho mức 0, 1, 2, 3.").length(4).range(0.1, 1.0));
    public static final ConfigOption SCALE_SIM_DISTANCE = reg(new ConfigOption(
            "antilag.scale.simulation-distance-reduction", Kind.DOUBLE_LIST, new double[]{0.0, 1.0, 2.0, 3.0},
            "Số chunk giảm simulation distance cho mức 0, 1, 2, 3.").length(4).range(0, 32));
    public static final ConfigOption SCALE_MOB_CAP = reg(new ConfigOption(
            "antilag.scale.mob-cap", Kind.DOUBLE_LIST, new double[]{1.0, 0.85, 0.7, 0.5},
            "Hệ số giới hạn mob cho mức 0, 1, 2, 3.").length(4).range(0.1, 1.0));

    public static final ConfigOption PROFILER_ENABLED = reg(new ConfigOption(
            "profiler.enabled", Kind.BOOL, true,
            "Đo thời gian chạy trên luồng chính theo từng plugin."));
    public static final ConfigOption PROFILER_WINDOW_TICKS = reg(new ConfigOption(
            "profiler.window-ticks", Kind.INT, 6000,
            "Cửa sổ thống kê, hết cửa sổ thì chốt báo cáo và đo lại (6000 tick = 5 phút).").range(200, 1_000_000));
    public static final ConfigOption PROFILER_WARN_MS = reg(new ConfigOption(
            "profiler.warn-ms-per-tick", Kind.DOUBLE, 5.0,
            "Cảnh báo khi một plugin dùng trung bình hơn số ms này mỗi tick.").range(0.1, 1000));

    private IceOptions() {}
}
