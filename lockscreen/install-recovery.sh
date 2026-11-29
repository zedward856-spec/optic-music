#!/usr/bin/env bash
# Phone in recovery with adb on (crDroid recovery: Advanced > Enable ADB): copies every KG_* overlay into
# /system/product/overlay (all mutable, installed off), then reboots. Afterwards switch them with
#   adb shell cmd overlay enable|disable com.zedward.kg.<name>
set -euo pipefail
cd "$(dirname "$0")"
adb wait-for-recovery
adb shell 'rm -rf /tmp/kg; mkdir -p /tmp/kg'
adb push out/KG_*.apk recovery-install.sh 52-keyguard-clean.sh /tmp/kg/ >/dev/null
adb shell 'sh /tmp/kg/recovery-install.sh install'
adb reboot
