package org.orson.tvplayer.data.metadata;
import java.util.*;
public class ParsedMediaFilename {
    public String rawFileName, cleanTitle, lookupPath, imdbId, resolutionBadge;
    public Integer year, season, episode, tmdbId;
    public boolean isTvShow,resolvedFolder,ignoreFolder; public String containerTitle; public long durationHint;
    public List<String> hdrBadges, audioBadges, codecBadges;
    public ParsedMediaFilename(){}
    public ParsedMediaFilename(String f,String t,Integer y,boolean tv,Integer s,Integer e,String res,List<String> hdr,List<String> audio,List<String> codec,Integer id,String imdb){
        rawFileName=f;cleanTitle=t;year=y;isTvShow=tv;season=s;episode=e;resolutionBadge=res;
        hdrBadges=hdr;audioBadges=audio;codecBadges=codec;tmdbId=id;imdbId=imdb;
    }
}
