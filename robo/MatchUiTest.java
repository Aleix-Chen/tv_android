package tv.orson;
import android.content.DialogInterface;
import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.orson.tvplayer.*;
import org.orson.tvplayer.data.local.*;
import org.orson.tvplayer.data.metadata.*;
import org.orson.tvplayer.data.settings.*;
import coil.network.RealNetworkObserver;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import java.util.function.BooleanSupplier;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE,qualifiers="w960dp-h540dp-land-xhdpi")
public class MatchUiTest {
 MatchCenter dialog;
 private void tap(Activity a,org.orson.tvplayer.ui.screens.LibraryAction action)throws Exception{
   if(!Boolean.getBoolean("orson.menu.dex")){action.run.invoke();return;}
   Button button=new Button(a);
   button.setText((String)action.getClass().getField("label").get(action));
   a.setContentView(button);assertEquals("智能影片匹配中心",button.getText().toString());
   int[] closed={0};
   kotlin.jvm.functions.Function0 hide=()->{closed[0]++;return kotlin.Unit.INSTANCE;};
   Class<?> cls=Class.forName("org.orson.tvplayer.ui.screens.HomeScreenKt$$ExternalSyntheticLambda13");
   kotlin.jvm.functions.Function0 onClick=(kotlin.jvm.functions.Function0)cls.getConstructor(Object.class,Object.class,int.class).newInstance(hide,action,1);
   button.setOnClickListener(v->onClick.invoke());
   assertTrue(button.performClick());
   assertEquals(1,closed[0]);
 }
 Object opened; int requests;
 private View find(View v,String prefix) {
    if(v instanceof TextView && ((TextView)v).getText().toString().startsWith(prefix))return v;
    if(v instanceof ViewGroup){
       ViewGroup group=(ViewGroup)v;
       for(int i=0;i<group.getChildCount();i++){View match=find(group.getChildAt(i),prefix);if(match!=null)return match;}
    }
    return null;
 }
 private View view(String text){return find(dialog.getWindow().getDecorView(),text);}
 private void await(String label)throws Exception{
   for(int n=0;n<1500;n++){
      Shadows.shadowOf(Looper.getMainLooper()).idle();
      if(view(label)!=null)return;
      Thread.sleep(10);
   }
   throw new AssertionError("not visible "+label);
 }
 private void clickRow(String text)throws Exception{
   await(text);
   View row=(View)view(text).getParent();
   ListView list=(ListView)row.getParent();
   assertTrue(list.performItemClick(row,0,0));
 }
 @Test public void folders() {
    assertEquals("风云再起",FolderTitle.fromPath("国产/风云再起 (2017)/FYZQ.mkv","fyzq"));
    assertEquals("风云再起",FolderTitle.fromPath("国产/风云再起 (2017)/FengYunZaiQi.mkv","fengyunzaiqi"));
    assertNull(FolderTitle.fromPath("国产/风云再起 (2017)/FengYun.mkv","fengyun"));
    // A fully matching folder outranks an unrelated known short code.
    assertEquals("无极道",Initials.forName("WJD.mkv",null,"国产/无极道 (2023)/WJD.mkv").titles[0]);
    assertEquals("英雄",Initials.forName("YX.mkv",null,"国产/英雄 (2002)/YX.mkv").titles[0]);
    assertNull(FolderTitle.fromPath("国产/账户资料/zhzl.mkv","zhzl"));
    assertNull(FolderTitle.fromPath("国产/其他影片/FYZQ.mkv","fyzq"));
    assertNull(FolderTitle.fromPath("smb://user@nas/风云再起/FYZQ.mkv","fyzq"));
 }
 @Test public void openMixedLibraryTwiceAndReturn()throws Exception{
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    MatchCenter.attach(a);
    MediaItemEntity bad=new MediaItemEntity(){
        public String getRelativePath(){throw new IllegalArgumentException("unreadable path");}
    };
    bad.id=1;bad.fileName="broken.mkv";bad.title="原始标题";
    MediaItemEntity episode=new MediaItemEntity();
    episode.id=2;episode.fileName="01.mkv";episode.path="QYN {tmdb-12345}/Season 03/01.mkv";
    for(int i=0;i<2;i++){
        tap(a,MatchCenter.action(Arrays.asList(null,bad,episode),new AppSettings(),new AppContainer(),id->null));
        dialog=(MatchCenter)ShadowDialog.getLatestDialog();
        await("电影   原始标题");await("剧集   庆余年   ·   第 3 季  第 1 集");
        clickRow("broken.mkv");await("无法自动提取片名");
        dialog.onBackPressed();await("01.mkv");
        dialog.onBackPressed();assertFalse(dialog.isShowing());
    }
 }
 @Test public void queueFailureCanRetry()throws Exception{
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    MatchCenter.attach(a);
    List<MediaItemEntity> unstable=new ArrayList<MediaItemEntity>(){
        boolean first=true;
        public Iterator<MediaItemEntity> iterator(){
            if(first){first=false;throw new ConcurrentModificationException();}
            return super.iterator();
        }
    };
    tap(a,MatchCenter.action(unstable,new AppSettings(),new AppContainer(),id->null));
    dialog=(MatchCenter)ShadowDialog.getLatestDialog();
    await("重试");view("重试").performClick();await("此分类暂无影片");
    view("返回").performClick();assertFalse(dialog.isShowing());
 }
 @Test public void numberOnlyFolder()throws Exception{
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    MatchCenter.attach(a);
    AppContainer repo=new AppContainer();
    RealNetworkObserver net=new RealNetworkObserver();
    net.listener=new TmdbApiClient(){
        public ArrayList<TmdbTitle> searchLocalized(String kind,String query,Integer year,String key,String lang){
           assertNotSame(Looper.getMainLooper(),Looper.myLooper());
           assertEquals("tv",kind);assertEquals("庆余年",query);requests++;
           TmdbTitle t=new TmdbTitle();t.id=42;t.title="庆余年";t.year=2019;t.overview="模拟剧集";
           return new ArrayList<>(Collections.singleton(t));
        }
    };
    repo.settingsRepository=net;
    List<MediaItemEntity> shows=new ArrayList<>();
    for(int i=1;i<=3;i++){
        MediaItemEntity row=new MediaItemEntity();row.id=i;row.fileName=i+".mkv";row.path="QYN/"+row.fileName;row.title="旧标题";
        if(i==3)row.path="QYN/S02/3.mkv";
        shows.add(row);
    }
    AppSettings settings=new AppSettings();settings.tmdbApiKey="test-only";
    tap(a,MatchCenter.action(shows,settings,repo,id->null));
    dialog=(MatchCenter)ShadowDialog.getLatestDialog();
    await("1.mkv");assertEquals(0,requests);
    clickRow("1.mkv");await("找到 1");assertEquals(1,requests);
    clickRow("TMDB 42");
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    AlertDialog peers=ShadowAlertDialog.getLatestAlertDialog();
    assertEquals("选择这 2 集",peers.getButton(DialogInterface.BUTTON_POSITIVE).getText().toString());
    peers.getButton(DialogInterface.BUTTON_POSITIVE).performClick();await("保存已选");
    view("保存已选").performClick();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
    await("已保存 2");
    dialog.dismiss();
 }
 @Test public void openSearchBackSaveAndDetail()throws Exception{
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    MatchCenter.attach(a);
    AppContainer repo=new AppContainer();
    RealNetworkObserver net=new RealNetworkObserver();
    net.listener=new TmdbApiClient(){
        public ArrayList<TmdbTitle> searchLocalized(String kind,String query,Integer year,String key,String lang){
           assertNotSame(Looper.getMainLooper(),Looper.myLooper());
           assertTrue(query.equals("流浪地球2")||query.equals("星际穿越")); requests++;
           TmdbTitle t=new TmdbTitle();t.id=7;t.title="流浪地球2";t.year=2023;t.overview="模拟资料";
           return new ArrayList<>(Collections.singleton(t));
        }
    };
    repo.settingsRepository=net;
    MediaItemEntity first=new MediaItemEntity();first.id=991L;first.title="LLDQ2";first.fileName="LLDQ2.2023.mkv";
    AppSettings settings=new AppSettings();settings.tmdbApiKey="test-only";
    tap(a,MatchCenter.action(Collections.singletonList(first),settings,repo,id->{opened=id;return null;}));
    dialog=(MatchCenter)ShadowDialog.getLatestDialog();
    await("LLDQ2.2023.mkv");assertEquals(0,requests);
    clickRow("LLDQ2.2023.mkv");await("找到 1");assertEquals(1,requests);
    ((EditText)view("流浪地球2")).setText("XJCY");view("搜索").performClick();await("星际穿越");
    dialog.onBackPressed();
    clickRow("LLDQ2.2023.mkv");await("找到 1");
    clickRow("TMDB 7");await("保存已选");
    view("保存已选").performClick();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
    await("已保存 1");
    clickRow("✓ 已保存");await("详情");view("详情").performClick();
    assertEquals(991L,opened);
    assertFalse(dialog.isShowing());
 }
 @Test public void batchStagesAndRemembersOneSeason()throws Exception{
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    MatchCenter.attach(a);
    AppContainer repo=new AppContainer();
    RealNetworkObserver net=new RealNetworkObserver();
    net.listener=new TmdbApiClient(){
        public ArrayList<TmdbTitle> searchLocalized(String kind,String query,Integer year,String key,String lang){
           assertNotSame(Looper.getMainLooper(),Looper.myLooper());
           assertEquals("tv",kind);assertEquals("庆余年",query);requests++;
           TmdbTitle t=new TmdbTitle();t.id=42;t.title="庆余年";t.year=2019;t.overview="模拟剧集";
           return new ArrayList<>(Collections.singleton(t));
        }
    };
    repo.settingsRepository=net;
    List<MediaItemEntity> shows=new ArrayList<>();
    for(int i=1;i<=3;i++){
        MediaItemEntity row=new MediaItemEntity();row.id=i;row.fileName=i+".mkv";row.path="QYN/"+row.fileName;row.title="旧标题";
        row.server=11;
        shows.add(row);
    }
    AppSettings settings=new AppSettings();settings.tmdbApiKey="test-only";
    tap(a,MatchCenter.action(shows,settings,repo,id->null));
    dialog=(MatchCenter)ShadowDialog.getLatestDialog();
    await("1.mkv");assertEquals(0,requests);
    MatchMemory.init(a);MatchMemory.clear();
    assertTrue(view("批量重试").performClick());
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
    await("检查 1 组");await("保存已选");assertEquals(1,requests);
    MediaItemEntity next=new MediaItemEntity(); next.server=11;next.id=4;next.fileName="4.mkv"; next.path="QYN/S02/4.mkv";
    ParsedMediaFilename parsed=new ParsedMediaFilename();parsed.rawFileName=next.fileName;
    parsed=FolderLookup.adjust(parsed,next.path,1);
    assertTrue(parsed.isTvShow);
    assertNull(MatchMemory.recall(next,parsed));
    view("保存已选").performClick();
    Shadows.shadowOf(Looper.getMainLooper()).idle();
    ShadowAlertDialog.getLatestAlertDialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick();
    await("已保存 3");
    for(int i=0;i<100 && MatchMemory.recall(next,parsed)==null;i++)Thread.sleep(10);
    assertNotNull(MatchMemory.recall(next,parsed));
    next.server++;assertNull(MatchMemory.recall(next,parsed));next.server--;
    parsed.tmdbId=8;assertNull(MatchMemory.recall(next,parsed));parsed.tmdbId=null;
    next.path="电视剧/QYN/S02/4.mkv";assertNull(MatchMemory.recall(next,parsed));
    next.path="QYN/S02/4.mkv";
    MatchMemory.clear();assertNull(MatchMemory.recall(next,parsed));
    dialog.dismiss();
 }
 @Test public void noBundledKeyNoSearch()throws Exception{
    Activity a=Robolectric.buildActivity(Activity.class).setup().get();
    MatchCenter.attach(a);
    MediaItemEntity first=new MediaItemEntity();first.id=11;first.title="LLDQ2";first.fileName="LLDQ2.2023.mkv";
    AppSettings settings=new AppSettings();settings.tmdbApiKey=" ";
    AppContainer repo=new AppContainer();
    RealNetworkObserver net=new RealNetworkObserver();
    net.listener=new TmdbApiClient(){
        public ArrayList<TmdbTitle> searchLocalized(String k,String q,Integer y,String key,String lang){
           requests++;return new ArrayList<>();
        }
    };
    repo.settingsRepository=net;
    tap(a,MatchCenter.action(Collections.singletonList(first),settings,repo,id->null));
    dialog=(MatchCenter)ShadowDialog.getLatestDialog();
    await("LLDQ2.2023.mkv");
    view("批量重试").performClick();await("请先在设置中");
    clickRow("LLDQ2.2023.mkv");await("请先在设置中");
    assertEquals(0,requests);dialog.dismiss();
 }
}
