#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# tv_for_nas — Android TV 局域网无线 ADB 远程调试瑞士军刀
#
# 支持功能（TCL 国行 Android 14 虽限制 adb install，但以下全部远程调试能力 100% 可用！）：
#   1. start        远程重启并拉起 tv_for_nas
#   2. logs         实时查看遥控器焦点(TvFocusDebug) / 4K 杜比硬解 / FFmpeg / SMB 日志
#   3. ui-dump      远程导出当前电视界面的焦点树 XML 并高亮显示当前 focused="true" 的控件
#   4. screenshot   远程截取电视当前 1080p 画面拉回电脑 (保存为 ./tv_screenshot.png)
#   5. push-apk     将最新 APK 通过 Wi-Fi 无线推送到电视 /sdcard/Download/ 及已插入电视的 U 盘
#   6. key <方向>   从电脑远程模拟遥控器按键 (up | down | left | right | ok | back | menu)
#   7. input <文本> 向电视当前聚焦的输入框一键隔空输入长 API 密钥或 URL
#
# 示例:
#   ./scripts/adb_tv_debug.sh 192.168.31.239 logs
#   ./scripts/adb_tv_debug.sh 192.168.31.239 ui-dump
#   ./scripts/adb_tv_debug.sh 192.168.31.239 screenshot
#   ./scripts/adb_tv_debug.sh 192.168.31.239 push-apk
#   ./scripts/adb_tv_debug.sh 192.168.31.239 key down
# ==============================================================================

TV_IP="${1:-192.168.31.239}"
ACTION="${2:-logs}"
PACKAGE_NAME="com.aleix.tvfornas"
MAIN_ACTIVITY="com.aleix.tvfornas/.MainActivity"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

if [[ "$TV_IP" != *:* ]]; then
  TV_TARGET="${TV_IP}:5555"
else
  TV_TARGET="$TV_IP"
fi

adb connect "$TV_TARGET" >/dev/null
adb -s "$TV_TARGET" wait-for-device

case "$ACTION" in
  start|restart)
    echo "==> 正在远程重启 $PACKAGE_NAME ..."
    adb -s "$TV_TARGET" shell am force-stop "$PACKAGE_NAME"
    adb -s "$TV_TARGET" shell am start -n "$MAIN_ACTIVITY"
    echo "✅ 已在电视屏幕拉起 tv_for_nas"
    ;;

  logs)
    echo "==> 实时监听电视端日志：焦点按键(TvFocusDebug) / ExoPlayer / MediaCodec / FFmpeg / SMB (按 Ctrl+C 退出) ..."
    adb -s "$TV_TARGET" logcat -v time | grep -Ei "TvFocusDebug|tvfornas|ExoPlayer|MediaCodec|AudioSink|Ffmpeg|Dolby|smbj|AndroidRuntime"
    ;;

  ui-dump)
    echo "==> 正在从电视导出当前 UI 布局与焦点树..."
    adb -s "$TV_TARGET" shell uiautomator dump /sdcard/tv_ui_dump.xml
    adb -s "$TV_TARGET" pull /sdcard/tv_ui_dump.xml ./tv_ui_dump.xml >/dev/null
    echo "✅ 完整布局树已保存至 ./tv_ui_dump.xml"
    echo "==> 当前电视界面中获得焦点 (focused=\"true\") 的组件："
    python3 -c '
import xml.etree.ElementTree as ET
tree = ET.parse("tv_ui_dump.xml")
focused = [n.attrib for n in tree.iter("node") if n.attrib.get("focused") == "true"]
for f in focused:
    print("  [FOCUSED]", "text=" + repr(f.get("text")), "desc=" + repr(f.get("content-desc")), "class=" + repr(f.get("class")), "bounds=" + repr(f.get("bounds")))
if not focused:
    print("  (当前没有任何节点处于 focused=true 状态)")
print("==> 当前界面所有可聚焦 (focusable=\"true\") 的节点数量:", sum(1 for n in tree.iter("node") if n.attrib.get("focusable") == "true"))
'
    ;;

  screenshot)
    OUT_PNG="${3:-./tv_screenshot.png}"
    echo "==> 正在截取电视屏幕..."
    adb -s "$TV_TARGET" shell screencap -p /sdcard/tv_screenshot.png
    adb -s "$TV_TARGET" pull /sdcard/tv_screenshot.png "$OUT_PNG" >/dev/null
    echo "✅ 电视截屏已保存至: $OUT_PNG"
    ;;

  push-apk)
    APK_PATH=""
    if [[ -f "$REPO_ROOT/dist/tv_for_nas-armeabi-v7a-debug.apk" ]]; then
      APK_PATH="$REPO_ROOT/dist/tv_for_nas-armeabi-v7a-debug.apk"
    elif [[ -f "$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk" ]]; then
      APK_PATH="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
    else
      echo "❌ 未找到 APK，请先运行 ./gradlew assembleDebug -PabiFilter=armeabi-v7a"
      exit 1
    fi
    echo "==> 正在通过 Wi-Fi 将 $(basename "$APK_PATH") 无线推送至电视内部存储 /sdcard/Download/tv_for_nas.apk ..."
    adb -s "$TV_TARGET" push "$APK_PATH" /sdcard/Download/tv_for_nas.apk
    # 若电视上一直插着 U 盘，尝试顺带同步写入 U 盘根目录（免拔插 U 盘直接用电视卫士覆盖安装！）
    USB_MOUNTS="$(adb -s "$TV_TARGET" shell 'ls -d /storage/*-* 2>/dev/null || true' | tr -d '\r')"
    if [[ -n "$USB_MOUNTS" ]]; then
      for USB_DIR in $USB_MOUNTS; do
        echo "==> 检测到电视已插着 U 盘 ($USB_DIR)，尝试无线同步更新 U 盘内的安装包..."
        if adb -s "$TV_TARGET" push "$APK_PATH" "${USB_DIR}/tv_for_nas-armeabi-v7a-debug.apk" 2>/dev/null; then
          echo "✅ 已通过 Wi-Fi 直接写入电视上的 U 盘：${USB_DIR}/tv_for_nas-armeabi-v7a-debug.apk（无需拔插 U 盘，直接在电视卫士点安装即可覆盖升级！）"
        else
          echo "ℹ️ 系统限制 shell 直接写外置 U 盘，已保存在 /sdcard/Download/tv_for_nas.apk（可在电视卫士安装包管理中查看，或拷入 U 盘覆盖安装）"
        fi
      done
    else
      echo "✅ 已推送到 /sdcard/Download/tv_for_nas.apk（可在电视卫士 -> 安装包管理 查看是否可直接点击覆盖安装）"
    fi
    ;;

  key)
    KEY_NAME="${3:-down}"
    case "$KEY_NAME" in
      up)    CODE=19 ;;
      down)  CODE=20 ;;
      left)  CODE=21 ;;
      right) CODE=22 ;;
      ok|enter|center) CODE=23 ;;
      back)  CODE=4  ;;
      menu)  CODE=82 ;;
      play)  CODE=85 ;;
      *)     CODE="$KEY_NAME" ;;
    esac
    adb -s "$TV_TARGET" shell input keyevent "$CODE"
    echo "==> 已向电视发送按键: $KEY_NAME (keycode=$CODE)"
    ;;

  input)
    TEXT_VALUE="${3:-}"
    if [[ -z "$TEXT_VALUE" ]]; then
      echo "用法: $0 $TV_IP input \"要输入的文本\""
      exit 1
    fi
    adb -s "$TV_TARGET" shell input text "$TEXT_VALUE"
    echo "✅ 已向电视发送文本输入"
    ;;

  perf)
    echo "==> 正在采集 tv_for_nas 帧率渲染耗时 (gfxinfo) 与内存占用 (meminfo)..."
    echo "--- GPU 帧耗时与掉帧率 (Janky frames) ---"
    adb -s "$TV_TARGET" shell dumpsys gfxinfo "$PACKAGE_NAME" | grep -EA12 "Total frames rendered|Janky frames" || true
    echo "--- 内存占用摘要 ---"
    adb -s "$TV_TARGET" shell dumpsys meminfo "$PACKAGE_NAME" | grep -EA12 "App Summary|TOTAL PSS" || true
    ;;

  install)
    APK_PATH="$REPO_ROOT/dist/tv_for_nas-armeabi-v7a-debug.apk"
    [[ ! -f "$APK_PATH" ]] && APK_PATH="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
    adb -s "$TV_TARGET" install -r "$APK_PATH"
    adb -s "$TV_TARGET" shell am start -n "$MAIN_ACTIVITY"
    ;;

  *)
    echo "支持的指令: start | logs | perf | ui-dump | screenshot | push-apk | key <up/down/left/right/ok/back> | input <文本>"
    exit 1
    ;;
esac
