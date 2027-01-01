package androidx.media3.exoplayer.source;
import androidx.media3.extractor.*;
public class DefaultMediaSourceFactory {
 public static int lastFlags;
 public DefaultMediaSourceFactory(androidx.media3.datasource.DataSource.Factory sources,ExtractorsFactory extractors){
     lastFlags=((DefaultExtractorsFactory)extractors).flags;
 }
 public MediaSource createMediaSource(androidx.media3.common.MediaItem item){return new MediaSource(){};}
}
