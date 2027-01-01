"""Orson TV 0.4.3 playback overlay and shared subtitle search drawer."""
from pathlib import Path
import sys

base = Path(sys.argv[1])/'org/orson/tvplayer/ui'
screen = base/'screens'
dialog = base/'components/OnlineSubtitleDialogKt$OnlineSubtitleDialog$1.smali'
controls = screen/'PlayerScreenKt$SubtitleControls$1.smali'
load = screen/'PlayerScreenKt$PlayerScreen$6$1.smali'
tick = screen/'PlayerScreenKt$PlayerScreen$13$1.smali'

def edit(path, changes):
    data = path.read_text()
    for old, new in changes:
        assert data.count(old) == 1, (path, old, data.count(old))
        data = data.replace(old,new,1)
    path.write_text(data)

# Compose Dialog(usePlatformDefaultWidth=false) measures against the TV, then
# resizes the Android window to its content. Dock only this window. No scrim or
# full-screen overlay, no changes to search/IME, route selection or result focus.
edit(dialog, [
    ('    const v3, 0x3f1eb852    # 0.62f', '''    invoke-static {v1}, Ltv/orson/SubtitleTiming;->dock(Landroidx/compose/runtime/ComposerImpl;)V
    const v3, 0x3ea3d70a    # 0.32f'''),
    ('    const v4, 0x3f3851ec    # 0.72f','    const/high16 v4, 0x3f800000    # 1.0f'),
    ('    const/16 v3, 0xc\n','    const/16 v3, 0x0\n'),
    ('    sget-wide v14, Lorg/orson/tvplayer/ui/theme/InfuseColors;->SurfaceDark:J',
     '''    const-wide v14, 0xd9111d2dL
    invoke-static {v14, v15}, Landroidx/compose/ui/graphics/ColorKt;->Color(J)J
    move-result-wide v14'''),
    ('    const/16 v10, 0x12\n','    const/16 v10, 0xc\n'),
    ('    const/16 v10, 0x11\n','    const/16 v10, 0xf\n'),
    ('    const/16 v12, 0xc\n','    const/16 v12, 0x8\n'),
    (r'    const-string/jumbo v8, "\u5b57\u5e55  \u00b7  "',r'    const-string/jumbo v8, "\u5b57\u5e55 \u00b7 "'),
    (r'    const-string v10, " \u6761\u7ed3\u679c"','    const-string v10, ""'),
    ('    const/16 v29, 0x1\n','    const/16 v29, 0x3\n'),
])

# Insert an extra button before the weighted filename. Reuse the host callback
# so nudges are zeroed through its normal Compose state path.
insert = '    if-eqz v6, :cond_7'
edit(controls, [(insert, insert+'''
    iget-object v7, v0, Lorg/orson/tvplayer/ui/screens/PlayerScreenKt$SubtitleControls$1;->$onAdjust:Lkotlin/jvm/functions/Function1;
    iget-wide v8, v0, Lorg/orson/tvplayer/ui/screens/PlayerScreenKt$SubtitleControls$1;->$offsetMs:J
    invoke-static {v15, v7, v8, v9}, Ltv/orson/SubtitleTiming;->button(Landroidx/compose/runtime/ComposerImpl;Lkotlin/jvm/functions/Function1;J)V''')])

# The same coroutine publishes both cached and newly downloaded sidecars. Read
# back the actual list retained by Compose (it can reuse a structurally equal list).
insert = '''    :cond_7
    invoke-interface {v0, p1}, Landroidx/compose/runtime/MutableState;->setValue(Ljava/lang/Object;)V'''
edit(load, [(insert, insert+'''
    invoke-interface {v0}, Landroidx/compose/runtime/State;->getValue()Ljava/lang/Object;
    move-result-object p1
    check-cast p1, Ljava/util/List;
    iget-object v3, p0, Lorg/orson/tvplayer/ui/screens/PlayerScreenKt$PlayerScreen$6$1;->$controller:Lorg/orson/tvplayer/player/PlayerController;
    iget-object v4, v1, Lorg/orson/tvplayer/data/subtitle/DownloadedSubtitle;->localFilePath:Ljava/lang/String;
    iget-object v6, p0, Lorg/orson/tvplayer/ui/screens/PlayerScreenKt$PlayerScreen$6$1;->$mediaItem:Lorg/orson/tvplayer/data/local/MediaItemEntity;
    invoke-virtual {v6}, Lorg/orson/tvplayer/data/local/MediaItemEntity;->getId()J
    move-result-wide v5
    invoke-static {p1, v3, v4, v5, v6}, Ltv/orson/SubtitleTiming;->attach(Ljava/util/List;Lorg/orson/tvplayer/player/PlayerController;Ljava/lang/String;J)V
    const/4 v5, 0x0''')])
edit(tick, [('    sub-long/2addr v8, v10','''    invoke-static/range {v7 .. v11}, Ltv/orson/SubtitleTiming;->position(Ljava/util/List;JJ)J
    move-result-wide v8''')])

# The TV now has ~300 dp of horizontal space. Keep release names and language
# metadata legible on the two-line rows. ChoiceRow is shared with other panels;
# only the onClick variant holding an OnlineSubtitleCandidate gets extra space.
rows = Path(sys.argv[1])/'coil/util/-Collections.smali'
src = rows.read_text()
start = src.index('.method public static final ChoiceRow(Ljava/lang/String;Ljava/lang/String;')
end = src.index('.end method',start)
body = src[start:end]
assert body.count('    const/16 v17, 0x1\n') == 2
for field,mask in [('title','0x1d3d2'),('metadata','0x1d3f2')]:
    anchor = '    const v24, '+mask+'\n'
    assert body.count(anchor)==1
    # v0 is immediately overwritten, v1 is a null modifier in each branch.
    body = body.replace(anchor, anchor+f'''
    move-object/from16 v0, p5
    instance-of v1, v0, Lorg/orson/tvplayer/ui/screens/NasFilesScreenKt$NasFilesScreen$5$3$1$1$2$1$1;
    if-eqz v1, :normal_choice_{field}
    check-cast v0, Lorg/orson/tvplayer/ui/screens/NasFilesScreenKt$NasFilesScreen$5$3$1$1$2$1$1;
    iget-object v0, v0, Lorg/orson/tvplayer/ui/screens/NasFilesScreenKt$NasFilesScreen$5$3$1$1$2$1$1;->$selectedServer:Ljava/lang/Object;
    instance-of v1, v0, Lorg/orson/tvplayer/data/subtitle/OnlineSubtitleCandidate;
    if-eqz v1, :normal_choice_{field}
    const/16 v17, 0x2
    :normal_choice_{field}
    const/4 v1, 0x0
''')
rows.write_text(src[:start] + body + src[end:])

# Keep the existing coroutine scope, SMB fingerprint job, token checks, warnings
# and cancellation boundaries. Return a single outcome per provider from IO.
root=Path(sys.argv[1])
data=base.parent/'data'
sub=data/'subtitle'
prefix='Lorg/orson/tvplayer/data/'
entity=prefix+'local/MediaItemEntity;'
settings=prefix+'settings/AppSettings;'
worker='Ltv/orson/SubtitleSearch;'
ep='Ltv/orson/SubEpisode;'
repo='OnlineSubtitleRepository$searchAllSources$2'
cs='Lkotlin/coroutines/Continuation;'
string='Ljava/lang/String;'
integer='Ljava/lang/Integer;'
for os in (False,True):
    name=repo+('$openSubDeferred$1' if os else '$assrtDeferred$1')
    f=sub/(name+'.smali')
    this=prefix+'subtitle/'+name+';'
    src=f.read_text()
    # The new worker returns its own outcome on both immediate and suspended completion.
    reg='v0' if os else 'p1'
    start=src.index('    check-cast '+reg+', Lkotlin/Result;')
    end=src.index('    goto :goto_1',start)
    src=src[:start]+src[end:]
    if os:
        start=src.index('    iget-object v0, p0, '+this+'->this$0:',src.index('    :goto_0'))
        code=f'''    iget-object v1, v1, {settings}->openSubtitlesApiKey:{string}
    iget-object v3, p0, {this}->$mediaItem:{entity}
    iput v2, p0, {this}->label:I
    iget-object v2, p0, {this}->$effectiveQuery:{string}
    invoke-static {{v3, v2, v1, v5, p0}}, {worker}->openSubs({entity}{string}{string}{string}{cs})Ljava/lang/Object;
    move-result-object v0
    if-ne v0, v10, :goto_1
    return-object v10
    :goto_1
    invoke-static {{v0, v12}}, {worker}->results(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
    move-result-object v11
'''
    else:
        start=src.index('    iget-object v1, p0, '+this+'->$mediaItem:',src.index('    :cond_2'))
        code=f'''    iget-object v1, p0, {this}->$mediaItem:{entity}
    iget-object v7, p0, {this}->$effectiveQuery:{string}
    iget-object p1, p1, {settings}->assrtToken:{string}
    iput v4, p0, {this}->label:I
    invoke-static {{v1, v7, p1, p0}}, {worker}->assrt({entity}{string}{string}{cs})Ljava/lang/Object;
    move-result-object p1
    if-ne p1, v0, :goto_1
    return-object v0
    :goto_1
    invoke-static {{p1, v3}}, {worker}->results(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
    move-result-object v2
'''
    f.write_text(src[:start]+code+src[src.index('    :goto_3',start):])

# A blank input requests automatic matching. Do not convert a numeric filename
# into a manual override. Merge only when all three concurrent jobs are done.
f=sub/(repo+'.smali')
s=f.read_text()
start=s.index('    invoke-static {v7}, Lkotlin/text/StringsKt;->isBlank(')
end=s.index('    :cond_4',start)
anchor='    invoke-static {v6}, Lcoil/util/-Bitmaps;->build(Ljava/util/List;)Lkotlin/collections/builders/ListBuilder;'
# Both the sidecar scan and the hash job need the original entity (v9).
media_load=f'    iget-object v9, v0, {prefix}subtitle/{repo};->$mediaItem:{entity}\n'
assert s[start:end].count(media_load)==1
edit(f,[(s[start:end],media_load),(anchor,'    invoke-static {v6}, '+worker+'->merge(Ljava/util/List;)V\n'+anchor)])

# Apply identical season/episode checks when downloading the selected file.
f=sub/'AssrtSubtitleClient$fetchSubtitleBytes$2.smali'
anchor='    invoke-static {v9, v10}, Ltv/repair/Assrt;->detail(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;\n\n    move-result-object v12'
this=prefix+'subtitle/AssrtSubtitleClient$fetchSubtitleBytes$2;'
edit(f,[(anchor,anchor+f'''
    iget-object v9, v1, {this}->$season:{integer}
    iget-object v0, v1, {this}->$episode:{integer}
    invoke-static {{v12, v9, v0}}, {ep}->detail({string}{integer}{integer}){string}
    move-result-object v12''')])
f=sub/'SubtitleCharsetConverter.smali'
s=f.read_text()
start=s.index('    :cond_2\n',s.index('.method public static extractAndConvertToUtf8'))
end=s.index('    move-result-object v4',start)
edit(f,[(s[start:end],f'''    :cond_2
    invoke-static {{v0, p2, p3}}, {ep}->zip(Ljava/util/List;{integer}{integer})Ljava/util/List;
    move-result-object v0
'''+s[start+len('    :cond_2\n'):end])])
f=sub/'OnlineSubtitleRepository$downloadAndPrepareSubtitle$2.smali'
for r in ['v13','v1']:
    for member in ['Season','Episode']:
        edit(f,[(f'    invoke-virtual {{{r}}}, {entity}->get{member}(){integer}',
                 f'    invoke-static {{{r}}}, {worker}->{member.lower()}({entity}){integer}')])
# A filename prefix alone is insufficient, e.g. episode 1 vs 10.
f=data/'nas/SmbNasClient$findSidecarSubtitles$2.smali'
for r in ['v0','v8']:
    edit(f,[(f'    invoke-static {{{r}, v7, v10}}, Lkotlin/text/StringsKt__StringsJVMKt;->startsWith({string}{string}Z)Z',
             f'    invoke-static {{{r}, v7}}, {ep}->sidecar({string}{string})Z')])

edit(base/'components/OnlineSubtitleDialogKt$OnlineSubtitleDialog$find$1.smali',
    [('Ltv/repair/Assrt;->notice(',worker+'->notice(')])
edit(sub/'OpenSubtitlesClient$downloadSubtitleBytes$2.smali',
    [('tv_for_nas v0.1.0','Orson_TV v0.6.2')])
