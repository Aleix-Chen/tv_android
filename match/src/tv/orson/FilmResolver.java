package tv.orson;

import tv.repair.TitleHints;

import org.orson.tvplayer.data.metadata.ParsedMediaFilename;
import org.orson.tvplayer.data.metadata.TmdbApiClient;
import org.orson.tvplayer.data.metadata.TmdbTitle;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/** Used only when there is no explicit ID, stored TMDB match or manual choice. */
public final class FilmResolver {
    private static final int BUDGET = 5;
    private static final Pattern HAN = Pattern.compile("[\\u3400-\\u9fff]");
    private static final Pattern GENERIC = Pattern.compile(
        "(?:movi(?:e|es)|films?|videos?|main|feature|title|bdmv|stream|videots|iso|uhd|bluray|webdl|remux|nas|dvd|media|downloads?|sample|trailer|正片|视频|电影|影片|影视|电影合集|华语电影|华语|国产电影|中国电影|中文电影|外语电影|高清电影|经典电影|蓝光原盘|电影库|电影天堂|[48]k|[0-9]{3,4}[pi]|(?:part|cd|disc|disk|dvd|title|video|movie|avseq|vts|正片)[0-9]+|0[0-9]{1,5}|[0-9]{6,}|[a-f0-9]{20,})");
    private static final Pattern NUM = Pattern.compile("[0-9]+");
    private static final Pattern CN_NUM = Pattern.compile("[零〇一二三四五六七八九十两壹贰叁]+");
    private static final String CN="zh-CN";
    private static final class Input {
        final ArrayList<String> titles = new ArrayList<>();
        final Set<String> keys = new LinkedHashSet<>();
        Integer year;
        boolean strict;
        final List<String> alternatives=new ArrayList<>();
        final Set<String> translatedKeys=new LinkedHashSet<>();
        void translations(){
            for(String name:titles){
                for(String alias:FilmNames.aliases(name)){
                    String key=TitleHints.normalize(alias);
                    if(!key.isEmpty()&&!keys.contains(key)&&translatedKeys.add(key)) alternatives.add(alias);
                }
            }
        }
        void add(String name) {
            if (name == null || !FilmNames.safe(name)) return;
            String key=TitleHints.normalize(name);
            if (key.isEmpty() || GENERIC.matcher(key).matches() || !keys.add(key)) return;
            titles.add(name);
        }
    }
    private static final Pattern WEAK=Pattern.compile("(?i)^(?:[a-z0-9]{1,3}|[a-z0-9_-]{6,48}|正片|影片|电影)$");
    public static void duration(org.orson.tvplayer.data.local.MediaItemEntity item,ParsedMediaFilename media){
        media.durationHint=item.getDurationMs();
    }
    public static boolean needsHeader(ParsedMediaFilename media){
        if(media.isTvShow||media.tmdbId!=null||media.imdbId!=null&&!media.imdbId.isEmpty()||media.rawFileName==null)return false;
        String file=media.rawFileName;
        int end=file.lastIndexOf('.');
        if(end<1||end>90||!FilmNames.safe(file))return false;
        String stem=file.substring(0,end);
        if(!WEAK.matcher(stem).matches()&&!GENERIC.matcher(stem).matches())return false;
        if(stem.length()>3 && stem.matches("(?i)[a-z]+")&&!GENERIC.matcher(stem).matches())return false;
        Initials code=Initials.forName(file,media.year,media.lookupPath);
        if(code!=null&&(code.automatic()||LocalEvidence.disambiguate(code.titles,media.durationHint,code.year)!=null))return false;
        return !media.resolvedFolder && FolderLookup.read(file,media.lookupPath,-1)==null;
    }
    public static void acceptHeader(ParsedMediaFilename media,String title){
        if(!FilmNames.safe(title)||title.trim().isEmpty())return;
        List<String> names=TitleHints.variants(FilmNames.clean(title),"");
        if(names.isEmpty()||!FilmNames.safe(names.get(0))||GENERIC.matcher(names.get(0)).matches())return;
        Integer y=TitleHints.year(title);
        if(y!=null && media.year!=null&&!media.year.equals(y))return;
        Initials code=Initials.forName(media.rawFileName,media.year,media.lookupPath);
        if(code!=null&&code.titles.length>1){
            boolean agree=false;
            String k=TitleHints.normalize(names.get(0));
            for(String candidate:code.titles){
                if(k.equals(TitleHints.normalize(candidate)))agree=true;
                for(String alias:FilmNames.aliases(candidate))if(k.equals(TitleHints.normalize(alias)))agree=true;
            }
            if(!agree)return;
        }
        media.containerTitle=title;
    }
    private static Input input(ParsedMediaFilename media) {
        Input h=new Input();
        if(media.containerTitle!=null){
            h.strict=true;
            h.year=TitleHints.year(media.containerTitle);
            if(h.year==null)h.year=media.year;
            for(String v:TitleHints.variants(FilmNames.clean(media.containerTitle),""))h.add(v);
            h.translations();return h;
        }
        FolderLookup folderHint=FolderLookup.read(media.rawFileName,media.lookupPath,-1);
        if(!media.isTvShow && folderHint!=null && !folderHint.tv&&!media.ignoreFolder){
            h.year=folderHint.year;
            h.strict=folderHint.choices.length>0;
            if(folderHint.choices.length>1 && folderHint.choices.length<=5 && h.year!=null)
                for(String v:folderHint.choices)h.add(v);
            else h.add(folderHint.title);
            h.translations();
            return h;
        }
        Initials code=media.isTvShow?null:Initials.forName(media.rawFileName,media.year,media.lookupPath);
        if(code!=null && code.titles.length>1){
            LocalEvidence.Choice match=LocalEvidence.disambiguate(code.titles,media.durationHint,code.year);
            if(match!=null){
                h.year=match.year;h.strict=true;h.add(match.title);h.translations();return h;
            }
        }
        if(code!=null && code.automatic()){
            h.strict=true;
            h.year=code.year;
            for(String v:code.titles)h.add(v);
            h.translations();
            return h;
        }
        String raw=FilmNames.clean(media.rawFileName);
        if(!FilmNames.safe(raw))return h;
        List<String> parsed=TitleHints.variants(raw,"");
        String dir=media.ignoreFolder?"":FilmNames.parent(media.lookupPath);
        h.year=TitleHints.year(raw);
        if(h.year==null && media.year!=null){
            boolean embedded=false;
            for(String value:parsed)if(value.endsWith(media.year.toString()))embedded=true;
            if(!embedded)h.year=media.year;
        }
        String unnumbered=FilmNames.withoutNumber(raw);
        if(!unnumbered.equals(raw)&&FilmNames.han(unnumbered)){
            for(String v:TitleHints.variants(unnumbered,""))h.add(v);
        }
        for(String v:parsed)h.add(v);
        if(!dir.isEmpty()){
            Integer year=TitleHints.year(dir);
            List<String> folder=TitleHints.variants(dir,"");
            boolean related=false;
            for(String candidate:folder){
                String k=TitleHints.normalize(candidate);
                if(h.keys.contains(k))related=true;
                for(String alias:FilmNames.aliases(candidate))
                    if(h.keys.contains(TitleHints.normalize(alias)))related=true;
            }
            boolean generic=h.titles.isEmpty() || (h.titles.size()==1 &&
                    h.titles.get(0).matches("[0-9]{1,3}") && year!=null);
            if ((related||generic) && (year==null||h.year==null||h.year.equals(year))) {
                if (generic && !folder.isEmpty()) {
                    h.keys.clear();
                    h.titles.clear();
                }
                if (h.year==null) h.year=year;
                for(String candidate:folder)h.add(candidate);
            }
        }
        if(h.titles.isEmpty()||raw.equals(media.rawFileName))
            for(String v:TitleHints.variants("",media.cleanTitle))h.add(v);
        // Reject genuine short-code collisions on the backup services as well.
        if(code!=null && !code.automatic() && code.titles.length>1) {
            h.titles.clear();h.keys.clear();
        }
        h.translations();
        return h;
    }
    public static List<String> backupTitles(ParsedMediaFilename media) {
        // Existing secondary providers take the last localized alias.
        Input data=input(media);
        if(data.strict && data.titles.size()>1)return Collections.emptyList();
        ArrayList<String> result = data.titles;
        Collections.reverse(result);
        return result;
    }
    // Existing fallback clients select one term in their preferred writing system.
    // Supply one opposite-language alias; never add calls or broaden ambiguous codes.
    static List<String> localized(List<String> titles,String[] aliases){
        if(titles.size()!=1||aliases.length<2)return titles;
        String title=titles.get(0);
        boolean chinese=FilmNames.han(title);
        for(String alias:aliases){
            if(!FilmNames.safe(alias)||FilmNames.han(alias)==chinese||
               chinese&&!alias.matches(".*[A-Za-z].*"))continue;
            return Arrays.asList(title,alias);
        }
        return titles;
    }
    public static List<String> localizedBackup(ParsedMediaFilename media){
        List<String> names=backupTitles(media);
        return names.size()==1?localized(names,FilmNames.aliases(names.get(0))):names;
    }
    public static Integer backupYear(ParsedMediaFilename media) {
        return media.isTvShow ? media.year : input(media).year;
    }
    public static String backupKey(ParsedMediaFilename media) {
        Input h=input(media);
        return h.keys.toString()+"|"+h.year;
    }
    private static String numbers(Pattern pattern, String name) {
        java.util.regex.Matcher matcher=pattern.matcher(name);
        StringBuilder values=new StringBuilder();
        while(matcher.find()) values.append('/').append(matcher.group());
        return values.toString();
    }
    // One internal typo only for long titles, guarded by the exact release year.
    // Added/removed digits or a changed part number never count as a typo.
    private static boolean near(String a,String b) {
        if (a.length()<7 || a.length()!=b.length() || a.charAt(0)!=b.charAt(0) ||
            a.charAt(a.length()-1)!=b.charAt(b.length()-1)) return false;
        int cost=0;
        for (int i=0;i<a.length();i++) if (a.charAt(i)!=b.charAt(i) && ++cost>1) return false;
        return cost==1 && numbers(NUM,a).equals(numbers(NUM,b)) && numbers(CN_NUM,a).equals(numbers(CN_NUM,b));
    }
    private static final class Options {
        final Input input;
        final Map<Integer,TmdbTitle> items=new LinkedHashMap<>();
        final Map<Integer,Integer> scores=new HashMap<>();
        final Set<String> queries=new HashSet<>();
        Options(Input input) { this.input=input; }
        void add(TmdbTitle item) {
            if (item==null || item.id<=0) return;
            Integer year=item.getYear();
            boolean known=input.year!=null;
            boolean exactYear=known && input.year.equals(year);
            if (known && !exactYear && (input.strict || year==null || Math.abs(year-input.year)>1)) return;
            Set<String> aliases=new HashSet<>();
            aliases.add(TitleHints.normalize(item.title));
            aliases.add(TitleHints.normalize(item.originalTitle));
            aliases.remove("");
            int hits=0;
            boolean close=false;
            for (String key:input.keys) {
                if (aliases.contains(key)) hits++;
                else if (exactYear) for (String alias:aliases) if (near(key,alias)) close=true;
            }
            boolean translated=false;
            for(String alias:aliases)if(input.translatedKeys.contains(alias))translated=true;
            if (hits==0 && !translated && (!close||input.strict))return;
            if (hits==0 && translated && known && !exactYear)return;
            int score=hits==0 ? (translated?85:50) : (exactYear ? 100 : known ? 70 : 90) + (hits>1 ? 10 : 0);
            Integer old=scores.get(item.id);
            if (old==null || score>old) {
                scores.put(item.id,score);
                items.put(item.id,item);
            }
        }
        TmdbTitle best(int threshold) {
            int high=0; TmdbTitle choice=null;
            for (Map.Entry<Integer,Integer> e:scores.entrySet()) {
                int score=e.getValue();
                if (score>high) {high=score; choice=items.get(e.getKey());}
                else if (score==high) choice=null;
            }
            return high>=threshold ? choice : null;
        }
        TmdbTitle request(TmdbApiClient client,String token,String title,Integer year,String language) throws IOException {
            if(queries.size()>=BUDGET || !queries.add(title+"|"+year+"|"+language))return null;
            for (TmdbTitle item:client.searchLocalized("movie",title,year,token,language)) add(item);
            return best(90);
        }
    }
    public static TmdbTitle resolve(TmdbApiClient client,ParsedMediaFilename media,String token) throws IOException {
        return find(client,media,token,50);
    }
    static TmdbTitle suggest(TmdbApiClient client,ParsedMediaFilename media,String token)throws IOException{
        return find(client,media,token,85);
    }
    private static TmdbTitle find(TmdbApiClient client,ParsedMediaFilename media,String token,int minimum)throws IOException{
        Input h=input(media);
        if (h.titles.isEmpty()) return null;
        Options opts=new Options(h);
        String primary=h.titles.get(0);
        boolean conflict=h.strict && h.titles.size()>1;
        for(int i=0;i<Math.min(conflict ? BUDGET : 3,h.titles.size());i++){
            TmdbTitle hit=opts.request(client,token,h.titles.get(i),h.year,CN);
            if(hit!=null&&!conflict)return hit;
        }
        if(conflict)return opts.best(85);
        if(h.year!=null){
            TmdbTitle hit=opts.request(client,token,primary,null,CN);
            if(hit!=null)return hit;
        }
        // Do not turn a single low-confidence or tied match into a guess by
        // querying competing locales without any additional evidence.
        for(String alias:h.alternatives){
            TmdbTitle hit=opts.request(client,token,alias,h.year,CN);
            if(hit!=null)return hit;
            if(opts.best(85)!=null)return opts.best(85);
            if(opts.queries.size()>=3)break;
        }
        if(opts.scores.isEmpty() && HAN.matcher(primary).find()){
            for(String locale:new String[]{"zh-HK","zh-TW"}){
                TmdbTitle hit=opts.request(client,token,primary,null,locale);
                if(hit!=null)return hit;
            }
        }
        return opts.best(minimum);
    }
}
