package tv.orson;
import org.orson.tvplayer.data.local.MediaItemEntity;
import java.util.*;
public class MatchQueueStress {
 public static void main(String[] args){
   List<MediaItemEntity> library=new ArrayList<>();
   for(int server=0;server<200;server++){
     for(int ep=1;ep<=16;ep++){
       MediaItemEntity row=new MediaItemEntity();
       row.server=server;
       row.id=library.size()+1;
       row.fileName=ep+".mkv";
       row.path="电视剧/庆余年 (2019)/第2季/"+row.fileName;
       library.add(row);
     }
     for(String path:new String[]{"电影/星际穿越 (2014)/正片.mkv","null.mkv","电影/movie.mkv","QYN {tmdb-12345}/Season 03/01.mkv"}){
       MediaItemEntity row=new MediaItemEntity();
       row.id=library.size()+1;
       row.server=server;row.path=path;row.fileName=path.substring(path.lastIndexOf('/')+1);
       library.add(row);
     }
   }
   for(int i=0;i<3;i++){
     MatchQueue queue=new MatchQueue(library);
     if(queue.groups[0].size()!=4000||queue.groups[3].size()!=4000)throw new AssertionError("lost rows");
     for(int id=0;id<4000;id+=20){
       if(queue.peers(library.get(id)).size()!=15)throw new AssertionError("peer count");
       for(long peer:queue.peers(library.get(id)))if(peer<=id+1||peer>id+16)throw new AssertionError("incorrect server");
       if(!queue.caption(library.get(id)).contains("庆余年")||!queue.caption(library.get(id+16)).contains("星际穿越"))throw new AssertionError("caption");
     }
   }
   System.out.println("3 passes of 4000 rows, 200 independent episode groups each");
 }
}
