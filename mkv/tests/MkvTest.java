package tv.orson;
import android.os.Build;
import android.os.Handler;
import androidx.media3.exoplayer.source.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.mediacodec.*;
import androidx.media3.ui.*;

public class MkvTest {
    static int n;
    static void check(boolean ok){n++;if(!ok)throw new AssertionError("case "+n);}
    static class Video implements ExoPlayer {
        int attempts,stops,reopens,suppressed,state=2;
        boolean playing=true,released;
        long buffered;
        Format format;
        Listener listener;
        androidx.media3.common.util.Size surface=new androidx.media3.common.util.Size();
        public boolean getPlayWhenReady(){return playing;}
        public int getPlaybackState(){return state;}
        public int getPlaybackSuppressionReason(){return suppressed;}
        public long getTotalBufferedDuration(){return buffered;}
        public boolean isReleased(){return released;}
        public Format getVideoFormat(){return format;}
        public androidx.media3.common.util.Size getSurfaceSize(){return surface;}
        public void stop(){stops++;}
        public void addListener(Listener l){listener=l;}
        public void removeListener(Listener l){if(listener==l)listener=null;}
        public void setMediaSource(MediaSource s,long pos){assert pos==0;reopens++;}
        public MkvFix start(){
            item.localConfiguration=new MediaItem.LocalConfiguration();
            item.localConfiguration.uri=new android.net.Uri("file:///movie.mkv");
            MkvFix fix=MkvFix.install(new DefaultRenderersFactory(),"movie.mkv");
            fix.watch(this,new androidx.media3.datasource.DataSource.Factory(){},new android.content.Context());
            return fix;
        }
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
    public static void main(String...args)throws Exception {
        DefaultRenderersFactory factory=new DefaultRenderersFactory();
        for(String uri:new String[]{"smb://1/NAS/1.mkv","smb://1/NAS/2.MkV?x=123","file:///dev/TEST%2emkv#t=2"})
            check(MkvFix.mkv(uri));
        for(String uri:new String[]{"show.mkv.mp4","show.mkv/test.mp4","x.mp4?url=a.mkv","","show.avi",null})
            check(MkvFix.install(factory,uri)==null&&factory.selector==null);
        MkvFix fix=MkvFix.install(factory,"test.mkv");check(fix==factory.selector);
        DefaultMediaCodecAdapterFactory stock=new DefaultMediaCodecAdapterFactory();
        MkvFix q=MkvFix.install(factory,"queue.mkv");
        MediaCodecAdapter.Factory wrapper=MkvFix.videoAdapter(q,stock);
        wrapper.createAdapter(null);check(!DefaultMediaCodecAdapterFactory.lastSync);
        check(MkvFix.videoAdapter(MediaCodecSelector.DEFAULT,stock)==stock);
        Build.VERSION.SDK_INT=29;check(MkvFix.videoAdapter(q,stock)==stock);
        Build.VERSION.SDK_INT=34;
        Video uhd=new Video();
        check(q.recover(uhd,bad("video/hevc",2160)));
        wrapper.createAdapter(null);check(DefaultMediaCodecAdapterFactory.lastSync);
        check(q.getDecoderInfos("video/hevc",false,false).size()==1);
        check(!q.recover(uhd,bad("video/hevc",2160)));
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
        Video read=new Video();MkvFix source=read.start();
        Handler.tick();check(read.reopens==1&&read.attempts==1&&read.stops==0);
        check(DefaultMediaSourceFactory.lastFlags==1);
        PlaybackException err=new PlaybackException();err.errorCode=2008;
        check(!source.recover(read,err));Handler.tick();check(read.reopens==1);
        Video black=new Video();MkvFix startup=black.start();
        black.state=3;black.format=bad("video/avc",1080).rendererFormat;
        Handler.tick();check(black.stops==1&&black.attempts==1&&black.reopens==0);
        check(startup.getDecoderInfos("video/avc",false,false).isEmpty());
        check(!startup.recover(black,bad("video/avc",1080)));
        for(int i=0;i<7;i++){
            Video v=new Video();MkvFix mkv=v.start();
            switch(i){
                case 0:v.listener.onRenderedFirstFrame();check(!mkv.recover(v,err));break;
                case 1:v.playing=false;v.listener.onPlayWhenReadyChanged(false,1);break;
                case 2:v.released=true;break;
                case 3:v.suppressed=1;break;
                case 4:v.state=4;break;
                case 5:v.state=3;v.format=black.format;v.surface.x=0;break;
                case 6:v.buffered=1500;break;
            }
            Handler.tick();check(v.reopens+v.stops+v.attempts==0);
        }
        for(int code:new int[]{2002,2008,3001,2004,2005,6003}){
            Video v=new Video();MkvFix mkv=v.start();
            err.errorCode=code;boolean retry=code==2002||code==2008||code==3001;
            check(mkv.recover(v,err)==retry);check(!mkv.recover(v,err));
            check(v.reopens==(retry?1:0));v.listener.onRenderedFirstFrame();
        }
        Video paused=new Video();paused.start();
        paused.playing=false;paused.listener.onPlayWhenReadyChanged(false,0);Handler.tick();
        paused.playing=true;paused.listener.onPlayWhenReadyChanged(true,0);Handler.tick();check(paused.reopens==1);
        System.out.println(n+" MKV codec policy, recovery and subtitle checks passed");
    }
}
