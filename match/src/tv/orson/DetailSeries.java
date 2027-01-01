package tv.orson;

import android.app.*;
import android.os.*;
import android.widget.Toast;
import org.orson.tvplayer.AppContainer;
import org.orson.tvplayer.data.local.*;
import org.orson.tvplayer.data.metadata.ManualMetadataCandidate;
import java.lang.ref.WeakReference;
import java.util.*;
import kotlin.coroutines.*;
import kotlin.coroutines.intrinsics.CoroutineSingletons;
import kotlinx.coroutines.JobKt;
import kotlinx.coroutines.scheduling.DefaultIoScheduler;

/** Reuse the detail screen's Room snapshot. Never retain the library after leaving it. */
public final class DetailSeries {
    private static WeakReference<List<MediaItemEntity>> current=new WeakReference<>(null);
    public static void observe(List<MediaItemEntity> rows){
        if(current.get()!=rows)current=new WeakReference<>(rows);
    }
    public static Object apply(AppContainer repo,MediaItemEntity item,String key,
                               ManualMetadataCandidate pick,Continuation end){
        List<MediaItemEntity> rows=current.get();
        Activity a=MatchCenter.currentActivity();
        if(!pick.isTvShow||!item.isTvShow()||rows==null||rows.size()<2||
           a==null||a.isFinishing()||a.isDestroyed()||!MatchQueue.eligible(item)){
            return JobKt.withContext(DefaultIoScheduler.INSTANCE,
                new MediaLibraryRepository$applyMetadataMatch$2(repo,item.getId(),key,pick,null),end);
        }
        DetailSeries work=new DetailSeries(a,repo,item,key,pick,end);
        new Thread(()->work.collect(rows),"SeriesSelection").start();
        return CoroutineSingletons.COROUTINE_SUSPENDED;
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Activity host;
    private final AppContainer repo;
    private final MediaItemEntity item;
    private final String key;
    private final ManualMetadataCandidate pick;
    private final Continuation end;
    private final Object[] batch=new Object[1];
    private boolean finished,stop;
    private int saved;
    private AlertDialog progress;
    private DetailSeries(Activity host,AppContainer repo,MediaItemEntity item,String key,
                         ManualMetadataCandidate pick,Continuation end){
        this.host=host;this.repo=repo;this.item=item;this.key=key;this.pick=pick;this.end=end;
    }
    private boolean alive(){return !host.isFinishing()&&!host.isDestroyed();}
    private void collect(List<MediaItemEntity> rows){
        List<Long> all=new ArrayList<>(),season=new ArrayList<>();
        try{
            MatchQueue q=new MatchQueue(rows);
            MediaItemEntity anchor=q.byId.get(item.getId());
            String own=MatchQueue.libraryKey(item);
            if(anchor!=null&&own!=null&&own.equals(MatchQueue.libraryKey(anchor))){
                all.addAll(q.whole(anchor));season.addAll(q.peers(anchor));
            }
        }catch(RuntimeException unavailable){all.clear();season.clear();}
        main.post(()->{
            if(!alive()){finish(0);return;}
            if(all.isEmpty()){start(Collections.emptyList());return;}
            AlertDialog.Builder ask=new AlertDialog.Builder(host,android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("将「"+pick.title+"」应用到哪些集？")
                .setMessage("将更新所选范围内的未匹配剧集，保留每集的季号、集号和观看进度。")
                .setNegativeButton("仅本集",(d,w)->start(Collections.emptyList()))
                .setPositiveButton("整剧 "+(all.size()+1)+" 集",(d,w)->start(all))
                .setOnCancelListener(d->finish(0));
            if(!season.isEmpty()&&season.size()<all.size())
                ask.setNeutralButton("本季 "+(season.size()+1)+" 集",(d,w)->start(season));
            ask.show();
        });
    }
    private void start(List<Long> peers){
        List<Long> ids=new ArrayList<>();
        ids.add(item.getId());ids.addAll(peers);
        if(!peers.isEmpty()&&alive()){
            progress=new AlertDialog.Builder(host,android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("正在匹配剧集").setMessage("正在保存…")
                .setNegativeButton("停止",(d,w)->stop=true).setOnCancelListener(d->stop=true).show();
            progress.setCanceledOnTouchOutside(false);
        }
        next(ids,0);
    }
    private void next(List<Long> ids,int index){
        if(finished)return;
        if(!alive()||stop||index>=ids.size()){finish(ids.size());return;}
        if(progress!=null)progress.setMessage("正在保存第 "+(index+1)+" 项，共 "+ids.size()+" 项");
        Continuation result=new Continuation(){
            public CoroutineContext getContext(){return end.getContext();}
            public void resumeWith(Object value){
                main.post(()->{
                    if(Boolean.TRUE.equals(value))saved++;
                    else if(index==0){finish(ids.size());return;}
                    next(ids,index+1);
                });
            }
        };
        try{
            MediaLibraryRepository$applyMetadataMatch$2 task=
                new MediaLibraryRepository$applyMetadataMatch$2(repo,ids.get(index),key,pick,null);
            task.groupBatch=batch;task.pendingOnly=true;
            Object state=JobKt.withContext(DefaultIoScheduler.INSTANCE,task,result);
            if(state!=CoroutineSingletons.COROUTINE_SUSPENDED)result.resumeWith(state);
        }catch(RuntimeException failure){result.resumeWith(false);}
    }
    private void finish(int total){
        if(finished)return;
        finished=true;
        if(alive()&&progress!=null){
            progress.dismiss();
            Toast.makeText(host,"已保存 "+saved+" / "+total+" 集"+(saved<total?"，剩余剧集可重试":""),Toast.LENGTH_LONG).show();
        }
        end.resumeWith(Boolean.valueOf(saved>0));
    }
}
