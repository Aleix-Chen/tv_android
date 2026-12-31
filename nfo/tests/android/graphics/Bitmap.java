package android.graphics;
public class Bitmap {
    public enum CompressFormat {JPEG}
    public enum Config {RGB_565}
    public boolean compress(CompressFormat f,int quality,java.io.OutputStream out) throws java.io.IOException {out.write(1); return true;}
    public void recycle(){}
}
