#!/usr/bin/env bash
# Builds the lock-screen SystemUI overlays (KG_media*) on Linux into out/, next to the older KG_* ones (old/).
# The slim card (mediacompact) maps SystemUI's ids/attrs explicitly (android:resourcesMap, xml/overlays.xml):
# only then are the overlay's references to them rewritten to SystemUI's at runtime. (Raw SystemUI ids, or
# names without the map, are read as the overlay's own and SystemUI crashes.)
set -euo pipefail
cd "$(dirname "$0")"
export PATH="$HOME/.local/opt/jdk/bin:$PATH"
T=$HOME/.local/opt/android-14; AND=$HOME/.local/opt/android-35/android.jar
KS=$HOME/.android/debug.keystore
rm -rf out build && mkdir -p out build
for d in overlays/*/; do k=$(basename $d); w=build/$k; mkdir -p $w
  "$T/aapt2" compile --dir $d/res -o $w/res.zip
  # min sdk 29, or aapt2 moves newer android: attributes out of res/xml into -vNN copies
  "$T/aapt2" link -o $w/u.apk -I "$AND" --manifest $d/AndroidManifest.xml $w/res.zip --no-resource-deduping \
    --min-sdk-version 29 --target-sdk-version 35
  "$T/zipalign" -f 4 $w/u.apk $w/a.apk
  "$T/apksigner" sign --ks "$KS" --ks-pass pass:android --out out/KG_$k.apk $w/a.apk
  rm -f out/KG_$k.apk.idsig; echo built out/KG_$k.apk
done
cp old/KG_*.apk out/
