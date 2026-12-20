package it.salvucci.dvbtv;

public class EpgProgram {
    public final long startMs;
    public final long stopMs;
    public final String title;
    public final String desc;
    public final String category;

    public EpgProgram(long startMs, long stopMs, String title, String desc, String category) {
        this.startMs = startMs;
        this.stopMs = stopMs;
        this.title = title == null ? "" : title;
        this.desc = desc == null ? "" : desc;
        this.category = category == null ? "" : category;
    }

    public boolean isNow(long nowMs) {
        return nowMs >= startMs && nowMs < stopMs;
    }

    public int progressPercent(long nowMs) {
        if (stopMs <= startMs) return 0;
        if (nowMs <= startMs) return 0;
        if (nowMs >= stopMs) return 100;
        return (int) (((nowMs - startMs) * 100L) / (stopMs - startMs));
    }
}
