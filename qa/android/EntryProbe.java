package tv.orson;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import java.lang.reflect.*;
import java.util.*;

/** Runs inside an offline test application with the APK's real DEX files, no stub entities. */
public final class EntryProbe extends Activity {
    private static Object create(String type,long id,String name,String path)throws Exception{
        Class<?> cls=Class.forName("org.orson.tvplayer.data."+type);
        for(Constructor<?> c:cls.getConstructors()){
            if(c.isSynthetic())continue;
            Class<?>[] types=c.getParameterTypes();
            Object[] a=new Object[types.length];
            for(int i=0;i<types.length;i++){
                Class<?> t=types[i];
                if(t==String.class)a[i]="";
                if(t.isPrimitive())a[i]=Array.get(Array.newInstance(t,1),0);
                if(t.isEnum())a[i]=t.getEnumConstants()[0];
                if(t==Set.class)a[i]=Collections.emptySet();
            }
            if(name!=null){
                a[0]=id;a[1]="file:/fixture/"+id;a[2]=7L;a[3]=name;a[4]=path;a[6]=name;
            }
            return c.newInstance(a);
        }
        throw new AssertionError(type);
    }
    static List<Object> data(String mode)throws Exception{
        List<Object> rows=new ArrayList<>();
        if(!mode.equals("empty"))rows.add(create("local.MediaItemEntity",1L,"普通电影.mkv","电影/普通电影.mkv"));
        if(mode.equals("series")){
            for(int i=1;i<=16;i++)rows.add(create("local.MediaItemEntity",i+1,i+".mkv","电视剧/庆余年 (2019)/第2季/"+i+".mkv"));
            rows.add(create("local.MediaItemEntity",18L,"正片.mkv","XJCY.2014/正片.mkv"));
            rows.add(create("local.MediaItemEntity",19L,"01.mkv","QYN {tmdb-12345}/Season 03/01.mkv"));
        }
        return rows;
    }
    @SuppressWarnings("unchecked")
    private static void subtitleProbe()throws Exception{
        String pkg="org.orson.tvplayer.data.subtitle.";
        for(String worker:new String[]{"OnlineSubtitleRepository$searchAllSources$2","OnlineSubtitleRepository$searchAllSources$2$assrtDeferred$1",
                "OnlineSubtitleRepository$searchAllSources$2$openSubDeferred$1","OnlineSubtitleRepository$downloadAndPrepareSubtitle$2",
                "AssrtSubtitleClient$fetchSubtitleBytes$2","SubtitleCharsetConverter"})
            Class.forName(pkg+worker).getDeclaredMethods();
        Object show=create("local.MediaItemEntity",70L,"Goblin.S01E05.NEXT.mkv","Drama/Goblin/S01/Goblin.S01E05.NEXT.mkv");
        Class<?> media=show.getClass();
        for(String key:Arrays.asList("isTvShow","season","episode","title","year")){
            Field field=media.getDeclaredField(key);field.setAccessible(true);
            if(key.equals("isTvShow"))field.setBoolean(show,true);
            else if(key.equals("title"))field.set(show,"Goblin");
            else field.set(show,key.equals("season")?1:key.equals("episode")?5:2016);
        }
        Class<?> target=Class.forName("tv.orson.SubTarget");
        Class<?> source=Class.forName("tv.orson.SubtitleSearch$Source");
        Class<?> api=Class.forName("tv.orson.SubtitleSearch");
        Object t=target.getDeclaredConstructor(media,String.class,String.class).newInstance(show,"Goblin",null);
        List<String> sent=new ArrayList<>();
        Object mock=Proxy.newProxyInstance(source.getClassLoader(),new Class<?>[]{source},(o,m,args)->{
            String q=(String)args[0];sent.add(q);
            return sent.size()==1?"{\"sub\":{\"subs\":[{\"id\":10,\"native_name\":\"Goblin Slayer S01E05\"}]}}":
                "{\"sub\":{\"subs\":[{\"id\":20,\"native_name\":\"鬼怪.第5集.简体\"},{\"id\":30,\"native_name\":\"Goblin.S02E05\"}]}}";
        });
        Object outcome=api.getDeclaredMethod("search",target,boolean.class,source).invoke(null,t,false,mock);
        List<Object> rows=(List<Object>)Class.forName("kotlin.collections.builders.ListBuilder").getConstructor(int.class).newInstance(10);
        rows.addAll((List<?>)api.getMethod("results",Object.class,List.class).invoke(null,outcome,new ArrayList<>()));
        api.getMethod("merge",List.class).invoke(null,rows);
        if(sent.size()!=2||!sent.get(0).equals("鬼怪 S01E05")||rows.size()!=1||
            !"assrt_20".equals(rows.get(0).getClass().getField("id").get(rows.get(0))))throw new AssertionError("subtitle match "+sent+" size "+rows.size());
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        try(java.util.zip.ZipOutputStream z=new java.util.zip.ZipOutputStream(out)){
            for(String name:new String[]{"Goblin.S02E05.chs.ass","Goblin.05.srt","Goblin.06.ass"}){
                z.putNextEntry(new java.util.zip.ZipEntry(name));
                z.write("1\n00:00:00,200 --> 00:00:01,600\n测试字幕\n".getBytes("UTF-8"));z.closeEntry();
            }
        }
        Object payload=Class.forName(pkg+"SubtitleCharsetConverter").getMethod("extractAndConvertToUtf8",byte[].class,String.class,Integer.class,Integer.class)
            .invoke(null,out.toByteArray(),"sub.zip",1,5);
        if(!"Goblin.05.srt".equals(payload.getClass().getField("entryFileName").get(payload)))throw new AssertionError("zip");
        System.out.println("OK actual subtitle DEX, Goblin fallback, wrong title/season rejected, ZIP episode chosen");
    }
    public static void main(String...args)throws Exception{
        subtitleProbe();
        for(String cls:Arrays.asList("org.orson.tvplayer.AppContainer","org.orson.tvplayer.data.nas.SmbNasClient",
                "org.orson.tvplayer.data.local.MediaLibraryRepository$scan$1",
                "tv.orson.SeriesLookup","tv.orson.Nfo","tv.orson.MatchMemory","tv.orson.MatchCenter",
                "tv.orson.DetailSeries","tv.orson.MkvFix","tv.orson.MkvStartup",
                "org.orson.tvplayer.data.local.MediaLibraryRepository$applyMetadataMatch$2",
                "org.orson.tvplayer.ui.screens.MediaDetailScreenKt$IdentifyDialog$1$1$1$5$1$2$2$1$1",
                "org.orson.tvplayer.player.PlayerController","tv.orson.LocalEvidence","tv.orson.FilmResolver","tv.orson.ContainerTitle")){
            Class.forName(cls).getDeclaredMethods();
        }
        Class<?> folder=Class.forName("tv.orson.FolderLookup");
        Class<?> hints=Class.forName("tv.orson.SiblingHints");
        Object d=hints.getDeclaredConstructor().newInstance();
        Method add=hints.getDeclaredMethod("addVideo",String.class);
        for(String video:Arrays.asList("01.mkv","02.mkv","漫长的季节.E04.mkv"))add.invoke(d,video);
        Class<?> parser=Class.forName("org.orson.tvplayer.data.metadata.MediaFilenameParser");
        Method parse=parser.getMethod("parsePath",String.class,String.class);
        String path="电视剧/待整理/01.mkv";
        Object initial=parse.invoke(null,"01.mkv",path);
        Object result=folder.getDeclaredMethod("adjust",initial.getClass(),String.class,int.class,Object.class)
                .invoke(null,initial,path,1,d);
        if(!"漫长的季节".equals(result.getClass().getField("cleanTitle").get(result)))throw new AssertionError("series");
        Object merged=folder.getDeclaredMethod("read",String.class,String.class,int.class)
                .invoke(null,"01-02.mkv","电视剧/庆YN/第2季/01-02.mkv",0);
        if(!"庆余年".equals(folder.getDeclaredField("title").get(merged))||
           !Integer.valueOf(2).equals(folder.getDeclaredField("lastEpisode").get(merged)))throw new AssertionError("range");
        Object entity=create("local.MediaItemEntity",101L,"01-02.mkv","庆余年/S02/01-02.mkv");
        for(String attr:Arrays.asList("isTvShow","season","episode")){
            Field field=entity.getClass().getDeclaredField(attr);field.setAccessible(true);
            if(attr.equals("isTvShow"))field.setBoolean(entity,true);else field.set(entity,attr.equals("episode")?1:2);
        }
        String tag=(String)entity.getClass().getMethod("getEpisodeTag").invoke(entity);
        if(!"S02E01–E02".equals(tag))throw new AssertionError("tag "+tag);
        Object movie=parse.invoke(null,"LL地球2.2023.mkv","电影/LL地球2.2023.mkv");
        List<?> names=(List<?>)Class.forName("tv.orson.FilmResolver").getMethod("localizedBackup",movie.getClass()).invoke(null,movie);
        if(!names.contains("流浪地球2"))throw new AssertionError("mixed title "+names);
        Class.forName("org.orson.tvplayer.data.metadata.AutoMetadataScraper$Batch").getDeclaredMethods();
        System.out.println("OK Android parser, directory context, mixed initials and merged episodes");
        List<Object> episodes=new ArrayList<>();
        for(int i=1;i<=9;i++){
            Object entry=create("local.MediaItemEntity",i,"First Love S01E0"+i+".mkv","Volume"+i+"/"+i+".mkv");
            for(String attr:Arrays.asList("isTvShow","season","episode","seriesKey","title")){
                Field field=entry.getClass().getDeclaredField(attr);field.setAccessible(true);
                if(attr.equals("isTvShow"))field.setBoolean(entry,true);
                else if(attr.equals("seriesKey"))field.set(entry,"title_first love");
                else if(attr.equals("title"))field.set(entry,"First Love");
                else field.set(entry,attr.equals("season")?1:i);
            }
            episodes.add(entry);
        }
        Class<?> type=Class.forName("tv.orson.MatchQueue");
        Object snapshot=type.getDeclaredConstructor(List.class).newInstance(episodes);
        List<?>[] tabs=(List<?>[])type.getDeclaredField("groups").get(snapshot);
        List<?> related=(List<?>)type.getDeclaredMethod("whole",entity.getClass()).invoke(snapshot,episodes.get(4));
        if(tabs[4].size()!=1||related.size()!=8||related.contains(5L))throw new AssertionError("series");
        System.out.println("OK 9 episodes from 9 directories, 1 show, selected from episode 5");
        for(String mode:Arrays.asList("empty","movie","series")){
            List<Object> rows=data(mode);
            Class<?> c=Class.forName("tv.orson.MatchQueue");
            Object queue=c.getDeclaredConstructor(List.class).newInstance(rows);
            List<?>[] groups=(List<?>[])c.getDeclaredField("groups").get(queue);
            if(groups[0].size()!=rows.size())throw new AssertionError("lost a row");
            if(mode.equals("series")){
                Class<?> item=rows.get(1).getClass();
                Method caption=c.getDeclaredMethod("caption",item);
                String label=(String)caption.invoke(queue,rows.get(1));
                List<?> same=(List<?>)c.getDeclaredMethod("peers",item).invoke(queue,rows.get(1));
                if(!label.contains("庆余年") || same.size()!=15)throw new AssertionError(label+" count="+same.size());
            }
            System.out.println("OK "+mode+" "+rows.size());
        }
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Button open=new Button(this);open.setText("智能影片匹配中心");setContentView(open);
        open.setOnClickListener(v->{
            try{
                String mode=getIntent().getStringExtra("mode");
                if(mode==null)mode="series";
                List<Object> rows=data(mode);
                Object settings=create("settings.AppSettings",0,null,null);
                Class<?> center=Class.forName("tv.orson.MatchCenter");
                center.getMethod("attach",Activity.class).invoke(null,this);
                Object action=center.getMethod("action",List.class,settings.getClass(),
                    Class.forName("org.orson.tvplayer.AppContainer"),Class.forName("kotlin.jvm.functions.Function1"))
                    .invoke(null,rows,settings,null,null);
                Object callback=action.getClass().getField("run").get(action);
                Class.forName("kotlin.jvm.functions.Function0").getMethod("invoke").invoke(callback);
                Log.i("EntryProbe","Menu callback returned for "+mode);
            }catch(Exception failure){throw new IllegalStateException(failure);}
        });
        open.requestFocus();open.post(()->open.performClick());
    }
}
