package tv.orson;

import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.metadata.*;
import java.util.*;
import static tv.orson.FolderTest.*;

public class Recognition60Test {
    static int assertions;
    static void check(Object result,Object expect,String label){
        if(!Objects.equals(result,expect))throw new AssertionError(label+" expected "+expect+" got "+result);
        assertions++;
    }
    static SiblingHints context(String...names){
        SiblingHints d=new SiblingHints();
        for(String f:names)d.addVideo(f);
        return d;
    }
    static String summary(String path,SiblingHints context){
        FolderLookup f=FolderLookup.read(file(path),path,0,context);
        if(f==null)return null;
        return f.title+(f.tv?" S"+f.season+"E"+f.episode+(f.lastEpisode==null?"":"-"+f.lastEpisode):"");
    }
    static void test(String path,String expected){check(summary(path,null),expected,path);}
    static void movieCode(String file,String target){
        Initials i=Initials.forName(file,null);
        check(i==null?null:i.titles[0],target,file);
    }
    public static void main(String[] args)throws Exception{
        for(String path:Arrays.asList("QYN/Season 02/01.mkv","庆余年/第二季/01.初入京都.mkv",
              "QYN/S02/01 [1080p].mkv","QYN/S02/01 1080p.mkv","QYN/S02/01.chs.mkv","QYN/S02/[01].mkv",
              "电视剧/庆余年/第2季/上部/1.mkv","电视剧/庆余年/第2季/下部/4K HDR/01.mkv",
              "庆余年/S02/E01 - 归来.mkv","庆余年/Season 02/1080P/1.mkv","庆余年/第二季/01.mp4",
              "庆余年/第二季/01-回家.mkv","庆余年/第二季/01.4K.WEB-DL.mkv","庆余年/第二季/1（国语）.mkv",
              "庆余年/第二季/第1集.mkv","庆YN/Season 02/01.mkv","Q余N/第2季/1.mkv"))test(path,"庆余年 S2E1");
        for(String s:new String[]{"01-02","第01-02集","S02E01-E02","第01集-第02集","01至02","01~02"}){
            test("庆余年/第二季/"+s+".mkv","庆余年 S2E1-2");
            check(EpisodeLabel.format("S02E01",s+".mkv",1),"S02E01–E02","merged tag "+s);
        }
        check(EpisodeLabel.format("S02E01","S02E01-E13.mkv",1),"S02E01","wide interval");
        check(EpisodeLabel.format("S02E01","S02E04-E05.mkv",1),"S02E01","wrong first");
        test("电影/霸王别姬 (1993)/A1B20D.mkv","霸王别姬");
        test("漫长的季节/第01集_第一章.mkv","漫长的季节 S1E1");
        test("权力的游戏/第八季/第1集.mkv","权力的游戏 S8E1");
        test("三体/01.mkv","三体 S1E1");test("电视剧/三体/01.mkv","三体 S1E1");
        test("电影/流浪地球2/正片.mkv","流浪地球2");
        test("电视剧/大明王朝1566/第1集（上）.mkv","大明王朝1566 S1E1");
        test("庆余年/S02/第十二集.mkv","庆余年 S2E12");
        for(String p:Arrays.asList("电影/合集/01-流浪地球.mkv","电影/星际穿越/01-02.mkv","电视剧/1.mkv","电视剧/花絮/1.mkv","剧名/01-影片名.2023.mkv","电影/2022/小王子.mkv",
                "smb://user@server/庆余年/S02/01.mkv","庆余年/S02/3-1.mkv","庆余年/S02/1-99.mkv"))test(p,null);
        SiblingHints c=context("01.mkv","02.mkv","漫长的季节.E04.mkv","05.mkv");
        check(c.sharedName(),"漫长的季节","shared");
        check(summary("电视剧/待整理/01.mkv",c),"漫长的季节 S1E1","shared parent");
        check(summary("电视剧/01.mkv",c),"漫长的季节 S1E1","shared root");
        check(summary("电视剧/庆余年/01.mkv",c),null,"disagreement");
        check(summary("电视剧/待整理/01.mkv",context("01.mkv","漫长的季节.S02E04.mkv")),"漫长的季节 S2E1","explicit season");
        c.addVideo("狂飙.E06.mkv");
        check(c.sharedName(),null,"two shows");
        check(summary("电视剧/待整理/01.mkv",c),null,"mixed");
        check(summary("电视剧/待整理/E03.mkv",c),null,"mixed explicit");
        check(summary("电影/霸王别姬 (1993)/A1B20D.mkv",context("A1B20D.mkv","C1B20D.mkv")),null,"multiple opaque");
        check(summary("未知剧/01.归来.mkv",context("01.归来.mkv","02.再见.mkv")),"未知剧 S1E1","numbered neighbours");
        movieCode("LL地球2.2023.mkv","流浪地球2");movieCode("X际CY.mkv","星际穿越");movieCode("X集CY.mkv",null);
        check(Initials.forName("BL.mkv",null).automatic(),false,"unknown year");
        check(LocalEvidence.firstForYear(Initials.forName("BL.1997.mkv",null).titles,1997),"变脸","year");
        check(Initials.forName("BL.mkv",null,"电影/变脸 (1997)/BL.mkv").titles[0],"变脸","parent");
        String[] choices=Initials.forName("YX.mkv",null).titles;
        check(LocalEvidence.disambiguate(choices,93*60000L,null).title,"英雄","duration");
        check(LocalEvidence.disambiguate(choices,96*60000L,null),null,"outside margin");
        check(LocalEvidence.disambiguate(choices,93*60000L,1979),null,"year mismatch");
        check(LocalEvidence.disambiguate(new String[]{"英雄","缺失测试片"},93*60000L,null),null,"missing alternative");
        ParsedMediaFilename movie=RecognitionTest.parsed("电影/YX.mkv");movie.durationHint=93*60000L;
        check(FilmResolver.resolve(new RecognitionTest.Endpoint().add("英雄","英雄",2002,77),movie,"").id,77,"corroborated runtime");
        check(FilmResolver.resolve(new RecognitionTest.Endpoint().add("英雄","英雄",2020,77),movie,""),null,"online mismatch");
        movie=RecognitionTest.parsed("电影/6A4F9C.mkv");
        check(FilmResolver.needsHeader(movie),true,"probe");
        FilmResolver.acceptHeader(movie,"https://nas/account/file");
        check(movie.containerTitle,null,"URL");
        FilmResolver.acceptHeader(movie,"星际穿越 (2014)");
        check(FilmResolver.resolve(new RecognitionTest.Endpoint().add("星际穿越","星际穿越",2014,9),movie,"").id,9,"header");
        movie=RecognitionTest.parsed("电影/BL.mkv");
        FilmResolver.acceptHeader(movie,"星际穿越");
        check(movie.containerTitle,null,"disagreeing header");
        movie.tmdbId=23;check(FilmResolver.needsHeader(movie),false,"protect explicit");
        check(FilmResolver.localizedBackup(RecognitionTest.parsed("电影/XJCY.2014.mkv")),Arrays.asList("星际穿越","Interstellar"),"secondary");
        check(FilmResolver.localizedBackup(RecognitionTest.parsed("电影/YX.mkv")).isEmpty(),true,"ambiguous secondary");
        check(SeriesLookup.localizedBackup(parse("QYN/01.mkv",0),Collections.singletonList("庆余年")),
                Arrays.asList("庆余年","Joy of Life"),"tv secondary");
        check(SeriesLookup.localizedBackup(parse("LJ/01.mkv",1),Collections.singletonList("LJ")).isEmpty(),true,"ambiguous series");
        check(FilmNames.tagged("电影/星际穿越 {tmdb-157336}.mkv"),true,"protect tagged");
        check(FilmNames.tagged("电影/tt0816692/正片.mkv"),true,"protect IMDb");
        check(EpisodeLabel.format("S01E01","第1集（上）.mkv",1),"S01E01（上）","first half");
        check(EpisodeLabel.format("S01E01","S01E01(下).mkv",1),"S01E01（下）","second half");
        check(EpisodeLabel.format("S01E01","第1集（国语）.mkv",1),"S01E01","not a half");
        Shows variants=new Shows().add("三体","三体",2023,11).add("三体","三体",2024,22);
        check(SeriesLookup.resolve(variants,parse("三体/01.mkv",1),""),null,"two adaptations");
        variants=new Shows().add("三体","三体",2023,11).add("三体","三体",2024,22);
        check(SeriesLookup.resolve(variants,parse("三体 (2023)/01.mkv",1),"").id,11,"adaptation by first aired year");
        System.out.println(assertions+" recognition 0.6 checks passed");
    }
}
