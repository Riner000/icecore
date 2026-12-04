package icestudio.icecore.common.antilag;

/** Trung bình trượt theo cửa sổ cố định, O(1) mỗi mẫu, tự tính lại tổng mỗi vòng để tránh sai số tích lũy. */
final class RollingAverage {
    private final double[] buf;
    private int idx;
    private int size;
    private double sum;

    RollingAverage(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity < 1");
        this.buf = new double[capacity];
    }

    void add(double v) {
        if (size == buf.length) sum -= buf[idx];
        else size++;
        buf[idx] = v;
        sum += v;
        if (++idx == buf.length) {
            idx = 0;
            double s = 0;
            for (int i = 0; i < size; i++) s += buf[i];
            sum = s;
        }
    }

    double average() { return size == 0 ? 0 : sum / size; }

    boolean isFull() { return size == buf.length; }
}
