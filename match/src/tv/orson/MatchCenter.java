package tv.orson;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import coil.network.RealNetworkObserver;
import org.orson.tvplayer.AppContainer;
import org.orson.tvplayer.data.local.*;
import org.orson.tvplayer.data.metadata.*;
import org.orson.tvplayer.data.settings.AppSettings;
import org.orson.tvplayer.ui.screens.LibraryAction;
import java.io.*;
import java.lang.ref.WeakReference;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import kotlin.Unit;
import kotlin.coroutines.*;
import kotlin.coroutines.intrinsics.CoroutineSingletons;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import kotlinx.coroutines.JobKt;
import kotlinx.coroutines.scheduling.DefaultIoScheduler;

/** TV dialog. No service, polling or network activity on entry. */
public final class MatchCenter extends Dialog {
    private static WeakReference<Activity> host=new WeakReference<>(null);
    static Activity currentActivity(){return host.get();}
    public static void attach(Activity activity){host=new WeakReference<>(activity);}
    public static LibraryAction action(List<MediaItemEntity> items, AppSettings settings,
                                       AppContainer repo, Function1 details) {
        return new LibraryAction("智能影片匹配中心",new Function0(){
            public Object invoke(){
                Activity a=host.get();
                if(a!=null&&!a.isFinishing()&&!a.isDestroyed()){
                    new MatchCenter(a,items,settings.tmdbApiKey,repo,details).show();
                }
                return Unit.INSTANCE;
            }
        });
    }
    private static final int MATCH=-1,WRAP=-2, WHITE=0xffedf5ff,MUTED=0xffacc1da,
        CYAN=0xff7ad9ed, INK=0xff0b1624, PANEL=0xff132337, ACTIVE=0xff20405a;
    private final Activity activity;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final AppContainer repo;
    private final List<MediaItemEntity> items;
    private final String token;
    private final Function1 details;
    private MatchQueue queue;
    private LinearLayout root;
    private TextView status;
    private MediaItemEntity editing;
    private int group, position, revision, preview;
    private boolean saving, closed;
    private Future<?> request, artwork;
    private volatile boolean stopRequested;
    private boolean remember=true,retrying;
    private MatchCenter(Activity a,List<MediaItemEntity> data,String key,AppContainer r,Function1 open){
        super(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        activity=a; items=data; repo=r; token=key==null?"":key.trim(); details=open;
    }
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setOwnerActivity(activity);
        getWindow().setBackgroundDrawable(new ColorDrawable(INK));
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root=box(false); root.setPadding(dp(32),dp(20),dp(32),dp(17));
        setContentView(root);
        loadQueue();
    }
    private void loadQueue(){
        root.removeAllViews();
        root.addView(text("正在整理本地片库…",20,WHITE));
        io.execute(()->{
            final MatchQueue snapshot;
            try{
                snapshot=new MatchQueue(items);
            }catch(RuntimeException | LinkageError invalidLibrary){
                main.post(()->{
                    if(!alive())return;
                    LinearLayout row=heading("智能影片匹配中心");
                    TextView retry=button("重试",this::loadQueue);
                    spaced(row,retry);
                    spaced(row,button("返回",this::dismiss));
                    root.addView(text("暂时无法读取本地片库，请重试。",17,MUTED));
                    retry.requestFocus();
                });
                return;
            }
            main.post(()->{
                if(!alive())return;
                queue=snapshot; group=snapshot.firstGroup(); browse("");
            });
        });
    }
    private boolean alive(){return !closed && !activity.isFinishing()&&!activity.isDestroyed();}
    private void stopPreview(){
        preview++;
        main.removeCallbacksAndMessages(artToken);
        if(artwork!=null)artwork.cancel(true);

    }
    private void endSearch(){
        revision++; stopPreview();
        if(request!=null)request.cancel(true);
    }
    @Override public void dismiss(){
        stopRequested=true;closed=true;
        endSearch(); io.shutdownNow(); main.removeCallbacksAndMessages(null);
        super.dismiss();
    }
    @Override public void onBackPressed(){
        if(saving){
            stopRequested=true;
            status.setText(retrying?"正在停止检索，保留已找到的候选":"当前影片处理完毕后停止，剩余选择会保留");
            return;
        }
        if(editing!=null){browse("");return;}
        if(queue!=null&&!queue.selected.isEmpty()){
            new AlertDialog.Builder(activity,android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("放弃未保存的匹配？").setMessage("已选 "+queue.selected.size()+" 部，尚未写入片库。")
                .setNegativeButton("继续匹配",null).setPositiveButton("放弃并退出",(d,w)->dismiss()).show();
            return;
        }
        dismiss();
    }
    private int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    private LinearLayout box(boolean horizontal){
        LinearLayout l=new LinearLayout(activity); l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal)l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private TextView text(String value,int size,int color){
        TextView t=new TextView(activity); t.setText(value);t.setTextSize(size);t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);
        t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    private Drawable rounded(int color){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(6));return d;
    }
    private TextView button(String label,Runnable click){
        TextView b=text(label,14,WHITE);
        b.setPadding(dp(12),0,dp(12),0); b.setMinHeight(dp(38));b.setGravity(Gravity.CENTER);
        b.setBackground(rounded(PANEL));b.setFocusable(true);
        b.setOnFocusChangeListener((v,has)->{
            b.setTextColor(has?INK:WHITE);b.setBackground(rounded(has?CYAN:PANEL));
        });
        b.setOnClickListener(v->{if(!saving)click.run();});return b;
    }
    private void spaced(LinearLayout row,View v){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(WRAP,WRAP);
        params.setMarginStart(dp(7));row.addView(v,params);
    }
    private void expand(LinearLayout row,View v){
        row.addView(v,new LinearLayout.LayoutParams(0,WRAP,1));
    }
    private void grow(LinearLayout column,View v){
        column.addView(v,new LinearLayout.LayoutParams(MATCH,0,1));
    }
    private LinearLayout heading(String title){
        root.removeAllViews();LinearLayout row=box(true);
        expand(row,text(title,23,WHITE));root.addView(row,MATCH,dp(47));
        status=text("",14,MUTED);
        return row;
    }
    private ListView list(){
        ListView view=new ListView(activity);
        view.setSelector(rounded(ACTIVE));view.setDivider(new ColorDrawable(0xff223246));
        view.setDividerHeight(dp(1));view.setVerticalScrollBarEnabled(false);
        return view;
    }
    private abstract class Rows<T> extends BaseAdapter {
        final List<T> data;
        Rows(List<T> values){data=values;}
        public int getCount(){return data.size();}
        public T getItem(int index){return data.get(index);}
        public long getItemId(int index){return index;}
        public View getView(int index,View reuse,ViewGroup parent){
            LinearLayout row=(LinearLayout)reuse;
            if(row==null){
                row=box(false);row.setPadding(dp(14),dp(8),dp(14),dp(8));
                row.addView(text("",16,WHITE),MATCH,dp(24));
                row.addView(text("",13,MUTED),MATCH,dp(21));
            }
            bind(data.get(index),(TextView)row.getChildAt(0),(TextView)row.getChildAt(1));return row;
        }
        abstract void bind(T item,TextView title,TextView info);
    }
    private void browse(String message){
        endSearch();editing=null;
        LinearLayout top=heading("智能影片匹配中心");
        int count=queue.selected.size();
        spaced(top,button("匹配记忆",this::memorySettings));
        if(group==0&&!queue.groups[0].isEmpty())spaced(top,button("批量重试",this::retry));
        if(count>0)spaced(top,button("保存已选  "+count,this::confirm));
        spaced(top,button("返回",this::onBackPressed));
        LinearLayout bar=box(true);root.addView(bar,MATCH,dp(53));
        TextView tab=null;
        for(int i=0;i<queue.groups.length;i++){
            int idx=i;
            TextView b=button((group==i?"●  ":"")+MatchQueue.labels[i]+"  "+queue.groups[i].size(),
                    ()->{group=idx;position=0;browse("");});
            if(group==i){tab=b;b.setTextColor(CYAN);}
            spaced(bar,b);
        }
        List<MediaItemEntity> rows=queue.groups[group];
        ListView lv=list();
        lv.setAdapter(new Rows<MediaItemEntity>(rows){
            void bind(MediaItemEntity item,TextView title,TextView info){
                TmdbTitle mark=queue.selected.get(item.getId());
                boolean saved=queue.completed.contains(item.getId());
                title.setTextColor(mark!=null||saved?CYAN:WHITE);
                String first=mark==null?(saved?"✓ 已保存   ":"")+item.getFileName():"✓ 已选   "+label(mark);
                if(group==MatchQueue.SHOWS){
                    List<Long> ids=queue.members.get(item.getId());
                    int pending=0, chosen=0;
                    for(Long id:ids){
                        if(queue.selected.containsKey(id))chosen++;
                        else if(!queue.completed.contains(id))pending++;
                    }
                    title.setText(queue.displayTitle(item)+"   ·   "+ids.size()+" 集");
                    info.setText("待匹配 "+pending+" 集   ·   已选 "+chosen+" 集   ·   已保存 "+(ids.size()-pending-chosen)+" 集");
                    return;
                }
                title.setText(first);
                info.setText((queue.tv(item)?"剧集   ":"电影   ")+(mark==null?queue.caption(item):item.getFileName())+
                    (item.getYear()==null?"":"   ·   "+item.getYear())+("NFO".equals(item.getMetadataProvider())?"   ·   本地 NFO":""));
            }
        });
        lv.setOnItemClickListener((v,row,index,id)->{
            if(saving)return;
            position=index;
            MediaItemEntity rowItem=rows.get(index);
            if(group==MatchQueue.SHOWS){
                for(Long key:queue.members.get(rowItem.getId())){
                    if(!queue.completed.contains(key)&&!queue.selected.containsKey(key)){
                        choose(queue.byId.get(key));return;
                    }
                }
                status.setText("本组已全部选择或保存，可在「待识别」中调整单集");return;
            }
            choose(rowItem);
        });
        if(rows.isEmpty()){
            TextView empty=text("此分类暂无影片",18,MUTED);empty.setGravity(Gravity.CENTER);grow(root,empty);tab.requestFocus();
        }else{
            grow(root,lv);lv.setSelection(Math.min(position,rows.size()-1));lv.requestFocus();
        }
        status.setText(message.isEmpty()?"按确定选择影片，可连续匹配多部。保存后，重新打开本页即可刷新统计。":message);
        root.addView(status,MATCH,dp(32));
    }

    private void choose(MediaItemEntity item){
        editing=item;
        LinearLayout top=heading(group==MatchQueue.SHOWS?queue.displayTitle(item):item.getFileName());
        if(queue.selected.containsKey(item.getId()))spaced(top,button("取消已选",()->{queue.selected.remove(item.getId());browse("");}));
        spaced(top,button("详情",()->{if(!queue.selected.isEmpty()){status.setText("请先保存或取消已选匹配");return;}
            dismiss();details.invoke(Long.valueOf(item.getId()));}));
        spaced(top,button("返回列表",()->browse("")));
        LinearLayout fields=box(true); root.addView(fields,MATCH,dp(55));
        EditText query=new EditText(activity);
        query.setSingleLine(true);query.setTextSize(16);query.setTextColor(WHITE);query.setHint("输入片名");
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        expand(fields,query);
        LinearLayout body=box(true);grow(root,body);
        ListView lv=list();body.addView(lv,new LinearLayout.LayoutParams(0,MATCH,6));
        LinearLayout previewPanel=box(false);previewPanel.setGravity(Gravity.CENTER_HORIZONTAL);
        previewPanel.setPadding(dp(15),0,0,0);body.addView(previewPanel,new LinearLayout.LayoutParams(0,MATCH,4));
        ImageView image=new ImageView(activity);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        grow(previewPanel,image);
        TextView desc=text("",13,MUTED);desc.setMaxLines(3);previewPanel.addView(desc,MATCH,dp(61));
        root.addView(status,MATCH,dp(32));
        status.setText("正在整理片名…");
        int[] alias={0};
        List<String> terms=new ArrayList<>();
        TextView alternate=button("换片名",()->{});
        Runnable search=()->{
            if(!configured())return;
            String q=query.getText().toString().trim();
            if(q.isEmpty()||q.contains("/")||q.contains("@")||q.contains("?")||q.contains("=")||q.contains("\\")){
                status.setText("请只输入影片名称");return;
            }
            InputMethodManager ime=(InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if(ime!=null)ime.hideSoftInputFromWindow(query.getWindowToken(),0);
            endSearch();int ticket=revision;
            image.setImageDrawable(null);desc.setText("");lv.setAdapter(null);
            status.setText("正在搜索  "+q+"  ·  TMDB");
            boolean literal=terms.contains(q);
            request=io.submit(()->{
                try{
                    TmdbApiClient client=(TmdbApiClient)((RealNetworkObserver)repo.settingsRepository).listener;
                    Initials shortcut=queue.tv(item)?null:Initials.forName(q,null);
                    String key=q;
                    // Keep the original spelling reachable through 换片名 for literal titles.
                    String[] tvTerms=queue.tv(item)&&!literal?FolderLookup.shows(q):new String[0];
                    String[] expanded=shortcut!=null?shortcut.titles:tvTerms;
                    boolean typed=expanded.length>0 && !literal;
                    if(typed)key=expanded[0];
                    List<TmdbTitle> found=client.searchLocalized(queue.tv(item)?"tv":"movie",key,null,token,"zh-CN");
                    LinkedHashMap<Integer,TmdbTitle> unique=new LinkedHashMap<>();
                    for(TmdbTitle t:found)if(t!=null&&t.id>0)unique.put(t.id,t);
                    ArrayList<TmdbTitle> results=new ArrayList<>(unique.values());
                    if(item.getYear()!=null)Collections.sort(results,(a,b)->Boolean.compare(item.getYear().equals(b.getYear()),item.getYear().equals(a.getYear())));
                    main.post(()->{if(alive()&&revision==ticket){
                        if(typed){
                            terms.clear();
                            Collections.addAll(terms,expanded);terms.add(q);alias[0]=0;
                            query.setText(terms.get(0));
                            alternate.setVisibility(View.VISIBLE);
                        }
                        showResults(item,results,lv,image,desc);
                    }});
                }catch(Exception failure){
                    main.post(()->{if(alive()&&revision==ticket)status.setText("检索失败，请检查 TMDB 连接或从详情页选择其他来源");});
                }
            });
        };
        TextView next=alternate;
        next.setOnClickListener(v->{
            if(terms.isEmpty())return;
            alias[0]=(alias[0]+1)%terms.size();query.setText(terms.get(alias[0]));search.run();
        });
        spaced(fields,next);next.setVisibility(View.GONE);
        TextView go=button("搜索",search);spaced(fields,go);go.requestFocus();
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v,action,key)->{search.run();return true;});
        int ticket=++revision;
        request=io.submit(()->{
            final List<String> aliases;
            try{
                FolderLookup hint=queue.folders.get(item.getId());
                String title=hint!=null?hint.title:item.getTitle();
                aliases=Initials.suggestions(item.getFileName(),item.getYear(),queue.tv(item),title,item.getRelativePath());
                if((hint!=null&&hint.fromSibling)||(queue.members.containsKey(item.getId())&&
                    queue.members.get(item.getId()).size()>1&&FilmNames.safe(title)&&!MatchQueue.blank(title)&&
                    title.length()<=100&&!title.matches("[0-9]+")&&(hint==null||hint.choices.length<=1))){aliases.remove(title);aliases.add(0,title);}
                if(!queue.tv(item)){
                    Initials code=Initials.forName(item.getFileName(),item.getYear(),item.getRelativePath());
                    if(code!=null&&code.titles.length>1){
                        LocalEvidence.Choice evidence=LocalEvidence.disambiguate(code.titles,item.getDurationMs(),code.year);
                        String first=evidence==null?LocalEvidence.firstForYear(code.titles,code.year):evidence.title;
                        if(first!=null){aliases.remove(first);aliases.add(0,first);}
                    }
                }
            }catch(RuntimeException | LinkageError invalidHint){
                main.post(()->{
                    if(!alive()||ticket!=revision)return;
                    status.setText("无法自动提取片名，请手动输入后搜索");
                    query.requestFocus();
                });
                return;
            }
            main.post(()->{
                if(!alive()||ticket!=revision)return;
                terms.addAll(aliases);
                if(terms.size()>1)next.setVisibility(View.VISIBLE);
                if(query.length()==0){query.setText(terms.get(0));search.run();}
                else status.setText("按搜索键查看候选影片");
            });
        });
    }
    static String label(TmdbTitle t){
        return t.getLabel()+(t.getYear()==null?"":"   ·   "+t.getYear());
    }
    private void showResults(MediaItemEntity item,List<TmdbTitle> results,ListView lv,ImageView image,TextView desc){
        status.setText(results.isEmpty()?"暂无结果，试试换片名或手动输入":"找到 "+results.size()+" 个候选   ·   按确定加入已选，返回列表统一保存");
        if(results.isEmpty())return;
        lv.setAdapter(new Rows<TmdbTitle>(results){
            void bind(TmdbTitle t,TextView name,TextView info){
                name.setText(label(t));
                info.setText("TMDB "+t.id+(MatchQueue.blank(t.overview)?"":"   ·   "+t.overview));
            }
        });
        lv.setOnItemClickListener((v,row,index,id)->{
            if(editing!=item)return;
            TmdbTitle picked=results.get(index);
            List<Long> all=queue.whole(item);
            if(all.isEmpty()){select(item,picked,all);return;}
            List<Long> peers=queue.peers(item);
            String label=group==MatchQueue.SHOWS||peers.size()!=all.size()?"整剧 ":"选择这 ";
            AlertDialog.Builder dialog=new AlertDialog.Builder(activity,android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("将「"+picked.getLabel()+"」应用到哪些集？")
                .setMessage("仅加入待保存列表，跳过已匹配和已选的其他集。保留各集编号和观看进度。")
                .setNegativeButton("仅本集",(d,w)->select(item,picked,Collections.emptyList()))
                .setPositiveButton(label+(all.size()+1)+" 集",(d,w)->select(item,picked,all));
            if(!peers.isEmpty()&&peers.size()<all.size())
                dialog.setNeutralButton("本季 "+(peers.size()+1)+" 集",(d,w)->select(item,picked,peers));
            dialog.show();
        });
        lv.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int idx,long id){
                if(editing!=item||idx<0||idx>=results.size())return;
                TmdbTitle t=results.get(idx);desc.setText(t.overview);thumbnail(t.posterPath,image);
            }
        });
        lv.requestFocus();lv.setSelection(0);
    }
    private void select(MediaItemEntity item,TmdbTitle picked,List<Long> peers){
        if(!alive()||editing!=item)return;
        queue.selected.put(item.getId(),picked);
        if(queue.tv(item))queue.series.add(item.getId());
        for(Long id:peers){queue.series.add(id);queue.selected.put(id,picked);}
        browse("已选 "+label(picked)+(peers.isEmpty()?"":"  ·  "+(1+peers.size())+" 集")+"   ·   点击右上角「保存已选」写入片库");
    }
    private final Object artToken=new Object();
    private void thumbnail(String path,ImageView image){
        stopPreview();image.setImageDrawable(null);
        if(path==null||!path.matches("/[a-zA-Z0-9_-]{1,96}\\.(jpg|png|webp)"))return;
        int ticket=preview;
        main.postAtTime(()->{
            if(!alive()||ticket!=preview)return;
            artwork=io.submit(()->{
                HttpURLConnection c=null;
                try{
                    c=(HttpURLConnection)new URL("https://image.tmdb.org/t/p/w185"+path).openConnection();
                    c.setConnectTimeout(2100);c.setReadTimeout(2100);c.setInstanceFollowRedirects(false);
                    if(c.getResponseCode()!=200)return;
                    try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        byte[] chunk=new byte[4096]; int n;
                        while((n=in.read(chunk))!=-1){if(out.size()+n>384*1024||Thread.interrupted())return;out.write(chunk,0,n);}
                        byte[] bytes=out.toByteArray();
                        BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;
                        BitmapFactory.decodeByteArray(bytes,0,bytes.length,b);
                        if(b.outWidth<1||b.outHeight<1||b.outWidth>384||b.outHeight>640)return;
                        b.inJustDecodeBounds=false;
                        Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,b);
                        main.post(()->{if(alive()&&ticket==preview)image.setImageBitmap(bitmap);});
                    }
                }catch(Exception unavailable){/* Titles and years remain selectable offline. */}
                finally{if(c!=null)c.disconnect();}
            });
        },artToken,SystemClock.uptimeMillis()+240);
    }
    private boolean configured(){
        if(!token.isEmpty())return true;
        status.setText("请先在设置中填写自己的 TMDB 密钥");
        return false;
    }
    private void retry(){
        if(!configured())return;
        new AlertDialog.Builder(activity,android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("批量重试待识别影片")
            .setMessage("按列表顺序检查最多 12 部或组，优先处理还没试过的条目。同目录同季只查一次。候选加入已选，核对后再保存。")
            .setNegativeButton("取消",null).setPositiveButton("开始检索",(d,w)->{
                saving=true;retrying=true;stopRequested=false;
                heading("正在查找候选");grow(root,status);
                status.setText("按返回键停止");io.execute(this::retryPending);
            }).show();
    }
    private final Set<Long> attempted=new HashSet<>();
    private void retryPending(){
        int tried=0,found=0,failed=0;
        try{
            TmdbApiClient client=(TmdbApiClient)((RealNetworkObserver)repo.settingsRepository).listener;
            if(client==null)throw new IllegalStateException();
            Set<Long> visited=new HashSet<>();
            for(int pass=0;pass<2;pass++)for(MediaItemEntity item:queue.groups[0]){
                if(stopRequested||Thread.currentThread().isInterrupted()||tried>=12||failed>=2)break;
                long id=item.getId();
                if((pass==0)==attempted.contains(id)||queue.completed.contains(id)||
                   queue.selected.containsKey(id)||visited.contains(id))continue;
                attempted.add(id);visited.add(id);tried++;
                String msg="正在检索  "+tried+" / 12    "+item.getFileName()+"    ·    返回停止";
                main.post(()->{if(alive()&&retrying&&!stopRequested)status.setText(msg);});
                try{
                    FolderLookup f=queue.folders.get(id);
                    if(item.getTmdbId()!=null||!MatchQueue.blank(item.getImdbId())||FilmNames.tagged(item.getRelativePath())||
                       f!=null&&(f.id!=null||f.imdb!=null)){
                        queue.reasons.put(id,"已有编号，请使用补全影片资料");continue;
                    }
                    if(queue.conflicts.contains(id)){queue.reasons.put(id,"同目录冲突，请单独选择");continue;}
                    boolean tv=queue.tv(item);
                    String title=f!=null?f.title:item.getTitle();
                    Integer year=f!=null&&f.year!=null?f.year:item.getYear();
                    ParsedMediaFilename parsed=new ParsedMediaFilename(item.getFileName(),title==null?"":title,year,tv,
                        f!=null?f.season:null,f!=null?f.episode:null,null,Collections.emptyList(),Collections.emptyList(),Collections.emptyList(),null,null);
                    parsed.lookupPath=item.getRelativePath();
                    FilmResolver.duration(item,parsed);
                    parsed.ignoreFolder=f==null&&queue.multi.contains(id);
                    List<Long> peers=queue.peers(item);
                    visited.addAll(peers);attempted.addAll(peers);
                    TmdbTitle hit=tv?SeriesLookup.resolve(client,parsed,token):FilmResolver.suggest(client,parsed,token);
                    if(hit==null){queue.reasons.put(id,"未找到唯一可靠结果，请核对片名或年份");continue;}
                    queue.selected.put(id,hit);
                    if(tv)queue.series.add(id);
                    for(Long peer:peers){queue.selected.put(peer,hit);queue.series.add(peer);}
                    found+=1+peers.size();
                }catch(IOException offline){
                    failed++;queue.reasons.put(id,"网络请求失败，稍后重试");
                    if(failed>=2)break;
                }catch(RuntimeException invalid){failed++;queue.reasons.put(id,"无法解析，请手动输入");}
                if(failed>=2)break;
            }
        }catch(RuntimeException|LinkageError unavailable){failed++;}
        String result=(stopRequested?"已停止   ·   ":"")+"检查 "+tried+" 组   ·   已选 "+found+" 条"+
            (failed==0?"":"   ·   请求或解析失败 "+failed+" 次")+(found==0?"":"   ·   请核对后保存");
        main.post(()->{if(alive()){saving=false;retrying=false;browse(result);}});
    }
    private void memorySettings(){
        new AlertDialog.Builder(activity,android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("匹配记忆")
            .setMessage("保存时可记住同一服务器、同一剧目录或电影目录中的缩写。清除记忆不会修改已入库的资料和播放进度。")
            .setNegativeButton("返回",null)
            .setPositiveButton("清除记忆",(d,w)->io.execute(()->{
                MatchMemory.clear();
                main.post(()->{if(alive())status.setText("已清除匹配记忆");});
            })).show();
    }
    private void confirm(){
        CheckBox keep=new CheckBox(activity);
        keep.setText("记住此目录的剧集或影片缩写");keep.setChecked(remember);keep.setTextColor(WHITE);
        new AlertDialog.Builder(activity,android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("保存 "+queue.selected.size()+" 部影片的匹配？")
            .setMessage("将替换这些影片在本机的资料，保留观看进度。请先确认片名和年份。")
            .setView(keep)
            .setNegativeButton("再检查一下",null)
            .setPositiveButton("保存",(d,w)->{
                remember=keep.isChecked();saving=true;stopRequested=false;
                heading("保存影片匹配");grow(root,status);
                root.addView(text("按返回键可在当前影片处理完毕后停止",14,MUTED));
                saveNext(new ArrayList<>(queue.selected.keySet()),0,0);
            }).show();
    }
    private Object[] batch;
    private TmdbTitle lastShow;
    private void saveNext(List<Long> ids,int index,int done){
        if(!alive())return;
        if(stopRequested && index<ids.size()){
            batch=null;lastShow=null;saving=false;browse("已停止   ·   保存成功 "+done+" 部，剩余选择已保留");return;
        }
        if(index==ids.size()){
            batch=null;lastShow=null;saving=false;browse("已保存 "+done+" 部"+(done==ids.size()?"":"   ·   失败的影片仍在已选中，可重试"));return;
        }
        Long id=ids.get(index);
        TmdbTitle t=queue.selected.get(id);
        status.setText((index+1)+" / "+ids.size()+"    "+label(t));
        Continuation result=new Continuation(){
            public CoroutineContext getContext(){return EmptyCoroutineContext.INSTANCE;}
            public void resumeWith(Object ok){
                main.post(()->{
                    if(!alive())return;
                    boolean success=Boolean.TRUE.equals(ok);
                    if(success){
                        boolean tv=queue.series.contains(id);
                        MediaItemEntity savedItem=queue.byId.get(id);
                        boolean keep=remember;
                        if(savedItem!=null)io.execute(()->MatchMemory.remember(savedItem,tv,t.id,keep));
                        queue.saved(id);
                    }
                    saveNext(ids,index+1,success?done+1:done);
                });
            }
        };
        try{
            boolean tv=queue.series.contains(id);
            ManualMetadataCandidate candidate=new ManualMetadataCandidate(t.id,t.getLabel(),"",t.getYear(),tv);
            MediaLibraryRepository$applyMetadataMatch$2 task=
                new MediaLibraryRepository$applyMetadataMatch$2(repo,id,token,candidate,null);
            if(tv){
                if(t!=lastShow){lastShow=t;batch=new Object[1];}
                task.groupBatch=batch;
                task.pendingOnly=queue.members.containsKey(id);
            }
            Object state=JobKt.withContext(DefaultIoScheduler.INSTANCE,task,result);
            if(state!=CoroutineSingletons.COROUTINE_SUSPENDED)result.resumeWith(state);
        }catch(Exception failure){result.resumeWith(false);}
    }
}
