package androidx.media3.common.util;
public class Util {
 public static int ceilDivide(int n,int d) { return (n+d-1)/d; }
 public static long msToUs(long ms) { return ms*1000; }
 public static long getMediaDurationForPlayoutDuration(long n,float speed) { return Math.round(n*(double)speed); }
 public static long getPlayoutDurationForMediaDuration(long n,float speed) { return Math.round(n/(double)speed); }
}
