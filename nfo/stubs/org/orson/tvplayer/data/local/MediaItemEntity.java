package org.orson.tvplayer.data.local;
public class MediaItemEntity {
    public Object nfoDirectory;
    public long serverId;
    public String provider,fileName,uri,relativePath,poster,backdrop,imdb;
    public Integer tmdb;
    public Long id;
    public boolean tv;
    public long getServerId(){return serverId;}
    public String getMetadataProvider(){return provider;}
    public String getFileName(){return fileName;}
    public String getRelativePath(){return relativePath;}
    public String getUri(){return uri;}
    public String getPosterUrl(){return poster;}
    public String getBackdropUrl(){return backdrop;}
    public String getImdbId(){return imdb;}
    public Integer getTmdbId(){return tmdb;}
    public Long getMetadataExternalId(){return id;}
    public boolean isTvShow(){return tv;}
}
