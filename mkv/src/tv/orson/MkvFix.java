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
    private volatile boolean sync;
    private boolean canSwitch,decoderRetried;
    private MkvStartup startup;
    // Keep the platform default queue for the first attempt. This factory is
    // used only by video, and chooses again when Media3 recreates the codec.
    public static MediaCodecAdapter.Factory videoAdapter(MediaCodecSelector selector,MediaCodecAdapter.Factory original){
        if(!(selector instanceof MkvFix)||Build.VERSION.SDK_INT<31)return original;
        MkvFix fix=(MkvFix)selector;
        fix.canSwitch=true;
        return config->fix.sync?new DefaultMediaCodecAdapterFactory().forceDisableAsynchronous().createAdapter(config):
                    original.createAdapter(config);
    }
    public void watch(ExoPlayer player,androidx.media3.datasource.DataSource.Factory sources,android.content.Context context){
        startup=new MkvStartup(this,player,sources,context);
    }
    @Override public List<MediaCodecInfo> getDecoderInfos(String mime,boolean secure,boolean tunnel){
        if(!secure&&!tunnel&&mime!=null&&mime.equals(failedMime))return Collections.emptyList();
        // Media3's format-aware alternative lookup distinguishes Dolby Vision profiles.
        // Never append ordinary HEVC for every Dolby Vision profile at the MIME-only stage.
        return MediaCodecSelector.DEFAULT.getDecoderInfos(mime,secure,tunnel);
    }
    public boolean recover(ExoPlayer player,PlaybackException failure){
        if(player==null||failure==null||player.isReleased()||startup!=null&&startup.player!=player)return false;
        if(startup!=null&&startup.readError(failure))return true;
        if(!(failure instanceof ExoPlaybackException))return false;
        ExoPlaybackException ex=(ExoPlaybackException)failure;
        if(ex.type!=1||ex.errorCode<4001||ex.errorCode>4005||
                !"MediaCodecVideoRenderer".equals(ex.rendererName))return false;
        return retryVideo(player,ex.rendererFormat,false);
    }
    private static boolean canDecodeInSoftware(ExoPlayer player,Format f){
        if(f.width<=0||f.height<=0||f.width>1920||f.height>1088||f.frameRate>60||
           f.colorInfo!=null&&(f.colorInfo.colorTransfer==6||f.colorInfo.colorTransfer==7))return false;
        try{
            if(!FfmpegLibrary.supportsFormat(f.sampleMimeType))return false;
            for(int i=0;i<player.getRendererCount();i++)
                if("FfmpegVideoRenderer".equals(player.getRenderer(i).getName()))return true;
        }catch(RuntimeException|LinkageError unavailable){return false;}
        return false;
    }
    boolean retryVideo(ExoPlayer player,Format f,boolean stalled){
        if(decoderRetried||f==null||f.drmInitData!=null||f.sampleMimeType==null||
           !f.sampleMimeType.startsWith("video/")||"video/dolby-vision".equals(f.sampleMimeType))return false;
        boolean software=canDecodeInSoftware(player,f);
        if(!software&&!canSwitch)return false;
        decoderRetried=true;
        if(software)failedMime=f.sampleMimeType;
        else sync=true;
        try{
            Player current=player;
            if(stalled)current.stop();
            current.prepare();
            if(startup!=null)startup.report(software?"视频解码异常，正在尝试 FFmpeg":"正在尝试兼容解码队列");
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
