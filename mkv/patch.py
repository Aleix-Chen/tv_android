"""Keep the codec compatibility state on the current MKV renderer and error listener."""
from pathlib import Path
import sys,json
root=Path(sys.argv[1])
base='org/orson/tvplayer/'
media='androidx/media3/'
exo=media+'exoplayer/'
codec=exo+'mediacodec/'
fix='Ltv/orson/MkvFix;'
listener=base+'player/PlayerController$attachListeners$1'
player=base+'player/PlayerController'
factory='L'+exo+'DefaultRenderersFactory;'
adapter='L'+codec+'MediaCodecAdapter$Factory;'
def change(name,ref,replacement):
    p=root/(name+'.smali')
    s=p.read_text()
    assert s.count(ref)==1,(name,ref)
    p.write_text(s.replace(ref,replacement))
# v6 held a language constant and is dead after selector construction.
anchor='    new-instance v4, Landroidx/media3/exoplayer/ExoPlayer$Builder;'
change(player,anchor,f'''    invoke-static {{v0, p1}}, {fix}->install({factory}Ljava/lang/String;){fix}
    move-result-object v6

'''+anchor)
anchor='    invoke-direct {p7, p0}, L'+listener+';-><init>(L'+player+';)V'
change(player,anchor,anchor+f'''
    iput-object v6, p7, L{listener};->mkvFix:{fix}''')
change(listener,'# instance fields','# instance fields\n.field public mkvFix:'+fix)
anchor='    iget-object v0, v0, L'+player+';->_playbackError:Lkotlinx/coroutines/flow/StateFlowImpl;'
change(listener,anchor,f'''    iget-object v1, p0, L{listener};->mkvFix:{fix}
    if-eqz v1, :normal_error
    iget-object v2, v0, L{player};->exoPlayer:L{exo}ExoPlayer;
    invoke-virtual {{v1, v2, p1}}, {fix}->recover(L{exo}ExoPlayer;L{media}common/PlaybackException;)Z
    move-result v1
    if-eqz v1, :normal_error
    return-void

    :normal_error
'''+anchor)
anchor='    invoke-virtual {v3, p1}, L'+exo+'video/MediaCodecVideoRenderer$Builder;->setCodecAdapterFactory('+adapter+')'
change(exo+'DefaultRenderersFactory',anchor,f'''    invoke-static {{p3, p1}}, {fix}->videoAdapter(L{codec}MediaCodecSelector;{adapter}){adapter}
    move-result-object p1
'''+anchor)
anchor='    iput-object p1, p0, L'+media+'ui/PlayerView;->player:L'+media+'common/Player;'
change(media+'ui/PlayerView',anchor,anchor+f'''
    invoke-static {{p0, p1}}, {fix}->text(L{media}ui/PlayerView;L{media}common/Player;)V''')
change(base+'data/settings/DecoderPriority',json.dumps('FFmpeg 扩展优先'),json.dumps('FFmpeg 优先（花屏时试用）'))

# Install only after the current player has been assigned. Both v0 and v1 are dead.
anchor='    iput-object p6, p0, L'+player+';->exoPlayer:L'+exo+'ExoPlayer;'
change(player,anchor,anchor+f'''
    if-eqz v6, :skip_mkv_watch
    iget-object v0, p0, L{player};->dataSourceFactory:L{base}data/nas/CompositeNasDataSourceFactory;
    iget-object v1, p0, L{player};->context:Landroid/content/Context;
    invoke-virtual {{v6, p6, v0, v1}}, {fix}->watch(L{exo}ExoPlayer;L{media}datasource/DataSource$Factory;Landroid/content/Context;)V
    :skip_mkv_watch''')
