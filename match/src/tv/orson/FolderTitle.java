package tv.orson;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.regex.Pattern;
import tv.repair.TitleHints;

/** Only use a parent directory when the complete transliteration equals the file code. */
final class FolderTitle {
    private static final Pattern CANDIDATE=Pattern.compile("[一-鿿0-9]{3,16}");
    private static Object converter;
    private static Method convert;
    private static boolean tried;
    private static synchronized String latin(String value){
        try{
            if(!tried){
                tried=true;
                Class<?> c=Class.forName("android.icu.text.Transliterator");
                converter=c.getMethod("getInstance",String.class).invoke(null,"Han-Latin; Latin-ASCII");
                convert=c.getMethod("transliterate",String.class);
            }
            if(convert!=null)return (String)convert.invoke(converter,value);
        }catch(ReflectiveOperationException|RuntimeException|LinkageError unsupported){
            convert=null;
        }
        return "";
    }
    static String fromPath(String path,String code){
        if(path==null||path.contains("://")||path.contains("@")||path.contains("?")||
                path.contains("=")||code.length()<3)return null;
        String p=path.replace('\\','/');
        int end=p.lastIndexOf('/');
        if(end<=0)return null;
        String folder=p.substring(p.lastIndexOf('/',end-1)+1,end);
        if(folder.length()>120)return null;
        for(String name:TitleHints.variants(folder,"")){
            if(!CANDIDATE.matcher(name).matches()||name.length()>code.length()||
                name.endsWith("电影")||name.endsWith("合集")||name.endsWith("影视")||
                name.endsWith("视频")||name.endsWith("资料"))continue;
            boolean initials=name.length()==code.length();
            StringBuilder k=new StringBuilder();
            for(int i=0;i<name.length();i++){
                char ch=name.charAt(i);
                if(ch<128)k.append(ch);
                else{
                    String part=latin(String.valueOf(ch));
                    if(part.isEmpty())return null;
                    if(initials)k.append(part.charAt(0));
                    else k.append(part.toLowerCase(Locale.ROOT));
                }
                if(k.length()>code.length()||!code.regionMatches(true,0,k.toString(),0,k.length()))break;
            }
            if(k.toString().toLowerCase(Locale.ROOT).equals(code))return name;
        }
        return null;
    }
}
