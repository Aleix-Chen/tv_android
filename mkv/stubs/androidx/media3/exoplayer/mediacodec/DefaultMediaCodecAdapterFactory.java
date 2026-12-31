package androidx.media3.exoplayer.mediacodec;
public class DefaultMediaCodecAdapterFactory implements MediaCodecAdapter.Factory { public boolean sync; public DefaultMediaCodecAdapterFactory forceDisableAsynchronous(){sync=true;return this;}}
