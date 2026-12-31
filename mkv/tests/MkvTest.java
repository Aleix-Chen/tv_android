package tv.orson;
import android.os.Build;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.mediacodec.*;
import androidx.media3.ui.*;

public class MkvTest {
    static int n;
    static void check(boolean ok){n++;if(!ok)throw new AssertionError("case "+n);}
    static class Video implements ExoPlayer {
        int attempts;
        boolean extension=true;
        MediaItem item=new MediaItem();
        public int getRendererCount(){return extension?2:1;}
        public Renderer getRenderer(int i){return ()->i==1?"FfmpegVideoRenderer":"MediaCodecVideoRenderer";}
        public MediaItem getCurrentMediaItem(){return item;}
        public void prepare(){attempts++;}
    }
    static ExoPlaybackException bad(String mime,int h){
        ExoPlaybackException ex=new ExoPlaybackException();
        ex.type=1;ex.errorCode=4003;ex.rendererName="MediaCodecVideoRenderer";
        Format f=ex.rendererFormat=new Format();f.width=1920;f.height=h;
        f.sampleMimeType=mime;return ex;
    }
    public static void main(String...args) {
        DefaultRenderersFactory factory=new DefaultRenderersFactory();
        for(String uri:new String[]{"smb://1/NAS/1.mkv","smb://1/NAS/2.MkV?x=123","file:///dev/TEST%2emkv#t=2"})
            check(MkvFix.mkv(uri));
        for(String uri:new String[]{"show.mkv.mp4","show.mkv/test.mp4","x.mp4?url=a.mkv","","show.avi",null})
            check(MkvFix.install(factory,uri)==null&&factory.selector==null);
        MkvFix fix=MkvFix.install(factory,"test.mkv");check(fix==factory.selector);
        DefaultMediaCodecAdapterFactory stock=new DefaultMediaCodecAdapterFactory();
        check(((DefaultMediaCodecAdapterFactory)MkvFix.videoAdapter(fix,stock)).sync);
        check(MkvFix.videoAdapter(MediaCodecSelector.DEFAULT,stock)==stock);
        Build.VERSION.SDK_INT=29;check(MkvFix.videoAdapter(fix,stock)==stock);
        Build.VERSION.SDK_INT=34;Build.BRAND=Build.DEVICE=Build.MANUFACTURER="other";
        check(MkvFix.videoAdapter(fix,stock)==stock);
        Video player=new Video();
        ExoPlaybackException avc=bad("video/avc",1080);
        check(fix.getDecoderInfos("video/avc",false,false).size()==1);
        check(fix.getDecoderInfos("video/dolby-vision",false,false).size()==1);
        check(!fix.recover(player,new PlaybackException()));
        for(String type:new String[]{"audio/aac","video/dolby-vision","video/unknown"})
            check(!fix.recover(player,bad(type,1080)));
        check(!fix.recover(player,bad("video/hevc",2160)));
        avc.rendererFormat.colorInfo=new ColorInfo();
        avc.rendererFormat.colorInfo.colorTransfer=6;check(!fix.recover(player,avc));
        avc.rendererFormat.colorInfo=null;avc.rendererFormat.drmInitData=new DrmInitData();
        check(!fix.recover(player,avc));
        avc.rendererFormat.drmInitData=null;avc.type=0;check(!fix.recover(player,avc));
        avc.type=1;avc.errorCode=2001;check(!fix.recover(player,avc));
        avc.errorCode=4001;avc.rendererName="FfmpegVideoRenderer";check(!fix.recover(player,avc));
        avc.rendererName="MediaCodecVideoRenderer";
        player.extension=false;check(!fix.recover(player,avc));player.extension=true;
        check(player.attempts==0);
        check(fix.recover(player,avc)&&player.attempts==1);
        check(!fix.recover(player,avc)&&player.attempts==1);
        check(fix.getDecoderInfos("video/avc",false,false).isEmpty());
        check(fix.getDecoderInfos("video/avc",true,false).size()==1);
        check(fix.getDecoderInfos("video/avc",false,true).size()==1);
        check(fix.getDecoderInfos("audio/aac",false,false).size()==1);
        check(fix.getDecoderInfos("video/hevc",false,false).size()==1);
        check(MkvFix.install(factory,"next.mkv").getDecoderInfos("video/avc",false,false).size()==1);
        PlayerView view=new PlayerView();
        player.item.localConfiguration=new MediaItem.LocalConfiguration();
        player.item.localConfiguration.uri=new android.net.Uri("smb://host/movie.mkv");
        MkvFix.text(view,player);check(!view.subs.embedded);
        player.item.localConfiguration.uri=new android.net.Uri("movie.mp4");
        MkvFix.text(view,player);check(view.subs.embedded);
        MkvFix.text(view,null);check(view.subs.embedded);
        System.out.println(n+" MKV codec policy, recovery and subtitle checks passed");
    }
}
