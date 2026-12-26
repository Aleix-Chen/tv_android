#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# TCL Smart TV Pro (T966D5 / Android 14 / armeabi-v7a) 纯净部署脚本（仅方案 A 安装与确认）
#
# 执行范围（不删除任何软件、不禁用任何系统/广告组件、不冻结原厂灵控桌面 com.tcl.cyberui）：
#   1. 检查局域网连通性与 ADB 授权状态
#   2. 方案 A：下载并安装完整版 Projectivy Launcher v4.74 (支持 armeabi-v7a)，配置无障碍接管主页键
#   3. 安装并启动自研应用 tv_for_nas，输出部署确认结果
#
# 用法：
#   一键部署与确认:      ./scripts/setup_tcl_tv.sh 192.168.31.239
#   还原原厂默认主页键:  ./scripts/setup_tcl_tv.sh 192.168.31.239 rollback
# ==============================================================================

TV_IP="${1:-192.168.31.239}"
MODE="${2:-apply}"

if [[ "$TV_IP" != *:* ]]; then
  TV="${TV_IP}:5555"
else
  TV="$TV_IP"
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

PROJECTIVY_VERSION="4.74"
PROJECTIVY_URL="https://github.com/spocky/miproja1/releases/download/${PROJECTIVY_VERSION}/ProjectivyLauncher-${PROJECTIVY_VERSION}-c101-xda-release.apk"
PROJECTIVY_APK="/tmp/ProjectivyLauncher-${PROJECTIVY_VERSION}.apk"
PROJECTIVY_PKG="com.spocky.projengmenu"
PROJECTIVY_HOME="${PROJECTIVY_PKG}/com.spocky.projengmenu.ui.home.MainActivity"
PROJECTIVY_A11Y="${PROJECTIVY_PKG}/com.spocky.projengmenu.services.ProjectivyAccessibilityService"
TV_FOR_NAS_PKG="com.aleix.tvfornas"

echo "============================================================"
echo "  TCL Smart TV ($TV) 方案 A 纯净部署工具  [模式: $MODE]"
echo "============================================================"

echo "[1/3] 检查局域网连通性与 ADB 授权状态..."
ping -c 2 "${TV_IP%%:*}" >/dev/null
adb connect "$TV"
STATE="$(adb -s "$TV" get-state 2>/dev/null || true)"
if [[ "$STATE" != "device" ]]; then
  echo "❌ ADB 当前状态为 '$STATE'，请确认电视屏幕已点击允许调试后重试。"
  exit 1
fi
echo "✅ ADB 已连接并授权 ($TV)"

if [[ "$MODE" == "rollback" ]]; then
  echo "==> 正在将默认桌面切回原厂 TCL 灵控桌面 (com.tcl.cyberui)..."
  CURRENT_A11Y="$(adb -s "$TV" shell settings get secure enabled_accessibility_services | tr -d '\r')"
  if [[ -n "$CURRENT_A11Y" && "$CURRENT_A11Y" != "null" ]]; then
    CLEANED_A11Y="$(echo "$CURRENT_A11Y" | tr ':' '\n' | grep -v "^${PROJECTIVY_A11Y}$" | paste -sd ':' - || true)"
    if [[ -z "$CLEANED_A11Y" ]]; then
      adb -s "$TV" shell settings delete secure enabled_accessibility_services 2>/dev/null || true
    else
      adb -s "$TV" shell settings put secure enabled_accessibility_services "$CLEANED_A11Y" 2>/dev/null || true
    fi
  fi
  adb -s "$TV" shell cmd package set-home-activity com.tcl.cyberui/.MainActivity 2>/dev/null || true
  adb -s "$TV" shell am start -n com.tcl.cyberui/.MainActivity >/dev/null 2>&1 || true
  echo "✅ 已恢复原厂灵控桌面默认主页（如需卸载 Projectivy Launcher 可执行: adb -s $TV uninstall $PROJECTIVY_PKG）"
  exit 0
fi

echo ""
echo "[2/3] 方案 A：安装完整版 Projectivy Launcher v${PROJECTIVY_VERSION}（不改动任何原有软件，保留原厂灵控桌面）..."
if [[ ! -s "$PROJECTIVY_APK" ]]; then
  echo "  -> 正在从 GitHub 官方 Release 下载 ProjectivyLauncher-${PROJECTIVY_VERSION}..."
  curl -fL --retry 3 "$PROJECTIVY_URL" -o "$PROJECTIVY_APK"
fi
echo "  -> 正在安装 Projectivy Launcher 至电视..."
adb -s "$TV" install -r "$PROJECTIVY_APK"

# 解除 Android 14 侧载应用的受限无障碍开关限制，并在保留原有无障碍服务的前提下追加 Projectivy 服务
adb -s "$TV" shell cmd appops set "$PROJECTIVY_PKG" ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null || true
CURRENT_A11Y="$(adb -s "$TV" shell settings get secure enabled_accessibility_services | tr -d '\r')"
if [[ -z "$CURRENT_A11Y" || "$CURRENT_A11Y" == "null" ]]; then
  NEW_A11Y="$PROJECTIVY_A11Y"
elif [[ ":$CURRENT_A11Y:" != *":$PROJECTIVY_A11Y:"* ]]; then
  NEW_A11Y="${CURRENT_A11Y}:${PROJECTIVY_A11Y}"
else
  NEW_A11Y="$CURRENT_A11Y"
fi
adb -s "$TV" shell settings put secure enabled_accessibility_services "$NEW_A11Y" 2>/dev/null || true
adb -s "$TV" shell settings put secure accessibility_enabled 1 2>/dev/null || true
adb -s "$TV" shell cmd package set-home-activity "$PROJECTIVY_HOME" 2>/dev/null || true
echo "  ✅ Projectivy Launcher 已安装并完成无障碍主页键接管配置"

echo ""
echo "[3/3] 安装自研应用 tv_for_nas 并确认全部部署状态..."
TV_FOR_NAS_APK=""
if [[ -f "$REPO_ROOT/dist/tv_for_nas-armeabi-v7a-debug.apk" ]]; then
  TV_FOR_NAS_APK="$REPO_ROOT/dist/tv_for_nas-armeabi-v7a-debug.apk"
elif [[ -f "$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk" ]]; then
  TV_FOR_NAS_APK="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
else
  echo "  -> 本地未找到预置 APK，正在调用 Gradle 编译 armeabi-v7a 安装包..."
  (cd "$REPO_ROOT" && ./gradlew assembleDebug -PabiFilter=armeabi-v7a)
  TV_FOR_NAS_APK="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
fi

echo "  -> 正在安装 $(basename "$TV_FOR_NAS_APK") 至电视..."
adb -s "$TV" install -r "$TV_FOR_NAS_APK"

echo ""
echo "---------------- 部署安装确认检查 ----------------"
echo "• 已安装桌面候选列表 (HOME Candidates):"
adb -s "$TV" shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME | sed 's/^/    /'
echo "• Projectivy Launcher 包状态: $(adb -s "$TV" shell pm list packages "$PROJECTIVY_PKG" | tr -d '\r')"
echo "• tv_for_nas 包状态:          $(adb -s "$TV" shell pm list packages "$TV_FOR_NAS_PKG" | tr -d '\r')"
echo "--------------------------------------------------"

echo "  -> 唤醒 Projectivy Launcher 完成桌面初始化..."
adb -s "$TV" shell am start -n "$PROJECTIVY_HOME" >/dev/null 2>&1 || true
sleep 2

echo "  -> 启动 tv_for_nas..."
adb -s "$TV" shell am start -n "${TV_FOR_NAS_PKG}/.MainActivity"

echo ""
echo "============================================================"
echo "🎉 部署与安装确认完成！（未卸载或禁用任何原有软件与系统组件）"
echo "1. 若按遥控器主页(Home)键仍回灵控桌面，只需在 Projectivy Launcher"
echo "   左上角设置 -> 常规(General) -> 勾选「接管当前桌面(Override current launcher)」即可。"
echo "2. 随时切回原厂默认主页可执行: ./scripts/setup_tcl_tv.sh $TV_IP rollback"
echo "============================================================"
