package tv.orson;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Constant size summary of an existing directory listing. No disk or network IO. */
class SiblingHints {
    static final java.util.concurrent.atomic.AtomicInteger memoryRevision=new java.util.concurrent.atomic.AtomicInteger();
    static final Pattern SEASON_DIR=Pattern.compile("(?i)^(?:s(?:eason)?[ ._-]*[0-9]{1,2}|第 *[0-9一二三四五六七八九十两]{1,3} *季|特别篇|specials)$");
    private static final Pattern NAMED=Pattern.compile("(?i)^(.{2,90}?)[ ._\\-]*(?:S([0-9]{1,2})[ ._-]*E(?:P)?[ ._-]*([0-9]{1,3})|[ ._-]E(?:P)?[ ._-]*([0-9]{1,3})|第([0-9]{1,3})[集话話])(?=$|[ ._\\-\\[(【])");
    private static final Pattern NUMBER=Pattern.compile("(?i)^(?:s([0-9]{1,2})[ ._-]*e|ep?|第)?([0-9]{1,3})(?:[集话話])?(?=$|[ ._\\-(（【])");
    private static final Pattern BAD=Pattern.compile("[/@?#=:\\\\<>\\x00-\\x1f]|(?i:trailer|sample|花絮|预告|特典|幕后)");
    private static final Pattern SEP=Pattern.compile("[ ._\\-]+");
    int videos;
    private int first=-1;
    int numeric;
    String named,normalized;
    int season=-1;
    boolean mixed,other;
    void addVideo(String file) {
        int dot=file==null?-1:file.lastIndexOf('.');
        if(dot<1 || dot>400)return;
        String stem=file.substring(0,dot);
        if(BAD.matcher(stem).find())return;
        videos++;
        Matcher number=NUMBER.matcher(stem);
        if(number.find()){
            note(number.group(1),number.group(2));return;
        }
        Matcher match=NAMED.matcher(stem);
        if(!match.find()){other=true;return;}
        String name=match.group(1).trim();
        String norm=SEP.matcher(name).replaceAll("").toLowerCase(Locale.ROOT);
        if(norm.isEmpty()||norm.length()<2||Character.isDigit(norm.charAt(0))&&norm.matches("[0-9]+"))return;
        if(normalized!=null&&!normalized.equals(norm))mixed=true;
        normalized=norm; named=name;
        note(match.group(2),match.group(3)!=null?match.group(3):match.group(4)!=null?match.group(4):match.group(5));
    }
    private void note(String s,String n){
        if(s!=null){
            int sn=Integer.parseInt(s);
            if(season>=0&&sn!=season)mixed=true;
            season=sn;
        }
        int ep=Integer.parseInt(n);
        if(ep>0&&first!=ep){first=ep;numeric=Math.min(2,numeric+1);}
    }
    boolean consistent(){return numeric>=2&&!mixed&&!other;}
    String sharedName(){return consistent()?named:null;}
}
