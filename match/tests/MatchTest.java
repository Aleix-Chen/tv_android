package tv.orson;
import org.orson.tvplayer.data.metadata.*;
import org.orson.tvplayer.data.local.MediaItemEntity;
import java.util.*;
import java.io.*;
public class MatchTest {
 static int n;
 static void expect(boolean ok,String reason){n++;if(!ok)throw new AssertionError(reason);}
 static class Api extends TmdbApiClient {
    List<TmdbTitle> data=new ArrayList<>();
    List<String> calls=new ArrayList<>();
    Api add(String name,int year,int id){TmdbTitle t=new TmdbTitle();t.title=name;t.id=id;t.year=year;data.add(t);return this;}
    public ArrayList<TmdbTitle> searchLocalized(String kind,String q,Integer year,String token,String locale){
        calls.add(q);
        if(q.contains("/")||q.contains("@")||calls.size()>5)throw new AssertionError(q);
        ArrayList<TmdbTitle> result=new ArrayList<>();
        for(TmdbTitle t:data)if(q.equals(t.title))result.add(t);
        return result;
    }
 }
 static void check(String file,Api api,int expected)throws Exception{
    ParsedMediaFilename p=new ParsedMediaFilename();p.rawFileName=file;p.lookupPath="影片/"+file;p.cleanTitle="";
    TmdbTitle r=Initials.resolve(api,p,"demo");
    expect((r==null?0:r.id)==expected,file+" "+api.calls+" got "+(r==null?0:r.id));
 }
 public static void main(String... args)throws Exception{
    check("XJCY.2014.2160p.BluRay.mkv",new Api().add("星际穿越",2014,1),1);
    check("[电影天堂]xjcy2014.1080P.mkv",new Api().add("星际穿越",2014,1),1);
    check("x.j.c.y.mkv",new Api().add("星际穿越",2014,1),1);
    check("LLDQ2.2023.4K.HDR.mkv",new Api().add("流浪地球2",2023,2),2);
    check("LLDQ.2019.mkv",new Api().add("流浪地球",2019,1),1);
    check("BWBJ.mkv",new Api().add("霸王别姬",1993,1),1);
    check("wjd.mkv",new Api().add("无间道",2002,3),3);
    check("WJD.2002.1080p.mkv",new Api().add("无间道",2002,3),3);
    check("YX.2002.mkv",new Api().add("英雄",2002,4).add("异形",1979,5),4);
    check("YX.mkv",new Api().add("英雄",2002,4).add("异形",1979,5),0);
    check("YX.2002.mkv",new Api().add("英雄",2002,4).add("异形",2002,5),0);
    check("mjh.2023.mkv",new Api().add("满江红",2023,40),40);
    check("WJD.2002.mkv",new Api().add("无间道",2001,3),0);
    check("DMKJ.2010.BluRay.mkv",new Api().add("盗梦空间",2010,42),42);
    check("qYqx.2001.4K.mkv",new Api().add("千与千寻",2001,8),8);
    check("XJCY.mkv",new Api().add("星际穿越",2014,1).add("星际穿越",2022,2),0);
    check("XJCY.mkv",new Api().add("星际穿越",2014,1).add("星际穿越",2014,1),1);
    check("未知影片.2025.mkv",new Api().add("未知影片",2025,7),7);
    check("WBSYS.mkv",new Api().add("我不是药神",2018,12),12);
    check("TSR.1994.mkv",new Api().add("肖申克的救赎",1994,13),13);
    check("FCZLM4.2019.mkv",new Api().add("复仇者联盟4：终局之战",2019,15),15);
    expect(Initials.forName("HDR.mkv",null)==null,"video label");
    expect(Initials.suggestions("YX.mkv",null,false,"").containsAll(Arrays.asList("英雄","异形")),"ambiguous");
    expect(!Initials.suggestions("YX.mkv",null,true,"").contains("英雄"),"series");
    MediaItemEntity a=new MediaItemEntity(),b=new MediaItemEntity(),c=new MediaItemEntity(),d=new MediaItemEntity();
    a.id=1; b.id=2;b.provider="NFO";b.poster="file:/poster"; c.id=3;c.tmdb=5;c.overview="summary";d.id=4;d.ext=6L;
    MatchQueue q=new MatchQueue(Arrays.asList(a,b,c,d,new MediaItemEntity()));
    expect(q.groups[0].equals(Collections.singletonList(a)),"pending");
    expect(q.groups[1].size()==3&&q.groups[2].size()==3&&q.groups[3].size()==4,"counts");
    q.selected.put(1L,new TmdbTitle());q.selected.put(2L,new TmdbTitle());q.saved(1);
    expect(q.completed.contains(1L)&&!q.selected.containsKey(1L)&&q.selected.size()==1,"batch");
    System.out.println(n+" match and local library checks passed");
 }
}
