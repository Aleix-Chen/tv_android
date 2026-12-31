package tv.orson;

import tv.repair.TitleHints;
import java.util.*;

/** Local lookup only. No path substrings, fuzzy pinyin or remote search for a partial spelling. */
final class LocalEvidence {
    static String[] expand(String prefix,String value){
        String[] direct=TitleIndex.lookup(prefix+value);
        if(direct.length>0||value.length()<3||value.length()>20)return direct;
        boolean han=false,letter=false;
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c>='一'&&c<='鿿')han=true;
            else if(c>='a'&&c<='z')letter=true;
            else if(c<'0'||c>'9')return direct;
        }
        if(!han||!letter)return direct;
        StringBuilder key=new StringBuilder();
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c<128)key.append(c);
            else{
                String[] initials=TitleIndex.lookup("p"+c);
                if(initials.length!=1)return direct;
                key.append(initials[0]);
            }
        }
        List<String> result=new ArrayList<>();
        for(String name:TitleIndex.lookup(prefix+key)){
            String normal=TitleHints.normalize(name);
            if(normal.length()!=value.length())continue;
            boolean agree=true;
            for(int i=0;i<normal.length();i++){
                char c=value.charAt(i);
                if((c>=128||Character.isDigit(c))&&c!=normal.charAt(i)){agree=false;break;}
            }
            if(agree)result.add(name);
        }
        return result.toArray(new String[0]);
    }
    static final class Choice {
        final String title;
        final int year;
        Choice(String t,int y){title=t;year=y;}
    }
    /** Require complete coverage, one close duration, no close runner-up, and verify title/year online. */
    static Choice disambiguate(String[] candidates,long ms,Integer year){
        if(ms<40*60000L||ms>360*60000L||candidates.length<2||candidates.length>6)return null;
        int minutes=(int)((ms+30000L)/60000L);
        Choice hit=null;
        for(String name:candidates){
            String[] facts=TitleIndex.lookup("d"+TitleHints.normalize(name));
            if(facts.length==0)return null;
            for(String pair:facts){
                int comma=pair.indexOf(',');
                if(comma<=0)return null;
                int y=Integer.parseInt(pair.substring(0,comma));
                if(year!=null&&y!=year)continue;
                int gap=Math.abs(minutes-Integer.parseInt(pair.substring(comma+1)));
                if(gap>=8)continue;
                if(gap>2||hit!=null&&(!hit.title.equals(name)||hit.year!=y))return null;
                hit=new Choice(name,y);
            }
        }
        return hit;
    }
    static String firstForYear(String[] candidates,Integer year){
        if(year==null)return null;
        String first=null;
        for(String name:candidates)for(String fact:TitleIndex.lookup("d"+TitleHints.normalize(name))){
            if(!fact.startsWith(year+","))continue;
            if(first!=null&&!first.equals(name))return null;
            first=name;
        }
        return first;
    }
}
