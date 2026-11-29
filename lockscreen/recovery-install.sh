#!/sbin/sh
# Run from the crDroid recovery adb shell (files pushed to /tmp first):
#   sh /tmp/kg/recovery-install.sh install|uninstall
# Adds plain files only (no root, no su). Overlays install DISABLED; toggle them from adb with cmd overlay.
set -e
MODE=${1:-install}
SRC=/tmp/kg
BLK=$(readlink -f /dev/block/bootdevice/by-name/system)
MNT=/mnt/kgsys; mkdir -p $MNT
blockdev --setrw "$BLK" 2>/dev/null || true
mount -t ext4 -o rw "$BLK" $MNT
S=$MNT/system; [ -f $S/build.prop ] || { echo "no build.prop"; umount $MNT; exit 1; }
A=$S/addon.d/52-keyguard-clean.sh
BEGIN="# >>> keyguard-clean blur"; END="# <<< keyguard-clean blur"

# always strip a previous blur block first (idempotent)
sed -i "/^$BEGIN/,/^$END/d" $S/build.prop

if [ "$MODE" = uninstall ]; then
  rm -rf $S/product/overlay/KG_* "$A"
  echo removed
else
  for f in $SRC/KG_*.apk; do
    n=$(basename $f .apk); d=$S/product/overlay/$n
    mkdir -p $d; cp -f $f $d/$n.apk
    chown 0:0 $d $d/$n.apk; chmod 755 $d; chmod 644 $d/$n.apk; chcon u:object_r:system_file:s0 $d $d/$n.apk
  done
  printf '%s\nro.surface_flinger.supports_background_blur=1\nro.sf.blurs_are_expensive=1\n%s\n' "$BEGIN" "$END" >> $S/build.prop
  cp -f $SRC/52-keyguard-clean.sh "$A"; chown 0:0 "$A"; chmod 755 "$A"; chcon u:object_r:system_file:s0 "$A"
  ls -lZ $S/product/overlay | grep KG_; tail -4 $S/build.prop; echo installed
fi
sync; umount $MNT
