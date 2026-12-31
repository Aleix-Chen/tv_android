"""AV and detail layout adjustments, scoped to the v0.4.3 app."""
from pathlib import Path
import sys

root = Path(sys.argv[1])
app = root / 'org/orson/tvplayer'
components = app / 'ui/components'

def once(source, old, new, count=1):
    if source.count(old) != count:
        raise ValueError('Unexpected count for ' + old)
    return source.replace(old, new)

# Replace only this player's builder expression, leaving the rest of Media3 alone.
player = app / 'player/PlayerController.smali'
s = player.read_text()
begin = s.index('    new-instance p7, Landroidx/media3/exoplayer/DefaultLoadControl$Builder;')
end = s.index('    const-string p8, "build(...)"', begin)
assert '->setBufferDurationsMs(IIII)' in s[begin:end]
s = s[:begin] + '''    new-instance p7, Ltv/orson/AdaptiveLoadControl;
    invoke-direct {p7}, Ltv/orson/AdaptiveLoadControl;-><init>()V

''' + s[end:]
player.write_text(s)

# Homepage spotlight actions: 13 -> 12 sp, slightly slimmer icons and padding.
spot = root / 'coil/util/-Bitmaps.smali'
s = spot.read_text()
begin = s.index('.method public static final SpotlightButton(')
end = s.index('.end method', begin)
block = s[begin:end]
for before, after in [('v1, 0xd', 'v1, 0xc'), ('v1, 0x11', 'v1, 0x10'),
                      ('v2, 0xf', 'v2, 0xd'), ('v12, 0x22', 'v12, 0x20')]:
    block = once(block, '    const/16 ' + before + '\n', '    const/16 ' + after + '\n')
spot.write_text(s[:begin] + block + s[end:])

helper = root / 'tv/orson/DetailSpacing.smali'
helper.parent.mkdir(exist_ok=True, parents=True)
assert not helper.exists()
helper.write_text(Path(__file__).with_name('DetailSpacing.smali').read_text())

# 14 -> 13 sp only for the two detail action rows.
button = components / 'InfuseComponentsKt$TvFocusButton$4.smali'
s = once(button.read_text(), '    const/16 v1, 0xe\n', '''    iget-object v1, v0, Lorg/orson/tvplayer/ui/components/InfuseComponentsKt$TvFocusButton$4;->$contentPadding:Landroidx/compose/foundation/layout/PaddingValuesImpl;
    sget-object v2, Ltv/orson/DetailSpacing;->padding:Landroidx/compose/foundation/layout/PaddingValuesImpl;
    if-ne v1, v2, :av_normal_type
    const/16 v1, 0xd
    goto :av_type
    :av_normal_type
    const/16 v1, 0xe
    :av_type
''')
button.write_text(s)

detail = app / 'ui/screens/MediaDetailScreenKt$MediaDetailScreen$6.smali'
s = detail.read_text()
padding = '    sget-object {}, Ltv/orson/DetailSpacing;->padding:Landroidx/compose/foundation/layout/PaddingValuesImpl;'
start = s.index('    const/16 v1, 0xf\n')
end = s.index('    move-result-object v6\n', start) + len('    move-result-object v6\n')
assert '->PaddingValues-YgX7TsA(FF)' in s[start:end]
s = s[:start] + padding.format('v6') + '\n' + s[end:]
assert s.count('move-object/from16 v22, v6') == 5
# Default mask bit 6 controls padding. Pass our explicit instance.
cursor = 0
for _ in range(3):
    cursor = s.index('    const/16 v25, 0x74', cursor)
    end = s.index('->TvFocusButton(', cursor)
    block = once(s[cursor:end], 'const/16 v25, 0x74', 'const/16 v25, 0x34')
    block = once(block, '    const/16 v22, 0x0', padding.format('v22'))
    s = s[:cursor] + block + s[end:]
s = once(s, '    const/16 v4, 0x12\n', '    const/16 v4, 0xe\n')
# Keep the original full-width, scrolling content and backdrop. No poster sibling.
assert 'DetailPoster' not in s
detail.write_text(s)
