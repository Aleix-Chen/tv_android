package tv.orson;

import org.orson.tvplayer.data.metadata.*;
import java.io.IOException;
import java.util.*;
import java.util.regex.*;
import tv.repair.TitleHints;

/** Resolve a complete short code or pinyin stem, never an arbitrary substring. */
public final class Initials {
    private static final Pattern STEM=Pattern.compile("(?i)^[a-z][a-z0-9 ._-]{1,85}$");
    private static final Pattern YEAR_SUFFIX=Pattern.compile("^([a-z][a-z0-9]{1,43})((?:19[2-9]|20[0-3])[0-9])$");
    private static final Pattern TECH=Pattern.compile("^(?:aac|dts|truehd|dolby|sdr|vob|rmvb|iso|hd|uhd|hdr|web|webdl|hdtv|dtsma|truehd|dolby|bd|dvd|remux|bluray|av[1c]|hevc|iso|mp4|main|film|movie|video|sample|trailer|cd[0-9]+|part[0-9]+|s[0-9]+e[0-9]+|[xh]26[45])$");
    final String code;
    final Integer year;
    final String[] titles;
    final boolean folder;
    private Initials(String key,Integer year,String[] choices,boolean folder){
        code=key;this.year=year;titles=choices;this.folder=folder;
    }
    boolean automatic(){
        return folder || (year==null ? titles.length==1 && code.length()>=3 : titles.length<=5);
    }
    static Initials forName(String file,Integer parsedYear){return forName(file,parsedYear,null);}
    static Initials forName(String file,Integer parsedYear,String path){
        String raw=FilmNames.clean(file);
        String stripped=FilmNames.withoutNumber(raw);
        List<String> names=TitleHints.variants(stripped,"");
        if(names.size()!=1)return null;
        if(!STEM.matcher(names.get(0)).matches()){
            String mixed=TitleHints.normalize(names.get(0));
            String[] titles=LocalEvidence.expand("c",mixed);
            if(titles.length==0)return null;
            Integer yr=TitleHints.year(stripped);
            return new Initials(mixed,yr==null?parsedYear:yr,titles,false);
        }
        String code=TitleHints.normalize(names.get(0));
        if(code.length()<2 || code.length()>48 || TECH.matcher(code).matches())return null;
        String[] values=TitleIndex.lookup("c"+code);
        Integer yr=TitleHints.year(stripped);
        Matcher suffix=YEAR_SUFFIX.matcher(code);
        if(values.length==0 && yr==null && suffix.matches()){
            String[] stem=TitleIndex.lookup("c"+suffix.group(1));
            if(stem.length>0){values=stem;code=suffix.group(1);yr=Integer.valueOf(suffix.group(2));}
        }
        // A year in a registered name (e.g. HZ1994) is not a release date.
        if(yr==null && (parsedYear==null || !code.endsWith(parsedYear.toString())))yr=parsedYear;
        String dir=FilmNames.parent(path);
        if(!dir.isEmpty()){
            Integer dirYear=TitleHints.year(dir);
            if(yr==null||dirYear==null||dirYear.equals(yr)){
                Integer y=yr==null?dirYear:yr;
                for(String full:TitleHints.variants(dir,"")){
                    String k=TitleHints.normalize(full);
                    for(String v:values){
                        if(k.equals(TitleHints.normalize(v)))return new Initials(code,y,new String[]{v},true);
                        for(String alias:FilmNames.aliases(v))if(k.equals(TitleHints.normalize(alias)))
                            return new Initials(code,y,new String[]{v},true);
                    }
                    if(k.equals(code)&&yr==null)yr=dirYear;
                }
                String match=FolderTitle.fromPath("local/"+dir+"/video",code);
                if(match!=null)return new Initials(code,y,new String[]{match},true);
            }
        }
        if(values.length==0)return null;
        return new Initials(code,yr,values,false);
    }
    public static TmdbTitle resolve(TmdbApiClient client,ParsedMediaFilename media,String token)throws IOException{
        return FilmResolver.resolve(client,media,token);
    }
    static List<String> suggestions(String file,Integer year,boolean tv,String fallback,String path){
        LinkedHashSet<String> list=new LinkedHashSet<>();
        FolderLookup folder=FolderLookup.read(file,path,tv?1:-1);
        if(folder!=null){
            if(tv)SeriesLookup.append(list,folder.title);
            else if(!folder.tv){Collections.addAll(list,folder.choices);list.add(folder.title);}
        }
        if(tv)SeriesLookup.append(list,fallback);
        Initials hint=tv?null:forName(file,year,path);
        if(hint!=null)Collections.addAll(list,hint.titles);
        for(String candidate:TitleHints.variants(FilmNames.clean(file),fallback))
            if(FilmNames.safe(candidate)&&candidate.length()<=100)list.add(candidate);
        if(!tv)for(String title:new ArrayList<>(list))Collections.addAll(list,FilmNames.aliases(title));
        if(list.isEmpty())list.add("");
        return new ArrayList<>(list);
    }
    static List<String> suggestions(String file,Integer year,boolean tv,String fallback){
        return suggestions(file,year,tv,fallback,null);
    }
}
