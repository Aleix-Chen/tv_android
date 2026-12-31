package tv.orson;

import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.metadata.TmdbTitle;
import java.util.*;

/** A snapshot of the local library, discarded when the dialog is closed. */
final class MatchQueue {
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
    final Map<String,List<Long>> seasons=new HashMap<>();
    private static String bucket(MediaItemEntity m,FolderLookup f){
        String path=m.getRelativePath().replace('\\','/');
        return m.getServerId()+"|"+f.season+"|"+path.substring(0,path.lastIndexOf('/'));
    }
    boolean tv(MediaItemEntity m){
        FolderLookup folder=folders.get(m.getId());
        return folder==null?m.isTvShow():folder.tv;
    }
    String caption(MediaItemEntity m){
        FolderLookup f=folders.get(m.getId());
        String title=f==null||known(m)?m.getTitle():f.title;
        String suffix=f!=null&&f.tv?"   ·   第 "+f.season+" 季  第 "+f.episode+
                (f.lastEpisode!=null?"–"+f.lastEpisode:"")+" 集"+EpisodeLabel.part(m.getFileName()):"";
        String why=reasons.get(m.getId());
        return (blank(title)?m.getFileName():title)+suffix+(why==null?"":"   ·   "+why);
    }
    List<Long> peers(MediaItemEntity m){
        List<Long> result=new ArrayList<>();
        FolderLookup f=folders.get(m.getId());
        if(f==null||!f.tv||known(m)||f.id!=null||f.imdb!=null)return result;
        List<Long> ids=seasons.get(bucket(m,f));
        if(ids!=null)for(long id:ids)if(id!=m.getId()&&!selected.containsKey(id)&&!completed.contains(id))result.add(id);
        return result;
    }
    final Map<Long,TmdbTitle> selected=new LinkedHashMap<>();
    final Set<Long> completed=new HashSet<>(), series=new HashSet<>();
    static final String[] labels={"待识别","缺海报","缺简介","全部"};
    static boolean blank(String value){return value==null || value.trim().isEmpty();}
    static boolean known(MediaItemEntity m){
        return "NFO".equals(m.getMetadataProvider()) ||
            m.getTmdbId()!=null && m.getTmdbId()>0 ||
            m.getMetadataExternalId()!=null && m.getMetadataExternalId()>0;
    }
    @SuppressWarnings("unchecked")
    MatchQueue(List<MediaItemEntity> all){
        groups=new List[]{new ArrayList<>(),new ArrayList<>(),new ArrayList<>(),new ArrayList<>()};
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
            }else if(item.isTvShow()&&item.getFileName()!=null&&item.getFileName().matches(".*[-~至到–—].*")){
                addFolderHint(item,dirs);
            }
            if(blank(item.getPosterUrl()))groups[1].add(item);
            if(blank(item.getOverview()))groups[2].add(item);
            byId.put(item.getId(),item);
            groups[3].add(item);
        }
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
            if(f.tv && !known(item) && (context==null||!context.mixed) && f.id==null && f.imdb==null && blank(item.getImdbId()) && !FilmNames.tagged(item.getRelativePath()))
                seasons.computeIfAbsent(bucket(item,f),k->new ArrayList<>()).add(item.getId());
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
