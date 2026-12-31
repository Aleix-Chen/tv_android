package tv.orson;
import java.io.*;
/** Optional end-to-end check for a pair of locally generated files. */
public class HeaderFileTest {
    public static void main(String...files)throws Exception{
        for(String file:files){
            byte[] data=new byte[65536];
            try(InputStream in=new FileInputStream(file)){
                String actual=ContainerTitle.parse(data,in.read(data),file);
                if(!"星际穿越 (2014)".equals(actual))throw new AssertionError(file+" title="+actual);
            }
        }
        System.out.println("Real container titles passed: "+files.length);
    }
}
