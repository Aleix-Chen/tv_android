package tv.orson;

import org.orson.tvplayer.data.metadata.*;
import tv.repair.TitleHints;
import java.util.*;
import java.util.regex.*;
import java.text.Normalizer;

/** Local path context only. Never infer a name from a server address, share URL or library root. */
public final class FolderLookup {
    private static Pattern rx(String s){return Pattern.compile(s,Pattern.CASE_INSENSITIVE);}
    private static final String N="[零〇一二两三四五六七八九十百0-9]";
    private static final Pattern SEASON=rx("(?:^|[ ._\\-\\[(【]|(?<=[一-鿿]))(?:season[ ._-]*|s[ ._-]*|第[ ]*)("+N+"{1,3})[ ]*(?:季|部)?(?=[ ._\\-\\])】]|$)");
    private static final Pattern CN_SEASON=rx("第 *("+N+"{1,3}) *(?:季|部)");
    private static final Pattern EP=rx("^(?:(?:S|Season[ ._-]*)([0-9]{1,2})[ ._-]*E(?:P)?|([0-9]{1,2})x|第("+N+"{1,3})季第?|Episode|EP?|第)?[ ._-]*("+N+"{1,4})(?:集|话|話|回)?(?=$|[至到~～–— ._+\\-\\]】()])");
    private static final Pattern NUM=rx("^[0-9]{1,3}$");
    private static final Pattern GENERIC=rx("^(?:videos?|movies?|series|tv|tvshows?|shows?|films?|dramas?|anime|nas|share|public|downloads?|media|library|home|影视|合集|电影|剧集|电视剧|连续剧|电视|电影库|媒体库|电影合集|华语电影|国产电影|欧美电影|高清电影|高清|国剧|美剧|日剧|英剧|港剧|韩剧|国产剧|动漫|纪录片|动画|剧集库|华语|国产|经典|资源|下载|新建文件夹|视频|家庭录像|我的视频|私人资料|私密资料|账户资料|用户资料|个人资料|资料|[48]k|1080p|[0-9]{1,3})$");
    private static final Pattern TV=rx("^(?:tv|tvshows?|series|shows?|dramas?|anime|剧集|电视剧|连续剧|电视|国剧|美剧|日剧|英剧|港剧|韩剧|国产剧|动漫|动画|剧集库|国产电视剧)$");
    private static final Pattern MOVIE=rx("^(?:movies?|films?|电影|影片|电影库|电影合集|华语电影|国产电影|欧美电影|高清电影|蓝光电影)$");
    private static final Pattern DISC=rx("^(?:BDMV|STREAM|VIDEO_TS|(?:cd|dis[ck])[ ._-]*[0-9]+)$");
    private static final Pattern FILLER=rx("^(?:[48]k|2160p|1080[pi]|720p|WEB[ ._-]?DL|bluray|正片|全集|全[0-9]{1,3}集|[0-9]{1,3}集全|高清版|完结|国语版|国语|4K版|国语中字|简中|中字|[0-9]{1,3}[-~到至][0-9]{1,3}集?)$");
    private static final Pattern SKIP=rx("^(?:extras?|bonus|samples?|trailers?|behind the scenes|featurettes?|预告片?|花絮|幕后|片段|字幕|特典)$");
    private static final Pattern PART=rx("^(?:0[0-9]{3,5}|[0-9]{6,}|[0-9a-f]{12,}|(?:part|cd|disc|disk|dvd|title|video|movie|avseq|vts|正片)[0-9]*|正片|电影|影片|主片|视频|main|feature|bdmv|stream|videots|高清|index|file|untitled|[48]k|1080p|2160p)$");
    private static final Pattern COUNT=rx("(?:全[ ]*[0-9]{1,3}[ ]*[集话]|[0-9]{1,3}集全|全集|完结版?|共[0-9]{1,3}集|更新至第?[0-9]{1,3}集|全季|全[0-9]+季|[0-9]{1,3}[-~至][0-9]{1,3}集)");
    private static final Pattern EXTRA=rx("(?:预告|花絮|片花|幕后|样片|(?<![a-z])(?:sample|trailer|extras?)(?![a-z]))");
    private static final Pattern END=rx("[ ._-]+(?:[48]k|hd|hdr|1080[pi]|720p|2160p|uhd|remux|bluray|web[- ._]?dl|x26[45]|hevc|简体|国粤|国语|中字|双语|收藏版|共[0-9]+集|全集|完结).*");
    private static final Pattern START=rx("^(?:\\[(?:[a-z0-9-]{2,22}|[一-鿿]{1,9}字幕组)\\][ ._-]*)?(?=[sEe第0-9])");
    // Android's ICU requires both braces to be escaped, even outside a quantifier.
    private static final Pattern EMPTY_GROUPS=rx("\\( *\\)|\\[ *\\]|【 *】|\\{ *\\}");
    private static final Pattern GROUP=rx("[【\\[(]([^【】\\[\\]()]{1,90})[】\\])]");
    private static final Pattern ID=rx("(?<![a-z0-9])(?:tmdb(?:[ ._-]?id)?[ ._:=：-]+([1-9][0-9]{0,8})|(?:imdb(?:[ ._-]?id)?[ ._:=：-]+)?(tt[0-9]{7,10}))(?![a-z0-9])");
    private static final Pattern YEAR=rx("^(.*?)(?:[ ._-]?[(\\[]((?:19|20)[0-9]{2})[)\\]])$");
    private static final Pattern SUFFIX=rx("^([a-z][a-z0-9]{1,45})((?:19[2-9]|20[0-3])[0-9])$");
    private static final Pattern CODE=rx("[a-z][a-z0-9]{1,47}");
    private static final Pattern TRIM=rx("^[ ._\\-【】\\[\\](){}]+|[ ._\\-【】\\[\\](){}]+$");
    private static final Pattern OPAQUE=rx("^(?:[a-z]|[a-z0-9]{6,}[-_][a-z0-9_-]{5,}|[a-z]{2,12}[-_]?[0-9]{5,}|[a-z0-9]{20,})$");
    private static final Pattern NUMTITLE=rx("(?:[0-9]{4}|24小时)");
    private static final Pattern LAYER=rx("^(?:上部|中部|下部|上半部|下半部|上篇|下篇|国语中字|简繁中字|简体中文|繁体中文|国语配音|粤语|双语|原声|完整[版集]|蓝光原盘|修复版|[48]K(?:[ ._-]*(?:HDR10[+]?|HDR|DV|杜比视界|UHD|REMUX))*|(?:2160|1080|720)[pi]([ ._-]+(?:HDR|WEB[ ._-]?DL|HEVC|REMUX))*)$");
    private static final Pattern RANGE=rx("^[ ]*(?:-|~|～|至|到|–|—)[ ]*(?:E(?:P)?|第)?([0-9]{1,3})(?:集|话|話)?(?=$|[ ._\\-(])");
    private static final Pattern TRACK=rx("^(?:chs|cht|chi|zh|zh[._-]?(?:CN|TW|HK|Hans|Hant)|eng|en|国语|粤语|简中|繁中|双语|中字|中英双字)(?:[ ._-]+.*)?$");
    private static final Pattern OPAQUE_SHORT=rx("^(?=[a-z0-9]{6,18}$)(?=.*[a-z])(?=.*[0-9])[a-z0-9]+$");
    private static final Pattern TITLE_SUFFIX=rx("^(?:[ ._\\-]+|[(])[^/@?#=]{1,95}$");
    private static final Pattern RELEASE_YEAR=rx("(?<![0-9])(?:19|20)[0-9]{2}(?![0-9])");
    final String title;
    final Integer year,season,episode,id,lastEpisode;
    final boolean fromSibling;
    final String imdb;
    final boolean tv;
    final String[] choices;
    FolderLookup(String name,Integer y,Integer s,Integer e,Integer tm,String im,String[] choices,Integer last,boolean fromSibling){
        lastEpisode=last;this.fromSibling=fromSibling;
        this.title=name;year=y;season=s;episode=e;id=tm;imdb=im;tv=e!=null;this.choices=choices;
    }
    private static String fold(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).trim();}
    private static String trim(String s){return TRIM.matcher(s).replaceAll("").trim();}
    private static int number(String s){
        if(s==null||s.isEmpty())return -1;
        int n=0,unit=0;
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            if(c=='百'||c=='十'){n+=(unit==0?1:unit)*(c=='百'?100:10);unit=0;}
            else{
                int k=Character.digit(c,10);
                if(k<0)k="零一二三四五六七八九".indexOf(c=='〇'?'零':c=='两'?'二':c);
                if(k<0)return -1;
                unit=unit*10+k;
            }
        }
        return n+unit;
    }
    static String[] shows(String title){
        String k=TitleHints.normalize(title);
        return LocalEvidence.expand("s",k);
    }
    private static String shortKey(String value){return value.replaceAll("[ ._-]","").toLowerCase(Locale.ROOT);}
    private static String folderStem(String dir){
        String name=COUNT.matcher(dir).replaceAll(" ");
        name=ID.matcher(name).replaceAll(" ");
        name=SEASON.matcher(name).replaceAll(" ");
        name=CN_SEASON.matcher(name).replaceAll(" ");
        name=END.matcher(name).replaceFirst("");
        name=FilmNames.clean(name.trim());
        Matcher m=GROUP.matcher(name);
        StringBuffer b=new StringBuffer();
        while(m.find()){
            String t=m.group(1).trim();
            m.appendReplacement(b,FILLER.matcher(t).matches()?" ":Matcher.quoteReplacement(m.group()));
        }
        name=EMPTY_GROUPS.matcher(m.appendTail(b)).replaceAll(" ");
        return name.trim();
    }

    /** hint is +1 for TV sidecar or neighbouring episodes, -1 for a movie sidecar. */
    static FolderLookup read(String file,String path,int hint){
        return read(file,path,hint,null);
    }
    static FolderLookup read(String file,String path,int hint,SiblingHints siblings){
        try{return parse(file,path,hint,siblings);}
        catch(RuntimeException ignored){return null;}
    }
    private static FolderLookup parse(String file,String path,int hint,SiblingHints siblings){
        if(file==null||path==null||path.length()>1800||file.length()>400||path.contains("://")||
           path.indexOf('@')>=0||path.indexOf('?')>=0||path.indexOf('=')>=0||path.indexOf('#')>=0)return null;
        String p=path.replace('\\','/');
        int end=p.lastIndexOf('/');
        if(end<1||!p.substring(end+1).equalsIgnoreCase(file))return null;
        if(file.isEmpty())return null;
        String f=fold(file);
        if(f.length()>1 && f.charAt(0)>='一'&&f.charAt(0)<='鿿'
            && "第正主影电视高未零一二三四五六七八九十百".indexOf(f.charAt(0))<0)return null;
        int dot=f.lastIndexOf('.');
        if(dot>0)f=f.substring(0,dot);
        if(EXTRA.matcher(f).find()||FILLER.matcher(f).matches()&&!f.equals("正片")&&!f.matches("[0-9]{1,3}[-~至到][0-9]{1,3}集?"))return null;
        f=trim(START.matcher(FilmNames.clean(f)).replaceFirst(""));
        String bare=trim(END.matcher(f).replaceFirst(""));
        Matcher ep=EP.matcher(bare);
        int num=-1,season=-1;
        Integer last=null;
        boolean needsContext=false,fromSibling=false;
        boolean explicit=false,disc=false,opaque=false;
        if(ep.find() && !NUMTITLE.matcher(bare).matches()){
            String digits=ep.group(4);
            String rest=bare.substring(ep.end());
            String suffix=trim(rest);
            explicit=!ep.group().equals(digits);
            if(!explicit&&!NUM.matcher(digits).matches())return null;
            num=number(digits);
            Matcher range=RANGE.matcher(rest);
            if(range.find()){
                int to=Integer.parseInt(range.group(1));
                if(to<=num || to-num>10)return null;
                last=to;
                needsContext=!explicit;
            }else if(!explicit&&!suffix.isEmpty()){
                if(RELEASE_YEAR.matcher(rest).find()||(!TRACK.matcher(suffix).matches()&&!TITLE_SUFFIX.matcher(rest).matches()))return null;
                needsContext=true;
            }
            for(int i=1;i<=3;i++)if(ep.group(i)!=null)season=number(ep.group(i));
            if(num<1||num>999||season>99)return null;
        }else if(!PART.matcher(shortKey(bare)).matches()){
            opaque=OPAQUE.matcher(bare).matches()&&TitleIndex.lookup("c"+shortKey(bare)).length==0;
            if(!opaque && OPAQUE_SHORT.matcher(bare).matches() && TitleIndex.lookup("c"+shortKey(bare)).length==0 &&
              (siblings==null||siblings.videos==1)&&!RELEASE_YEAR.matcher(bare).find())opaque=true;
            if(!opaque)return null;
        }
        String dir=null;
        boolean hasSeason=season>=0,packed=false;
        Integer tm=null;String im=null;
        for(int depth=0;depth<7 && end>0;depth++){
            int prev=p.lastIndexOf('/',end-1);
            String piece=fold(p.substring(prev+1,end));end=prev;
            if(piece.isEmpty()||piece.length()>180||!FilmNames.safe(piece)||SKIP.matcher(piece).matches())return null;
            if(LAYER.matcher(piece).matches())continue;
            if(DISC.matcher(piece).matches()){disc=true;continue;}
            if(FILLER.matcher(piece).matches()){if(COUNT.matcher(piece).find())packed=true;continue;}
            Matcher tag=ID.matcher(piece);
            if(tm==null&&im==null&&tag.find()){
                if(tag.group(1)!=null)tm=Integer.valueOf(tag.group(1));else im=tag.group(2).toLowerCase(Locale.ROOT);
            }
            if(piece.equalsIgnoreCase("Specials")||piece.equals("特别篇")){if(season<0)season=0;hasSeason=true;continue;}
            Matcher sm=CN_SEASON.matcher(piece);
            if(!sm.find())sm=SEASON.matcher(piece);
            if(sm.find(0)){
                int sn=number(sm.group(1));
                if(sn>=0&&sn<=99){hasSeason=true;if(season<0)season=sn;}
            }
            if(COUNT.matcher(piece).find())packed=true;
            if(GENERIC.matcher(shortKey(piece)).matches()){
                if(siblings!=null&&siblings.sharedName()!=null&&num>0&&TV.matcher(piece).matches()){
                    dir=siblings.sharedName();fromSibling=true;break;
                }
                return null;
            }
            String candidate=folderStem(piece);
            if(trim(candidate).isEmpty())continue;
            dir=candidate;break;
        }
        if(dir==null)return null;
        String parent=end>0?shortKey(p.substring(p.lastIndexOf('/',end-1)+1,end)):"";
        if(siblings!=null && num>0 && siblings.mixed)return null;
        if(siblings!=null && siblings.sharedName()!=null && num>0 && !disc && hint>=0&&!MOVIE.matcher(parent).matches()){
            String leaf=trim(dir);
            String sibling=siblings.sharedName();
            String folderKey=TitleHints.normalize(RELEASE_YEAR.matcher(leaf).replaceAll(""));
            String full=TitleHints.normalize(sibling);
            boolean compatible=folderKey.equals(full)||Arrays.asList(shows(leaf)).contains(sibling)||
                    Arrays.asList(TitleIndex.lookup("n"+folderKey)).contains(sibling);
            if(!compatible && (CODE.matcher(folderKey).matches()&&shows(leaf).length==0||
                    leaf.matches("(?i)^(?:新剧|待整理|未分类|未命名|临时|合集包|剧包|pack|temp|unknown|untitled|[0-9]{5,})$"))){
                dir=sibling;fromSibling=true;
            }else if(!compatible)return null;
            else if(compatible && shows(leaf).length>1){dir=sibling;fromSibling=true;}
            if(siblings.season>=0){
                if(season>=0&&season!=siblings.season)return null;
                if(season<0){season=siblings.season;hasSeason=true;}
            }
        }
        Integer y=TitleHints.year(dir);
        Matcher ym=YEAR.matcher(dir);
        if(ym.matches() && !trim(ym.group(1)).isEmpty()){
            y=Integer.valueOf(ym.group(2));dir=trim(ym.group(1));
        }
        List<String> names=TitleHints.variants(dir,"");
        if(names.isEmpty())return null;
        String name=names.get(0);
        String k=TitleHints.normalize(name);
        if(k.isEmpty()||GENERIC.matcher(k).matches()||SKIP.matcher(k).matches()||!FilmNames.safe(name))return null;
        Matcher suffix=SUFFIX.matcher(k);
        if(y==null && suffix.matches() && TitleIndex.lookup("s"+k).length==0 && TitleIndex.lookup("c"+k).length==0){
            String base=suffix.group(1);
            if(TitleIndex.lookup("s"+base).length>0 || TitleIndex.lookup("c"+base).length>0){
                y=Integer.valueOf(suffix.group(2));k=base;name=base;
            }
        }
        if(season<0&&num>0&&(k.equals("庆余年2")||k.equals("qyn2")||k.equals("qingyunian2"))){
            season=2;hasSeason=true;name="庆余年";k=name;
        }
        String[] tvCodes=shows(name);
        boolean knownTv=tvCodes.length>0||TitleIndex.lookup("n"+k).length>0;
        boolean strongTv=explicit||hasSeason||packed||TV.matcher(parent).matches()||hint>0||fromSibling||
                siblings!=null&&siblings.consistent()&&!MOVIE.matcher(parent).matches();
        if(needsContext && (!(strongTv||knownTv)||MOVIE.matcher(parent).matches()||hint<0||disc))return null;
        String[] films=LocalEvidence.expand("c",k);
        boolean knownMovie=films.length>0||FilmNames.aliases(name).length>0||
                TitleIndex.lookup("f"+k).length>0;
        if(opaque&&OPAQUE_SHORT.matcher(bare).matches()&&siblings!=null&&siblings.videos>1)return null;
        if(opaque&&!knownMovie && y==null && tm==null && im==null && !MOVIE.matcher(parent).matches())return null;
        boolean movie=disc||hint<0||MOVIE.matcher(parent).matches()||(!knownTv&&knownMovie);
        boolean tv=num>0 && !disc && (explicit||hasSeason||hint>=0 && (strongTv||!movie));
        if(!tv && (explicit||hasSeason) && num<0)return null;
        String[] choices=tv?tvCodes:films;
        if(choices.length==1 && (tv||k.length()>=3||y!=null))name=choices[0];
        if(!tv && choices.length>1 && y==null)return null;
        return new FolderLookup(name,y,tv?Integer.valueOf(season<0?1:season):null,tv?Integer.valueOf(num):null,tm,im,choices,last,fromSibling);
    }
    public static ParsedMediaFilename adjust(ParsedMediaFilename old,String path,int hint){
        return adjust(old,path,hint,null);
    }
    public static ParsedMediaFilename adjust(ParsedMediaFilename old,String path,int hint,Object context){
        FolderLookup f=read(old.rawFileName,path,hint,context instanceof SiblingHints?(SiblingHints)context:null);
        if(f==null){
            if(context instanceof SiblingHints && ((SiblingHints)context).videos>1)old.ignoreFolder=true;
            return old;
        }
        boolean originalId=old.tmdbId!=null||old.imdbId!=null;
        ParsedMediaFilename result=new ParsedMediaFilename(old.rawFileName,f.title,f.year,f.tv,f.season,f.episode,
            old.resolutionBadge,old.hdrBadges,old.audioBadges,old.codecBadges,
            originalId?old.tmdbId:f.id,originalId?old.imdbId:f.imdb);
        result.lookupPath=path;result.resolvedFolder=true;
        return result;
    }
}
