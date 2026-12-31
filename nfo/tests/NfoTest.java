package tv.orson;
import org.orson.tvplayer.AppContainer;
import org.orson.tvplayer.data.local.MediaItemEntity;
import org.orson.tvplayer.data.metadata.*;
import org.orson.tvplayer.data.nas.*;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import com.hierynomus.smbj.share.DiskShare;
import com.hierynomus.smbj.share.File;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class NfoTest {
    static int checks;
    static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("NFO case "+checks);
    }
    static byte[] utf(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static void reject(byte[] input) {
        try { NfoDocument.read(input);throw new AssertionError("Invalid NFO accepted");}
        catch(Exception e){checks++;}
    }
    static String doc="<movie><title>星际穿越</title><plot><![CDATA[剧情 & 内容]]></plot>"
            +"<year>2014</year><runtime>169</runtime><genre>科幻</genre><genre>剧情</genre>"
            +"<set><name>精选</name></set><actor><name>演员甲</name><role>甲</role></actor>"
            +"<actor><name>演员乙</name></actor><uniqueid type='tmdb'>157336</uniqueid>"
            +"<id>tt0816692</id><thumb aspect='poster'>https://image.tmdb.org/t/p/w500/example.jpg</thumb>"
            +"<ratings><rating default='true' max='100'><value>82</value></rating>"
            +"<rating><value>9.9</value></rating></ratings></movie>";
    static class Share extends DiskShare {
        int opens,closed,lists;
        final Map<String,byte[]> files=new HashMap<>();
        final List<FileIdBothDirectoryInformation> names=new ArrayList<>();
        void put(String name,byte[] data) {
            names.add(new FileIdBothDirectoryInformation(name,data.length,0));
            files.put("电影\\"+name,data);
        }
        public List<FileIdBothDirectoryInformation> list(String path) {
            check("电影".equals(path));
            lists++;
            return names;
        }
        public File openFile(String name,Set access,Set options,Set sharing,SMB2CreateDisposition mode,Set attrs) {
            opens++;
            check(mode==SMB2CreateDisposition.FILE_OPEN && files.containsKey(name));
            return new File(){
                byte[] data=files.get(name);
                public int read(byte[] out,long pos,int off,int len) {
                    int n=Math.min(data.length-(int)pos,Math.min(29,len));
                    if(n==0) return -1;
                    System.arraycopy(data,(int)pos,out,off,n);
                    return n;
                }
                public void close(){ closed++; }
            };
        }
    }
    static byte[] atom(String tag,byte[] data){
        return java.nio.ByteBuffer.allocate(8+data.length).putInt(8+data.length)
            .put(tag.getBytes(StandardCharsets.ISO_8859_1)).put(data).array();
    }
    static byte[] join(byte[]...parts)throws Exception{
        java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
        for(byte[] p:parts)out.write(p);
        return out.toByteArray();
    }
    static byte[] mkv(String title)throws Exception{
        byte[] data=utf(title);
        return join(java.nio.ByteBuffer.allocate(18).putInt(0x1a45dfa3).put((byte)128)
            .putInt(0x18538067).put((byte)255).putInt(0x1549a966).put((byte)(131+data.length))
            .putShort((short)0x7ba9).put((byte)(128+data.length)).array(),data);
    }
    public static void main(String[] args) throws Exception {
        NfoDocument d=NfoDocument.read(utf("\ufeff<?xml version='1.0' encoding='UTF-8'?>"+doc));
        check("星际穿越".equals(d.title)); check(d.plot.equals("剧情 & 内容")); check(d.tmdb==157336);
        check(d.imdb.equals("tt0816692") && d.runtime==169 && d.year==2014);
        check(d.cast.size()==2 && d.cast.get(1).role.equals("") && d.cast.get(0).role.equals("甲"));
        check(NfoDocument.read(doc.getBytes("UTF-16")).title.equals(d.title));
        check(NfoDocument.read(("<?xml version='1.0' encoding='GBK'?>"+doc).getBytes("GBK")).title.equals(d.title));
        check(d.rating==8.2 && d.genres.size()==2 && "精选".equals(d.collection));
        reject(utf("<!DOCTYPE movie [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><movie><title>&x;</title></movie>"));
        reject(utf("<movie><title>Unterminated")); reject(utf("<unsupported><title>Not media</title></unsupported>"));
        reject(utf("<movie><plot>Missing name</plot></movie>"));
        reject(utf("<movie>"+String.join("",Collections.nCopies(45,"<element>"))));
        reject(new byte[524289]); reject(new byte[]{-1,0}); reject(utf("<movie>\0</movie>"));
        check(NfoDocument.image("https://image.tmdb.org/t/p/w500/file.png")!=null);
        for (String rejected:new String[]{"https://127.0.0.1/secret","https://image.tmdb.org@x.com/t/p/w500/file.jpg",
                "file:///etc/passwd","https://image.tmdb.org/t/p/w500/../a.jpg","http://image.tmdb.org/t/p/w500/x.jpg",
                "https://otheruser@image.tmdb.org/t/p/w500/x.jpg","https://image.tmdb.org/t/p/w500/x.jpg?token=private"})
            check(NfoDocument.image(rejected)==null);
        Share numeric=new Share();
        numeric.put("1.mkv",new byte[1]);numeric.put("01.mkv",new byte[1]);
        check(Nfo.hint(Nfo.directory(numeric.names))==0);
        numeric.put("2.mkv",new byte[1]);
        check(Nfo.hint(Nfo.directory(numeric.names))==1);
        Share share=new Share();
        AppContainer repo=new AppContainer(); repo.smbNasClient=new SmbNasClient(); repo.smbNasClient.share=share;
        repo.lanNasDiscoveryScanner=Collections.singletonMap(4L,new NasServerConfig());
        MediaItemEntity item=new MediaItemEntity();
        item.fileName="XJCY.mkv";item.relativePath="电影/XJCY.mkv";item.serverId=4;item.uri="smb://4/test/XJCY.mkv";
        ParsedMediaFilename parsed=new ParsedMediaFilename();
        AutoMetadataScraper$Batch batch=new AutoMetadataScraper$Batch();
        share.put("XJCY.mkv",new byte[1]);
        item.nfoDirectory=Nfo.directory(share.names);
        check(Nfo.read(repo,item,parsed,batch)==null && share.lists==0 && share.opens==0);
        share.put("movie.nfo",utf(doc));
        check(Nfo.hint(Nfo.directory(share.names))==-1);
        item.nfoDirectory=Nfo.directory(share.names);
        ScrapedMetadata info=Nfo.read(repo,item,parsed,batch);
        check(info.nfoRevision!=null && info.tmdb==157336 && info.title.equals("星际穿越"));
        check(share.lists==0 && share.opens==1 && share.closed==1);
        item.provider="NFO"; item.id=info.id;item.tmdb=157336;
        check(!Nfo.refresh(item));
        share.put("Another.mp4",new byte[1]);
        item.nfoDirectory=Nfo.directory(share.names);
        check(Nfo.read(repo,item,parsed,batch)==null); // No ambiguous movie.nfo
        share.put("xjcy.NFO",utf("<movie><title>同名优先</title></movie>"));
        item.nfoDirectory=Nfo.directory(share.names);
        check(Nfo.refresh(item));
        check("同名优先".equals(Nfo.read(repo,item,parsed,batch).title));
        parsed.tmdbId=5;check(Nfo.read(repo,item,parsed,batch)==null);
        parsed.tmdbId=null; item.provider="TMDB"; check(Nfo.read(repo,item,parsed,batch)==null);
        item.provider=null;item.id=null;item.tmdb=null;item.nfoDirectory=null;
        check(Nfo.read(repo,item,parsed,batch)!=null);
        check(Nfo.read(repo,item,parsed,batch)!=null && share.lists==1);
        item.relativePath="../path/XJCY.mkv";
        check(Nfo.read(repo,item,parsed,batch)==null);
        item.relativePath="电影/XJCY.mkv";
        share.files.put("电影\\xjcy.NFO",new byte[3]); // Short file
        check(Nfo.read(repo,item,parsed,batch)==null && share.opens==share.closed);
        share.put("xjcy.NFO",utf("<episodedetails><title>第一集</title><showtitle>电视剧</showtitle><tmdbid>17</tmdbid></episodedetails>"));
        item.nfoDirectory=Nfo.directory(share.names);
        check(Nfo.read(repo,item,parsed,batch)==null);
        parsed.isTvShow=true;
        info=Nfo.read(repo,item,parsed,batch);
        check(info.tmdb==null && "电视剧".equals(info.title) && "第一集".equals(info.episode));
        share.put("tvshow.nfo",utf("<tvshow><title>剧名</title><tmdbid>123</tmdbid></tvshow>"));
        item.nfoDirectory=Nfo.directory(share.names);
        info=Nfo.read(repo,item,parsed,batch);
        check(info.tmdb==123 && info.title.equals("剧名") && info.episode.equals("第一集"));
        int before=share.opens;
        item.fileName="Another.mp4";
        ScrapedMetadata next=Nfo.read(repo,item,parsed,batch);
        check(next.tmdb==123 && next.title.equals("剧名") && next.episode==null);
        check(share.opens==before && next.id.equals(info.id) && !next.nfoRevision.equals(info.nfoRevision));
        item.fileName="XJCY.mkv";
        AutoMetadataScraper$Batch offlineBatch=new AutoMetadataScraper$Batch();
        SmbNasClient real=repo.smbNasClient;
        final int[] calls={0};
        repo.smbNasClient=new SmbNasClient(){
            public DiskShare getOrConnectDiskShare(NasServerConfig c,String s){
                calls[0]++; throw new IllegalStateException("offline");
            }
        };
        check(Nfo.read(repo,item,parsed,offlineBatch)==null);
        check(Nfo.read(repo,item,parsed,offlineBatch)==null && calls[0]==1);
        repo.smbNasClient=real;
        parsed.isTvShow=false;
        android.content.Context app=new android.content.Context();
        Path dir=Paths.get(args[0]).toAbsolutePath();
        app.cache=dir.toFile();Nfo.init(app);
        item.serverId=0;item.nfoDirectory=null;item.uri=dir.resolve(item.fileName).toUri().toString();
        Files.write(dir.resolve(item.fileName),new byte[1]); Files.write(dir.resolve("movie.nfo"),utf(doc));
        Files.write(dir.resolve("poster.jpg"),new byte[3]);
        Files.write(dir.resolve("fanart.png"),new byte[4]);
        info=Nfo.read(repo,item,parsed,batch);
        check(info.nfoRevision!=null && info.title.equals("星际穿越"));
        check(info.poster.startsWith("file:") && new java.io.File(java.net.URI.create(info.poster)).isFile());
        check(dir.resolve("library-nfo").toFile().list().length==1);
        item=new MediaItemEntity(); item.fileName="01.mkv";item.relativePath="庆余年/Season 02/01.mkv";item.tv=true;
        Path season=Files.createDirectories(dir.resolve("庆余年/Season 02"));
        Files.write(season.getParent().resolve("tvshow.nfo"),utf("<tvshow><title>庆余年</title><tmdbid>987</tmdbid></tvshow>"));
        item.uri=Files.write(season.resolve(item.fileName),new byte[2]).toUri().toString();
        parsed=new ParsedMediaFilename();parsed.isTvShow=true;
        batch=new AutoMetadataScraper$Batch();
        check(Nfo.hint(Nfo.prepare(repo,item,batch))==1);
        info=Nfo.read(repo,item,parsed,batch);
        check(info!=null&&info.tmdb==987&&"庆余年".equals(info.title));
        item.provider="NFO";item.id=info.nfoRevision;
        check(!Nfo.refresh(item));
        Files.write(season.getParent().resolve("tvshow.nfo"),utf("<tvshow><title>庆余年 第二季</title></tvshow>"));
        item.nfoDirectory=null;
        Nfo.prepare(repo,item,new AutoMetadataScraper$Batch());
        check(Nfo.refresh(item));
        Share root=new Share();root.put("tvshow.nfo",new byte[23]);
        Share folder=new Share();folder.put("01.mkv",new byte[101]);
        NasFileEntry row=new NasFileEntry();row.nfoDirectory=Nfo.directory(folder.names);
        row.relativePath=item.relativePath;
        Nfo.inherit(Nfo.directory(root.names),"庆余年/Season 03",Collections.singletonList(row),0);
        check(Nfo.hint(row.nfoDirectory)==0);
        Nfo.inherit(Nfo.directory(root.names),"庆余年/Season 02",Collections.singletonList(row),0);
        check(Nfo.hint(row.nfoDirectory)==1);
        item=new MediaItemEntity();item.fileName="01.mkv";item.relativePath=row.relativePath;item.serverId=8;
        item.nfoDirectory=Nfo.directory(folder.names);
        check(!Nfo.skipRepeat(item));Nfo.miss(item);
        item.nfoDirectory=Nfo.directory(folder.names);check(Nfo.skipRepeat(item));
        item.serverId++;check(!Nfo.skipRepeat(item));item.serverId--;
        item.nfoDirectory=row.nfoDirectory;check(!Nfo.skipRepeat(item));
        folder.put("庆余年.E09.mkv",new byte[123]);item.nfoDirectory=Nfo.directory(folder.names);
        check(!Nfo.skipRepeat(item));Nfo.miss(item);check(Nfo.skipRepeat(item));
        SiblingHints.memoryRevision.incrementAndGet();check(!Nfo.skipRepeat(item));
        Nfo.miss(item);folder.put("01.nfo",utf(doc));item.nfoDirectory=Nfo.directory(folder.names);
        check(!Nfo.skipRepeat(item));

        byte[] mv=mkv("星际穿越");
        byte[] data=atom("data",join(new byte[]{0,0,0,1,0,0,0,0},utf("流浪地球2")));
        byte[] meta=atom("meta",join(new byte[4],atom("ilst",atom("©nam",data))));
        byte[] mp4=join(atom("ftyp",utf("isom")),atom("moov",atom("udta",meta)));
        check("星际穿越".equals(ContainerTitle.parse(mv,mv.length,"x.MKV")));
        check("流浪地球2".equals(ContainerTitle.parse(mp4,mp4.length,"x.M4V")));
        check(ContainerTitle.parse(mp4,mp4.length-1,"x.MP4")==null);
        check(ContainerTitle.parse(mv,mv.length-1,"x.MKV")==null);
        for(String bad:new String[]{"smb://user@nas","https://example.org/title","untitled","字幕组","007"}){
            byte[] badFile=mkv(bad);
            check(ContainerTitle.parse(badFile,badFile.length,"x.mkv")==null);
        }
        Random random=new Random(99);
        for(int i=0;i<1000;i++){
            byte[] junk=new byte[100+random.nextInt(600)];
            random.nextBytes(junk);System.arraycopy(mv,0,junk,0,i%17);
            ContainerTitle.parse(junk,junk.length,"x.mkv");
            System.arraycopy(mp4,0,junk,0,i%35);
            ContainerTitle.parse(junk,junk.length,"x.mp4");
        }
        batch=new AutoMetadataScraper$Batch();
        for(int i=0;i<13;i++){
            item=new MediaItemEntity();item.fileName="A0A0B0"+i+".mkv";item.relativePath=item.fileName;
            item.uri=Files.write(dir.resolve(item.fileName),mv).toUri().toString();
            String hint=Nfo.videoTitle(repo,item,batch);
            check(i<12?"星际穿越".equals(hint):hint==null);
            check(Objects.equals(hint,Nfo.videoTitle(repo,item,batch)));
        }
        System.out.println("NFO checks passed = "+checks);
    }
}
