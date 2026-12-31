package tv.orson;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only container titles, never arbitrary words in frame, attachment or subtitle data. */
final class ContainerTitle {
    private static final Pattern BAD=Pattern.compile("(?i)[\\x00-\\x1f\\\\/@?#=:<>]|www\\.|\\.(?:com|cn|net|org|tv)\\b|https?|磁力|下载|微信|字幕组|公众号|加群|压制组|^([0-9]+|movie|video|untitled|title|正片)$");
    private static String text(byte[] data,int start,int end){
        if(end<=start||end-start>320)return null;
        String value=new String(data,start,end-start,StandardCharsets.UTF_8).trim();
        if(value.length()<2||value.length()>100||value.indexOf('\ufffd')>=0||BAD.matcher(value).find())return null;
        for(int i=0;i<value.length();i++)if(Character.isLetter(value.charAt(i)))return value;
        return null;
    }
    private static int bytes(int leading){return Integer.numberOfLeadingZeros(leading&255)-23;}
    private static String mkv(byte[] b,int pos,int limit,int depth){
        while(pos<limit){
            int n=bytes(b[pos]);
            if(n>4||pos+n>=limit)return null;
            int id=0;
            for(int i=0;i<n;i++)id=(id<<8)|(b[pos++]&255);
            n=bytes(b[pos]);
            if(n>8||pos+n>limit)return null;
            long size=b[pos++]&(255>>>n);
            for(int i=1;i<n;i++)size=(size<<8)|(b[pos++]&255);
            int end=(int)Math.min(limit,pos+size);
            if(depth==0&&id==0x18538067||depth==1&&id==0x1549a966)return mkv(b,pos,end,depth+1);
            if(depth==2&&id==0x7ba9&&pos+size<=limit)return text(b,pos,end);
            pos=end;
        }
        return null;
    }
    private static String mp4(byte[] b,int pos,int limit,int depth){
        ByteBuffer in=ByteBuffer.wrap(b);
        while(pos+8<=limit&&depth<6){
            long size=in.getInt(pos)&0xffffffffL;
            int type=in.getInt(pos+4);
            int head=8;
            if(size==1){if(pos+16>limit)return null;size=in.getLong(pos+8);head=16;}
            if(size==0)size=limit-pos;
            if(size<head||size>Integer.MAX_VALUE)return null;
            int end=(int)Math.min(limit,pos+size);
            if(depth==0&&type==0x6d6f6f76 || depth==1&&type==0x75647461 ||
                    (depth==1||depth==2)&&type==0x6d657461 || depth==3&&type==0x696c7374 ||
                    depth==4&&type==0xa96e616d){
                boolean meta=type==0x6d657461;
                String title=mp4(b,pos+head+(meta?4:0),end,meta?3:depth+1);
                if(title!=null)return title;
            }else if(depth==5&&type==0x64617461&&pos+size<=limit&&size>head+8&&in.getInt(pos+head)==1)
                return text(b,pos+head+8,end);
            pos=end;
        }
        return null;
    }
    static String parse(byte[] data,int n,String file){
        if(n<12||n>data.length)return null;
        String ext=file.toLowerCase(Locale.ROOT);
        if(ext.endsWith(".mkv")&&ByteBuffer.wrap(data).getInt()==0x1a45dfa3)return mkv(data,0,n,0);
        if((ext.endsWith(".mp4")||ext.endsWith(".m4v"))&&ByteBuffer.wrap(data).getInt(4)==0x66747970)
            return mp4(data,0,n,0);
        return null;
    }
}
