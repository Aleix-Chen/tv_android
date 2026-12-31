package org.orson.tvplayer.data.nas;
import com.hierynomus.smbj.share.DiskShare;
public class SmbNasClient {
    public DiskShare share;
    public DiskShare getOrConnectDiskShare(NasServerConfig c,String s){return share;}
}
