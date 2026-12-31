package tv.repair;

import java.lang.reflect.Method;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Filename hints for title search only. Source paths and technical badges are never changed. */
public final class TitleHints {
    private TitleHints() {}

    private static Pattern re(String expr) { return Pattern.compile(expr, Pattern.CASE_INSENSITIVE); }
    private static final Pattern EXT = re("\\.(?:mkv|mp4|m4v|mov|m2ts|ts|avi|wmv|iso|strm|rmvb?|webm|mpg|mpeg|flv|vob|3gp|asf|mxf)$");
    private static final Pattern HAN = re("[\\u3400-\\u9fff]");
    private static final Pattern PUNCT = re("[^\\p{L}\\p{N}]+");
    private static final Pattern SPACES = re("[\\s\\p{Z}]+");
    private static final Pattern EDGES = re("^[\\s,:;~+_·|.\\-]+|[\\s,:;~+_·|.\\-]+$");
    private static final Pattern DOTS = re("(?<![0-9])[._]+|[._]+(?![0-9])|_+");
    private static final Pattern ID = re("(?<![a-z0-9])(?:(?:tmdb|douban)(?:id)?[ :=_-]+[0-9]{1,10}|(?:imdb(?:id)?[ :=_-]+)?tt[0-9]{7,10})(?![a-z0-9])");
    private static final Pattern SITE = re("(?:www\\.)?[a-z0-9-]+(?:\\.[a-z0-9-]+){0,2}\\.(?:com|net|org|cn|cc|tv|xyz|top|me|co|vip)(?![a-z])");
    private static final Pattern BRACKET = re("[\\[【《「『(\\{]([^\\[\\]【】《》「」『』()\\{\\}]{1,160})[\\]】》」』)\\}]");
    private static final Pattern LABEL = re("(?:电影天堂|電影天堂|阳光电影|阳光影视|飘花电影|飄花電影|电影港|電影港|高清电影|高清影视|字幕组|字幕組|影视之家|豆瓣高分|豆瓣评分|经典电影|BT之家|猪猪影视|蓝光网|迅雷下载|资源发布|下载地址|公众号|DYTT|YTS\\.|rarbg|mteam|ubits|hdsweb)");
    private static final Pattern GROUP = re("(?:中国(?:大陆|香港|台湾)?|大陆|香港|台湾|港片|喜剧|剧情|动作|科幻|悬疑|动画|犯罪|武侠|爱情|恐怖|电影|国产|国产电影|电视剧|蓝光|高清|超清|国漫|中字|华语|HD|BD|SD|4K|8K|UHD|CHN|CHS|CHT|ENG|HKG|国语|粤语|简中|繁中|双语|[0-9.]+[GM]B?)(?:[/+ ,.-](?:动作|犯罪|悬疑|喜剧|家庭|科幻|剧情|奇幻|爱情|冒险|战争|中国香港|香港))*");
    private static final Pattern TECH = re("(?<![a-z0-9])(?:[48]k|[0-9]{3,4}[pi]|(?:1280|1920|3840|4096)x[0-9]+|uhd|hd(?:tv|rip|ts|tc)?|bd(?:rip|remux|[0-9]{2,4}p?)?|dvd(?:rip)?|br(?:rip)?|blu[. _-]?ray|remux|web[. _-]?(?:dl|rip)|dv|dovi|hdr(?:10\\+?)?|sdr|dolby[. _-]?vision|hevc|avc|av1|[hx][. -]?26[45]|truehd|atmos|dts|e?ac3|aac|ddp?[0-9]|imax|extended|directors?[. _-]?cut|proper|repack|uncut|[0-9.]+[mg]b)(?![a-z])");
    private static final Pattern EXTRA = re("(?:国语|國語|粤语|粵語|国粤|國粵|粤国|双语|雙語|普通话|双音轨|多音轨|中英双|中英字|简繁|简体中|繁体中|内封|内嵌|外挂字幕|中字|中文字幕|无水印|无删减|未删减|导演剪辑版|加长版|完整版|修复版|蓝光(?:原盘|版)|高清版|超清版|杜比视界|国配|公映版)");
    private static final Pattern EPISODE = re("(?:第[ 0-9一二三四五六七八九十百零两]+[季集话話]|(?<![a-z0-9])(?:s[0-9]{1,2}[. _-]*)?ep?[. _-]?[0-9]{1,4}(?![0-9a-z])|(?<![a-z0-9])(?:season[ _-]*|s)[0-9]{1,2}(?![a-z0-9]))");
    private static final Pattern YEAR = re("(?<![0-9a-z])(?:18[89]|19[0-9]|20[0-3])[0-9](?![0-9a-z])");
    private static final Pattern ALIASES = re("\\s+(?:a[. ]?k[. ]?a\\.?|又名|别名)\\s+|[|／/]+");
    private static final Pattern CN_FIRST = re("^(.+[\\u3400-\\u9fff][0-9]*|[\\u3400-\\u9fff][0-9]*)[ ._-]+([a-z][a-z0-9 .'&,:!?+-]+)$");
    private static final Pattern EN_FIRST = re("^([a-z0-9][a-z0-9 .'&,:!?+-]+?)[ ._-]+([\\u3400-\\u9fff].*)$");
    private static final Pattern SEQUEL = re("(?:ii|iii|iv|vi|vii|viii|ix|xi|xii|part[ ._-]*[0-9ivx]+)");
    private static String fold(String s) {
        return s==null ? "" : Normalizer.normalize(s, Normalizer.Form.NFKC).replace("\u200b","").replace("\ufeff","").trim();
    }

    // The public Android ICU transliterator is available starting at API 29.
    // API 24-28 and devices without this conversion table retain the original title.
    private static class HanConverter {
        private static Object converter;
        private static Method convert;
        static {
            try {
                Class<?> type = Class.forName("android.icu.text.Transliterator");
                converter = type.getMethod("getInstance", String.class).invoke(null, "Traditional-Simplified");
                convert = type.getMethod("transliterate", String.class);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                convert = null;
            }
        }
        static synchronized String simplified(String text) {
            if (convert != null) {
                try {
                    // ICU also folds a few already-simplified names to nonstandard variants.
                    // Keep the established Chinese spelling of the Ne Zha franchise.
                    return ((String) convert.invoke(converter, text)).replace("哪咤", "哪吒");
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    convert = null;
                }
            }
            return text;
        }
    }
    private static String simplify(String name) {
        return HAN.matcher(name).find() ? HanConverter.simplified(name) : name;
    }
    private static String key(String name) {
        return PUNCT.matcher(name.toLowerCase(Locale.ROOT)).replaceAll("");
    }
    public static String normalize(String title) {
        return key(simplify(fold(title)));
    }
    private static String trim(String text) {
        return EDGES.matcher(SPACES.matcher(text).replaceAll(" ")).replaceAll("");
    }
    private static String clean(String raw) {
        String name = fold(raw);
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = EXT.matcher(name).replaceFirst("");
        name = ID.matcher(name).replaceAll(" ");
        Matcher groups = BRACKET.matcher(name);
        StringBuffer out = new StringBuffer();
        while (groups.find()) {
            String piece = trim(groups.group(1));
            boolean skip = LABEL.matcher(piece).find() || SITE.matcher(piece).find() || GROUP.matcher(piece).matches()
                    || TECH.matcher(piece).lookingAt() || EXTRA.matcher(piece).lookingAt();
            groups.appendReplacement(out, skip ? " " : Matcher.quoteReplacement(" " + piece + " "));
        }
        groups.appendTail(out);
        name = SITE.matcher(out).replaceAll(" ");
        name = LABEL.matcher(name).replaceAll(" ");
        name = trim(name);
        for (Pattern marker : new Pattern[]{EPISODE, TECH, EXTRA}) {
            Matcher m = marker.matcher(name);
            if (m.find()) {
                if (m.start()>0 || marker==EPISODE) name = trim(name.substring(0,m.start()));
                else name = trim(name.substring(m.end()));
            }
        }
        return name;
    }

    // Prefer the final release year, while keeping 1917, 2012, 2046 and 唐探1900 intact as titles.
    private static int yearPosition(String name) {
        int pos = -1;
        Matcher dates=YEAR.matcher(name);
        while (dates.find()) {
            int a = dates.start(), b = dates.end();
            if (a==0 && b==name.length()) continue;
            if (a>0 && Character.isLetterOrDigit(name.charAt(a-1))) {
                // Some Chinese releases omit the delimiter immediately before a contemporary year.
                // Keep older years embedded in titles (唐探1900) and years within longer phrases.
                if (a<2 || !name.startsWith("20",a) || b!=name.length()) continue;
            }
            if (b<name.length() && Character.isLetterOrDigit(name.charAt(b)) && name.charAt(b)!='年') continue;
            if (a==0 && b<name.length() && name.charAt(b)==':') continue;
            pos = a;
        }
        return pos;
    }
    public static Integer year(String raw) {
        String text = clean(raw);
        int index = yearPosition(text);
        return index<0 ? null : Integer.valueOf(text.substring(index,index+4));
    }
    private static void add(Map<String,String> out, String candidate) {
        String s=trim(DOTS.matcher(candidate).replaceAll(" "));
        String id=key(s);
        if (!id.isEmpty() && !out.containsKey(id)) out.put(id,s);
    }
    private static void addPart(Map<String,String> out, String piece) {
        String s=trim(piece);
        Matcher cn = CN_FIRST.matcher(s), en = EN_FIRST.matcher(s);
        if (cn.matches() && !SEQUEL.matcher(cn.group(2)).matches()) {
            add(out,cn.group(1));
            add(out,cn.group(2));
        } else if (en.matches()) {
            add(out,en.group(2));
            add(out,en.group(1));
        } else {
            add(out,s);
        }
    }
    private static void split(Map<String,String> out, String name) {
        int index=yearPosition(name);
        if (index>=0) {
            String first=trim(name.substring(0,index));
            String rest=trim(name.substring(index+4).replaceFirst("^年",""));
            name = first.isEmpty() ? rest : first;
            if (!first.isEmpty() && !rest.isEmpty() && HAN.matcher(rest).find()!=HAN.matcher(first).find())
                name=first+" "+rest;
        }
        for(String alias:ALIASES.split(DOTS.matcher(name).replaceAll(" "))) addPart(out,alias);
    }
    public static List<String> variants(String raw, String parsed) {
        Map<String,String> names=new LinkedHashMap<>();
        String original=clean(raw);
        split(names,original);
        String fallback=clean(parsed);
        if (!fallback.isEmpty() && !key(fallback).equals(key(original))) {
            // A numeric episode name carries less evidence than the series inferred by parsePath.
            if (original.matches("[0-9]{1,3}") && !fallback.matches("[0-9]+")) names.clear();
            split(names,fallback);
        }
        Map<String,String> ordered=new LinkedHashMap<>();
        for(String candidate:names.values()) {
            add(ordered,simplify(candidate));
            add(ordered,candidate);
        }
        return new ArrayList<>(ordered.values());
    }
}
