package androidx.media3.exoplayer;
import androidx.media3.common.*;
public interface ExoPlayer extends Player {
 int getRendererCount();Renderer getRenderer(int i); Format getVideoFormat();
 boolean isReleased();void setMediaSource(androidx.media3.exoplayer.source.MediaSource source,long pos);
}
