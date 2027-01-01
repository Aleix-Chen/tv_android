package tv.orson;

import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;
import org.json.*;
import kotlin.Pair;

/** Coordinates shared by search, NAS sidecars, ASSRT file lists and zip entries. */
public final class SubEpisode {
    private static final String CN="[0-9零〇一二三四五六七八九十百两]";
    private static final Pattern SEASON=rx("(?<![a-z0-9])(?:s|season)[ ._-]*([0-9]{1,2})(?![0-9])|第\\s*("+CN+"{1,4})\\s*季");
    private static final Pattern EP=rx("(?:(?<![a-z])(?:episode|ep|e)[ ._-]*|第\\s*)("+CN+"{1,4})(?:\\s*(?:-|~|～|–|—|至|到)\\s*(?:s\\d{1,2})?(?:ep?|第)?\\s*("+CN+"{1,4}))?(?![0-9])(?:[集话話回])?");
    private static final Pattern X=rx("(?<![a-z0-9])([0-9]{1,2})x([0-9]{1,3})(?![0-9])");
    private static final Pattern RANGE=rx("(?<![a-z0-9])([0-9]{1,3})\\s*[-~～至到–—]\\s*([0-9]{1,3})(?![a-z0-9])");
    private static final Pattern PACK=rx("全\\s*([0-9]{1,3})\\s*[集话話]|([0-9]{1,3})\\s*集全|全集|全季|整季|完结|完結|全套|\\b(?:complete|pack)\\b");
    private static final Pattern NUMBER=rx("(?:^|[ /._\\-\\[(【])([0-9]{1,3})(?:[\\])】])?(?=(?:[._ -]+(?:chs|cht|chi|zh|hans|hant|cn|tw|eng|en|简体|繁体|简中|繁中|双语|中英|中字|srt|ass|ssa|vtt|mkv|mp4|zip|rar|1080p|720p|2160p))*$)");
    private static final Pattern CHINESE=rx("(?:\\b(?:chs|zh[-_. ]?cn|hans|chi|zho)\\b|简|簡|中英|双语|雙語|中字)");
    private static final Pattern TEXT=rx("\\.(?:ass|srt|ssa|vtt|smi|ttml)$");
    private static Pattern rx(String expression){return Pattern.compile(expression,Pattern.CASE_INSENSITIVE);}
    Integer season,episode,last;
    boolean pack;
    static int number(String s){
        int sum=0,unit=0;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(c=='百'||c=='十'){sum+=Math.max(1,unit)*(c=='百'?100:10);unit=0;}
            else{
                int k=Character.digit(c,10);
                if(k<0)k="零一二三四五六七八九".indexOf(c=='〇'?'零':c=='两'?'二':c);
                unit=unit*10+k;
            }
        }
        return sum+unit;
    }
    static SubEpisode parse(String text,boolean numeric){
        SubEpisode p=new SubEpisode();
        if(text==null||text.length()>550)return p;
        String s=Normalizer.normalize(text,Normalizer.Form.NFKC);
        Matcher m=SEASON.matcher(s);
        if(m.find()){
            p.season=number(m.group(1)!=null?m.group(1):m.group(2));
            s=m.replaceFirst(" ");
        }
        m=PACK.matcher(s);
        if(m.find()){
            p.pack=true;
            String n=m.group(1)!=null?m.group(1):m.group(2);
            if(n!=null){p.episode=1;p.last=number(n);}
            s=m.replaceFirst(" ");
        }
        m=EP.matcher(s);
        if(m.find()&&(m.end()==s.length()||"部季".indexOf(s.charAt(m.end()))<0)){
            p.episode=number(m.group(1));p.last=m.group(2)==null?p.episode:number(m.group(2));
            if(p.last<p.episode||p.last>=1900)p.last=p.episode;
            p.pack=p.last>p.episode;return p;
        }
        m=X.matcher(s);
        if(m.find()){
            p.season=number(m.group(1));p.episode=p.last=number(m.group(2));return p;
        }
        if(numeric){
            m=RANGE.matcher(s);
            if(m.find()&&number(m.group(2))>number(m.group(1))){
                p.episode=number(m.group(1));p.last=number(m.group(2));p.pack=true;
            }else if(!p.pack){
                m=NUMBER.matcher(s);
                if(m.find()){p.episode=p.last=number(m.group(1));}
            }
        }
        return p;
    }
    int match(Integer targetSeason,Integer targetEpisode){
        if(targetSeason!=null&&season!=null&&!season.equals(targetSeason))return -1;
        if(targetEpisode==null||episode==null)return pack?1:0;
        if(targetEpisode<episode||targetEpisode>last)return -1;
        return pack?1:2;
    }
    public static boolean sidecar(String candidate,String stem){
        if(candidate==null||stem==null||stem.isEmpty()||!candidate.startsWith(stem)||candidate.length()<=stem.length())return false;
        char c=candidate.charAt(stem.length());
        if(" ._-([【（".indexOf(c)<0)return false;
        String tail=candidate.substring(stem.length());
        return !tail.matches("^[ ._-]+[0-9]{1,4}(?:[ ._-].*)?$");
    }
    private static int fileScore(String name,Integer season,Integer episode){
        if(name==null||name.length()>550)return -1;
        SubEpisode p=parse(name,episode!=null);
        int match=p.match(season,episode);
        if(match<0)return -1;
        String file=name.toLowerCase(Locale.ROOT);
        return match*100+(CHINESE.matcher(file).find()?24:0)+(file.endsWith(".ass")?7:file.endsWith(".srt")?6:4);
    }
    private static IllegalArgumentException mismatch(){
        return new IllegalArgumentException("字幕包里没有匹配的集数，请选择其他版本");
    }
    // The original downloader still handles the selected URL, charset and storage.
    public static List<?> zip(List<?> entries,Integer season,Integer episode){
        if(entries.isEmpty()||episode==null)return entries;
        int best=-1;Object chosen=null;
        for(Object entry:entries){
            String name=(String)((Pair)entry).first;
            int score=fileScore(name,season,episode);
            if(score>best){chosen=entry;best=score;}
        }
        if(chosen==null)throw mismatch();
        return Collections.singletonList(chosen);
    }
    public static String detail(String raw,Integer season,Integer episode)throws JSONException{
        if(episode==null)return raw;
        JSONObject root=new JSONObject(raw);
        JSONArray subs=root.getJSONObject("sub").getJSONArray("subs");
        JSONObject item=subs.optJSONObject(0);
        if(item==null)return raw;
        JSONArray files=item.optJSONArray("filelist");
        if(files==null||files.length()==0)return raw;
        JSONObject chosen=null;int best=-1;
        for(int i=0;i<files.length();i++){
            JSONObject f=files.optJSONObject(i);
            if(f==null||f.optString("url","").isEmpty())continue;
            String name=f.optString("f","");
            if(!name.isEmpty()&&!TEXT.matcher(name).find())continue;
            int score=fileScore(name,season,episode);
            if(score>best){chosen=f;best=score;}
        }
        if(chosen==null&&item.optString("url","").isEmpty())throw mismatch();
        item.put("filelist",chosen==null?new JSONArray():new JSONArray().put(chosen));
        return root.toString();
    }
}
