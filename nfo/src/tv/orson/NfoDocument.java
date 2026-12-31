package tv.orson;

import org.orson.tvplayer.data.local.CastMemberInfo;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Bounded SAX parser. No element in an NFO may name a local resource to read. */
final class NfoDocument extends DefaultHandler {
    static final int LIMIT = 512 * 1024;
    final List<CastMemberInfo> cast = new ArrayList<>();
    final List<String> genres = new ArrayList<>();
    String title, original, collection, imdb, poster, backdrop, showTitle, plot = "";
    Integer year, runtime, tmdb;
    double rating;
    boolean episode, show;
    private String actor, role, avatar, uniqueType, aspect;
    private boolean preferred;
    private double divisor;
    private int depth, elements;
    private final String[] path = new String[20];
    private final StringBuilder text = new StringBuilder();

    static NfoDocument read(byte[] data) throws Exception {
        if (data.length == 0 || data.length > LIMIT) throw new IOException("Size");
        java.nio.charset.Charset charset=StandardCharsets.UTF_8;
        if (data.length>=2 && ((data[0]==-1 && data[1]==-2) || (data[0]==-2 && data[1]==-1))) {
            charset=StandardCharsets.UTF_16;
        } else {
            String prefix=new String(data,0,Math.min(160,data.length),StandardCharsets.US_ASCII);
            if(prefix.startsWith("<?xml") && prefix.contains("?>")) {
                String decl=lower(prefix.substring(0,prefix.indexOf("?>")));
                if(decl.contains("gbk") || decl.contains("gb2312") || decl.contains("gb18030"))
                    charset=java.nio.charset.Charset.forName("GB18030");
                if(decl.contains("big5")) charset=java.nio.charset.Charset.forName("Big5");
            }
        }
        String xml = charset.newDecoder().decode(java.nio.ByteBuffer.wrap(data)).toString();
        if (xml.startsWith("\ufeff")) xml = xml.substring(1);
        xml = xml.trim();
        // Android's SAX implementation does not consistently support disallow-doctype-decl.
        // Decode strictly first, use a Reader, and prohibit DTDs before parsing.
        if (xml.indexOf('\0') >= 0 || xml.contains("<!DOCTYPE") || xml.contains("<!ENTITY"))
            throw new IOException("Unsafe XML");
        SAXParserFactory f = SAXParserFactory.newInstance();
        f.setValidating(false);
        f.setNamespaceAware(false);
        NfoDocument doc = new NfoDocument();
        f.newSAXParser().parse(new InputSource(new StringReader(xml)), doc);
        if (doc.title == null) throw new IOException("Missing title");
        return doc;
    }
    @Override public InputSource resolveEntity(String id, String uri) throws SAXException {
        throw new SAXException("External resource");
    }
    static String lower(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
    static String clip(String s,int max){return s.length()<=max ? s : s.substring(0,max);}
    static Integer positive(String s,int max) {
        try {int i = Integer.parseInt(s); if (i>0 && i<=max) return i;} catch (Exception ignored){}
        return null;
    }
    static double decimal(String s) {
        try {double d = Double.parseDouble(s); if (d>0 && d<=100) return d;} catch (Exception ignored){}
        return 0;
    }
    static String image(String url) {
        // Only use the same HTTPS artwork CDN as the application, never an arbitrary URL.
        try {
            URI u = new URI(url);
            if ("https".equals(u.getScheme()) && "image.tmdb.org".equalsIgnoreCase(u.getHost())
                    && u.getUserInfo()==null && u.getPort()==-1 && u.getQuery()==null && u.getFragment()==null
                    && url.length()<512 && u.getRawPath().matches("/t/p/[a-zA-Z0-9_-]+/[a-zA-Z0-9_-]+[.](jpg|png|webp)"))
                return url;
        } catch(Exception ignored) {}
        return null;
    }

    @Override public void startElement(String ns,String local,String name,Attributes a) throws SAXException {
        if (++elements > 12000 || depth>=path.length || a.getLength()>64) throw new SAXException("Complex XML");
        path[depth++] = name = lower(name);
        text.setLength(0);
        if (depth == 1) {
            episode = "episodedetails".equals(name);
            show = "tvshow".equals(name);
            if (!episode && !show && !"movie".equals(name)) throw new SAXException("Unsupported root");
        } else if(depth == 2) {
            if ("actor".equals(name)) { actor=null; role=""; avatar=null; }
            if ("uniqueid".equals(name)) uniqueType = lower(a.getValue("type"));
            if ("thumb".equals(name)) aspect = lower(a.getValue("aspect"));
        } else if (depth==3 && "ratings".equals(path[1]) && "rating".equals(name)) {
            preferred = "true".equalsIgnoreCase(a.getValue("default")) || "1".equals(a.getValue("default"));
            divisor = decimal(a.getValue("max"));
            if (divisor <= 0) divisor=10;
        }
    }
    @Override public void characters(char[] chars,int start,int len) {
        text.append(chars,start,Math.min(len,8192-text.length()));
    }
    @Override public void endElement(String ns,String local,String name) {
        String key = path[--depth], v=text.toString().trim();
        text.setLength(0);
        if (depth==1 && "actor".equals(key) && actor!=null && cast.size()<30)
            cast.add(new CastMemberInfo(actor,role,avatar));
        if (v.isEmpty()) return;
        if (depth==2) {
            if ("actor".equals(path[1])) {
                if ("name".equals(key)) actor=clip(v,128);
                if ("role".equals(key)) role=clip(v,128);
                if ("thumb".equals(key)) avatar=image(v);
            }
            if ("set".equals(path[1]) && "name".equals(key)) collection=clip(v,256);
            if ("fanart".equals(path[1]) && "thumb".equals(key) && backdrop==null) backdrop=image(v);
        } else if(depth==3 && "ratings".equals(path[1]) && "rating".equals(path[2])
                && "value".equals(key) && (preferred || rating==0)) {
            double value=decimal(v)*10/divisor; if (value>0 && value<=10) rating=value;
        } else if (depth==1) {
            switch(key) {
                case "title": title=clip(v,256); break;
                case "showtitle": showTitle=clip(v,256); break;
                case "originaltitle": original=clip(v,256); break;
                case "plot": plot=v; break;
                case "outline": if (plot.isEmpty()) plot=v; break;
                case "year": year=positive(v,3000); break;
                case "premiered": if(year==null && v.length()>=4) year=positive(v.substring(0,4),3000); break;
                case "runtime": runtime=positive(v,1440); break;
                case "set": collection=clip(v,256); break;
                case "rating": if (rating==0 && decimal(v)<=10) rating=decimal(v); break;
                case "genre": if (genres.size()<24) genres.add(clip(v,64).replace('|','/')); break;
                case "tmdbid": tmdb=positive(v,Integer.MAX_VALUE); break;
                case "id": case "imdbid": if(v.matches("tt[0-9]{5,12}")) imdb=v; break;
                case "uniqueid":
                    if ("imdb".equals(uniqueType) && v.matches("tt[0-9]{5,12}")) imdb=v;
                    if ("tmdb".equals(uniqueType)) tmdb=positive(v,Integer.MAX_VALUE);
                    break;
                case "thumb":
                    if ("poster".equals(aspect) || (aspect.isEmpty() && poster==null)) {
                        String s=image(v); if (s!=null) poster=s;
                    } else if ("fanart".equals(aspect) && backdrop==null) backdrop=image(v);
                    break;
                case "fanart": if(backdrop==null) backdrop=image(v); break;
            }
        }
    }
}
