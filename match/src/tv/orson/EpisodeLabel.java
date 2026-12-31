package tv.orson;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One merged file keeps one playback position. Show the full interval in episode tags. */
public final class EpisodeLabel {
    private static final Pattern PAIR=Pattern.compile("(?i)(?:^|S[0-9]{1,2}E|[ ._]E|第)([0-9]{1,3})(?:集)? *(?:-|~|至|到|–|—) *(?:EP?|第)?([0-9]{1,3})(?:集|话|話)?(?=$|[ ._\\-(])");
    private static final Pattern PART=Pattern.compile("(?:[0-9一二三四五六七八九十百零两〇]+(?:集|话|話|回)?)[ ._-]*[（(\\[【]([上中下])(?:集|篇|半集|部)?[）)\\]】](?=$|[ ._\\-])");
    static String part(String file){
        if(file==null||file.length()>400)return "";
        Matcher m=PART.matcher(file);
        return m.find()?"（"+m.group(1)+"）":"";
    }
    public static String format(String tag,String file,Integer ep){
        if(tag==null||file==null||ep==null||file.length()>400)return tag;
        Matcher m=PAIR.matcher(file);
        if(!m.find())return tag+part(file);
        int start=Integer.parseInt(m.group(1)),end=Integer.parseInt(m.group(2));
        if(start!=ep||start<1||end<=start||end-start>10)return tag;
        return tag+String.format(Locale.ROOT,"–E%02d",end);
    }
}
