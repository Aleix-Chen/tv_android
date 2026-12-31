import tv.orson.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.analytics.*;
import androidx.media3.exoplayer.trackselection.*;
import androidx.media3.exoplayer.upstream.*;
import androidx.media3.common.TrackGroup;
import java.util.*;

public class Integration {
 static PlayerId id = new PlayerId();
 static LoadControl.Parameters p(long availMs,boolean stalled,float speed) {
    return new LoadControl.Parameters(id,null,null,0L,availMs*1000,speed,true,stalled,Long.MIN_VALUE+1,Long.MIN_VALUE+1);
 }
 public static void main(String[] args) {
    AdaptiveLoadControl control=new AdaptiveLoadControl();
    control.onPrepared(id);
    ExoTrackSelection[] tracks = new ExoTrackSelection[]{() -> new TrackGroup(2),() -> new TrackGroup(1),null};
    control.onTracksSelected(p(0,false,1),null,tracks);
    System.out.println("target="+control.calculateTotalTargetBufferBytes());
    assert control.calculateTotalTargetBufferBytes() <= Runtime.getRuntime().maxMemory()*2/5;
    assert control.shouldContinueLoading(p(1000,false,1));
    assert !control.shouldStartPlayback(p(1450,false,1));
    assert control.shouldStartPlayback(p(1650,false,1));
    assert !control.shouldContinueLoading(p(34500,false,1));
    assert !control.shouldContinueLoading(p(21000,false,1));
    assert control.shouldContinueLoading(p(17000,false,1));
    assert control.shouldContinueLoading(p(1000,true,1));
    assert !control.shouldStartPlayback(p(3900,true,1));
    assert control.shouldStartPlayback(p(4000,true,1));
    assert control.shouldContinueLoading(p(40000,false,1));
    assert !control.shouldContinueLoading(p(60000,false,1));
    // Allocator ceiling must break a time-based wait for high bitrate data.
    ArrayList<Allocation> allocations = new ArrayList<>();
    Allocator a = control.getAllocator();
    for(int i=0;i<4000 && control.shouldContinueLoading(p(1000,true,1));i++) allocations.add(a.allocate());
    assert a.getTotalBytesAllocated()==control.calculateTotalTargetBufferBytes();
    assert !control.shouldContinueLoading(p(1000,true,1));
    assert control.shouldStartPlayback(p(1000,true,1));
    for(Allocation block:allocations)a.release(block);
    assert control.shouldContinueLoading(p(1000,false,1));
    control.onStopped(id);
    control.onReleased(id);
    System.out.println("Playback integration passed. Allocations="+allocations.size());
 }
}
