package tv.orson;

import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.metadata.TmdbTitle;
import java.util.*;

/** A snapshot of the local library, discarded when the dialog is closed. */
public final class MatchQueue {
    final List<MediaItemEntity>[] groups;
    final Map<Long,String> reasons=new HashMap<>();
    final Map<Long,MediaItemEntity> byId=new HashMap<>();
    final Set<Long> conflicts=new HashSet<>(),multi=new HashSet<>();
    static String directory(MediaItemEntity m){
        String path=m.getRelativePath();
        if(path==null||path.length()>1800||path.contains("://")||path.indexOf('@')>=0)return null;
        path=path.replace('\\','/');
        int end=path.lastIndexOf('/');
        return end<1?null:m.getServerId()+"|"+path.substring(0,end);
    }
    final Map<Long,FolderLookup> folders=new HashMap<>();
    // The media library already groups named episodes by effectiveSeriesKey.
    // Keep a separate server scope and reuse that identity even across season folders.
    final Map<String,List<Long>> shows=new LinkedHashMap<>();
    final Map<Long,List<Long>> members=new HashMap<>();
    static final int SHOWS=4;
    public static boolean eligible(MediaItemEntity item){
        return item!=null&&!known(item)&&blank(item.getDoubanId())&&blank(item.getImdbId())&&
                !FilmNames.tagged(item.getFileName())&&!FilmNames.tagged(item.getRelativePath());
    }
    static String libraryKey(MediaItemEntity item){
        if(!item.isTvShow())return null;
        String key=item.getEffectiveSeriesKey();
        if(blank(key)||key.length()>1024||key.contains("://")||key.contains("@"))return null;
        key=key.trim().toLowerCase(Locale.ROOT);
        if(key.matches("(?:title_)?(?:|[0-9]{1,3}|null|unknown|untitled|未命名|未知|剧集|电视剧|待整理|合集|season[ _-]*[0-9]+)"))return null;
        return item.getServerId()+"|db|"+key;
    }
    static int season(MediaItemEntity item,FolderLookup f){
        Integer n=item.getSeason();
        return n!=null?n:f!=null&&f.season!=null?f.season:1;
    }
    private void group(MediaItemEntity item){
        try{
            if(!eligible(item))return;
            FolderLookup f=folders.get(item.getId());
            String key=libraryKey(item);
            if(key==null&&f!=null&&f.tv&&f.id==null&&f.imdb==null&&!conflicts.contains(item.getId())){
                String dir=directory(item);
                if(dir!=null)key=dir+"|folder|"+f.title;
            }
            if(key==null)return;
            List<Long> list=shows.computeIfAbsent(key,x->new ArrayList<>());
            list.add(item.getId());members.put(item.getId(),list);
        }catch(RuntimeException invalid){ /* Leave this row available for individual matching. */ }
    }
    String displayTitle(MediaItemEntity item){
        FolderLookup f=folders.get(item.getId());
        return f!=null&&!blank(f.title)?f.title:blank(item.getTitle())?item.getFileName():item.getTitle();
    }
    List<Long> related(MediaItemEntity m,boolean seasonOnly){
        List<Long> result=new ArrayList<>();
        List<Long> ids=members.get(m.getId());
        if(ids==null)return result;
        int sn=season(m,folders.get(m.getId()));
        for(long id:ids){
            if(id==m.getId()||selected.containsKey(id)||completed.contains(id))continue;
            MediaItemEntity other=byId.get(id);
            if(seasonOnly && season(other,folders.get(id))!=sn)continue;
            if(m.getYear()!=null&&other.getYear()!=null&&!m.getYear().equals(other.getYear())&&
                season(other,folders.get(id))==sn)continue;
            result.add(id);
        }
        return result;
    }
    List<Long> whole(MediaItemEntity m){return related(m,false);}
    boolean tv(MediaItemEntity m){
        FolderLookup folder=folders.get(m.getId());
        return m.isTvShow()||folder!=null&&folder.tv;
    }
    String caption(MediaItemEntity m){
        FolderLookup f=folders.get(m.getId());
        String title=f==null||known(m)?m.getTitle():f.title;
        String suffix=f!=null&&f.tv?"   ·   第 "+f.season+" 季  第 "+f.episode+
                (f.lastEpisode!=null?"–"+f.lastEpisode:"")+" 集"+EpisodeLabel.part(m.getFileName()):"";
        if(suffix.isEmpty()&&m.isTvShow()&&m.getEpisode()!=null)
            suffix="   ·   第 "+season(m,f)+" 季  第 "+m.getEpisode()+" 集";
        String why=reasons.get(m.getId());
        return (blank(title)?m.getFileName():title)+suffix+(why==null?"":"   ·   "+why);
    }
    List<Long> peers(MediaItemEntity m){return related(m,true);}
    final Map<Long,TmdbTitle> selected=new LinkedHashMap<>();
    final Set<Long> completed=new HashSet<>(), series=new HashSet<>();
    static final String[] labels={"待识别","缺海报","缺简介","全部","整剧"};
    static boolean blank(String value){return value==null || value.trim().isEmpty();}
    static boolean known(MediaItemEntity m){
        return "NFO".equals(m.getMetadataProvider()) ||
            m.getTmdbId()!=null && m.getTmdbId()>0 ||
            m.getMetadataExternalId()!=null && m.getMetadataExternalId()>0;
    }
    @SuppressWarnings("unchecked")
    MatchQueue(List<MediaItemEntity> all){
        groups=new List[]{new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>()};
        Map<String,SiblingHints> dirs=new HashMap<>();
        for(MediaItemEntity item:all){
            if(item==null||item.getId()<=0)continue;
            try{
                String key=directory(item);
                if(key!=null)dirs.computeIfAbsent(key,k->new SiblingHints()).addVideo(item.getFileName());
            }catch(RuntimeException ignored){}
        }
        for(MediaItemEntity item:all){
            if(item==null||item.getId()<=0)continue;
            if(!known(item)){
                groups[0].add(item);

                addFolderHint(item,dirs);
                group(item);
            }else if(item.isTvShow()&&item.getFileName()!=null&&item.getFileName().matches(".*[-~至到–—].*")){
                addFolderHint(item,dirs);
            }
            if(blank(item.getPosterUrl()))groups[1].add(item);
            if(blank(item.getOverview()))groups[2].add(item);
            byId.put(item.getId(),item);
            groups[3].add(item);
        }
        for(List<Long> ids:shows.values()){
            if(ids.size()<2)continue;
            // Remakes may share a key. When a season has conflicting years,
            // require the same year, including in the displayed episode count.
            Map<Integer,Integer> years=new HashMap<>();
            boolean conflict=false;
            for(long id:ids){
                MediaItemEntity row=byId.get(id);
                if(row.getYear()==null)continue;
                Integer old=years.put(season(row,folders.get(id)),row.getYear());
                if(old!=null&&!old.equals(row.getYear())){conflict=true;break;}
            }
            if(!conflict){groups[SHOWS].add(byId.get(ids.get(0)));continue;}
            Map<Integer,List<Long>> byYear=new LinkedHashMap<>();
            for(long id:ids){
                List<Long> subset=byYear.computeIfAbsent(byId.get(id).getYear(),v->new ArrayList<>());
                subset.add(id);members.put(id,subset);
            }
            for(List<Long> subset:byYear.values())
                if(subset.size()>1)groups[SHOWS].add(byId.get(subset.get(0)));
        }
        shows.clear();
    }
    private void addFolderHint(MediaItemEntity item,Map<String,SiblingHints> dirs){
        // A directory hint is optional. Keep the row searchable by hand if its path is invalid.
        try{
            SiblingHints context=dirs.get(directory(item));
            if(context!=null&&context.mixed)conflicts.add(item.getId());
            if(context!=null&&context.videos>1)multi.add(item.getId());
            FolderLookup f=FolderLookup.read(item.getFileName(),item.getRelativePath(),item.isTvShow()?1:0,context);
            if(!known(item)&&FilmNames.tagged(item.getRelativePath())){
                reasons.put(item.getId(),"含外部编号，可用补全影片资料");
                if(f!=null)folders.put(item.getId(),f);
                return;
            }
            if(f==null){
                if(!known(item)){
                    if(context!=null&&context.mixed)reasons.put(item.getId(),"同目录剧名或季号冲突");
                    else if(!item.isTvShow()){
                        Initials code=Initials.forName(item.getFileName(),item.getYear(),item.getRelativePath());
                        if(code!=null&&!code.automatic())reasons.put(item.getId(),"缩写有歧义，请核对年份");
                        else if(item.getFileName()!=null&&item.getFileName().matches("[0-9]{1,3}\\..+"))reasons.put(item.getId(),"未找到可用剧名");
                    }
                }
                return;
            }
            if(f.fromSibling)reasons.put(item.getId(),"来自同目录剧名");
            else if(f.choices.length>1&&f.year==null)reasons.put(item.getId(),"缩写有多个候选");
            folders.put(item.getId(),f);
        }catch(RuntimeException malformedPath){
            // No path or filename in logs. caption() will use the library title.
        }
    }
    int firstGroup(){
        for(int i=0;i<3;i++)if(!groups[i].isEmpty())return i;
        return 3;
    }
    void saved(long id) {
        selected.remove(id);
        series.remove(id);
        completed.add(id);
    }
}
