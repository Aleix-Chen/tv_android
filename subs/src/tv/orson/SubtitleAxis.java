package tv.orson;

/** Positions in milliseconds. Convert video time to original cue time without rewriting the file. */
final class SubtitleAxis {
    static final SubtitleAxis NONE = new SubtitleAxis(-1, -1, -1, -1);
    static final long MIN_INTERVAL = 30_000;
    static final long MAX_TIME = 7 * 24 * 3600_000L;

    final long videoA, cueA, videoB, cueB;
    final double rate;

    private SubtitleAxis(long videoA, long cueA, long videoB, long cueB) {
        this.videoA = videoA;
        this.cueA = cueA;
        this.videoB = videoB;
        this.cueB = cueB;
        rate = videoB < 0 ? 1 : (double)(cueB - cueA) / (videoB - videoA);
    }

    boolean complete() { return videoB >= 0; }
    boolean pending() { return videoA >= 0 && !complete(); }

    long map(long videoMs, long shiftMs) {
        long time = videoMs - shiftMs;
        if (!complete()) return time + cueA - videoA;
        return cueA + Math.round((time - videoA) * rate);
    }

    SubtitleAxis mark(long videoMs, long cueMs) {
        if (videoMs < 0 || cueMs < 0 || videoMs > MAX_TIME || cueMs > MAX_TIME)
            throw new IllegalArgumentException("时间点超出范围，请选择另一句");
        if (!pending()) return new SubtitleAxis(videoMs, cueMs, -1, -1);
        if (videoMs - videoA < MIN_INTERVAL)
            throw new IllegalArgumentException("第二处需在第一处至少 30 秒后，建议间隔几分钟");
        SubtitleAxis next = new SubtitleAxis(videoA, cueA, videoMs, cueMs);
        if (next.rate < 0.85 || next.rate > 1.15)
            throw new IllegalArgumentException("时间差过大，请核对第二句或换用相同剪辑版字幕");
        return next;
    }

    String encode() { return videoA + "," + cueA + "," + videoB + "," + cueB; }

    static SubtitleAxis restore(String saved) {
        if (saved == null || saved.length() > 80) return NONE;
        try {
            String[] v = saved.split(",", -1);
            if (v.length == 4)
                return NONE.mark(Long.parseLong(v[0]), Long.parseLong(v[1]))
                           .mark(Long.parseLong(v[2]), Long.parseLong(v[3]));
        } catch (IllegalArgumentException ignored) {
            // A corrupt calibration is optional. It must never prevent video playback.
        }
        return NONE;
    }
}
