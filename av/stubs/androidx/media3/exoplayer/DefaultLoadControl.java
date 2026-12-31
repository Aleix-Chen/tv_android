package androidx.media3.exoplayer;
import androidx.media3.exoplayer.upstream.*;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;
public class DefaultLoadControl implements LoadControl {
    public DefaultLoadControl(DefaultAllocator a, int low, int high, int initial, int after, int bytes, boolean preferTime, int back, boolean retain) {}
    public Allocator getAllocator() { return null; }
    public void onPrepared(PlayerId id) {}
    public int calculateTargetBufferBytes(ExoTrackSelection[] tracks) { return 0; }
    public boolean shouldContinueLoading(LoadControl.Parameters p) { return false; }
}
