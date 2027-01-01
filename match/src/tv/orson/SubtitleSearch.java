package tv.orson;

import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.subtitle.*;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import kotlin.coroutines.Continuation;
import kotlin.jvm.functions.Function2;
import kotlinx.coroutines.JobKt;
import kotlinx.coroutines.scheduling.DefaultIoScheduler;
import org.json.*;
import tv.repair.Assrt;
import static tv.orson.SubRank.*;

/** Invoked only by the two existing search coroutines. Neither requests nor keys live past the job. */
public final class SubtitleSearch {
    private static final int ATTEMPTS=3;
    private static final int MAX_BYTES=1500000;
    static final class Outcome {
        final LinkedHashMap<String,Hit> hits=new LinkedHashMap<>();
        String warning;
        boolean good(){
            for(Hit h:hits.values())if(h.exact&&(h.chinese||h.candidate.isHashMatched))return true;
            return false;
        }
        void offer(Hit h){
            if(h==null)return;
            String id=h.candidate.id;
            Hit old=hits.get(id);
            if(old==null||h.score>old.score)hits.put(id,h);
        }
    }
    interface Source {String get(String term)throws IOException;}
    static List<String> openQueries(SubTarget t)throws IOException{
        LinkedHashSet<String> plans=new LinkedHashSet<>();
        TreeMap<String,String> common=new TreeMap<>();
        common.put("languages","zh-cn,zh-tw,ze,en");
        common.put("type",t.tv?"episode":"movie");
        if(t.tv){
            if(t.season!=null)common.put("season_number",t.season.toString());
            if(t.episode!=null)common.put("episode_number",t.episode.toString());
        }
        if(!t.hash.isEmpty())common.put("moviehash",t.hash);
        if(!t.imdb.isEmpty()||!t.tmdb.isEmpty()){
            TreeMap<String,String> numbered=new TreeMap<>(common);
            String field=t.imdb.isEmpty()?"tmdb_id":"imdb_id";
            numbered.put((t.tv?"parent_":"")+field,t.imdb.isEmpty()?t.tmdb:t.imdb);
            plans.add(encode(numbered));
            common.remove("moviehash");
        }
        List<String> titles=t.ordered(false);
        for(String name:titles){
            TreeMap<String,String> attempt=new TreeMap<>(common);
            attempt.put("query",name);
            plans.add(encode(attempt));common.remove("moviehash");
            if(plans.size()>=ATTEMPTS)break;
        }
        if(plans.isEmpty()&&!t.hash.isEmpty()){
            common.put("moviehash_match","only");plans.add(encode(common));
        }
        return new ArrayList<>(plans);
    }
    private static String encode(Map<String,String> params)throws IOException{
        StringBuilder url=new StringBuilder();
        for(Map.Entry<String,String> entry:params.entrySet()){
            if(url.length()>0)url.append('&');
            url.append(entry.getKey()).append('=').append(URLEncoder.encode(entry.getValue(),"UTF-8").replace("+","%20"));
        }
        return url.toString();
    }
    static final class ServiceError extends IOException {
        final int code;
        ServiceError(int status){super("HTTP "+status);code=status;}
    }
    private static String open(String key,String query)throws IOException{
        if(!key.matches("[!-~]{1,200}"))throw new ServiceError(401);
        URL url=new URL("https://api.opensubtitles.com/api/v1/subtitles?"+query);
        HttpsURLConnection c=(HttpsURLConnection)url.openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);
            c.setConnectTimeout(3200);c.setReadTimeout(4200);
            c.setRequestProperty("Api-Key",key);
            c.setRequestProperty("User-Agent","Orson_TV v0.6.2");
            c.setRequestProperty("Accept","application/json");
            int status=c.getResponseCode();
            if(status!=200)throw new ServiceError(status);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){
                    if(Thread.currentThread().isInterrupted()||out.size()+n>MAX_BYTES)throw new IOException();
                    out.write(buffer,0,n);
                }
                return out.toString("UTF-8");
            }
        }finally{c.disconnect();}
    }
    private static String str(JSONObject obj,String key){
        if(obj==null||obj.isNull(key))return "";
        return obj.optString(key,"").trim();
    }
    private static Integer num(JSONObject obj,String key,int minimum){
        if(obj==null||obj.isNull(key))return null;
        int n=obj.optInt(key,-1);
        return n<minimum?null:n;
    }
    private static String id(JSONObject obj,String key){
        String raw=str(obj,key).replaceFirst("(?i)^tt0*","");
        return raw.matches("[1-9][0-9]{0,10}")?raw:"";
    }
    private static void readAssrt(JSONObject root,SubRank rank,Outcome out)throws JSONException{
        JSONArray data=root.getJSONObject("sub").getJSONArray("subs");
        for(int i=0;i<Math.min(40,data.length());i++){
            JSONObject a=data.optJSONObject(i);if(a==null)continue;
            Row row=new Row();row.id=a.optLong("id",0);
            row.file=str(a,"filename");row.title=str(a,"native_name");row.release=str(a,"videoname");
            row.lang=str(a.optJSONObject("lang"),"desc");row.format=str(a,"subtype");
            row.downloads=a.optInt("down_count",0);
            out.offer(rank.score(row));
        }
    }
    private static void readOpen(JSONObject root,SubRank rank,SubTarget t,Outcome out)throws JSONException{
        JSONArray data=root.getJSONArray("data");
        for(int i=0;i<Math.min(60,data.length());i++){
            JSONObject item=data.optJSONObject(i);
            JSONObject a=item==null?null:item.optJSONObject("attributes");if(a==null)continue;
            JSONArray files=a.optJSONArray("files");if(files==null)continue;
            JSONObject f=a.optJSONObject("feature_details");
            Row row=new Row();row.os=true;
            row.type=str(f,"feature_type");row.year=num(f,"year",1900);
            row.episode=num(f,"episode_number",1);
            row.season=num(f,"season_number",t.tv?0:1);
            row.imdb=id(f,t.tv?"parent_imdb_id":"imdb_id");row.tmdb=id(f,t.tv?"parent_tmdb_id":"tmdb_id");
            row.parent=str(f,t.tv?"parent_title":"title");
            row.release=str(a,"release");row.lang=str(a,"language");
            row.downloads=a.optInt("download_count",0);
            row.hash=a.optBoolean("moviehash_match");row.trusted=a.optBoolean("from_trusted");
            row.machine=a.optBoolean("machine_translated")||a.optBoolean("ai_translated");
            for(int j=0;j<Math.min(32,files.length());j++){
                JSONObject file=files.optJSONObject(j);if(file==null)continue;
                row.id=file.optLong("file_id",0);row.file=str(file,"file_name");
                row.title=files.length()>1?row.file:"";
                out.offer(rank.score(row));
            }
        }
    }
    static Outcome search(SubTarget t,boolean os,Source remote){
        Outcome result=new Outcome();
        final long started=System.nanoTime();
        try{
            SubRank rank=new SubRank(t);
            List<String> queries=os?openQueries(t):t.assrtQueries();
            if(queries.isEmpty())result.warning="请手动输入完整片名";
            for(int i=0;i<queries.size()&&i<ATTEMPTS;i++){
                if(Thread.currentThread().isInterrupted()||System.nanoTime()-started>6500000000L)break;
                try{
                    String raw=remote.get(queries.get(i));
                    if(raw==null||raw.length()>2*1024*1024)throw new IOException();
                    JSONObject json=new JSONObject(raw);
                    if(os)readOpen(json,rank,t,result);else readAssrt(json,rank,result);
                }catch(ServiceError e){
                    if((e.code==400||e.code==422)&&i==0&&queries.size()>1)continue;
                    throw e;
                }
                if(result.good())break;
            }
        }catch(java.util.concurrent.CancellationException stopped){
            throw stopped;
        }catch(Exception unavailable){
            String reason;
            if(!os)reason="射手网搜索异常："+Assrt.reason(unavailable);
            else if(unavailable instanceof ServiceError){
                int status=((ServiceError)unavailable).code;
                reason="OpenSubtitles 搜索异常："+(status==401||status==403?"请检查 API 密钥":status==429?"请求已达限额，请稍后再试":"HTTP "+status);
            }else reason="OpenSubtitles 搜索异常：连接失败或响应异常";
            if(result.hits.isEmpty())result.warning=reason;
        }
        return result;
    }
    private static Object start(MediaItemEntity item,String query,String key,String hash,boolean os,Continuation end){
        return JobKt.withContext(DefaultIoScheduler.INSTANCE,new Function2(){
            @Override public Object invoke(Object scope,Object unused){
                try{
                    SubTarget target=new SubTarget(item,query,hash);
                    return search(target,os,term->{
                        JobKt.ensureActive(end.getContext());
                        return os?open(key.trim(),term):Assrt.search(key,Collections.singletonList(term));
                    });
                }catch(java.util.concurrent.CancellationException stopped){
                    throw stopped;
                }catch(RuntimeException|LinkageError malformed){
                    Outcome failed=new Outcome();failed.warning="无法整理片名，请尝试手动搜索";return failed;
                }
            }
        },end);
    }
    public static Object assrt(MediaItemEntity item,String query,String token,Continuation end){
        return start(item,query,token,null,false,end);
    }
    public static Object openSubs(MediaItemEntity item,String query,String key,String hash,Continuation end){
        return start(item,query,key,hash,true,end);
    }
    // Only the original caller updates the warnings list on its dispatcher.
    public static List<?> results(Object response,List<String> warnings){
        if(!(response instanceof Outcome))return Collections.emptyList();
        Outcome outcome=(Outcome)response;
        if(outcome.warning!=null)warnings.add(outcome.warning);
        return new ArrayList<>(outcome.hits.values());
    }
    /** Executed before the Kotlin ListBuilder is sealed. NAS results keep their original order. */
    public static void merge(List<Object> values){
        List<Hit> hits=new ArrayList<>();List<Object> keep=new ArrayList<>();
        boolean exact=false;
        for(Object value:values){
            if(value instanceof Hit){Hit h=(Hit)value;hits.add(h);exact|=h.exact;}
            else if(value instanceof OnlineSubtitleCandidate)keep.add(value);
        }
        Collections.sort(hits,(a,b)->Integer.compare(b.score,a.score));
        Set<String> seen=new HashSet<>();
        for(Hit h:hits){
            if(exact&&h.uncertain)continue;
            if(seen.add(h.candidate.id))keep.add(h.candidate);
            if(seen.size()>=40)break;
        }
        values.clear();values.addAll(keep);
    }
    public static String notice(List<?> warnings,List<?> results,String assrtToken){
        for(Object warning:warnings){
            String text=String.valueOf(warning);
            if(text.startsWith("射手网搜索异常：")||text.startsWith("OpenSubtitles 搜索异常：")||
               text.startsWith("请手动输入")||text.startsWith("无法整理片名"))return text;
        }
        if(!results.isEmpty())return null;
        if(assrtToken!=null&&!assrtToken.trim().isEmpty())
            return "未找到匹配字幕，可试原片名或核对季集信息";
        return null;
    }
    private static FolderLookup folder(MediaItemEntity item){
        try{return FolderLookup.read(item.getFileName(),item.getRelativePath(),item.isTvShow()?1:0);}
        catch(RuntimeException invalid){return null;}
    }
    public static Integer season(MediaItemEntity item){
        if(item.getSeason()!=null)return item.getSeason();
        if(!item.isTvShow()&&MatchQueue.known(item))return null;
        Integer sn=SubEpisode.parse(item.getFileName(),item.isTvShow()).season;
        if(sn!=null)return sn;
        FolderLookup f=folder(item);
        return f==null?null:f.season;
    }
    public static Integer episode(MediaItemEntity item){
        if(item.getEpisode()!=null)return item.getEpisode();
        if(!item.isTvShow()&&MatchQueue.known(item))return null;
        Integer n=SubEpisode.parse(item.getFileName(),item.isTvShow()).episode;
        if(n!=null)return n;
        FolderLookup f=folder(item);
        return f==null?null:f.episode;
    }
}
