package androidx.media3.common;
public interface Player {
 int STATE_IDLE=1,STATE_BUFFERING=2,STATE_READY=3,STATE_ENDED=4;
 interface Listener {
   default void onPlayWhenReadyChanged(boolean play,int reason){}
   default void onPlaybackStateChanged(int state){}
   default void onRenderedFirstFrame(){}
 }
 MediaItem getCurrentMediaItem();
 void prepare();void stop();
 boolean getPlayWhenReady();int getPlaybackState();int getPlaybackSuppressionReason();
 long getTotalBufferedDuration();
 void addListener(Listener l);void removeListener(Listener l);
 androidx.media3.common.util.Size getSurfaceSize();
}
