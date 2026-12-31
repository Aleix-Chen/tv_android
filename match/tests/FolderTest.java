package tv.orson;
import org.orson.tvplayer.data.metadata.*;
import org.orson.tvplayer.data.local.MediaItemEntity;
import java.util.*;

public class FolderTest {
    static int cases;
    static String file(String p){return p.substring(Math.max(p.lastIndexOf('/'),p.lastIndexOf('\\'))+1);}
    static void eq(Object a,Object b,String test){if(!Objects.equals(a,b))throw new AssertionError(test+" got "+a+" expected "+b);cases++;}
    static FolderLookup expect(String p,String name,Integer y,Integer s,Integer ep,int hint){
        FolderLookup f=FolderLookup.read(file(p),p,hint);
        String result=f==null?null:f.title+" "+f.year+" "+f.season+" "+f.episode;
        eq(result,name==null?null:name+" "+y+" "+s+" "+ep,p);return f;
    }
    static void tv(String p,String title,Integer y,int season,int ep){expect(p,title,y,season,ep,0);}
    static void movie(String p,String title,Integer y){expect(p,title,y,null,null,0);}
    static void skip(String p){expect(p,null,null,null,null,0);}
    static ParsedMediaFilename parse(String p,int hint){
        ParsedMediaFilename base=new ParsedMediaFilename(file(p),"old",null,false,null,null,"4K",
            Arrays.asList("HDR"),Arrays.asList("AC3"),Arrays.asList("HEVC"),null,null);
        return FolderLookup.adjust(base,p,hint);
    }
    static class Shows extends TmdbApiClient {
        Map<String,List<TmdbTitle>> rows=new HashMap<>();int calls;
        Shows add(String q,String label,int y,int id){
            TmdbTitle t=new TmdbTitle();t.title=label;t.year=y;t.id=id;
            rows.computeIfAbsent(q,k->new ArrayList<>()).add(t);return this;
        }
        public ArrayList<TmdbTitle> searchLocalized(String kind,String q,Integer y,String key,String locale){
            if(!kind.equals("tv")||!FilmNames.safe(q)||++calls>4)throw new AssertionError(q);
            ArrayList<TmdbTitle> result=new ArrayList<>();
            for(TmdbTitle t:rows.getOrDefault(q,Collections.emptyList()))if(y==null||t.year.equals(y))result.add(t);
            return result;
        }
    }
    public static void main(String[] args)throws Exception{
        for(int i=1;i<=16;i++)tv("电视剧/漫长的季节/"+i+".mkv","漫长的季节",null,1,i);
        tv("电视剧/庆余年 (2019)/第2季/1.mkv","庆余年",2019,2,1);
        tv("QYN {} ( ) []/01.mkv","庆余年",null,1,1);
        FolderLookup tagged=expect("QYN {tmdb-12345}/Season 03/01.mkv","庆余年",null,3,1,0);
        eq(tagged.id,12345,"brace tag");
        movie("星际穿越（2014）【】/正片.mkv","星际穿越",2014);
        tv("我的剧名/01.mkv","我的剧名",null,1,1);
        tv("三体/02.mp4","三体",null,1,2);
        tv("MCDJJ/03.mkv","漫长的季节",null,1,3);
        tv("QYN/Season 02/1.mkv","庆余年",null,2,1);
        tv("Q.Y.N.2019/S02/02.mkv","庆余年",2019,2,2);
        tv("QYN2019/第2季/EP02.mkv","庆余年",2019,2,2);
        tv("庆余年 第二季/第十二集.mkv","庆余年",null,2,12);
        tv("庆余年第二季/04.mkv","庆余年",null,2,4);
        tv("【全12集】漫长的季节 (2023)/1080p/01.1080P.WEB-DL.mkv","漫长的季节",2023,1,1);
        tv("Qing.Yu.Nian/第 二 季/第12集.mp4","庆余年",null,2,12);
        tv("电视剧\\琅琊榜（2015）\\第1季\\０２.mkv","琅琊榜",2015,1,2);
        tv("电视剧/琅琊榜/S02E09.mkv","琅琊榜",null,2,9);
        tv("琅琊榜/S01/S02E05.mkv","琅琊榜",null,2,5);
        tv("狂飙/1x05.mkv","狂飙",null,1,5);
        tv("KB/全39集/01.mkv","狂飙",null,1,1);
        tv("良医/Specials/03.mkv","良医",null,0,3);
        tv("The.Good.Doctor (2017)/Season 5/01.mkv","The Good Doctor",2017,5,1);
        tv("美剧/1923 (2022)/1.mkv","1923",2022,1,1);
        tv("GOT/Season 08/06.mkv","权力的游戏",null,8,6);
        tv("剧名/第一季/第三十六话.mp4","剧名",null,1,36);
        tv("未收录的剧/1.mkv","未收录的剧",null,1,1);
        tv("QYN2/02.mkv","庆余年",null,2,2);
        tv("庆余年2/1.mkv","庆余年",null,2,1);
        movie("星际穿越 (2014)/a.mkv","星际穿越",2014);
        movie("电影/LLDQ2/abc123456.mkv","流浪地球2",null);
        movie("霸王别姬/1.mkv","霸王别姬",null);
        movie("电影/星际穿越 (2014)/1.mkv","星际穿越",2014);
        movie("XJCY.2014/正片.mkv","星际穿越",2014);
        movie("电影/霸王别姬 (1993)/video.mkv","霸王别姬",1993);
        movie("电影/LLDQ2.2023/BDMV/STREAM/00001.m2ts","流浪地球2",2023);
        movie("电影/暗战 (1999)/6363ab34918a0976.mkv","暗战",1999);
        movie("电影/长安三万里/1.mkv","长安三万里",null);
        expect("未收录影片/1.mkv","未收录影片",null,null,null,-1);
        expect("星际穿越/1.mkv","星际穿越",null,1,1,1);
        for(String p:new String[]{"1.mkv","电视剧/1.mkv","电视剧/Season 02/1.mkv","电影/01.mkv","家庭录像/1.mkv",
          "剧名/预告片/1.mkv","剧名/1.trailer.mp4","剧名/花絮.mkv","剧名/0.mkv","剧名/2023.mkv","剧名/1080p.mkv",
          "电影/星际穿越/2012.2009.mkv","foo/001.霸王别姬.1993.mkv","smb://user:pw@nas/剧名/1.mkv","user@share/剧名/1.mkv",
          "其他/完整剧名.S01E03.mkv","其他/真实电影名.2004.mkv","其他/LLDQ2.2023.mkv"})skip(p);
        ParsedMediaFilename a=parse("电视剧/庆余年 (2019) {tmdb-12345}/第二季/2.mkv",0);
        eq(a.tmdbId,12345,"ID");eq(a.episode,2,"ep");eq(a.year,2019,"year");eq(a.cleanTitle,"庆余年","name");
        eq(a.rawFileName,"2.mkv","file"); eq(a.hdrBadges.get(0),"HDR","badge");
        eq(parse("三体 [imdb-tt1234567]/第1季/03.mkv",0).imdbId,"tt1234567","IMDb");
        Shows q=new Shows().add("庆余年","庆余年",2019,8);
        eq(SeriesLookup.resolve(q,parse("QYN (2019)/01.mkv",0),"").id,8,"resolved");eq(q.calls,1,"single call");
        q=new Shows().add("亮剑","亮剑",2005,1).add("洛基","洛基",2021,2);
        eq(SeriesLookup.resolve(q,parse("LJ/01.mkv",0),""),null,"ambiguous");
        eq(SeriesLookup.resolve(q,parse("LJ.2021/01.mkv",0),"").id,2,"year");
        eq(SeriesLookup.resolve(new Shows().add("良医","良医",2017,9),parse("良医 (2021)/S05/3.mkv",0),"").id,9,"season date");
        eq(SeriesLookup.resolve(new Shows().add("良医","良医",2017,9).add("良医","良医",2013,2),parse("良医/3.mkv",0),""),null,"remake");
        eq(Initials.suggestions("01.mkv",null,true,"01","QYN/01.mkv").get(0),"庆余年","center");
        eq(FilmResolver.backupTitles(parse("XJCY.2014/正片.mkv",0)).get(0),"星际穿越","film");
        List<MediaItemEntity> rows=new ArrayList<>();
        for(int i=1;i<=7;i++){
            MediaItemEntity r=new MediaItemEntity();
            r.id=i;r.fileName=i+".mkv";r.path="QYN/S01/"+r.fileName;
            if(i==3)r.server=2;
            if(i==4)r.path="QYN/S02/"+r.fileName;
            if(i==5)r.tmdb=88;
            if(i==6)r.provider="NFO";
            if(i==7)r.imdb="tt1234567";
            rows.add(r);
        }
        MatchQueue queue=new MatchQueue(rows);
        eq(queue.tv(rows.get(0)),true,"infer TV on old rows");
        eq(queue.peers(rows.get(0)),Arrays.asList(2L),"exclude other seasons/servers and bound peers");
        queue.saved(2L);
        eq(queue.peers(rows.get(0)).size(),0,"skip completed");
        System.out.println(cases+" folder and series checks passed");
    }
}
