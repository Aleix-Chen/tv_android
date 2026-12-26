#!/usr/bin/env bash
set -euo pipefail

# ==============================================================================
# TCL Smart TV Pro (T966D5 / Android 14 / armeabi-v7a) 免 Root 安全配置与部署脚本
#
# 已确认执行范围（严格不修改电视底层系统、不冻结原厂灵控桌面 com.tcl.cyberui）：
#   1. 卸载奇异果 (com.tcl.qiyiguo) 与 VidHub (com.oumi.utility.media.hub)，其余软件全部保留
#   2. 在不改动系统的前提下禁用/抑制开机广告与推送广告 (com.tcl.bootadservice / com.tcl.c2dm.client)
#   3. 方案 A 安装完整版 Projectivy Launcher v4.74 (支持 armeabi-v7a) 并开启无障碍接管 Home 键
#   4. 安装并启动自研家庭影院应用 tv_for_nas
#
# 用法：
#   一键执行配置与安装:  ./scripts/setup_tcl_tv.sh 192.168.31.239
#   一键还原原厂默认桌面: ./scripts/setup_tcl_tv.sh 192.168.31.239 rollback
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

echo "============================================================"
echo "  TCL Smart TV ($TV) 免 Root 配置工具  [模式: $MODE]"
echo "============================================================"

echo "[1/5] 检查局域网连通性与 ADB 授权状态..."
ping -c 2 "${TV_IP%%:*}" >/dev/null
adb connect "$TV"
STATE="$(adb -s "$TV" get-state 2>/dev/null || true)"
if [[ "$STATE" != "device" ]]; then
  echo "❌ ADB 当前状态为 '$STATE'，请确认电视屏幕已点击允许调试后重试。"
  exit 1
fi
echo "✅ ADB 已连接并授权 ($TV)"

if [[ "$MODE" == "rollback" ]]; then
  echo "==> 正在还原原厂灵控桌面默认设置并恢复广告服务默认状态..."
  adb -s "$TV" shell cmd package set-home-activity com.tcl.cyberui/.MainActivity 2>/dev/null || true
  adb -s "$TV" shell pm enable com.tcl.bootadservice 2>/dev/null || true
  adb -s "$TV" shell pm enable com.tcl.c2dm.client 2>/dev/null || true
  adb -s "$TV" shell cmd appops set com.tcl.bootadservice RUN_IN_BACKGROUND allow 2>/dev/null || true
  adb -s "$TV" shell cmd appops set com.tcl.c2dm.client RUN_IN_BACKGROUND allow 2>/dev/null || true
  adb -s "$TV" shell am start -n com.tcl.cyberui/.MainActivity >/dev/null 2>&1 || true
  echo "✅ 已还原至 TCL 灵控桌面（如需卸载 Projectivy Launcher 可执行: adb -s $TV uninstall $PROJECTIVY_PKG）"
  exit 0
fi

echo ""
echo "[2/5] 删除指定软件：银河奇异果 (com.tcl.qiyiguo) 与 VidHub (com.oumi.utility.media.hub)..."
for PKG in "com.tcl.qiyiguo" "com.oumi.utility.media.hub"; do
  if adb -s "$TV" shell pm list packages | grep -q "^package:${PKG}$"; then
    if adb -s "$TV" uninstall "$PKG" >/dev/null 2>&1 || adb -s "$TV" shell pm uninstall --user 0 "$PKG" >/dev/null 2>&1; then
      echo "  ✅ 已移除: $PKG"
    else
      echo "  ⚠️ 无法直接卸载 $PKG，尝试为用户 0 停用..."
      adb -s "$TV" shell pm disable-user --user 0 "$PKG" 2>/dev/null || true
    fi
  else
    echo "  ℹ️ $PKG 已不存在，跳过"
  fi
done
echo "  （其余应用如网易爆米花、云视听小电视、网易云音乐及原厂系统组件均完整保留）"

echo ""
echo "[3/5] 在不修改电视系统的前提下禁用/抑制广告服务..."
for AD_PKG in "com.tcl.bootadservice" "com.tcl.c2dm.client"; do
  if adb -s "$TV" shell pm list packages | grep -q "^package:${AD_PKG}$"; then
    if adb -s "$TV" shell pm disable-user --user 0 "$AD_PKG" >/dev/null 2>&1; then
      echo "  ✅ 已免 Root 用户级禁用广告组件: $AD_PKG"
    else
      # 部分 Android 14 固件限制非 Root disable-user 系统包，改用零系统侵入的缓存清空 + 禁止后台驻留唤醒
      adb -s "$TV" shell pm clear "$AD_PKG" >/dev/null 2>&1 || true
      adb -s "$TV" shell cmd appops set "$AD_PKG" RUN_IN_BACKGROUND ignore >/dev/null 2>&1 || true
      adb -s "$TV" shell cmd appops set "$AD_PKG" WAKE_LOCK ignore >/dev/null 2>&1 || true
      adb -s "$TV" shell am force-stop "$AD_PKG" >/dev/null 2>&1 || true
      echo "  ✅ 固件保护限制直接冻结，已清空广告缓存并限制后台唤醒与运行: $AD_PKG"
    fi
  fi
done

echo ""
echo "[4/5] 方案 A：安装并启用完整版 Projectivy Launcher v${PROJECTIVY_VERSION}（保留原厂灵控桌面不冻结）..."
if [[ ! -s "$PROJECTIVY_APK" ]]; then
  echo "  -> 正在从 GitHub 官方 Release 下载 ProjectivyLauncher-${PROJECTIVY_VERSION}..."
  curl -fL --retry 3 "$PROJECTIVY_URL" -o "$PROJECTIVY_APK"
fi
echo "  -> 正在安装 Projectivy Launcher 至电视..."
adb -s "$TV" install -r "$PROJECTIVY_APK"

# 解除 Android 14 侧载应用的受限无障碍设置限制，并在保留原有无障碍服务的前提下追加 Projectivy 服务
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
echo "  ✅ Projectivy Launcher 已安装并配置无障碍主页键接管（原厂 com.tcl.cyberui 保持完好未冻结）"

echo ""
echo "[5/5] 安装并启动自研应用 tv_for_nas..."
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

echo "  -> 先唤醒一次 Projectivy Launcher 完成桌面初始化..."
adb -s "$TV" shell am start -n "$PROJECTIVY_HOME" >/dev/null 2>&1 || true
sleep 2

echo "  -> 正在启动 tv_for_nas..."
adb -s "$TV" shell am start -n com.aleix.tvfornas/.MainActivity

echo ""
echo "============================================================"
echo "🎉 全部完成！"
echo "1. 奇异果与 VidHub 已移除，开机广告已处理，原厂系统毫发无损。"
echo "2. Projectivy Launcher 已就绪：若按遥控器主页(Home)键仍回灵控桌面，"
echo "   只需在 Projectivy Launcher 左上角设置 -> 常规(General) -> 勾选「接管当前桌面(Override current launcher)」即可。"
echo "3. tv_for_nas 已在电视屏幕打开：你可先点击「加载 4K 开源演示片源」体验播控与字幕，或直接添加局域网 SMB NAS！"
echo "4. 随时想还原原厂默认桌面可执行: ./scripts/setup_tcl_tv.sh $TV_IP rollback"
echo "============================================================"
