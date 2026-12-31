package androidx.media3.exoplayer;
public interface LoadControl {
    final class Parameters {
        public long playbackPositionUs, bufferedDurationUs;
        public float playbackSpeed;
        public boolean rebuffering;
    }
}
