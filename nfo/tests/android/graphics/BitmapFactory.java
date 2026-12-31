package android.graphics;
public class BitmapFactory {
    public static class Options {
        public boolean inJustDecodeBounds;
        public int outWidth,outHeight,inSampleSize;
        public Bitmap.Config inPreferredConfig;
    }
    public static Bitmap decodeByteArray(byte[] b,int offset,int len,Options o) {
        if(len==3){ o.outWidth=4000; o.outHeight=2210; }
        else if(len==4){ o.outWidth=14000; o.outHeight=5; }
        else return null;
        if(o.inJustDecodeBounds) return null;
        if(o.outWidth/o.inSampleSize>1280) throw new AssertionError("Oversize");
        return new Bitmap();
    }
}
