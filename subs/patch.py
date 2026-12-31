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
