package tv.orson;

import org.orson.tvplayer.data.metadata.*;
import tv.repair.TitleHints;
import java.io.IOException;
import java.util.*;

/** Resolves the series only. The client still caches the show and fetches season and episode data. */
public final class SeriesLookup {
    public static boolean applies(ParsedMediaFilename p){
        return p.isTvShow && (p.resolvedFolder || (!p.ignoreFolder && FolderLookup.read(p.rawFileName,p.lookupPath,1)!=null) ||
                FolderLookup.shows(p.cleanTitle).length>0);
    }
    public static boolean ambiguous(String title){return FolderLookup.shows(title).length>1;}
    static void append(Set<String> dest,String title){
        if(!FilmNames.safe(title)||title.isEmpty())return;
        String[] names=FolderLookup.shows(title);
        if(names.length==0)names=new String[]{title};
        Collections.addAll(dest,names);
        for(String name:names)Collections.addAll(dest,TitleIndex.lookup("n"+TitleHints.normalize(name)));
    }
    public static List<String> localizedBackup(ParsedMediaFilename media,List<String> original){
        String[] codes=FolderLookup.shows(media.cleanTitle);
        if(codes.length>1)return Collections.emptyList();
        String name=codes.length==1?codes[0]:media.cleanTitle;
        if(!FilmNames.safe(name)||name.isEmpty())return original;
        String[] aliases=TitleIndex.lookup("n"+TitleHints.normalize(name));
        return FilmResolver.localized(codes.length==1?Collections.singletonList(name):original,aliases);
    }
    public static TmdbTitle resolve(TmdbApiClient api,ParsedMediaFilename p,String token)throws IOException{
        String primary=p.cleanTitle;
        if(!FilmNames.safe(primary)||primary.isEmpty())return null;
        String[] codes=FolderLookup.shows(primary);
        if(codes.length>1 && (p.year==null || codes.length>4))return null;
        LinkedHashSet<String> terms=new LinkedHashSet<>();
        append(terms,primary);
        Set<String> valid=new HashSet<>();
        for(String n:terms)valid.add(TitleHints.normalize(n));
        Map<Integer,TmdbTitle> exact=new LinkedHashMap<>(),earlier=new LinkedHashMap<>();
        int calls=0;
        boolean later=p.season!=null&&p.season>1;
        for(String term:terms){
            for(int attempt=0;attempt<2;attempt++){
                if(attempt==1 && (p.year==null||codes.length>1))break;
                if(calls>=4)break;
                calls++;
                for(TmdbTitle hit:api.searchLocalized("tv",term,attempt==0?p.year:null,token,"zh-CN")){
                    if(hit==null||hit.id<1||
                        (!valid.contains(TitleHints.normalize(hit.getLabel()))&&
                         !valid.contains(TitleHints.normalize(hit.originalName))))continue;
                    Integer release=hit.getYear();
                    if(p.year==null||p.year.equals(release))exact.put(hit.id,hit);
                    else if(later && release!=null && release<p.year && codes.length<=1)earlier.put(hit.id,hit);
                }
                if(exact.size()>1)return null;
                if(!exact.isEmpty()&&codes.length<=1)return exact.values().iterator().next();
            }
            if(codes.length>1&&calls>=codes.length)break;
        }
        if(exact.size()==1)return exact.values().iterator().next();
        return earlier.size()==1?earlier.values().iterator().next():null;
    }
}
