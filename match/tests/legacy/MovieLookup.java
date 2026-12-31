package tv.repair;

import org.orson.tvplayer.data.metadata.ParsedMediaFilename;
import org.orson.tvplayer.data.metadata.TmdbApiClient;
import org.orson.tvplayer.data.metadata.TmdbTitle;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/** Used only when there is no explicit ID, stored TMDB match or manual choice. */
public final class MovieLookup {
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
        void add(String name) {
            if (name == null || name.length()>140 || unsafe(name)) return;
            String key=TitleHints.normalize(name);
            if (key.isEmpty() || GENERIC.matcher(key).matches() || !keys.add(key)) return;
            titles.add(name);
        }
    }
    private static boolean unsafe(String s) {
        return s.indexOf('@')>=0 || s.indexOf('?')>=0 || s.indexOf('/')>=0 ||
               s.indexOf('\\')>=0 || s.indexOf('=')>=0 || s.indexOf('#')>=0;
    }
    // A folder may be useful when the basename is just 00001.m2ts, CD1, etc.
    // Never send a path or an arbitrary unmatched library/share label to a provider.
    private static String parent(String path) {
        if (path==null || path.contains("://") || path.contains("@") || path.contains("?")) return "";
        String s=path.replace('\\','/');
        for (int i=0;i<3;i++) {
            int slash=s.lastIndexOf('/');
            if (slash<=0) break;
            s=s.substring(0,slash);
            String p=s.substring(s.lastIndexOf('/')+1);
            if (p.equalsIgnoreCase("STREAM") || p.equalsIgnoreCase("BDMV") ||
                p.equalsIgnoreCase("VIDEO_TS")) continue;
            if (!unsafe(p) && p.length()<=200) return p;
            break;
        }
        return "";
    }
    private static Input input(ParsedMediaFilename media) {
        Input h=new Input();
        String raw=media.rawFileName;
        for (String v:TitleHints.variants(raw, media.cleanTitle)) h.add(v);
        h.year=TitleHints.year(raw);
        if (h.year==null && media.year!=null && !h.keys.contains(media.year.toString())) h.year=media.year;
        String dir=parent(media.lookupPath);
        if (!dir.isEmpty()) {
            Integer year=TitleHints.year(dir);
            List<String> folder=TitleHints.variants(dir,"");
            boolean related=false;
            for (String candidate:folder) {
                if (h.keys.contains(TitleHints.normalize(candidate))) related=true;
            }
            boolean generic=h.titles.isEmpty() || (h.titles.size()==1 &&
                    h.titles.get(0).matches("[0-9]{1,3}") && year!=null);
            if (related || generic) {
                if (generic && !folder.isEmpty()) {
                    h.keys.clear();
                    h.titles.clear();
                }
                if (h.year==null) h.year=year;
                for (String candidate:folder) h.add(candidate);
            }
        }
        return h;
    }
    public static List<String> backupTitles(ParsedMediaFilename media) {
        // Existing secondary providers take the last localized alias.
        ArrayList<String> result = input(media).titles;
        Collections.reverse(result);
        return result;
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
        int requests;
        Options(Input input) { this.input=input; }
        void add(TmdbTitle item) {
            if (item==null || item.id<=0) return;
            Integer year=item.getYear();
            boolean known=input.year!=null;
            boolean exactYear=known && input.year.equals(year);
            if (known && !exactYear && (year==null || Math.abs(year-input.year)>1)) return;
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
            if (hits==0 && !close) return;
            int score=hits==0 ? 50 : (exactYear ? 100 : known ? 70 : 90) + (hits>1 ? 10 : 0);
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
            if (requests>=BUDGET) return null;
            requests++;
            for (TmdbTitle item:client.searchLocalized("movie",title,year,token,language)) add(item);
            return best(90);
        }
    }
    public static TmdbTitle resolve(TmdbApiClient client,ParsedMediaFilename media,String token) throws IOException {
        Input h=input(media);
        if (h.titles.isEmpty()) return null;
        Options opts=new Options(h);
        String primary=h.titles.get(0);
        // Start with the precise query. Never reject a unique alternate release date solely
        // because the year-filtered endpoint returned unrelated hits.
        int count=Math.min(3,h.titles.size());
        for (int i=0;i<count;i++) {
            TmdbTitle hit=opts.request(client,token,h.titles.get(i),h.year,CN);
            if (hit!=null) return hit;
        }
        if (h.year!=null) {
            TmdbTitle hit=opts.request(client,token,primary,null,CN);
            if (hit!=null) return hit;
        }
        if (opts.scores.isEmpty() && HAN.matcher(primary).find()) {
            for (String locale:new String[]{"zh-HK","zh-TW"}) {
                TmdbTitle hit=opts.request(client,token,primary,null,locale);
                if (hit!=null) return hit;
            }
        }
        return opts.best(50);
    }
}
