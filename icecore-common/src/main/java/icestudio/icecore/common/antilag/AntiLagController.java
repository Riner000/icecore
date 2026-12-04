package icestudio.icecore.common.antilag;

import icestudio.icecore.common.config.IceOptions;

import java.util.function.Consumer;

/**
 * Máy trạng thái anti-lag: mức 0..3, tăng khi MSPT trung bình ngắn hạn vượt ngưỡng,
 * giảm khi MSPT trung bình dài hạn đủ thấp. Có thời gian chờ tối thiểu giữa hai lần đổi mức
 * và biên hồi phục để không nhảy qua lại. Gọi onTick() mỗi tick từ luồng chính.
 */
public final class AntiLagController {
    public static final int MAX_LEVEL = 3;

    public record Change(int from, int to, double avgMspt) {}

    private final double[] enter;
    private final double recoverMargin;
    private final int sustainTicks;
    private final int recoverTicks;
    private final RollingAverage fast;
    private final RollingAverage slow;
    private volatile int level;
    private int sinceChange;
    private volatile Consumer<Change> listener = c -> {};

    public AntiLagController(double[] enterMspt, double recoverMargin, int sustainTicks, int recoverTicks) {
        if (enterMspt.length != MAX_LEVEL) throw new IllegalArgumentException("cần " + MAX_LEVEL + " ngưỡng");
        this.enter = enterMspt.clone();
        this.recoverMargin = recoverMargin;
        this.sustainTicks = Math.max(1, sustainTicks);
        this.recoverTicks = Math.max(this.sustainTicks, recoverTicks);
        this.fast = new RollingAverage(this.sustainTicks);
        this.slow = new RollingAverage(this.recoverTicks);
    }

    public static AntiLagController fromConfig() {
        return new AntiLagController(
                IceOptions.ANTILAG_ENTER_MSPT.doubles(),
                IceOptions.ANTILAG_RECOVER_MARGIN.dbl(),
                IceOptions.ANTILAG_SUSTAIN_TICKS.integer(),
                IceOptions.ANTILAG_RECOVER_TICKS.integer());
    }

    public void setListener(Consumer<Change> l) { this.listener = l == null ? c -> {} : l; }

    public int level() { return level; }

    public double entityActivationRangeScale() { return IceOptions.SCALE_ENTITY_RANGE.doubles()[level]; }

    public int simulationDistanceReduction() {
        return (int) Math.round(IceOptions.SCALE_SIM_DISTANCE.doubles()[level]);
    }

    public double mobCapScale() { return IceOptions.SCALE_MOB_CAP.doubles()[level]; }

    public void onTick(double mspt) {
        if (!(mspt >= 0) || Double.isInfinite(mspt)) return;
        fast.add(mspt);
        slow.add(mspt);
        sinceChange++;
        if (sinceChange < sustainTicks) return;
        int lv = level;
        if (lv < MAX_LEVEL && fast.isFull() && fast.average() >= enter[lv]) {
            change(lv, lv + 1, fast.average());
        } else if (lv > 0 && sinceChange >= recoverTicks && slow.isFull()
                && slow.average() <= enter[lv - 1] - recoverMargin) {
            change(lv, lv - 1, slow.average());
        }
    }

    private void change(int from, int to, double avg) {
        level = to;
        sinceChange = 0;
        listener.accept(new Change(from, to, avg));
    }
}
