package tv.orson;

import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.subtitle.*;
import java.util.*;
import java.io.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static tv.orson.SubRank.*;
import static tv.orson.SubtitleSearch.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE)
public class SearchTest {
    static MediaItemEntity show(){
        MediaItemEntity t=new MediaItemEntity();t.id=100;t.title="Goblin";t.tv=true;t.year=2016;
        t.season=1;t.episode=5;t.fileName="Goblin.S01E05.1080p.WEB-DL-NEXT.mkv";return t;
    }
    static Row row(String title){
        Row r=new Row();r.id=1;r.title=title;return r;
    }
    static String assrt(String...titles){
        try{
            JSONArray data=new JSONArray();
            for(int i=0;i<titles.length;i++)data.put(new JSONObject().put("id",i+1).put("native_name",titles[i])
                .put("lang",new JSONObject().put("desc","简体中文")));
            return new JSONObject().put("sub",new JSONObject().put("subs",data)).toString();
        }catch(Exception unexpected){throw new AssertionError(unexpected);}
    }
    @Test public void goblin()throws Exception{
        SubTarget t=new SubTarget(show(),"Goblin",null);
        assertEquals(Arrays.asList("鬼怪 S01E05","Goblin E05","鬼怪"),t.assrtQueries().subList(0,3));
        SubRank rank=new SubRank(t);
        for(String name:new String[]{"Goblin.S01E05.1080p-NEXT","孤单又灿烂的神：鬼怪 第5集",
                "孤單又燦爛的神：鬼怪 第五集","도깨비.E05.161216.720p","Guardian.The.Lonely.and.Great.God.1x05",
                "Goblin EP.05","[韩迷字幕组]孤单又灿烂的神-鬼怪.E05.161216.720p-NEXT","鬼怪.Goblin.S01E05.1080p","[tvN] Goblin.E05.720p","鬼怪.S01E01-E16","鬼怪 第一季 全16集","鬼怪 全集","Goblin.05.chs.srt"}){
            assertNotNull(name,rank.score(row(name)));
        }
        for(String name:new String[]{"Goblin Slayer.S01E05","The Goblin King E05","Goblin.2010","Goblin.S01E50",
                "Goblin.S02E05","孤单又灿烂的神 第二季第五集","鬼怪 第六集","Goblin.E06.720p",
                "鬼怪.S01E06-E16","鬼怪 全4集","鬼怪.06.srt","Goblin.1x06","First Love S01E05","GoblinSlayer 2018","鬼怪杀手 第五集"}){
            assertNull(name,rank.score(row(name)));
        }
    }
    @Test public void fallbackAfterUnrelated(){
        List<String> sent=new ArrayList<>();
        Outcome outcome=search(new SubTarget(show(),"Goblin",null),false,q->{
            sent.add(q);
            return sent.size()==1?assrt("Goblin Slayer S01E05","Goblin S01E07"):assrt("孤单又灿烂的神：鬼怪 第5集");
        });
        assertEquals(2,sent.size());assertEquals(1,outcome.hits.size());
        assertTrue(outcome.hits.get("assrt_1").candidate.languageLabel.contains("同集"));
        assertEquals("1",outcome.hits.get("assrt_1").candidate.downloadTokenOrUrl);
    }
    @Test public void fallbackFindsFullSeason(){
        List<String> sent=new ArrayList<>();
        Outcome outcome=search(new SubTarget(show(),"",null),false,q->{
            sent.add(q);return q.equals("鬼怪")?assrt("鬼怪 全16集"):assrt();
        });
        assertEquals(3,sent.size());assertEquals(1,outcome.hits.size());
        assertTrue(outcome.hits.get("assrt_1").candidate.languageLabel.contains("整季"));
    }
    @Test public void scopedOpenSubtitles()throws Exception{
        MediaItemEntity item=show();item.imdb="tt01234567";item.tmdb=75;
        SubTarget target=new SubTarget(item,"Goblin","ff00ff00ff00ff00");
        List<String> plans=openQueries(target);
        assertTrue(plans.get(0).contains("parent_imdb_id=1234567"));
        assertTrue(plans.get(0).contains("moviehash="));assertFalse(plans.get(0).contains("query="));
        assertTrue(plans.get(1).contains("query=Goblin"));assertFalse(plans.get(1).contains("imdb_id="));
        for(String term:plans){assertTrue(term.contains("type=episode"));assertTrue(term.contains("episode_number=5"));assertTrue(term.contains("season_number=1"));}
        item.imdb=null;
        assertTrue(openQueries(new SubTarget(item,"Goblin",null)).get(0).contains("parent_tmdb_id=75"));
        SubTarget edited=new SubTarget(item,"First Love","ff00ff00ff00ff00");
        for(String q:openQueries(edited)){assertFalse(q.contains("tmdb"));assertFalse(q.contains("moviehash"));assertFalse(q.contains("Goblin"));}
        assertNull(new SubRank(edited).score(row("Goblin.S01E05")));
    }
    @Test public void structuredConflicts()throws Exception{
        MediaItemEntity item=show();item.tmdb=75;
        SubRank rank=new SubRank(new SubTarget(item,"Goblin","abcd1234abcd1234"));
        Row r=row("Goblin S01E05");r.os=true;r.tmdb="75";r.hash=true;r.episode=6;
        assertNull(rank.score(r));r.episode=5;r.season=2;assertNull(rank.score(r));
        r.season=1;r.tmdb="76";assertNull(rank.score(r));r.tmdb="75";r.type="Movie";
        assertNull(rank.score(r));r.type="Episode";assertTrue(rank.score(r).candidate.isHashMatched);
    }
    @Test public void multipleOpenFiles()throws Exception{
        String payload="{\"data\":[{\"attributes\":{\"release\":\"Goblin\",\"language\":\"zh-cn\",\"feature_details\":"+
            "{\"feature_type\":\"Episode\",\"parent_title\":\"Guardian: The Lonely and Great God\",\"season_number\":1,\"episode_number\":5},"+
            "\"files\":[{\"file_id\":90,\"file_name\":\"Goblin.S01E06.srt\"},{\"file_id\":91,\"file_name\":\"Goblin.S01E05.srt\"}]}}]}";
        Outcome o=search(new SubTarget(show(),"",null),true,q->payload);
        assertEquals(1,o.hits.size());assertEquals("91",o.hits.get("os_91").candidate.downloadTokenOrUrl);
    }
    @Test public void noRetryAuthOrThrottle(){
        for(int status:new int[]{401,403,429,503}){
            int[] count={0};
            Outcome o=search(new SubTarget(show(),"",null),true,q->{count[0]++;throw new ServiceError(status);});
            assertEquals(1,count[0]);assertTrue(o.hits.isEmpty());assertNotNull(o.warning);
        }
    }
    @Test public void manualAndPrivate(){
        for(String raw:new String[]{"smb://server/folder/title","token=123456789","z/x/y","secret@example.org","https://site/abc"}){
            Outcome o=search(new SubTarget(show(),raw,null),false,q->{throw new AssertionError(q);});
            assertTrue(o.hits.isEmpty());
        }
        MediaItemEntity t=show();t.fileName="05.mkv";t.title="05";t.episode=t.season=null;t.path="韩剧/Goblin/Season 01/05.mkv";
        assertEquals("鬼怪 S01E05",new SubTarget(t,"05",null).assrtQueries().get(0));
        assertEquals(Integer.valueOf(5),episode(t));assertEquals(Integer.valueOf(1),season(t));
    }
    @Test public void rankAndDeduplicate(){
        SubRank rank=new SubRank(new SubTarget(show(),"",null));
        Row r=row("Goblin S01E05 BluRay");r.downloads=1000000;r.lang="en";
        Hit other=rank.score(r);r.id=2;r.title="Goblin.S01E05.1080p.WEB-DL-NEXT";r.lang="zh-cn";
        Hit best=rank.score(r);r.id=3;r.title="鬼怪 全16集";Hit pack=rank.score(r);r.id=4;r.title="Goblin";Hit ambiguous=rank.score(r);
        List<Object> all=new ArrayList<>(Arrays.asList(other,other,ambiguous,pack,best));merge(all);
        assertEquals(3,all.size());assertSame(best.candidate,all.get(0));assertSame(pack.candidate,all.get(2));
    }
    @Test public void filmYearAndSequel()throws Exception{
        MediaItemEntity f=new MediaItemEntity();f.title="沙丘";f.original="Dune";f.year=2021;f.fileName="Dune.2021.mkv";f.tmdb=77;
        SubTarget t=new SubTarget(f,"沙丘",null);
        assertTrue(openQueries(t).get(0).contains("tmdb_id=77"));assertFalse(openQueries(t).get(0).contains("parent_"));
        SubRank rank=new SubRank(t);
        for(String name:new String[]{"Dune.1984.srt","Dune.Part.Two.2024","Dune.S01E01","沙丘2","Dune Messiah","Dunedin"})assertNull(name,rank.score(row(name)));
        assertNotNull(rank.score(row("Dune.2021.1080p.srt")));assertNotNull(rank.score(row("沙丘 2021")));
    }
    @Test public void pickEpisodeFromZipAndAssrt()throws Exception{
        kotlin.Pair wrong=new kotlin.Pair("Goblin.S02E05.chs.ass",new byte[0]);
        kotlin.Pair right=new kotlin.Pair("Goblin.05.en.srt",new byte[0]);
        kotlin.Pair chinese=new kotlin.Pair("第5集.简体.srt",new byte[0]);
        assertSame(right,SubEpisode.zip(Arrays.asList(wrong,right),1,5).get(0));
        assertSame(chinese,SubEpisode.zip(Arrays.asList(wrong,right,chinese),1,5).get(0));
        try{SubEpisode.zip(Collections.singletonList(wrong),1,5);fail();}catch(IllegalArgumentException expected){}
        String raw="{\"sub\":{\"subs\":[{\"filelist\":[{\"f\":\"S02E05.chs.ass\",\"url\":\"a\"},{\"f\":\"E05.srt\",\"url\":\"b\"}]}]}}";
        String chosen=SubEpisode.detail(raw,1,5);
        assertTrue(chosen.contains("E05.srt"));assertFalse(chosen.contains("S02E05"));
        try{SubEpisode.detail(raw,1,8);fail();}catch(IllegalArgumentException expected){}
    }
    @Test public void sidecars(){
        assertTrue(SubEpisode.sidecar("1.chs.srt","1"));assertTrue(SubEpisode.sidecar("goblin.s01e05.zh.ass","goblin.s01e05"));
        assertFalse(SubEpisode.sidecar("10.srt","1"));assertFalse(SubEpisode.sidecar("dune.2.srt","dune"));
    }
}
