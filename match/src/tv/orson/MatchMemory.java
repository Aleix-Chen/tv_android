package tv.orson;

import android.content.Context;
import android.content.SharedPreferences;
import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.metadata.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.regex.Pattern;
import tv.repair.TitleHints;

/** Only explicit, successfully persisted choices. No account, raw path or search terms stored. */
public final class MatchMemory {
    private static volatile Context app;
    private static final Pattern CODE=Pattern.compile("(?i)^[a-z][a-z0-9]{1,39}$");
    public static void init(Context ctx){app=ctx.getApplicationContext();}
    private static SharedPreferences prefs(){
        return app.getSharedPreferences("orson_matches_v1",Context.MODE_PRIVATE);
    }
    private static String key(MediaItemEntity item,boolean tv)throws Exception{
        String path=item.getRelativePath();
        if(path==null||FilmNames.tagged(path)||path.length()>1800||path.contains("://")||path.contains("@")||path.contains(".."))return null;
        path=path.replace('\\','/');
        int cut=path.lastIndexOf('/');
        if(cut<1||!path.substring(cut+1).equals(item.getFileName()))return null;
        String dir=path.substring(0,cut);
        String suffix;
        if(tv){
            FolderLookup hint=FolderLookup.read(item.getFileName(),path,1);
            if(hint==null||hint.title.matches("(?i)待整理|未分类|合集包|剧包|未命名|新剧|临时|pack|temp|unknown|untitled|[0-9]+")||!hint.tv||hint.id!=null||hint.imdb!=null)return null;
            int last=dir.lastIndexOf('/');
            if(last>0&&SiblingHints.SEASON_DIR.matcher(dir.substring(last+1)).matches())dir=dir.substring(0,last);
            suffix="T|"+TitleHints.normalize(hint.title);
        }else{
            String clean=FilmNames.clean(item.getFileName());
            java.util.List<String> names=TitleHints.variants(clean,"");
            if(names.size()!=1)return null;
            String code=TitleHints.normalize(names.get(0));
            if(!CODE.matcher(code).matches()||code.matches("(?i)video|main|movie|file|title|untitled|disc[0-9]*|cd[0-9]*|part[0-9]*"))return null;
            suffix="M|"+code+"|"+TitleHints.year(clean);
        }
        String text=item.getServerId()+"|"+dir+"|"+suffix;
        return new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))).toString(16);
    }
    static void remember(MediaItemEntity item,boolean tv,int id,boolean keep){
        if(app==null||item==null||id<=0)return;
        try{
            String key=key(item,tv);
            if(key==null)return;
            SharedPreferences p=prefs();
            if(!keep){p.edit().remove(key).apply();SiblingHints.memoryRevision.incrementAndGet();return;}
            if(!p.contains(key)&&p.getAll().size()>=512)return;
            if(p.getInt(key,0)!=id){p.edit().putInt(key,id).apply();SiblingHints.memoryRevision.incrementAndGet();}
        }catch(Exception ignored){}
    }
    public static ManualMetadataCandidate recall(MediaItemEntity item,ParsedMediaFilename media){
        if(app==null||media==null||item==null)return null;
        try{
            if(MatchQueue.known(item)||!MatchQueue.blank(item.getImdbId())||media.tmdbId!=null||
               !MatchQueue.blank(media.imdbId)||media.ignoreFolder&&media.isTvShow)return null;
            String k=key(item,media.isTvShow);
            if(k==null)return null;
            int id=prefs().getInt(k,0);
            return id<=0?null:new ManualMetadataCandidate(id,media.cleanTitle,"",media.year,media.isTvShow);
        }catch(Exception ignored){return null;}
    }
    static void clear(){
        try{if(app!=null)prefs().edit().clear().apply();SiblingHints.memoryRevision.incrementAndGet();}catch(RuntimeException ignored){}
    }
}
