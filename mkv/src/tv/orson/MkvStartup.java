package tv.orson;

import android.content.Context;
import android.os.*;
import android.widget.Toast;
import androidx.media3.common.*;
import androidx.media3.datasource.DataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.*;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.mkv.MatroskaExtractor;

/** One startup check per MKV. No periodic work during playback. */
final class MkvStartup implements Player.Listener,Runnable {
    final ExoPlayer player;
    private final MkvFix fix;
    private final DataSource.Factory sources;
    private final Context context;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private boolean rendered,readRetried,checked;

    MkvStartup(MkvFix fix,ExoPlayer p,DataSource.Factory sources,Context context){
        this.fix=fix;this.player=p;this.sources=sources;this.context=context.getApplicationContext();
        ((Player)p).addListener(this);
        schedule();
    }
    void report(String message){Toast.makeText(context,message,Toast.LENGTH_SHORT).show();}
    private void schedule(){
        handler.removeCallbacks(this);
        if(rendered||checked||player.isReleased())return;
        Player p=player;
        if(p.getPlayWhenReady()&&(p.getPlaybackState()==Player.STATE_BUFFERING||p.getPlaybackState()==Player.STATE_READY))
            handler.postDelayed(this,15000);
    }
    @Override public void onRenderedFirstFrame(){
        rendered=true;handler.removeCallbacks(this);
        ((Player)player).removeListener(this);
    }
    @Override public void onPlayWhenReadyChanged(boolean play,int reason){schedule();}
    @Override public void onPlaybackStateChanged(int state){
        if(state==Player.STATE_IDLE||state==Player.STATE_ENDED)handler.removeCallbacks(this);
        else if(state==Player.STATE_BUFFERING)schedule();
    }
    @Override public void run(){
        if(rendered||checked||player.isReleased())return;
        Player p=player;
        if(!p.getPlayWhenReady()||p.getPlaybackSuppressionReason()!=0)return;
        int state=p.getPlaybackState();
        if(state!=Player.STATE_BUFFERING&&state!=Player.STATE_READY)return;
        checked=true;
        if(state==Player.STATE_BUFFERING&&p.getTotalBufferedDuration()==0){
            retryRead();
        }else if(player.getVideoFormat()!=null&&p.getSurfaceSize().getWidth()>0&&p.getSurfaceSize().getHeight()>0){
            fix.retryVideo(player,player.getVideoFormat(),true);
        }
    }
    boolean readError(PlaybackException failure){
        if(rendered||readRetried)return false;
        switch(failure.errorCode){
            case PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT:
            case PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED:
                return retryRead();
            default:return false;
        }
    }
    // Do not seek to the tail for Cues if opening the index timed out or failed.
    // The ordinary path keeps cues, resume position and seeking enabled.
    private boolean retryRead(){
        if(rendered||readRetried||sources==null)return false;
        MediaItem item=((Player)player).getCurrentMediaItem();
        if(item==null||item.localConfiguration==null||!MkvFix.mkv(item.localConfiguration.uri.toString()))return false;
        readRetried=true;
        try{
            DefaultExtractorsFactory extractors=new DefaultExtractorsFactory()
                .setMatroskaExtractorFlags(MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES);
            MediaSource source=new DefaultMediaSourceFactory(sources,extractors).createMediaSource(item);
            player.setMediaSource(source,0L);
            ((Player)player).prepare();
            report("MKV 读取超时或索引异常，正在从头顺序播放，快进可能受限");
            return true;
        }catch(RuntimeException|LinkageError unavailable){return false;}
    }
}
