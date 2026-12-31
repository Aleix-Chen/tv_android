import com.googlecode.d2j.dex.Dex2jar;
import java.nio.file.*;
class DexJ {
 public static void main(String[]args)throws Exception{Dex2jar.from(Path.of(args[0]).toFile()).skipDebug().to(Path.of(args[1]));}
}
