package tv.orson;
import android.os.Build;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.mediacodec.*;
import androidx.media3.ui.*;
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary;
import java.util.*;

/** One selector per MKV session. No file paths retained, no polling or frame interception. */
public final class MkvFix implements MediaCodecSelector {
    private volatile String failedMime;
    static boolean mkv(String uri){
        if(uri==null)return false;
        int end=uri.length();
        int q=uri.indexOf('?'),h=uri.indexOf('#');
        if(q>=0)end=q;
        if(h>=0)end=Math.min(end,h);
        return uri.regionMatches(true,end-4,".mkv",0,4)||uri.regionMatches(true,end-6,"%2emkv",0,6);
    }
    public static MkvFix install(DefaultRenderersFactory factory,String uri){
        if(!mkv(uri))return null;
        MkvFix selector=new MkvFix();
        factory.setMediaCodecSelector(selector);
        return selector;
    }
    public static MediaCodecAdapter.Factory videoAdapter(MediaCodecSelector selector,MediaCodecAdapter.Factory original){
        if(selector instanceof MkvFix && Build.VERSION.SDK_INT>=31 &&
            ("TCL".equalsIgnoreCase(Build.BRAND)||"TCL".equalsIgnoreCase(Build.MANUFACTURER)))
            return new DefaultMediaCodecAdapterFactory().forceDisableAsynchronous();
        return original;
    }
    @Override public List<MediaCodecInfo> getDecoderInfos(String mime,boolean secure,boolean tunnel){
        if(!secure&&!tunnel&&mime!=null&&mime.equals(failedMime))return Collections.emptyList();
        // Media3's format-aware alternative lookup distinguishes Dolby Vision profiles.
        // Never append ordinary HEVC for every Dolby Vision profile at the MIME-only stage.
        return MediaCodecSelector.DEFAULT.getDecoderInfos(mime,secure,tunnel);
    }
    /** A fatal video error can occur after codec init (outside Media3's normal fallback).
     * One retry per player. ExoPlayer.prepare() preserves the current item and position. */
    public boolean recover(ExoPlayer player,PlaybackException failure){
        if(failedMime!=null||player==null||!(failure instanceof ExoPlaybackException))return false;
        ExoPlaybackException ex=(ExoPlaybackException)failure;
        if(ex.type!=1||ex.errorCode<4001||ex.errorCode>4005||
                !"MediaCodecVideoRenderer".equals(ex.rendererName))return false;
        Format f=ex.rendererFormat;
        if(f==null||f.drmInitData!=null||f.width<=0||f.height<=0||f.width>1920||f.height>1088||
           f.frameRate>60 || f.colorInfo!=null&&(f.colorInfo.colorTransfer==6||f.colorInfo.colorTransfer==7))return false;
        String mime=f.sampleMimeType;
        if(mime==null||!mime.startsWith("video/")||mime.equals("video/dolby-vision"))return false;
        try {
            if(!FfmpegLibrary.supportsFormat(mime))return false;
            boolean ready=false;
            for(int i=0;i<player.getRendererCount();i++)
                if("FfmpegVideoRenderer".equals(player.getRenderer(i).getName())){ready=true;break;}
            if(!ready)return false;
            failedMime=mime;
            ((Player)player).prepare();
            return true;
        }catch(RuntimeException|LinkageError unavailable){return false;}
    }
    /** Only ignore subtitle size overrides for this container. Keep language, timing and styles. */
    public static void text(PlayerView view,Player player){
        SubtitleView subtitles=view.getSubtitleView();
        if(subtitles==null)return;
        MediaItem item=player==null?null:player.getCurrentMediaItem();
        boolean container=item!=null&&item.localConfiguration!=null&&mkv(item.localConfiguration.uri.toString());
        subtitles.setApplyEmbeddedFontSizes(!container);
    }
}
