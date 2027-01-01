package tv.orson;

import org.orson.tvplayer.data.local.MediaItemEntity;
import tv.repair.TitleHints;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;

/** Construct once in each provider's IO worker. Only safe titles leave the device. */
final class SubTarget {
    private static final Pattern RELEASE=Pattern.compile("(?i)(?:^|[ ._\\[(-])(?:S\\d{1,2}(?:[ ._-]*E\\d+)?|(?:ep?|episode)\\s*\\d+|\\d{1,2}x\\d+|\\d{3,4}[pi]|web[ ._-]?(?:dl|rip)|blu[ ._-]?ray|x26[45]|h26[45]|hevc|hdtv|remux|hdr10?|xvid)(?=$|[ ._\\])-]).*|第[一二三四五六七八九十百零〇0-9]+[季集话話].*");
    private static final Pattern UNSAFE=Pattern.compile("(?i)(?:[\\\\/@?#=\\p{Cntrl}]|://|\\b(?:token|password|api[_-]?key)\\b|(?:\\d{1,3}\\.){3}\\d{1,3}|[a-z0-9]{28,})");
    private static final Pattern GENERIC=Pattern.compile("(?i)^(?:正片|剧集|电影|电视剧|全集|未命名|未知|视频|合集|下载|main|untitled|episode|movie|video|sample|season\\s*\\d+|\\d{1,3}|S\\d+E\\d+|E[P]?\\d+)$");
    private static final String[][] INTERNATIONAL={
        {"鬼怪","Goblin","孤单又灿烂的神：鬼怪","孤独又灿烂的神：鬼怪","孤单又灿烂的神","孤單又燦爛的神","孤單又燦爛的神：鬼怪","孤獨又燦爛的神：鬼怪","도깨비","Guardian The Lonely and Great God","Goblin The Lonely and Great God","The Lonely and Great God"},
        {"初恋 First Love","First Love","First Love 初恋","初戀 First Love","First Love 初戀"},
        {"黑暗荣耀","The Glory","더 글로리"},{"请回答1988","Reply 1988","Answer Me 1988","응답하라 1988"},
        {"来自星星的你","My Love from the Star","별에서 온 그대"},{"爱的迫降","Crash Landing on You","사랑의 불시착"},
        {"信号","Signal","시그널"},{"机智医生生活","Hospital Playlist","슬기로운 의사생활"},
        {"鱿鱼游戏","Squid Game","오징어 게임"},{"太阳的后裔","Descendants of the Sun","태양의 후예"},
        {"毕业","The Midnight Romance in Hagwon","졸업"},
        {"良医","The Good Doctor"},{"绝命毒师","Breaking Bad"},{"权力的游戏","Game of Thrones"},
        {"庆余年","Joy of Life"},{"漫长的季节","The Long Season"},{"哥布林杀手","Goblin Slayer","ゴブリンスレイヤー"}
    };
    private static final class ShowIndex {
        static final Map<String,String[]> names=new HashMap<>();
        static {
            for(String[] group:INTERNATIONAL)
                for(String alias:group)names.put(key(alias),group);
        }
    }
    final boolean tv,manual;
    final Integer season,episode,year;
    final String imdb,tmdb,hash,file;
    final LinkedHashMap<String,String> names=new LinkedHashMap<>();
    private String chinese="",latin="";
    static String key(String s){return s==null?"":TitleHints.normalize(s);}
    static String trim(String s){return s==null?"":s.trim();}
    static String clean(String text){
        String value=Normalizer.normalize(trim(text),Normalizer.Form.NFKC);
        if(value.length()>320||UNSAFE.matcher(value).find())return "";
        value=value.replaceFirst("(?i)\\.(?:mkv|mp4|avi|m2ts|mov|ts|webm|srt|ass|ssa|zip|vtt)$","");
        value=RELEASE.matcher(FilmNames.clean(value)).replaceFirst("");
        value=value.replaceFirst("(?<=.)[._ (\\[]+((?:19|20)\\d{2})[)\\]]?$","").replaceAll("[._]+"," ");
        return value.replaceAll("^[\\s\\-\\[【(]+|[\\s\\-\\]】)]+$","").replaceAll("\\s+"," ");
    }
    private void add(String text){
        String s=clean(text);
        if(s.length()>100||s.isEmpty()||GENERIC.matcher(s).matches()||names.size()>=24)return;
        String k=key(s);
        if(!k.isEmpty()&&!names.containsKey(k))names.put(k,s);
    }
    private void aliases(){
        for(String raw:new ArrayList<>(names.values())){
            String[] aliases=tv?TitleIndex.lookup("n"+key(raw)):FilmNames.aliases(raw);
            for(String alias:aliases)add(alias);
        }
        if(tv)for(String name:new ArrayList<>(names.keySet())){
            String[] group=ShowIndex.names.get(name);
            if(group==null)continue;
            for(String alias:group)add(alias);
            chinese=group[0];latin=group[1];break;
        }
    }
    static Integer first(Integer a,Integer b){return a!=null?a:b;}
    SubTarget(MediaItemEntity item,String query,String movieHash){
        file=trim(item.getFileName());
        String input=trim(query),title=trim(item.getTitle()),original=trim(item.getOriginalTitle());
        FolderLookup folder=FolderLookup.read(file,item.getRelativePath(),item.isTvShow()?1:0);
        SubEpisode parsed=SubEpisode.parse(file,item.isTvShow());
        Integer ep=first(item.getEpisode(),first(parsed.episode,folder==null?null:folder.episode));
        Integer sn=first(item.getSeason(),first(parsed.season,folder==null?null:folder.season));
        // Never turn a matched numeric film into an episode on the strength of its path.
        boolean film=!item.isTvShow()&&MatchQueue.known(item)&&item.getEpisode()==null;
        if(film){ep=null;sn=null;}
        boolean series=item.isTvShow()||ep!=null||sn!=null;
        boolean override=!input.isEmpty()&&!key(input).equals(key(title));
        manual=override;
        tv=series;
        season=sn;episode=ep;
        Integer y=first(item.getYear(),first(TitleHints.year(file),folder==null?null:folder.year));
        year=manual?TitleHints.year(input):y;
        String id=trim(item.getImdbId()).replaceFirst("(?i)^tt0*","");
        imdb=!manual&&id.matches("[1-9][0-9]{1,10}")?id:"";
        tmdb=!manual&&item.getTmdbId()!=null&&item.getTmdbId()>0?item.getTmdbId().toString():"";
        hash=!manual&&movieHash!=null&&movieHash.matches("(?i)[a-f0-9]{16}")?movieHash:"";
        if(manual){
            add(input);
        }else{
            if(!film&&folder!=null&&folder.choices.length<=1&&(title.isEmpty()||GENERIC.matcher(title).matches()||
                    key(title).equals(key(file))||key(title).equals(key(clean(file)))))add(folder.title);
            add(title);add(original);
            if(!film&&names.isEmpty()&&folder!=null&&folder.choices.length<=1)add(folder.title);
            if(names.isEmpty()||!MatchQueue.known(item)){
                String name=clean(file);
                if(!name.isEmpty())for(String alt:TitleHints.variants(name,""))add(alt);
            }
            if(tv){
                String[] expanded=FolderLookup.shows(clean(title));
                if(expanded.length==1)add(expanded[0]);
            }else if(!MatchQueue.known(item)){
                Initials hint=Initials.forName(file,year,item.getRelativePath());
                if(hint!=null&&hint.automatic()&&hint.titles.length==1)add(hint.titles[0]);
            }
        }
        aliases();
    }
    /** Prefer a Chinese alias on ASSRT, an international title on OpenSubtitles. */
    List<String> ordered(boolean assrt){
        LinkedHashSet<String> out=new LinkedHashSet<>();
        if(manual&&!names.isEmpty())out.add(names.values().iterator().next());
        if(!chinese.isEmpty())out.add(assrt?chinese:latin);
        for(String value:names.values())if(assrt?FilmNames.han(value):value.matches(".*[A-Za-z].*")){out.add(value);break;}
        if(!assrt&&!latin.isEmpty()){
            for(String alt:names.values())if(alt.length()>latin.length()&&alt.matches("[A-Za-z][A-Za-z ]{6,}")){out.add(alt);break;}
        }
        if(!chinese.isEmpty())out.add(assrt?latin:chinese);
        out.addAll(names.values());
        return new ArrayList<>(out);
    }
    List<String> assrtQueries(){
        List<String> titles=ordered(true);
        LinkedHashSet<String> terms=new LinkedHashSet<>();
        String code=episode==null?"":String.format(Locale.ROOT,season==null?" E%02d":" S%02dE%02d",
            season==null?episode:season,episode);
        if(!titles.isEmpty()){
            String first=titles.get(0);
            terms.add(first+code);
            if(titles.size()>1)terms.add(titles.get(1)+(Integer.valueOf(1).equals(season)&&episode!=null?
                String.format(Locale.ROOT," E%02d",episode):code));
            if(titles.size()==1&&Integer.valueOf(1).equals(season)&&episode!=null)
                terms.add(first+String.format(Locale.ROOT," E%02d",episode));
            if(!code.isEmpty())terms.add(first);
            for(String alt:titles)terms.add(alt);
        }
        return new ArrayList<>(terms);
    }
}
