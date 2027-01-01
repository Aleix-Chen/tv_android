package tv.orson;

import java.util.*;
import java.util.regex.*;
import org.orson.tvplayer.data.subtitle.*;
import static tv.orson.SubTarget.*;

/** Compare evidence before popularity. Do not let language or download counts undo a conflict. */
final class SubRank {
    static final class Hit {
        final OnlineSubtitleCandidate candidate;
        final int score;
        final boolean exact, chinese, uncertain;
        Hit(OnlineSubtitleCandidate c,int points,boolean exact,boolean chinese,boolean uncertain){
            candidate=c;score=points;this.exact=exact;this.chinese=chinese;this.uncertain=uncertain;
        }
    }
    static final class Row {
        boolean os,hash,trusted,machine;
        int downloads;
        long id;
        String title="",release="",file="",lang="",format="",type="",imdb="",tmdb="",parent="";
        Integer year,season,episode;
    }
    private static final Pattern YEAR=Pattern.compile("(?<!\\d)(19[2-9]\\d|20[0-3]\\d)(?!\\d)");
    private static final Pattern CHINESE=Pattern.compile("(?i)中文|简体|簡體|繁体|繁體|双语|雙語|中英|中字|简中|繁中|(?<![a-z])(?:ch[st]|zh|chi|zho|hans|hant|ze)(?![a-z])");
    private static final Pattern LATIN_PREFIX=Pattern.compile("(?i)^(?:the|tvn|netflix|韩剧|韓劇|美剧|日剧|韩剧tv|韩国|韓國|韩网|中英双语|简体中文|.{1,15}字幕[组組])$");
    private static final Pattern INFO=Pattern.compile("(?i)^(?:s\\d|e\\d|ep\\d|episode\\d|season\\d|\\d{1,2}x\\d|第|全|完结|[12]\\d{3}|[47]20p|480p|4k|web|blu|hdtv|uhd|remux|netflix|bdrip|h26|x26|hevc|dvd|webrip|chs|cht|zh|en(?:g)?(?:lish)?$|srt|ass|ssa|sub|zip|rar|ko[r]?\\b|中|简|繁|双语|韩|英|特效|蓝光|精校|高清|complete|pack|proper|extended|internal|final|repack|nf|amzn)");
    private static final Pattern RELEASE=Pattern.compile("(?i)(?:^|[^a-z0-9])(?:web[._ -]?(?:dl|rip)|blu[._ -]?ray|bdrip|hdtv|dvdrip|remux|1080p|2160p|720p|x26[45]|h26[45]|hevc|avc|netflix|amzn|nf|dsnp|hmax|viki|next|webrip)(?![a-z0-9])");
    private static final Pattern GROUP=Pattern.compile("(?i)-([a-z][a-z0-9]{1,16})(?=\\.(?:mkv|mp4|ass|srt|ssa|chs|cht|en|vtt)|$)");
    private final SubTarget target;
    private final Set<String> tags;
    private final String group;
    SubRank(SubTarget target){
        this.target=target;tags=releaseTags(target.file);
        Matcher m=GROUP.matcher(target.file);group=m.find()?m.group(1).toLowerCase(Locale.ROOT):"";
    }
    private static Set<String> releaseTags(String raw){
        Set<String> tags=new HashSet<>();
        Matcher m=RELEASE.matcher(raw);
        while(m.find())tags.add(key(m.group()));
        return tags;
    }
    private static boolean invalid(String expected,String actual){
        return !expected.isEmpty()&&!actual.isEmpty()&&!expected.equals(actual);
    }
    private static boolean same(String expected,String actual){
        return !expected.isEmpty()&&expected.equals(actual);
    }
    // Match a complete title span, not one word of a longer, unrelated release.
    private int title(String value){
        String normalized=key(value);
        if(normalized.isEmpty())return 0;
        int best=0;
        for(String wanted:target.names.keySet()){
            if(normalized.equals(wanted))return 100;
            if(wanted.isEmpty()||wanted.length()<2)continue;
            int at=normalized.indexOf(wanted);
            if(at<0)continue;
            String before=normalized.substring(0,at),after=normalized.substring(at+wanted.length());
            if(!before.isEmpty()&&!LATIN_PREFIX.matcher(before).matches()&&
               !(FilmNames.han(wanted)&&!FilmNames.han(before))&&!target.names.containsKey(before))continue;
            if(!after.isEmpty()&&!INFO.matcher(after).find()){
                for(String alias:target.names.keySet())
                    if(after.startsWith(alias)){after=after.substring(alias.length());break;}
            }
            if(!after.isEmpty()&&!INFO.matcher(after).find()&&!target.names.containsKey(after)){
                if(!after.matches("[0-9]{1,3}(?:chs|cht|zh|cn|en|eng|简体|繁体)?(?:srt|ass|ssa|mkv)?")||!target.tv)continue;
            }
            if(wanted.length()<3&&wanted.matches("[a-z0-9]+")&&!before.isEmpty())continue;
            best=Math.max(best,at==0?94:88);
        }
        return best;
    }
    private static Integer year(String raw,SubTarget target){
        Matcher m=YEAR.matcher(raw);
        while(m.find()){
            // A numeric movie name like 1917 or 2046 is not its release year.
            if(!target.names.containsKey(m.group(1)))return Integer.valueOf(m.group(1));
        }
        return null;
    }
    private static String shorter(String s){
        return s.replaceAll("[\\p{Cntrl}\\s]+"," ").trim();
    }
    private static String lang(String raw,boolean chinese){
        switch(raw.toLowerCase(Locale.ROOT)){
            case "zh":case "zh-cn":case "zh-hans":return "简体中文";
            case "zh-tw":case "zh-hant":return "繁体中文";
            case "ze":return "中英双语";
            case "en":return "英语";
            case "":return chinese?"中文":"语言未标明";
            default:return raw.length()>24?raw.substring(0,24):raw;
        }
    }
    Hit score(Row row){
        if(row.id<=0||row.file.length()>500||row.title.length()>500||row.release.length()>500||row.parent.length()>500)return null;
        if(target.tv?"movie".equalsIgnoreCase(row.type):"episode".equalsIgnoreCase(row.type))return null;
        if(invalid(target.imdb,row.imdb)||invalid(target.tmdb,row.tmdb))return null;
        boolean id=same(target.imdb,row.imdb)||same(target.tmdb,row.tmdb);
        boolean hash=row.hash&&!target.hash.isEmpty();
        if(row.season!=null&&target.season!=null&&!row.season.equals(target.season))return null;
        if(row.episode!=null&&target.episode!=null&&!row.episode.equals(target.episode))return null;
        if(!target.tv&&(row.season!=null||row.episode!=null))return null;
        int ep=target.episode!=null&&target.episode.equals(row.episode)?2:0;
        int name=0; boolean pack=false;
        Integer y=row.year;
        for(String field:new String[]{row.parent,row.title,row.release,row.file}){
            if(field.isEmpty())continue;
            SubEpisode coords=SubEpisode.parse(field,target.episode!=null&&!target.names.containsKey(key(field)));
            if(!target.tv&&(coords.season!=null||coords.episode!=null))return null;
            int match=coords.match(target.season,target.episode);
            if(match<0)return null;
            ep=Math.max(ep,match);
            if(coords.pack||coords.season!=null&&coords.episode==null)pack=true;
            name=Math.max(name,title(field));
            if(y==null)y=year(field,target);
        }
        if(!id&&!hash&&name==0)return null;
        // When a provider reports a parent title, it is stronger than the episode title.
        if(!row.parent.isEmpty()&&title(row.parent)==0&&!id&&!hash)return null;
        int gap=y==null||target.year==null?0:Math.abs(y-target.year);
        if(!id&&!hash&&gap>1&&(!target.tv||target.season==null||target.season<=1))return null;
        String joint=shorter(row.title+" "+row.release+" "+row.file);
        boolean chinese=CHINESE.matcher(row.lang+" "+joint).find();
        boolean uncertain=target.episode!=null&&ep<2&&!pack&&!hash;
        if(uncertain&&ep==0&&row.os&&!id)return null;
        int score=(hash?1200:0)+(id?120:0)+name+(target.tv?(ep==2?380:pack?180:0):0);
        if(y!=null&&target.year!=null)score+=gap==0?66:gap==1?5:0;
        int shared=0;
        for(String t:releaseTags(joint))if(tags.contains(t))shared++;
        boolean team=!group.isEmpty()&&joint.toLowerCase(Locale.ROOT).contains("-"+group);
        score+=Math.min(48,shared*12)+(team?45:0)+(chinese?105:0)+(row.trusted?8:0)-(row.machine?35:0);
        score+=Math.min(12,(int)Math.log1p(Math.max(0,row.downloads)));
        String title=shorter(row.title.isEmpty()?row.release.isEmpty()?row.file:row.release:row.title);
        if(title.isEmpty())title=row.parent;
        if(title.isEmpty())return null;
        String reason=hash?"":ep==2?"同集":pack?"整季/合集":uncertain?"集号待核对":id?"编号相符":
                y!=null&&target.year!=null&&gap==0?"片名及年份":"片名相符";
        if(!hash&&(team||shared>=2))reason+=" · 同版线索";
        String label=lang(row.lang,chinese)+(reason.isEmpty()?"":" · "+reason);
        String fmt=row.format.toUpperCase(Locale.ROOT);
        if(fmt.isEmpty()||fmt.length()>18){
            int dot=row.file.lastIndexOf('.');
            fmt=dot>=0&&dot>row.file.length()-7?row.file.substring(dot+1).toUpperCase(Locale.ROOT):row.os?"SRT":"ASS/SRT";
        }
        String token=Long.toString(row.id);
        String hint=row.file.isEmpty()?token+(row.os?".srt":".zip"):row.file;
        if(row.os&&!hint.matches("(?i).*\\.(?:srt|ass|ssa|vtt|smi|zip)$"))hint+=".srt";
        OnlineSubtitleCandidate c=new OnlineSubtitleCandidate((row.os?"os_":"assrt_")+token,
            row.os?SubtitleSourceProvider.OPENSUBTITLES:SubtitleSourceProvider.ASSRT,
            title,label,fmt,Math.max(0,row.downloads),hash,token,hint);
        return new Hit(c,score,hash||ep==2||target.episode==null,chinese,uncertain);
    }
}
