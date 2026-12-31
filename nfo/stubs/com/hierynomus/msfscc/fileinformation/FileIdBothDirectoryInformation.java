package com.hierynomus.msfscc.fileinformation;
import com.hierynomus.msdtyp.FileTime;
public class FileIdBothDirectoryInformation {
    public final String name;
    public final long bytes,attributes;
    public FileIdBothDirectoryInformation(String n,long bytes,long attr){this.name=n;this.bytes=bytes;this.attributes=attr;}
    public String getFileName(){return name;}
    public long getEndOfFile(){return bytes;}
    public long getFileAttributes(){return attributes;}
    public FileTime getChangeTime(){return new FileTime();}
}
