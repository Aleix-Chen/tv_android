package tv.orson;
import org.orson.tvplayer.data.metadata.*;
import java.util.*;
import java.util.regex.*;
import java.nio.file.*;
import java.io.*;

public class RecognitionTest {
    static int tests;
    static class Endpoint extends TmdbApiClient {
        final Map<String,List<TmdbTitle>> responses=new HashMap<>();
        final Set<String> sent=new LinkedHashSet<>();
        Endpoint add(String q,String label,int year,int id){return add(q,label,year,id,null);}
        Endpoint add(String q,String label,int year,int id,String original) {
            TmdbTitle t=new TmdbTitle();t.title=label;t.originalTitle=original;t.year=year;t.id=id;
            responses.computeIfAbsent(q,k->new ArrayList<>()).add(t);
            return this;
        }
        @Override public ArrayList<TmdbTitle> searchLocalized(String kind,String q,Integer year,String token,String locale) {
            String k=q+"|"+year+"|"+locale;
            must("movie".equals(kind)&&FilmNames.safe(q)&&!q.contains("私密"),"unexpected query "+q);
            must(sent.add(k)&&sent.size()<=5,"duplicate/excess "+sent);
            List<TmdbTitle> rows=responses.containsKey(k)?responses.get(k):responses.get(q);
            return rows==null?new ArrayList<>():new ArrayList<>(rows);
        }
    }
    static ParsedMediaFilename parsed(String path){
        ParsedMediaFilename p=new ParsedMediaFilename();
        p.rawFileName=path.substring(path.lastIndexOf('/')+1);p.cleanTitle="";p.lookupPath=path;
        return p;
    }
    static void must(boolean check,String reason){if(!check)throw new AssertionError(reason);}
    static void verify(String path,Endpoint ep,int wanted)throws Exception {
        TmdbTitle t=Initials.resolve(ep,parsed(path),"test");
        must((t==null?0:t.id)==wanted,"expected "+wanted+" got "+(t==null?"none":t.title)+" for "+path+" with "+ep.sent);tests++;
    }
    static void ok(String path,String wanted,int year)throws Exception {
        verify(path,new Endpoint().add(wanted,wanted,year,7),7);
    }
    static void id(Pattern p,String text,String tmdb,String imdb){
        Matcher m=p.matcher(text);boolean found=m.find();
        must(found==(tmdb!=null||imdb!=null),"id status "+text);
        if(found)must(Objects.equals(tmdb,m.group(1))&&Objects.equals(imdb,m.group(2)),"wrong id "+text);
        tests++;
    }
    public static void main(String[] args)throws Exception{
        ok("AGZC.1994.mkv","阿甘正传",1994);
        ok("AGZZ.1994.mkv","阿甘正传",1994);
        ok("DYZZ2.2004.mkv","谍影重重2",2004);
        ok("DYCC2.2004.mkv","谍影重重2",2004);
        ok("ZQSL.1994.mkv","重庆森林",1994);
        ok("CQSL.1994.mkv","重庆森林",1994);
        ok("ZL.2015.mkv","战狼",2015);
        ok("HZ.2012.mkv","寒战",2012);
        ok("寒战1994.mkv","寒战1994",2026);
        ok("HZ1994.mkv","寒战1994",2026);
        ok("刺激1995.mkv","肖申克的救赎",1994);
        ok("001.霸王别姬.1993.2160p.mkv","霸王别姬",1993);
        ok("【2023年国产科幻大片】LLDQ2.BluRay.mkv","流浪地球2",2023);
        ok("[FRDS]XJCY.2014.REMASTERED.BluRay.mkv","星际穿越",2014);
        ok("2160p.HDR.XJCY.2014.mkv","星际穿越",2014);
        ok("【收藏版】001-LLDQ22023.WEB-DL.mp4","流浪地球2",2023);
        ok("星际穿越.2014.CD1.mp4","星际穿越",2014);
        ok("Xing.Ji.Chuan.Yue.2014.mkv","星际穿越",2014);
        ok("liu_lang_di_qiu_2_2023.mkv","流浪地球2",2023);
        ok("wuJianDao2002.mkv","无间道",2002);
        ok("ChongQingSenLin.1994.mkv","重庆森林",1994);
        ok("ba-wang-bie-ji.1993.mp4","霸王别姬",1993);
        ok("NeZha2.2025.mkv","哪吒之魔童闹海",2025);
        ok("星际效应.2014.mkv","星际穿越",2014);
        ok("星际启示录.2014.mkv","星际穿越",2014);
        ok("唐探1900.mkv","唐探1900",2025);
        ok("TT1900.mkv","唐探1900",2025);
        ok("霸王别姬1993.mkv","霸王别姬",1993);
        ok("英雄 (2002)/YX.mkv","英雄",2002);
        ok("异形 (1979)/YX.mkv","异形",1979);
        ok("电影/英雄（2002）/Disc 1/BDMV/STREAM/00001.m2ts","英雄",2002);
        verify("电影/经典电影/YX.mkv",new Endpoint().add("英雄","英雄",2002,8),0);
        verify("YX.2002.mkv",new Endpoint().add("英雄","英雄",2002,1).add("异形","异形",2002,2),0);
        verify("LLDQ2.2023.mkv",new Endpoint().add("流浪地球2","流浪地球",2023,42),0);
        verify("XJCY.2014.mkv",new Endpoint().add("星际穿越","星际穿越",2018,9),0);
        verify("XJCY.2014.mkv",new Endpoint().add("Interstellar","星际效应",2014,1,"Interstellar"),1);
        verify("XJCY.2014.mkv",new Endpoint().add("星际穿越|null|zh-CN","星际穿越",2014,42),42);
        verify("WJD.2002.mkv",new Endpoint().add("无间道|null|zh-HK","无间道",2002,2),2);
        verify("英雄.2002.mkv",new Endpoint().add("英雄","英雄",2002,42).add("英雄","英雄",2022,11),42);
        verify("英雄.mkv",new Endpoint().add("英雄","英雄",2002,42).add("英雄","英雄",2022,11),0);
        verify("电影/私密资料/XJCY.2014.mkv",new Endpoint(),0);
        verify("smb://user@host/私密资料/正片.mkv",new Endpoint(),0);
        Endpoint perf=new Endpoint().add("流浪地球2","流浪地球2",2023,2);
        verify("LLDQ2.2023.mkv",perf,2);
        must(perf.sent.size()==1,"exact match should stop");
        must(FilmResolver.backupTitles(parsed("XJCY.2014.mkv")).equals(Collections.singletonList("星际穿越")),"backup uses normalized title");
        must(FilmResolver.backupTitles(parsed("YX.mkv")).isEmpty(),"ambiguous should stay unbound");
        must(FilmResolver.backupYear(parsed("英雄 (2002)/YX.mkv"))==2002,"folder year");
        must(Initials.suggestions("YX.mkv",null,false,"","英雄.2002/YX.mkv").get(0).equals("英雄"),"center preferred");
        Pattern p=Pattern.compile(new String(Files.readAllBytes(Paths.get("data/ids.txt")),"UTF-8").trim());
        id(p,"影片【TMDB：157336】.mkv","157336",null);
        id(p,"带空格 (TMDB ID 157336).mkv","157336",null);
        id(p,"x.tmdbid_12345.mkv","12345",null);
        id(p,"tt0816692.2014.mkv",null,"tt0816692");
        id(p,"影片 [imdbid-tt0816692].mp4",null,"tt0816692");
        id(p,"{tmdb-157336}","157336",null);
        id(p,"TT1900.mkv",null,null);
        id(p,"xxxtt0816692.mp4",null,null);
        id(p,"x.tmdb-123ABC.mkv",null,null);
        id(p,"电影.2023.2160p.mkv",null,null);
        int checked=0;
        for(String table:new String[]{"initials","aliases","series","evidence"}){
            for(String line:Files.readAllLines(Paths.get("data",table+".tsv"))){
                String[] row=line.split("\t");
                String key=(table.equals("initials")?"c":table.equals("aliases")?"t":"")+row[0];
                must(String.join("|",TitleIndex.lookup(key)).equals(row[1]),"index round trip "+key);
                checked++;
            }
        }
        System.out.println("Verified "+checked+" index entries");
        System.out.println(tests+" filename, ambiguity, alias and ID cases passed");
    }
}
