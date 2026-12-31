package tv.orson;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import org.orson.tvplayer.AppContainer;
import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.metadata.*;
import org.orson.tvplayer.data.nas.*;
import com.hierynomus.msdtyp.AccessMask;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.mssmb2.SMB2ShareAccess;
import com.hierynomus.smbj.share.DiskShare;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Runs on the library's IO dispatcher only. Directory hints live only for one scan.
 * There are no NFO reads, image transformations or discovery requests on the UI path. */
public final class Nfo {
    private static final int PHOTO_LIMIT=5*1024*1024;
    private static final long CACHE_LIMIT=96*1024*1024L;
    private static volatile Context app;
    private static long used = -1;
    public static void init(Context context){ app=context; }
    private static final class Entry {
        final String name;
        final int bytes;
        final long time;
        Entry(String name,long size,long time){ this.name=name; this.bytes=(int)size; this.time=time; }
        long revision(){return ((time*31)+bytes)*31+name.hashCode();}
    }
    private static final class Directory extends SiblingHints {
        final Map<String,Entry> files=new HashMap<>();
        Directory root;
        long signature;
        void add(String name,long size,long time) {
            if(name==null || name.startsWith(".") || name.indexOf('/')>=0 || name.indexOf('\\')>=0
                    || name.indexOf(':')>=0 || name.indexOf('\0')>=0) return;
            int dot=name.lastIndexOf('.');
            if(dot<1) return;
            String ext=NfoDocument.lower(name.substring(dot+1));
            if(MediaFileExtensions.VIDEO_EXTENSIONS.contains(ext)){
                addVideo(name);
                // Commutative so reordering a directory listing does not invalidate the cache.
                signature+=(size*31+time)*31+name.hashCode();
                return;
            }
            boolean nfo="nfo".equals(ext);
            if (!nfo && !"jpg".equals(ext) && !"jpeg".equals(ext) && !"png".equals(ext) && !"webp".equals(ext)) return;
            if(size<=0 || size>(nfo ? NfoDocument.LIMIT : PHOTO_LIMIT)) return;
            files.put(NfoDocument.lower(name),new Entry(name,size,time));
        }
        Entry photo(String base) {
            for(String ext : EXTENSIONS) {
                Entry e=files.get(base+ext);
                if (e!=null) return e;
            }
            return null;
        }
    }
    private static final String[] EXTENSIONS={".jpg",".jpeg",".png",".webp"};
    private static final Directory NONE = new Directory();

    public static int hint(Object listing){
        if(!(listing instanceof Directory))return 0;
        Directory d=(Directory)listing;
        if(d.root!=null||d.files.containsKey("tvshow.nfo"))return 1;
        if(d.videos==1&&d.files.containsKey("movie.nfo"))return -1;
        return d.consistent()?1:0;
    }
    /** Called with the exact SMB list already obtained by SmbNasClient.walk. */
    public static Object directory(List<FileIdBothDirectoryInformation> listing){
        try {
            Directory d=new Directory();
            for(FileIdBothDirectoryInformation info : listing) {
                if((info.getFileAttributes() & 0x410L)!=0)continue;
                String n=info.getFileName();
                if(n==null||n.startsWith("."))continue;
                int dot=n.lastIndexOf('.');
                if(dot<=0)continue;
                d.add(n,info.getEndOfFile(),info.getChangeTime()==null ? 0 : info.getChangeTime().toEpochMillis());
            }
            return d;
        } catch (RuntimeException malformed) { return NONE; }
    }
    // Attach only direct Season children. No parent traversal requests during SMB scans.
    public static void inherit(Object parent,String child,List<NasFileEntry> rows,int start){
        if(!(parent instanceof Directory)||child==null||rows.size()==start)return;
        Directory root=(Directory)parent;
        if(!root.files.containsKey("tvshow.nfo"))return;
        String path=child.replace('\\','/');
        if(!seasonDirectory(path,'/'))return;
        for(int i=start;i<rows.size();i++){
            NasFileEntry entry=rows.get(i);
            if(entry.relativePath==null||!(entry.nfoDirectory instanceof Directory)||entry.nfoDirectory==NONE)continue;
            String p=entry.relativePath.replace('\\','/');
            if(p.lastIndexOf('/')!=path.length()||!p.startsWith(path+"/"))continue;
            Directory d=(Directory)entry.nfoDirectory;
            if(!d.files.containsKey("tvshow.nfo"))d.root=root;
        }
    }
    private static boolean seasonDirectory(String path,char sep){
        int slash=path.lastIndexOf(sep);
        return slash>=0 && SiblingHints.SEASON_DIR.matcher(path.substring(slash+1)).matches();
    }
    private static final class Files {
        final Entry nfo, series, poster, fanart;
        Files(Directory d,String file,boolean tv) {
            String stem=NfoDocument.lower(file.substring(0,file.lastIndexOf('.')));
            Entry meta=d.files.get(stem+".nfo");
            series=tv?(d.root==null?d:d.root).files.get("tvshow.nfo"):null;
            if(meta==null && !tv && d.videos==1) meta=d.files.get("movie.nfo");
            nfo=meta;
            boolean shared=d.videos==1 || series!=null;
            Entry cover=d.photo(stem+"-poster");
            if(cover==null) cover=d.photo(stem);
            if(cover==null && shared) cover=d.photo("poster");
            if(cover==null && shared) cover=d.photo("cover");
            if(cover==null && series!=null && d.root!=null)cover=d.root.photo("poster");
            poster=cover;
            Entry bg=d.photo(stem+"-fanart");
            if(bg==null && shared) bg=d.photo("fanart");
            if(bg==null && shared) bg=d.photo("backdrop");
            if(bg==null && series!=null && d.root!=null)bg=d.root.photo("fanart");
            fanart=bg;
        }
        long revision() {
            long v=(nfo==null ? 0 : nfo.revision())*31 + (series==null ? 0 : series.revision());
            return ((v*31)+(poster==null?0:poster.revision()))*31+(fanart==null?0:fanart.revision());
        }
    }
    public static boolean local(MediaItemEntity item) {return "NFO".equals(item.getMetadataProvider());}
    private static boolean missing(String url) {
        return url!=null && url.startsWith("file:/") && !new File(URI.create(url)).isFile();
    }
    /** Only check changed sidecars or missing artwork on an explicit library operation. */
    public static boolean refresh(MediaItemEntity item) {
        try {
            if (missing(item.getPosterUrl()) || missing(item.getBackdropUrl())) return true;
            if (item.nfoDirectory==null || item.nfoDirectory==NONE) return false;
            Files f=new Files((Directory)item.nfoDirectory,item.getFileName(),item.isTvShow());
            return (f.nfo!=null || f.series!=null) && !Long.valueOf(f.revision()).equals(item.getMetadataExternalId());
        } catch (RuntimeException ignored){ return false; }
    }

    // Process-local scan backoff only. Manual searches and explicit supplementation bypass it.
    private static final Map<String,Long> misses=new java.util.LinkedHashMap<String,Long>(){
        @Override protected boolean removeEldestEntry(Map.Entry<String,Long> eldest){return size()>2048;}
    };
    private static String missKey(MediaItemEntity item){
        if(item==null||!(item.nfoDirectory instanceof Directory)||item.nfoDirectory==NONE||
            item.getTmdbId()!=null||item.getMetadataExternalId()!=null||local(item)||
            item.getImdbId()!=null&&!item.getImdbId().isEmpty())return null;
        Directory d=(Directory)item.nfoDirectory;
        String path=item.getRelativePath();
        if(path==null||path.length()>800||path.contains("://")||path.contains("@")||
            d.root!=null||d.files.containsKey("tvshow.nfo")||d.files.containsKey("movie.nfo"))return null;
        int dot=item.getFileName().lastIndexOf('.');
        if(dot<1||d.files.containsKey(NfoDocument.lower(item.getFileName().substring(0,dot))+".nfo"))return null;
        return SiblingHints.memoryRevision.get()+"|"+item.getServerId()+"|"+d.signature+"|"+path;
    }
    public static void miss(MediaItemEntity item){
        try{
            String key=missKey(item);
            if(key!=null)synchronized(misses){misses.put(key,System.nanoTime());}
        }catch(RuntimeException ignored){}
    }
    public static boolean skipRepeat(MediaItemEntity item){
        try{
            String key=missKey(item);
            if(key==null)return false;
            Long stamp;
            synchronized(misses){stamp=misses.get(key);}
            return stamp!=null && System.nanoTime()-stamp<600_000_000_000L;
        }catch(RuntimeException ignored){return false;}
    }

    private static final class Session {
        long failedServer, retryAt;
        Entry lastSeries;
        String parentKey;
        Directory lastParent;
        int probes;
        final Map<String,String> headers=new HashMap<>();
        NfoDocument show;
        Source connect(AppContainer repo, MediaItemEntity item) throws Exception {
            long id=item.getServerId();
            if (id!=0 && failedServer==id && retryAt>System.nanoTime())
                throw new IOException("Recently offline");
            try {
                return new Source(repo,item);
            } catch (RuntimeException error) {
                if (id!=0) { failedServer=id; retryAt=System.nanoTime()+20_000_000_000L; }
                throw error;
            }
        }
        NfoDocument series(Source src,Entry file){
            if (file==null) return null;
            if (file!=lastSeries) {
                lastSeries=file;
                show=null;
                try {
                    NfoDocument candidate=NfoDocument.read(src.read(file));
                    if (candidate.show) show=candidate;
                } catch(Exception ignored) {}
            }
            return show;
        }
    }

    private static final class Source {
        final DiskShare share;
        final String parent;
        Source(AppContainer repo,MediaItemEntity item) throws Exception {
            if(item.getServerId()!=0) {
                String relative=item.getRelativePath().replace('/','\\');
                int sep=relative.lastIndexOf('\\');
                parent=sep<0 ? "" : relative.substring(0,sep);
                if (parent.startsWith("\\") || parent.contains(":") || ("\\"+parent+"\\").contains("\\..\\"))
                    throw new IOException("Bad path");
                NasServerConfig config=(NasServerConfig)((Map<?,?>)repo.lanNasDiscoveryScanner).get(item.getServerId());
                if(config==null) throw new IOException("Missing server");
                share=repo.smbNasClient.getOrConnectDiskShare(config,null);
                if (share==null) throw new IOException("Unavailable");
            } else {
                URI uri=URI.create(item.getUri());
                if (!"file".equals(uri.getScheme())) throw new IOException("Unsupported");
                File f=new File(uri).getCanonicalFile();
                if (!f.getName().equals(item.getFileName()) || f.getParent()==null) throw new IOException("Bad filename");
                parent=f.getParent();
                share=null;
            }
        }
        Source(Source src,String parent){this.parent=parent;share=src.share;}
        Source showRoot()throws IOException{
            char sep=share==null?File.separatorChar:'\\';
            int slash=parent.lastIndexOf(sep);
            if(slash<1||!seasonDirectory(parent,sep))throw new IOException("Invalid season");
            String root=parent.substring(0,slash);
            if(root.equals(".")||root.equals("..")||root.endsWith("\\."))throw new IOException("Bad root");
            return new Source(this,root);
        }
        Directory listing(){
            if(share!=null)return (Directory)directory(share.list(parent));
            Directory d=new Directory();
            File[] files=new File(parent).listFiles();
            if(files!=null)for(File file:files)if(file.isFile())d.add(file.getName(),file.length(),file.lastModified());
            return d;
        }
        Directory list(AutoMetadataScraper$Batch batch, long server) {
            // Metadata supplementation has no scan listing. Reuse one folder at a time.
            String key=server+"/"+parent;
            if (key.equals(batch.nfoKey)) return (Directory)batch.nfoListing;
            batch.nfoKey=key;
            batch.nfoListing=NONE;
            Directory d=listing();
            batch.nfoListing=d;
            if(d!=NONE&&!d.files.containsKey("tvshow.nfo")&&seasonDirectory(parent,share==null?File.separatorChar:'\\')){
                try{
                    Source root=showRoot();
                    String tag=server+"/"+root.parent;
                    Session session=(Session)batch.nfoSession;
                    if(!tag.equals(session.parentKey)){
                        session.parentKey=tag;session.lastParent=NONE;
                        session.lastParent=root.listing();
                    }
                    if(session.lastParent.files.containsKey("tvshow.nfo"))d.root=session.lastParent;
                }catch(Exception ignored){}
            }
            return (Directory)batch.nfoListing;
        }
        String header(String name)throws IOException{
            if(name==null||name.contains("\\")||name.contains("/")||name.contains(":")||name.startsWith("."))return null;
            byte[] bytes=new byte[65536];
            int n;
            if(share==null){
                File f=new File(parent,name);
                if(!f.equals(f.getCanonicalFile()))return null;
                try(InputStream in=new FileInputStream(f)){n=in.read(bytes);}
            }else{
                String file=parent.isEmpty()?name:parent+"\\"+name;
                try(com.hierynomus.smbj.share.File in=share.openFile(file,EnumSet.of(AccessMask.GENERIC_READ),null,
                        SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,null)){
                    n=in.read(bytes,0L,0,bytes.length);
                }
            }
            return ContainerTitle.parse(bytes,n,name);
        }
        byte[] read(Entry e) throws IOException {
            byte[] bytes=new byte[e.bytes];
            if (share==null) {
                File file=new File(parent,e.name);
                if(!file.equals(file.getCanonicalFile())) throw new IOException("Symbolic link");
                try(DataInputStream stream=new DataInputStream(new FileInputStream(file))) { stream.readFully(bytes); }
            } else {
                String path=parent.isEmpty()?e.name:parent+"\\"+e.name;
                try(com.hierynomus.smbj.share.File file=share.openFile(path,EnumSet.of(AccessMask.GENERIC_READ),null,
                        SMB2ShareAccess.ALL,SMB2CreateDisposition.FILE_OPEN,null)) {
                    int n=0;
                    while(n<bytes.length){
                        int count=file.read(bytes,n,n,Math.min(65536,bytes.length-n));
                        if(count<=0) throw new EOFException();
                        n+=count;
                    }
                }
            }
            return bytes;
        }
    }

    private static synchronized String art(Source source,Entry e, String uri, int longest, String fallback) {
        if(e==null || app==null) return fallback;
        try {
            File dir=new File(app.getCacheDir(),"library-nfo");
            if(!dir.isDirectory() && !dir.mkdirs()) return fallback;
            byte[] key=MessageDigest.getInstance("SHA-256").digest((uri+"|"+e.name+"|"+e.revision()).getBytes(StandardCharsets.UTF_8));
            String filename=new java.math.BigInteger(1,key).toString(16)+".jpg";
            File dest=new File(dir,filename);
            if(dest.isFile()) return dest.toURI().toString();
            if (used<0) {
                used=0;
                File[] entries=dir.listFiles();
                if(entries!=null) for(File f:entries) used+=f.length();
            }
            if (used>=CACHE_LIMIT || dir.getUsableSpace()<128*1024*1024L) return fallback;
            byte[] data=source.read(e);
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(data,0,data.length,opts);
            int max=Math.max(opts.outWidth,opts.outHeight);
            if(max<=0 || max>12000 || opts.outWidth<=0 || opts.outHeight<=0) return fallback;
            opts.inJustDecodeBounds=false;
            opts.inPreferredConfig=Bitmap.Config.RGB_565;
            opts.inSampleSize=1;
            while(max>longest*opts.inSampleSize) opts.inSampleSize*=2;
            Bitmap bmp=BitmapFactory.decodeByteArray(data,0,data.length,opts);
            if(bmp==null) return fallback;
            File tmp=null;
            try {
                tmp=File.createTempFile("art",".tmp",dir);
                try(OutputStream out=new BufferedOutputStream(new FileOutputStream(tmp))){
                    if(!bmp.compress(Bitmap.CompressFormat.JPEG,86,out)) return fallback;
                }
                long length=tmp.length();
                if (used+length<=CACHE_LIMIT && tmp.renameTo(dest)) {
                    used+=length;
                    tmp=null;
                    return dest.toURI().toString();
                }
            } finally {
                bmp.recycle();
                if(tmp!=null) tmp.delete();
            }
        } catch(Exception ignored) { /* local artwork may have disappeared since listing */ }
        return fallback;
    }

    /** Supplementation has no attached listing. Reuse the same one for recognition and NFO. */
    public static Object prepare(AppContainer repo,MediaItemEntity item,AutoMetadataScraper$Batch batch){
        if(item.nfoDirectory!=null)return item.nfoDirectory;
        if(!local(item)&&(item.getTmdbId()!=null||item.getMetadataExternalId()!=null||
                item.getImdbId()!=null&&!item.getImdbId().isEmpty()))return null;
        try{
            if(batch.nfoSession==null)batch.nfoSession=new Session();
            Session session=(Session)batch.nfoSession;
            Source source=session.connect(repo,item);
            return item.nfoDirectory=source.list(batch,item.getServerId());
        }catch(Exception unavailable){return null;}
    }
    /** One bounded read for weak movie names, and at most 12 videos per batch. */
    public static String videoTitle(AppContainer repo,MediaItemEntity item,AutoMetadataScraper$Batch batch){
        try{
            String file=item.getFileName();
            if(!file.matches("(?i).+\\.(?:mkv|mp4|m4v)")||Thread.currentThread().isInterrupted())return null;
            if(batch.nfoSession==null)batch.nfoSession=new Session();
            Session session=(Session)batch.nfoSession;
            String key=item.getServerId()+"|"+item.getRelativePath();
            if(session.headers.containsKey(key))return session.headers.get(key);
            if(session.probes>=12)return null;
            session.probes++;
            session.headers.put(key,null);
            Source source=session.connect(repo,item);
            if(source.share!=null&&!item.getRelativePath().replace('\\','/').endsWith("/"+file)&&
                    !file.equals(item.getRelativePath()))return null;
            String hint=source.header(file);
            session.headers.put(key,hint);return hint;
        }catch(Exception unavailable){return null;}
    }

    /** Explicit manual selections and all existing external identities take priority. */
    public static ScrapedMetadata read(AppContainer repo,MediaItemEntity item,
            ParsedMediaFilename parsed,AutoMetadataScraper$Batch batch) {
        if(item.nfoDirectory==NONE || item.getFileName().lastIndexOf('.')<=0) return null;
        if(!local(item) && (item.getMetadataExternalId()!=null || item.getTmdbId()!=null
                || item.getImdbId()!=null && !item.getImdbId().isEmpty())) return null;
        try {
            if(batch.nfoSession==null) batch.nfoSession=new Session();
            Session session=(Session)batch.nfoSession;
            Directory d=(Directory)item.nfoDirectory;
            Source source=null;
            if(d==null) {
                source=session.connect(repo,item);
                d=source.list(batch,item.getServerId());
            }
            if(d==NONE) return null;
            Files files=new Files(d,item.getFileName(),parsed.isTvShow);
            if (files.nfo==null && files.series==null) return null;
            if (source==null) source=session.connect(repo,item);
            Source root=d.root==null?source:source.showRoot();
            NfoDocument show=session.series(root,files.series);
            NfoDocument specific=null;
            if (files.nfo!=null) {
                try { specific=NfoDocument.read(source.read(files.nfo)); }
                catch(Exception error){ if(show==null) return null; }
            }
            if (specific!=null && (specific.show || specific.episode!=parsed.isTvShow)) specific=null;
            NfoDocument doc=show!=null ? show : specific;
            if (doc==null) return null;
            String title=doc.title;
            long id=files.revision();
            if(parsed.isTvShow) {
                if(show==null) {
                    // An episode ID must never be interpreted as a series ID.
                    doc.tmdb=null;
                    doc.imdb=null;
                    title=doc.showTitle!=null ? doc.showTitle : parsed.cleanTitle;
                }
                if(title==null || title.trim().isEmpty()) return null;
                id=(NfoDocument.lower(title)+"|"+item.getServerId()).hashCode() & 0xffffffffL;
            }
            if (parsed.tmdbId!=null && !parsed.tmdbId.equals(doc.tmdb)) return null;
            if (parsed.imdbId!=null && !parsed.imdbId.isEmpty() && !parsed.imdbId.equals(doc.imdb)) return null;
            Source cover=d.root!=null && files.poster!=null && d.root.files.containsValue(files.poster)?root:source;
            Source bg=d.root!=null && files.fanart!=null && d.root.files.containsValue(files.fanart)?root:source;
            String poster=art(cover,files.poster,item.getServerId()+"|"+cover.parent,800,doc.poster);
            String backdrop=art(bg,files.fanart,item.getServerId()+"|"+bg.parent,1280,doc.backdrop);
            NfoDocument episode=parsed.isTvShow ? specific : null;
            ScrapedMetadata info=new ScrapedMetadata(doc.tmdb,doc.imdb,title,doc.original,doc.plot,poster,backdrop,doc.year,doc.rating,
                    doc.runtime,doc.genres,doc.cast,doc.collection,parsed.isTvShow,episode!=null?episode.title:null,
                    episode!=null?episode.plot:null,null,MetadataSource.AUTO,id,0);
            info.nfoRevision=files.revision();
            return info;
        } catch (Exception ignored) { return null; }
    }
}
