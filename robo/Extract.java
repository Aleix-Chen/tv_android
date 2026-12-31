import com.googlecode.d2j.dex.*;
import com.googlecode.d2j.reader.*;
import com.googlecode.d2j.visitors.*;
import java.util.*;
import java.nio.file.*;
class Extract extends DexFileReader {
    Extract(Path p)throws Exception{super(p);}
    public void accept(DexFileVisitor v,int config) {
        var names=getClassNames();
        for(int i=0;i<names.size();i++){
            String n=names.get(i);
            if(n.startsWith("Ltv/orson/") || n.endsWith("/HomeScreenKt$$ExternalSyntheticLambda13;") || n.endsWith("/LibraryAction;"))super.accept(v,i,config);
        }
        v.visitEnd();
    }
    public static void main(String[] args)throws Exception{
        Dex2jar.from(new Extract(Path.of("classes4.dex"))).skipDebug().to(Path.of("match.jar"));
        Dex2jar.from(new Extract(Path.of("classes.dex"))).skipDebug().to(Path.of("click.jar"));
    }
}
