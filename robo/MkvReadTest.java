package tv.orson;
import androidx.media3.extractor.*;
import androidx.media3.extractor.mkv.MatroskaExtractor;
import androidx.media3.common.*;
import androidx.media3.common.util.ParsableByteArray;
import java.util.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.*;
import org.robolectric.annotation.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,manifest=Config.NONE)
public class MkvReadTest {
    static class Samples implements TrackOutput {
        int count; Format fmt;
        final DummyTrackOutput sink=new DummyTrackOutput();
        public void format(Format f){fmt=f;}
        public int sampleData(DataReader input,int length,boolean end,int part)throws IOException{
            return sink.sampleData(input,length,end,part);
        }
        public void sampleData(ParsableByteArray bytes,int n,int part){sink.sampleData(bytes,n,part);}
        public void sampleMetadata(long us,int flags,int size,int offset,CryptoData cd){
            assertTrue(us>=0);assertTrue(size>0);count++;
        }
    }
    void verify(String path,String mime,boolean sequential)throws Exception{
        Map<Integer,Samples> tracks=new HashMap<>();
        MatroskaExtractor demux=new MatroskaExtractor((sequential?MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES:0)|MatroskaExtractor.FLAG_EMIT_RAW_SUBTITLE_DATA);
        demux.init(new ExtractorOutput(){
            public TrackOutput track(int id,int type){return tracks.computeIfAbsent(type,k->new Samples());}
            public void endTracks(){}
            public void seekMap(SeekMap seek){}
        });
        try(RandomAccessFile file=new RandomAccessFile(path,"r")){
            DefaultExtractorInput in=new DefaultExtractorInput(file::read,0,file.length());
            assertTrue(demux.sniff(in));in.resetPeekPosition();
            PositionHolder target=new PositionHolder();
            int status=0,steps=0;
            while(status!=Extractor.RESULT_END_OF_INPUT){
                assertTrue(++steps<160);
                status=demux.read(in,target);
                if(status==Extractor.RESULT_SEEK){
                    assertFalse("Sequential recovery sought to the tail",sequential);
                    file.seek(target.position);
                    in=new DefaultExtractorInput(file::read,target.position,file.length());
                }
            }
        }finally{demux.release();}
        Samples v=tracks.get(C.TRACK_TYPE_VIDEO),s=tracks.get(C.TRACK_TYPE_TEXT);
        assertEquals(mime,v.fmt.sampleMimeType);assertEquals(48,v.count);
        assertEquals(640,v.fmt.width);assertEquals(360,v.fmt.height);
        assertEquals("application/x-subrip",s.fmt.sampleMimeType);assertEquals(1,s.count);
    }
    @Test public void avc()throws Exception{verify("libx264.mkv","video/avc",false);}
    @Test public void hevc()throws Exception{verify("libx265.mkv","video/hevc",false);}
    @Test public void sequentialAvc()throws Exception{verify("libx264.mkv","video/avc",true);}
    @Test public void sequentialHevc()throws Exception{verify("libx265.mkv","video/hevc",true);}
}
