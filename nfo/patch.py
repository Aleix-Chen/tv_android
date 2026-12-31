"""Attach transient SMB listing hints and route NFO data through Room's guarded save transaction."""
from pathlib import Path
import sys

root=Path(sys.argv[1])
app='org/orson/tvplayer/'
base=app+'data/'
entity=base+'local/MediaItemEntity'
entry=base+'nas/NasFileEntry'
batch=base+'metadata/AutoMetadataScraper$Batch'
parsed=base+'metadata/ParsedMediaFilename'
scraped=base+'metadata/ScrapedMetadata'
source=base+'metadata/MetadataSource'

def edit(name,anchor,new,scope=None):
    p=root/(name+'.smali')
    text=p.read_text()
    start=text.index(scope) if scope else 0
    end=text.index('.end method',start) if scope else len(text)
    body=text[start:end]
    if body.count(anchor)!=1:
        raise RuntimeError('Expected one occurrence of '+anchor+' in '+name)
    p.write_text(text[:start]+body.replace(anchor,new)+text[end:])

def fields(cls,definition):
    edit(cls,'# instance fields\n','# instance fields\n'+definition+'\n')

def prepend(cls,method,locals_,code):
    a='    .locals '+str(locals_)+'\n'
    edit(cls,a,a+code+'\n',method)

for cls in [entity, entry]:
    fields(cls,'.field public transient nfoDirectory:Ljava/lang/Object;')
fields(scraped,'.field public transient nfoRevision:Ljava/lang/Long;')
fields(batch,'.field public nfoKey:Ljava/lang/String;\n.field public nfoSession:Ljava/lang/Object;\n.field public nfoListing:Ljava/lang/Object;')

# Save only the Application context. Reading files and preparing images starts in the IO coroutine.
a='    invoke-super {p0}, Landroid/app/Application;->onCreate()V'
edit(app+'TvForNasApplication',a,a+'\n    invoke-static {p0}, Ltv/orson/Nfo;->init(Landroid/content/Context;)V')
walk=base+'nas/SmbNasClient$scanMediaFiles$2'
a='    check-cast v0, Ljava/util/List;'
# v9 previously held only the depth limit for the initial branch.
edit(walk,a,a+'''
    invoke-static {v0}, Ltv/orson/Nfo;->directory(Ljava/util/List;)Ljava/lang/Object;
    move-result-object v9''')
a=f'    invoke-virtual {{v2}}, L{entry};->isVideo()Z'
edit(walk,a,f'    iput-object v9, v2, L{entry};->nfoDirectory:Ljava/lang/Object;\n'+a)

# Attach to pre-existing rows before the "needs" test. Copy hints into new rows both
# before and after the asynchronous INSERT OR IGNORE obtains a database ID.
scan=base+'local/MediaLibraryRepository$scan$1'
a='    if-eqz v13, :cond_d'
edit(scan,a,a+f'''
    check-cast v12, L{entry};
    iget-object v14, v12, L{entry};->nfoDirectory:Ljava/lang/Object;
    iput-object v14, v13, L{entity};->nfoDirectory:Ljava/lang/Object;''')
repo=app+'AppContainer'
insert='.method public static final access$insert('
a='    invoke-virtual {v1, v6}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z'
edit(repo,a,f'''    iget-object v2, v7, L{entry};->nfoDirectory:Ljava/lang/Object;
    iput-object v2, v6, L{entity};->nfoDirectory:Ljava/lang/Object;
'''+a,insert)
a='    invoke-virtual {v4, v7}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z'
edit(repo,a,f'''    iget-object v2, v8, L{entity};->nfoDirectory:Ljava/lang/Object;
    iput-object v2, v7, L{entity};->nfoDirectory:Ljava/lang/Object;
'''+a,insert)

# v2 is the real manual selection. A synthetic candidate in v13 can refer to a
# previous NFO's TMDB ID, so use v2 to protect manually requested changes.
a=f'    invoke-virtual {{v0, v3, v13, v4}}, L{batch};->metadata('
edit(repo,a,f'''    if-nez v2, :nfo_online
    invoke-static {{v1, v6, v3, v0}}, Ltv/orson/Nfo;->read(L{repo};L{entity};L{parsed};L{batch};)L{scraped};
    move-result-object v9
    if-eqz v9, :nfo_none
    const/4 v8, 0x0
    goto :cond_a

    :nfo_none
    invoke-static {{v6}}, Ltv/orson/Nfo;->local(L{entity};)Z
    move-result v9
    if-eqz v9, :nfo_online
    sget-object v9, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
    return-object v9

    :nfo_online
'''+a, '.method public resolve(')

# The original enum has no NFO member. AUTO is only an internal placeholder.
# The provider persisted by Room and presented to users is always "NFO".
a='    move-result-object v56'
edit('okio/Okio',a,a+f'''
    iget-object v5, v1, L{scraped};->nfoRevision:Ljava/lang/Long;
    if-eqz v5, :nfo_continue
    const-string v5, "NFO"
    move-object/from16 v56, v5
    :nfo_continue''', '.method public static saveMetadata(')
a=f'    iget-object v1, v1, L{scraped};->sourceId:Ljava/lang/Long;'
# Keep the series key stable across episodes while comparing each file's own revision.
edit('okio/Okio',a,f'''    iget-object v4, v1, L{scraped};->nfoRevision:Ljava/lang/Long;
    if-eqz v4, :nfo_remote_id
    move-object v1, v4
    goto :nfo_id_done
    :nfo_remote_id
'''+a+'\n    :nfo_id_done', '.method public static saveMetadata(')
check=f'''    invoke-static {{p0}}, Ltv/orson/Nfo;->local(L{entity};)Z
    move-result v0
    if-eqz v0, :nfo_default
'''
prepend(entity,'.method public final getMetadataSource()',5,check+f'''    sget-object v0, L{source};->AUTO:L{source};
    return-object v0
    :nfo_default''')
prepend(entity,'.method public final getMetadataSourceLabel()',1,check+'''    const-string v0, "NFO"
    return-object v0
    :nfo_default''')
prepend('coil/util/-Bitmaps','.method public static final needsTmdb(',3,check+f'''    invoke-static {{p0}}, Ltv/orson/Nfo;->refresh(L{entity};)Z
    move-result v0
    return v0
    :nfo_default''')

# v15 is scratch on the directory branch. Attach inherited NFO information to the
# newly emitted rows only, reusing the original parent and child SMB listings.
p=root/(walk+'.smali')
call=next(l for l in p.read_text().splitlines() if 'invoke-static/range {v1 .. v6}' in l and '$walk(' in l)
edit(walk,call,'''    invoke-virtual {v3}, Ljava/util/ArrayList;->size()I
    move-result v15
'''+call+'''
    invoke-static {v9, v14, v3, v15}, Ltv/orson/Nfo;->inherit(Ljava/lang/Object;Ljava/lang/String;Ljava/util/List;I)V''')

fields(parsed,'.field public transient durationHint:J\n.field public transient containerTitle:Ljava/lang/String;\n.field public transient resolvedFolder:Z\n.field public transient ignoreFolder:Z')
# Called on the IO path only after explicit bindings and NFO checks.
a='    :nfo_online\n'
edit(repo,a,a+f'''    if-nez v13, :identified
    invoke-static {{v6, v3}}, Ltv/orson/MatchMemory;->recall(L{entity};L{parsed};)L{base}metadata/ManualMetadataCandidate;
    move-result-object v13
    if-nez v13, :identified
    invoke-static {{v6, v3}}, Ltv/orson/FilmResolver;->duration(L{entity};L{parsed};)V
    invoke-static {{v3}}, Ltv/orson/FilmResolver;->needsHeader(L{parsed};)Z
    move-result v9
    if-eqz v9, :identified
    invoke-static {{v1, v6, v0}}, Ltv/orson/Nfo;->videoTitle(L{repo};L{entity};L{batch};)Ljava/lang/String;
    move-result-object v9
    invoke-static {{v3, v9}}, Ltv/orson/FilmResolver;->acceptHeader(L{parsed};Ljava/lang/String;)V
    :identified
''','.method public resolve(')
a='    invoke-static {p0}, Ltv/orson/Nfo;->init(Landroid/content/Context;)V'
edit(app+'TvForNasApplication',a,a+'\n    invoke-static {p0}, Ltv/orson/MatchMemory;->init(Landroid/content/Context;)V')

# Suppress repeated automatic misses during consecutive scans. Never skip an explicit request.
a='    if-eqz v14, :cond_d'
edit(scan,a,a+f'''
    invoke-static {{v13}}, Ltv/orson/Nfo;->skipRepeat(L{entity};)Z
    move-result v14
    if-nez v14, :cond_d''')
a='    if-eqz v3, :cond_13'
edit(repo,a,f'''    if-nez v3, :match_found
    if-nez v0, :cond_13
    invoke-static {{v6}}, Ltv/orson/Nfo;->miss(L{entity};)V
    goto/16 :cond_13
    :match_found''','.method public resolve(')
