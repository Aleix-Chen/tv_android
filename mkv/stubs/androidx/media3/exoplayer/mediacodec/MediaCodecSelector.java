package androidx.media3.exoplayer.mediacodec;
public interface MediaCodecSelector {MediaCodecSelector DEFAULT=(type,s,t)->java.util.Collections.singletonList(new MediaCodecInfo()); java.util.List<MediaCodecInfo> getDecoderInfos(String mime,boolean secure,boolean tunnel);}
