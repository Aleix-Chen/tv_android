import sys
from pathlib import Path
root=Path(sys.argv[1])
app=root/'org/orson/tvplayer'
def one(file,old,new):
    src=file.read_text()
    assert src.count(old)==1,(file,old)
    file.write_text(src.replace(old,new))
one(app/'data/metadata/TmdbApiClient$Batch$resolve$2.smali','Ltv/repair/MovieLookup;->resolve(','Ltv/orson/Initials;->resolve(')
activity='    invoke-super {p0, p1}, Landroidx/activity/ComponentActivity;->onCreate(Landroid/os/Bundle;)V'
one(app/'MainActivity.smali',activity,activity+'''
    invoke-static {p0}, Ltv/orson/MatchCenter;->attach(Landroid/app/Activity;)V''')
# Only construct the action when the update menu is open and a sync isn't already running.
anchor='    invoke-virtual {v2, v6}, Lkotlin/collections/builders/ListBuilder;->add(Ljava/lang/Object;)Z\n\n    goto :goto_38'
one(root/'kotlin/text/CharsKt.smali',anchor,anchor.split('\n')[0]+'''
    move-object/from16 v3, p0
    move-object/from16 v6, p4
    invoke-static {v3, v7, v8, v6}, Ltv/orson/MatchCenter;->action(Ljava/util/List;Lorg/orson/tvplayer/data/settings/AppSettings;Lorg/orson/tvplayer/AppContainer;Lkotlin/jvm/functions/Function1;)Lorg/orson/tvplayer/ui/screens/LibraryAction;
    move-result-object v6
    invoke-virtual {v2, v6}, Lkotlin/collections/builders/ListBuilder;->add(Ljava/lang/Object;)Z
    const/4 v3, 0x0
    goto :goto_38''')
for p in ['ui/screens/SettingsScreenKt','data/subtitle/AssrtSubtitleClient$fetchSubtitleBytes$2','data/metadata/BackupMetadataClient$search$2']:
    one(app/(p+'.smali'),'0.4.3','0.6.2')
# Keep group 1 = numeric TMDB id, group 2 = IMDb id. Both the filename and
# the immediate directory parser use the same TAG expression.
import json,re
parser=app/'data/metadata/MediaFilenameParser.smali'
old=next(line for line in parser.read_text().splitlines() if 'const-string v1, "(?i)' in line and 'tmdb' in line and 'imdb' in line)
expression=Path(__file__).with_name('data').joinpath('ids.txt').read_text().strip()
assert re.compile(expression).groups==2
one(parser,old,'    const-string v1, '+json.dumps(expression))
batch=app/'data/metadata/AutoMetadataScraper$Batch.smali'
one(batch,'Ltv/repair/MovieLookup;->backupTitles(', 'Ltv/orson/FilmResolver;->localizedBackup(')
for name in ['backupKey','backupYear']:
    one(batch,'Ltv/repair/MovieLookup;->'+name+'(', 'Ltv/orson/FilmResolver;->'+name+'(')
# Apply the same path rules at INSERT time and when resolving existing unbound rows.
meta='Lorg/orson/tvplayer/data/metadata/'
parsed=meta+'ParsedMediaFilename;'
repo=app/'AppContainer.smali'
def after_parse(args,reg,extra):
    src=repo.read_text()
    anchor='    invoke-static {'+args+'}, '+meta+'MediaFilenameParser;->parsePath('
    begin=src.index(anchor)
    end=src.index('    move-result-object '+reg+'\n',begin)+len('    move-result-object '+reg+'\n')
    one(repo,src[begin:end],src[begin:end]+extra)
after_parse('v8, v9','v8',f'''
    iget-object v10, v7, Lorg/orson/tvplayer/data/nas/NasFileEntry;->nfoDirectory:Ljava/lang/Object;
    move-object v11, v10
    invoke-static {{v10}}, Ltv/orson/Nfo;->hint(Ljava/lang/Object;)I
    move-result v10
    invoke-static {{v8, v9, v10, v11}}, Ltv/orson/FolderLookup;->adjust({parsed}Ljava/lang/String;ILjava/lang/Object;){parsed}
    move-result-object v8
''')
after_parse('v3, v6','v3',f'''
    move-object/from16 v8, p1
    iget-object v11, v8, Lorg/orson/tvplayer/data/local/MediaItemEntity;->nfoDirectory:Ljava/lang/Object;
    if-nez v2, :have_context
    if-nez v11, :have_context
    invoke-static {{v1, v8, v0}}, Ltv/orson/Nfo;->prepare(Lorg/orson/tvplayer/AppContainer;Lorg/orson/tvplayer/data/local/MediaItemEntity;{meta}AutoMetadataScraper$Batch;)Ljava/lang/Object;
    move-result-object v11
    :have_context
    move-object v8, v11
    invoke-static {{v8}}, Ltv/orson/Nfo;->hint(Ljava/lang/Object;)I
    move-result v8
    if-nez v8, :folder_hint
    invoke-virtual/range {{p1 .. p1}}, Lorg/orson/tvplayer/data/local/MediaItemEntity;->isTvShow()Z
    move-result v8
    :folder_hint
    invoke-static {{v3, v6, v8, v11}}, Ltv/orson/FolderLookup;->adjust({parsed}Ljava/lang/String;ILjava/lang/Object;){parsed}
    move-result-object v3
''')
# The existing batch checks the manual choice, embedded ID and show cache before this branch.
# Keep the original path for named TV files, the shared detail fetch and the episode cache.
resolve=app/'data/metadata/TmdbApiClient$Batch$resolve$2.smali'
anchor='    :cond_f\n    invoke-static {v15}, '+meta+'TmdbApiClientKt;->titleQueries('
one(resolve,anchor,f'''    :cond_f
    invoke-static {{v4}}, Ltv/orson/SeriesLookup;->applies({parsed})Z
    move-result v2
    if-eqz v2, :named_tv
    move-object/from16 v22, v0
    move-object/from16 v23, v4
    move-object/from16 v18, v15
    invoke-static {{v8, v4, v11}}, Ltv/orson/SeriesLookup;->resolve({meta}TmdbApiClient;{parsed}Ljava/lang/String;){meta}TmdbTitle;
    move-result-object v0
    const/4 v2, 0x1
    goto/16 :goto_13
    :named_tv
    const/16 v2, 0xa
'''+anchor.split('\n')[1])
anchor='    invoke-static {v2}, '+meta+'TmdbApiClientKt;->titleQueries(Ljava/lang/String;)Ljava/util/List;'
one(batch,anchor,'''    invoke-static {v2}, Ltv/orson/SeriesLookup;->ambiguous(Ljava/lang/String;)Z
    move-result v6
    if-eqz v6, :backup_tv
    return-object v8
    :backup_tv
'''+anchor)

# Preserve a single Room record / resume position, display the merged interval.
entity=app/'data/local/MediaItemEntity.smali'
src=entity.read_text()
start=src.index('.method public final getEpisodeTag()')
end=src.index('.end method',start)
tag=src[start:end]
anchor='    return-object v0'
one(entity,tag,tag.replace(anchor,'''    iget-object v1, p0, Lorg/orson/tvplayer/data/local/MediaItemEntity;->fileName:Ljava/lang/String;
    iget-object v2, p0, Lorg/orson/tvplayer/data/local/MediaItemEntity;->episode:Ljava/lang/Integer;
    invoke-static {v0, v1, v2}, Ltv/orson/EpisodeLabel;->format(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Integer;)Ljava/lang/String;
    move-result-object v0
'''+anchor))

# Choose a localized alternate within each existing provider's request.
text=batch.read_text()
pos=text.index('    invoke-static {v2}, '+meta+'TmdbApiClientKt;->titleQueries(')
end=text.index('    move-result-object v2',pos)+len('    move-result-object v2')
one(batch,text[pos:end],text[pos:end]+f"""
    invoke-static {{v1, v2}}, Ltv/orson/SeriesLookup;->localizedBackup({parsed}Ljava/util/List;)Ljava/util/List;
    move-result-object v2""")

# Capture only the episode list that the details screen already observes.
screen=root/'coil/util/-Collections.smali'
src=screen.read_text()
start=src.index('.method public static final MediaDetailScreen(')
pos=src.index('    invoke-interface/range {v24 .. v24}, Landroidx/compose/runtime/State;->getValue()',start)
end=src.index('    check-cast v0, Ljava/util/List;',pos)+len('    check-cast v0, Ljava/util/List;')
assert pos<src.index('.end method',start)
one(screen,src[start:end],src[start:end]+'''
    invoke-static {v0}, Ltv/orson/DetailSeries;->observe(Ljava/util/List;)V''')
package='org/orson/tvplayer/'
worker='L'+package+'data/local/MediaLibraryRepository$applyMetadataMatch$2;'
entity='L'+package+'data/local/MediaItemEntity;'
candidate='L'+package+'data/metadata/ManualMetadataCandidate;'
scraper='L'+package+'data/metadata/AutoMetadataScraper$Batch;'
ident='L'+package+'ui/screens/MediaDetailScreenKt$IdentifyDialog$1$1$1$5$1$2$2$1$1;'
dialog=root/(ident[1:-1]+'.smali')
src=dialog.read_text()
start=src.index('    new-instance v1, '+worker)
end=src.index('\n',src.index('    invoke-static {p1, v1, p0}, Lkotlinx/coroutines/JobKt;->withContext(',start))
one(dialog,src[start:end],f'''    iget-object p1, p0, {ident}->$item:{entity}
    invoke-static {{v3, p1, v6, v9, p0}}, Ltv/orson/DetailSeries;->apply(L{package}AppContainer;{entity}Ljava/lang/String;{candidate}Lkotlin/coroutines/Continuation;)Ljava/lang/Object;''')

# One short-lived scraper cache for serial saves. Check the current Room row
# inside the existing IO worker so another match cannot overwrite a bound ID.
work=root/(worker[1:-1]+'.smali')
one(work,'# instance fields','''# instance fields
.field public groupBatch:[Ljava/lang/Object;
.field public pendingOnly:Z''')
init=next(line for line in work.read_text().splitlines() if 'invoke-direct/range {v0 .. v6}' in line)
one(work,init,init+f'''
    iget-object v0, p0, {worker}->groupBatch:[Ljava/lang/Object;
    iput-object v0, p1, {worker}->groupBatch:[Ljava/lang/Object;
    iget-boolean v0, p0, {worker}->pendingOnly:Z
    iput-boolean v0, p1, {worker}->pendingOnly:Z''')
anchor='    new-instance p1, '+scraper
one(work,anchor,f'''    iget-boolean v1, p0, {worker}->pendingOnly:Z
    if-eqz v1, :eligible
    invoke-static {{v3}}, Ltv/orson/MatchQueue;->eligible({entity})Z
    move-result v1
    if-nez v1, :eligible
    sget-object p1, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
    return-object p1
    :eligible
    iget-object v1, p0, {worker}->groupBatch:[Ljava/lang/Object;
    if-eqz v1, :new_batch
    const/4 v5, 0x0
    aget-object p1, v1, v5
    check-cast p1, {scraper}
    if-nez p1, :batch_ready
    :new_batch
'''+anchor)
init=next(line for line in work.read_text().splitlines() if 'invoke-direct {p1, v1, v5}, '+scraper in line)
one(work,init,init+f'''
    iget-object v1, p0, {worker}->groupBatch:[Ljava/lang/Object;
    if-eqz v1, :batch_ready
    const/4 v5, 0x0
    aput-object p1, v1, v5
    :batch_ready''')

one(dialog,json.dumps("更新失败，请尝试其他结果或来源"),json.dumps("未更新资料，如未取消请尝试其他结果或来源"))
