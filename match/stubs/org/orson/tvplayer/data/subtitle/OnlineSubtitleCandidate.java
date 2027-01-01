package org.orson.tvplayer.data.subtitle;
public class OnlineSubtitleCandidate {
    public final String id,title,languageLabel,format,downloadTokenOrUrl,fileNameHint;
    public final SubtitleSourceProvider provider;
    public final int downloadCount;
    public final boolean isHashMatched;
    public OnlineSubtitleCandidate(String id,SubtitleSourceProvider provider,String title,String lang,String fmt,
                                   int down,boolean hash,String token,String file){
        this.id=id;this.provider=provider;this.title=title;this.languageLabel=lang;this.format=fmt;
        downloadCount=down;isHashMatched=hash;downloadTokenOrUrl=token;fileNameHint=file;
    }
}
