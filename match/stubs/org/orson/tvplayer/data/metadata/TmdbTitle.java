package org.orson.tvplayer.data.metadata;
public class TmdbTitle {
    public int id;
    public String originalTitle,title,originalName;
    public String posterPath,overview; public String getLabel(){return title;}
    public Integer year;
    public Integer getYear() {return year;}
}
