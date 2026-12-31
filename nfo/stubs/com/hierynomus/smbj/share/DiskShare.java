package com.hierynomus.smbj.share;
import com.hierynomus.msfscc.fileinformation.FileIdBothDirectoryInformation;
import com.hierynomus.mssmb2.SMB2CreateDisposition;
import java.util.*;
public class DiskShare {
    public List<FileIdBothDirectoryInformation> list(String parent){throw new UnsupportedOperationException();}
    public File openFile(String name,Set access,Set options,Set sharing,SMB2CreateDisposition mode,Set attrs){throw new UnsupportedOperationException();}
}
