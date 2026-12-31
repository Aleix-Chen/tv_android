package tv.orson;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;
import tv.repair.TitleHints;

/** Pre-clean common NAS and disc release labels before the existing filename parser.
 * Only a leaf name or explicitly selected single parent is accepted. */
final class FilmNames {
    private static Pattern rx(String pattern){return Pattern.compile(pattern,Pattern.CASE_INSENSITIVE);}
    private static final Pattern LEADING=rx("^(?:(?:第?[0-9]{1,3}[、)]|[0-9]{1,3}[. -]{2,}|[0-9]{1,3}[._-](?=[a-z一-鿿]))[ ._-]*)");
    private static final Pattern GROUP=rx("[\\[【(]([^\\]】)\\[【(]{1,110})[\\]】)]");
    private static final Pattern LABEL=rx("(?:[0-9.]+(?:GB|G|MB|分)|(?:豆瓣|IMDB)(?:评分)?[ .:：]*[0-9.]+|国粤双语|中字|中英双字|收藏版|修复版|高码率|加长版|原盘|内封字幕|特效字幕|压制组|蓝光|国语|粤语|双语|杜比|原声|简中|繁中|国配|无删减|[48]K|UHD|蓝光原盘|BDMV|HEVC|HDR10[+]?|HDR|DV|REMUX|[xh]26[45]|\\d{3,4}[pi]|BDRip|Blu[ ._-]?ray|WEB[ ._-]?(DL|Rip)|[a-zA-Z0-9.-]+\\.(?:com|cn|org|net|me|tv)|(?:[a-z0-9_-]+[ ._-])?(?:FRDS|CHD|CMCT|OurBits|MTeam|PTHome|HDS|WiKi|CTRLHD|PTer|HDBits))");
    private static final Pattern PREFIX=rx("^(?:(?:2160p|1080p|720p|UHD|[48]k|HDR10[+]?|HDR|蓝光|REMUX|BDRip|WEB[ ._-]?DL|Blu[ ._-]?Ray)[ ._-]+)+");
    private static final Pattern RELEASE=rx("[ ._-]+(?:CD[ ._-]?[1-9]|DISC[ ._-]?[1-9]|国粤双语|简繁中字|内封(?:中字|字幕)|收藏版|特别版|特效字幕|蓝光原盘|高码率|公映版|导剪版|4K修复|(?:THEATRICAL|UNRATED|REMASTERED|UNCENSORED|EXTENDED|PROPER|LIMITED|RERIP|HDR10[+]?|DOVI|ATMOS|TRUEHD|10BIT|8BIT|DVDRIP|BDRIP|FRDS|CHD|CMCT|HDS|OurBits|MTeam|HDBits|PTer))(?=[ ._+\\-]|$).*");
    private static final Pattern INLINE_YEAR=rx("^([一-鿿]{2,20})((?:19[2-9]|20[0-3])[0-9])(?=[ ._-]|$)");
    private static final Pattern LABEL_YEAR=rx("^[\\[【(]((?:19|20)[0-9]{2})年?(?:[ ._-]*(?:电影|新片|国产|中国|大陆|华语|中国香港|香港|美国|日本|韩国|英国|动作|喜剧|剧情|科幻|悬疑|犯罪|惊悚|爱情|冒险|动画|战争|高分|院线|大片|热映|/|、|,|\\+))*[\\]】)]");
    private static final Pattern HAS_HAN=rx("[一-鿿]");
    private static final Pattern UNSAFE=rx("[/@?#=\\\\\u0000-\u001f]");
    private static final Pattern TAG=rx("(?<![a-z0-9])(?:tmdb(?:[ ._-]?id)?[ ._:=/-]+[1-9][0-9]{0,8}|(?:imdb(?:[ ._-]?id)?[ ._:=/-]+)?tt[0-9]{7,10})(?![a-z0-9])");
    static String clean(String value) {
        if(value==null || value.length()>400 || value.contains("://"))return "";
        String s=Normalizer.normalize(value,Normalizer.Form.NFKC).trim();
        s=TAG.matcher(s).replaceAll(" ");
        Matcher m=GROUP.matcher(s);
        StringBuffer buf=new StringBuffer();
        while(m.find()){
            String group=m.group(1).trim();
            String replacement=LABEL.matcher(group).matches() ? " " : m.group();
            m.appendReplacement(buf,Matcher.quoteReplacement(replacement));
        }
        s=m.appendTail(buf).toString().trim();
        s=LABEL_YEAR.matcher(s).replaceFirst("$1 ");
        s=PREFIX.matcher(s).replaceFirst("");
        s=RELEASE.matcher(s).replaceFirst("");
        // An embedded year can be part of a registered title (e.g. 刺激1995).
        Matcher embedded=INLINE_YEAR.matcher(s);
        if(embedded.find() && aliases(embedded.group()).length==0)
            s=embedded.replaceFirst("$1 $2");
        return s.trim();
    }
    static String withoutNumber(String stem){
        if(stem==null)return "";
        String clean=LEADING.matcher(stem).replaceFirst("");
        if(clean.equals(stem) || clean.isEmpty() || clean.equalsIgnoreCase("mkv") ||
            clean.equalsIgnoreCase("mp4") || stem.startsWith("007"))return stem;
        return clean;
    }
    static boolean tagged(String name){return name!=null&&name.length()<1800&&TAG.matcher(name).find();}
    static boolean safe(String v){return v!=null&&v.length()<=140&&!UNSAFE.matcher(v).find();}
    static boolean han(String v){return HAS_HAN.matcher(v).find();}
    static String[] aliases(String value){
        return TitleIndex.lookup("t"+TitleHints.normalize(value));
    }
    static String parent(String path){
        if(path==null||path.length()>1600||path.contains("://")||path.contains("@")||path.contains("?")||path.contains("="))return "";
        String p=path.replace('\\','/');
        for(int i=0;i<4;i++){
            int end=p.lastIndexOf('/');
            if(end<1)break;
            p=p.substring(0,end);
            String dir=p.substring(p.lastIndexOf('/')+1);
            if(dir.equalsIgnoreCase("VIDEO_TS")||dir.equalsIgnoreCase("BDMV")||
               dir.equalsIgnoreCase("STREAM")||dir.matches("(?i)(?:CD|Disc|Disk)[ ._-]?[0-9]{1,2}"))continue;
            if(safe(dir))return clean(dir);
            break;
        }
        return "";
    }
}
