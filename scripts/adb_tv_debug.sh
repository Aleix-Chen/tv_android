#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# tv_for_nas — Android TV 局域网无线 ADB 一键安装、启动与音画日志调试脚本
# 用法:
#   ./scripts/adb_tv_debug.sh <电视局域网IP> [install|logs|input <文本>]
# 示例:
#   ./scripts/adb_tv_debug.sh 192.168.31.88 install
#   ./scripts/adb_tv_debug.sh 192.168.31.88 logs
#   ./scripts/adb_tv_debug.sh 192.168.31.88 input "你的TMDB或射手网密钥"
# ==============================================================================

TV_IP="${1:-}"
ACTION="${2:-install}"
PACKAGE_NAME="com.aleix.tvfornas"
MAIN_ACTIVITY="com.aleix.tvfornas/.MainActivity"
APK_PATH="app/build/outputs/apk/debug/app-debug.apk"

if [[ -z "$TV_IP" ]]; then
  echo "用法: $0 <Android_TV_IP[:端口]> [install|logs|input <文本>]"
  echo "示例: $0 192.168.31.88 install"
  exit 1
fi

if [[ "$TV_IP" != *:* ]]; then
  TV_TARGET="${TV_IP}:5555"
else
  TV_TARGET="$TV_IP"
fi

echo "==> 正在连接局域网 Android TV ($TV_TARGET) ..."
adb connect "$TV_TARGET"
echo "==> 若电视屏幕首次弹出「允许 USB/网络调试吗？」，请勾选「一律允许」并用遥控器点击确定。"
adb -s "$TV_TARGET" wait-for-device

case "$ACTION" in
  install)
    if [[ ! -f "$APK_PATH" ]]; then
      echo "==> 未检测到 APK，正在编译 Debug 安装包 ..."
      ./gradlew assembleDebug
    fi
    echo "==> 正在安装 tv_for_nas 至 $TV_TARGET ..."
    adb -s "$TV_TARGET" install -r "$APK_PATH"
    echo "==> 正在启动 tv_for_nas ..."
    adb -s "$TV_TARGET" shell am start -n "$MAIN_ACTIVITY"
    echo "==> 启动成功！"
    ;;

  logs)
    echo "==> 正在监听 tv_for_nas 播放内核 (Media3 / Dolby / AudioSink / FFmpeg / SMB) 实时日志 (Ctrl+C 退出) ..."
    adb -s "$TV_TARGET" logcat -v time | grep -Ei "tvfornas|ExoPlayer|MediaCodec|AudioSink|Ffmpeg|Dolby|smbj"
    ;;

  input)
    TEXT_VALUE="${3:-}"
    if [[ -z "$TEXT_VALUE" ]]; then
      echo "请提供要输入到电视当前聚焦输入框的文本，例如: $0 $TV_IP input \"YOUR_API_KEY\""
      exit 1
    fi
    adb -s "$TV_TARGET" shell input text "$TEXT_VALUE"
    echo "==> 已向电视发送文本输入。"
    ;;

  *)
    echo "未知操作: $ACTION (支持: install | logs | input)"
    exit 1
    ;;
esac
