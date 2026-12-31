package tv.orson;

import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
import androidx.media3.exoplayer.upstream.DefaultAllocator;

/**
 * One instance per PlayerController, used on ExoPlayer's playback thread.
 * The upstream size limit, startup/rebuffer gates and live offset handling
 * remain authoritative. Only the refill watermark varies during playback.
 */
public final class AdaptiveLoadControl extends DefaultLoadControl {
    private static final int BLOCK = 64 * 1024;
    private static final int MB = 1024 * 1024;
    private static final int MAX_MS = 60000;
    private final BufferWindow window = new BufferWindow();

    public AdaptiveLoadControl() {
        // Equal limits keep Media3's byte and 60 s ceilings active, with
        // the actual low/high hysteresis handled by BufferWindow.
        super(new DefaultAllocator(true, BLOCK), MAX_MS, MAX_MS,
                1600, 4000, -1, false, 0, false);
    }

    @Override public void onPrepared(PlayerId id) {
        super.onPrepared(id);
        window.reset();
    }

    @Override public int calculateTargetBufferBytes(ExoTrackSelection[] tracks) {
        // Re-evaluate at track changes, never poll ActivityManager, files or
        // the network. Credit in-use sample blocks to avoid shrinking on each
        // audio/subtitle switch. Media3 will trim spare allocator blocks.
        Runtime rt = Runtime.getRuntime();
        long other = rt.totalMemory() - rt.freeMemory() - getAllocator().getTotalBytesAllocated();
        return budget(super.calculateTargetBufferBytes(tracks), rt.maxMemory(), other);
    }

    static int budget(int trackBytes, long heap, long other) {
        long headroom = Math.max(0, heap - Math.max(0, other));
        long limit = Math.min(heap * 2 / 5, headroom * 3 / 5);
        limit = Math.min(Math.max(8L * MB, limit), 112L * MB);
        return Math.min(trackBytes, (int)(limit / BLOCK * BLOCK));
    }

    @Override public boolean shouldContinueLoading(LoadControl.Parameters p) {
        boolean allowed = super.shouldContinueLoading(p);
        return window.shouldFill(allowed, System.nanoTime() / 1000000L, p.playbackPositionUs,
                p.bufferedDurationUs, p.playbackSpeed, p.rebuffering);
    }
}

/** Constant-space estimator of fetched media duration per wall-clock second.
 * Works with SMB as well as HTTP, including streams with no declared bitrate.
 */
final class BufferWindow {
    private static final long SECOND = 1000000L;
    private boolean filling;
    private long sampleMs, sampleEnd, samplePosition;
    private long slowUntil, stalledUntil;

    BufferWindow() { reset(); }

    void reset() {
        filling = false;
        stalledUntil = slowUntil = Long.MIN_VALUE;
    }

    boolean shouldFill(boolean allowed, long now, long position, long ahead,
                       float playbackSpeed, boolean rebuffering) {
        float speed = playbackSpeed > 0 ? playbackSpeed : 1f;
        if (rebuffering) stalledUntil = now + 90000;
        if (!allowed) {
            filling = false;
            return false;
        }
        if (filling) {
            long dt = now - sampleMs;
            long dp = position - samplePosition;
            // Seek, new period or long gap. Never extrapolate across it.
            if (dt < 0 || dt > 6000 || dp < -500000 || dp > dt * 1000 * speed + SECOND) {
                filling = false;
            } else if (dt >= 2000) {
                long fetched = position + ahead - sampleEnd;
                if (fetched >= 0 && fetched < dt * 1300 * speed) slowUntil = now + 45000;
                sampleMs = now;
                samplePosition = position;
                sampleEnd = position + ahead;
            }
        }
        int low = 18, high = 34;
        if (now < stalledUntil) {
            low = 38;
            high = 60;
        } else if (now < slowUntil) {
            low = 28;
            high = 48;
        }
        // Maintain wall-clock coverage at higher playback speeds. The
        // absolute 60 s ceiling leaves room for a refill hysteresis band.
        float scale = Math.max(1f, speed);
        if (ahead >= Math.min(60f, high * scale) * SECOND) {
            filling = false;
        } else if (!filling && ahead < Math.min(50f, low * scale) * SECOND) {
            filling = true;
            sampleMs = now;
            samplePosition = position;
            sampleEnd = position + ahead;
        }
        return filling;
    }
}
