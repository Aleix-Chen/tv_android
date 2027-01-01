package android.os;
public class Handler {
 public Handler(Looper l){}
 public static Runnable check;
 public void postDelayed(Runnable r,long delay){assert delay==15000;check=r;}
 public void removeCallbacks(Runnable r){if(r==check)check=null;}
 public static void tick(){Runnable r=check;check=null;if(r!=null)r.run();}
}
