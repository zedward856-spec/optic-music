#!/sbin/sh
#
# ADDOND_VERSION=2
#
# Keeps the lock screen cleanup overlays across crDroid updates. (The blur lines in build.prop are NOT kept.)
. /tmp/backuptool.functions
list_files() {
cat <<LIST
product/overlay/KG_clock/KG_clock.apk
product/overlay/KG_date/KG_date.apk
product/overlay/KG_face/KG_face.apk
product/overlay/KG_lock/KG_lock.apk
product/overlay/KG_text/KG_text.apk
product/overlay/KG_mediacompact/KG_mediacompact.apk
product/overlay/KG_medialow/KG_medialow.apk
product/overlay/KG_medialower/KG_medialower.apk
product/overlay/KG_medialowest/KG_medialowest.apk
addon.d/52-keyguard-clean.sh
LIST
}
case "$1" in
  backup) list_files | while read FILE DUMMY; do backup_file $S/"$FILE"; done ;;
  restore) list_files | while read FILE REPLACEMENT; do R=""; [ -n "$REPLACEMENT" ] && R="$S/$REPLACEMENT"; [ -f "$C/$S/$FILE" ] && restore_file $S/"$FILE" "$R"; done ;;
  pre-backup|post-backup|pre-restore|post-restore) ;;
esac
