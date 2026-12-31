package org.orson.tvplayer.data.local;
public class MediaItemEntity {
 public String fileName, provider, title, poster, overview,imdb;
 public Integer year,tmdb; public Long ext; public long id; public boolean tv;
 public long getId(){return id;}
 public long duration; public long getDurationMs(){return duration;} public long server; public String path; public long getServerId(){return server;} public String getRelativePath(){return path==null?fileName:path;}
 public String getFileName(){return fileName;}
 public String getTitle(){return title;}
 public boolean isTvShow(){return tv;}
 public Integer getYear(){return year;}
 public Integer getTmdbId(){return tmdb;}
 public Long getMetadataExternalId(){return ext;}
 public String getMetadataProvider(){return provider;}
 public String getPosterUrl(){return poster;}
 public String getOverview(){return overview;}
 public String getImdbId(){return imdb;}
}
