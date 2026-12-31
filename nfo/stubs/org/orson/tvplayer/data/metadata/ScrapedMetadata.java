package org.orson.tvplayer.data.metadata;
import java.util.List;
public class ScrapedMetadata {
    public Long nfoRevision;
    public String title,poster,episode;
    public Integer tmdb;
    public Long id;
    public ScrapedMetadata(Integer tmdb,String imdb,String title,String original,String overview,String poster,String backdrop,
        Integer year,double rating,Integer runtime,List genres,List cast,String collection,boolean tv,String episode,String plot,
        String still,MetadataSource source,Long id,int flags){
        this.tmdb=tmdb; this.title=title; this.poster=poster; this.episode=episode; this.id=id;
    }
}
