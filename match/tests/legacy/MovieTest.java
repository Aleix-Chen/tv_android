import tv.orson.FilmResolver;
import org.orson.tvplayer.data.metadata.*;
import tv.orson.Initials;
import java.util.*;
import java.io.*;

public class MovieTest {
    static int cases=0;
    private static class FakeApi extends TmdbApiClient {
        List<String> requests=new ArrayList<>();
        Map<String,List<TmdbTitle>> data=new HashMap<>();
        public ArrayList<TmdbTitle> searchLocalized(String type,String name,Integer year,String key,String locale) throws IOException {
            if (!"movie".equals(type) || !"dummy".equals(key) || name.contains("/") || name.contains("@") || name.contains("\\")) throw new AssertionError("unsafe request");
            String q=name+"|"+year+"|"+locale;
            if(requests.contains(q) || requests.size()>=5) throw new AssertionError("duplicate/excess "+q);
            requests.add(q);
            if ("timeout".equals(name)) throw new IOException("timeout");
            return new ArrayList<>(data.getOrDefault(q,Collections.emptyList()));
        }
        FakeApi result(String q, TmdbTitle... list){data.put(q,Arrays.asList(list));return this;}
    }
    static TmdbTitle item(int id,String name,Integer year){ return item(id,name,null,year); }
    static TmdbTitle item(int id,String name,String original,Integer year) {
        TmdbTitle t=new TmdbTitle();t.title=name;t.originalTitle=original;t.id=id;t.year=year;return t;
    }
    static ParsedMediaFilename from(String path) {
        ParsedMediaFilename m=new ParsedMediaFilename();
        m.rawFileName=path.substring(path.lastIndexOf('/')+1);m.lookupPath=path;
        m.cleanTitle="";
        return m;
    }
    static void run(String file,FakeApi client,int expected) throws Exception {
        ParsedMediaFilename m=from(file);
        TmdbTitle result=Initials.resolve(client,m,"dummy");
        int id=(result==null)?0:result.id;
        if(id!=expected) throw new AssertionError(file+" expected "+expected+" got "+id+" calls "+client.requests);
        cases++;
    }
    public static void main(String... args)throws Exception{
        FakeApi api=new FakeApi().result("流浪地球2|2023|zh-CN",item(2,"流浪地球2",2023),item(1,"流浪地球",2019));
        run("[电影天堂]流浪地球2.The.Wandering.Earth.II.2023.2160p.mkv",api,2);
        if(api.requests.size()!=1) throw new AssertionError("unnecessary requests");
        run("流浪地球2.2023.mkv",new FakeApi().result("流浪地球2|2023|zh-CN",item(1,"流浪地球",2023)),0);
        run("影片/英雄（2002）/正片.mkv",new FakeApi().result("英雄|2002|zh-CN",item(1,"英雄",2002)),1);
        run("倩女幽魂(1987)/BDMV/STREAM/00001.m2ts",new FakeApi().result("倩女幽魂|1987|zh-CN",item(1,"倩女幽魂",1987)),1);
        run("霸王别姬.1993.mkv",new FakeApi().result("霸王别姬|1993|zh-CN",item(1,"霸王别姬纪录片",1993))
            .result("霸王别姬|null|zh-CN",item(2,"霸王别姬",1992)),2);
        run("无间道.2002.mkv",new FakeApi().result("无间道|2002|zh-CN",item(3,"无间道",2003))
            .result("无间道|null|zh-CN",item(2,"无间道",2002),item(3,"无间道",2003)),2);
        run("同名片.2022.mkv",new FakeApi().result("同名片|null|zh-CN",item(1,"同名片",2021),item(2,"同名片",2023)),0);
        run("同名片.mkv",new FakeApi().result("同名片|null|zh-CN",item(1,"同名片",1972),item(2,"同名片",2000)),0);
        run("同名片.1994.mkv",new FakeApi().result("同名片|1994|zh-CN",item(1,"同名片",1994),item(2,"同名片",1994)),0);
        run("中文译名.Original.Title.2020.mp4",new FakeApi().result("Original Title|2020|zh-CN",item(10,"另一个译名","Original Title",2020)),10);
        run("香港片名.2012.mkv",new FakeApi().result("香港片名|null|zh-HK",item(8,"香港片名",2012)),8);
        run("台湾片名.2017.mkv",new FakeApi().result("台湾片名|null|zh-TW",item(9,"台湾片名",2017)),9);
        run("天下无贼.2004.mkv",new FakeApi().result("天下无贼|2004|zh-CN",item(8,"天下无贼",2024)),0);
        run("1942.2012.mp4",new FakeApi().result("1942|2012|zh-CN",item(42,"1942",2012)),42);
        run("唐探1900.mkv",new FakeApi().result("唐探1900|null|zh-CN",item(3,"唐探1900",2025)),3);
        run("谁说我不在乎你.2020.mkv",new FakeApi().result("谁说我不在乎你|2020|zh-CN",item(99,"谁说我不在意你",2020)),99);
        run("谁说我不在乎你.mkv",new FakeApi().result("谁说我不在乎你|null|zh-CN",item(99,"谁说我不在意你",2020)),0);
        run("大侦探福尔摩斯2：诡影游戏.2011.mkv",new FakeApi().result("大侦探福尔摩斯2:诡影游戏|2011|zh-CN",item(2,"大侦探福尔摩斯3：诡影游戏",2011)),0);
        run("八佰.2020.mkv",new FakeApi().result("八佰|2020|zh-CN",item(1,"八佰",2020),item(1,"八佰",2020)),1);
        run("英雄.2002.mkv",new FakeApi().result("英雄|2002|zh-CN",item(1,"英雄",null)),0);
        run("电影/2012.mkv",new FakeApi().result("2012|null|zh-CN",item(2,"2012",2009)),2);
        FakeApi bad=new FakeApi();
        run("smb://user@share/家庭录像/正片.mkv",bad,0);
        if(!bad.requests.isEmpty()) throw new AssertionError("path leak");
        try {run("timeout.mp4",new FakeApi(),0);throw new AssertionError("lost IO error");}
        catch (IOException wanted){cases++;}
        if(FilmResolver.backupKey(from("英雄.2002/正片.mkv")).equals(FilmResolver.backupKey(from("无间道.2002/正片.mkv")))) throw new AssertionError("folder collision");
        cases++;
        System.out.println("Movie lookup: "+cases+" passed");
    }
}
