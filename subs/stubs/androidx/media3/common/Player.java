package androidx.media3.common;
public interface Player {
    long getCurrentPosition();
    boolean getPlayWhenReady();
    void pause();
    void play();
}
