package androidx.media3.exoplayer.mediacodec;
public class DefaultMediaCodecAdapterFactory implements MediaCodecAdapter.Factory {
 public static boolean lastSync;
 public boolean sync;
 public DefaultMediaCodecAdapterFactory forceDisableAsynchronous(){sync=true;return this;}
 public MediaCodecAdapter createAdapter(MediaCodecAdapter.Configuration c){lastSync=sync;return null;}
}
