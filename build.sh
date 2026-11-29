#!/usr/bin/env bash
# Optic Music: by-hand build (no gradle). ./build.sh [install]
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
BT="$HOME/.local/opt/android-14"
PLAT="$HOME/.local/opt/android-35/android.jar"
JDK="$HOME/.local/opt/jdk"
ADB="$HOME/.local/opt/platform-tools/adb"
export PATH="$JDK/bin:$PATH"
VC=${VC:-58}; VN=${VN:-2.8.5}
DEBUG=${DEBUG:-0}            # DEBUG=1: debuggable build with the adb test hooks enabled

cd "$ROOT"
[ -f res/drawable-nodpi/ic_fg.png ] || python3 tools/make_icon.py
rm -rf build; mkdir -p build/gen build/classes build/dex
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$PLAT" --manifest AndroidManifest.xml --java build/gen -A assets \
  --min-sdk-version 29 --target-sdk-version 34 --version-code "$VC" --version-name "$VN" \
  $([ "$DEBUG" = 1 ] && echo --debug-mode) build/res.zip
find src build/gen -name '*.java' > build/sources.txt
javac --release 8 -Xlint:-options -nowarn -d build/classes -classpath "$PLAT" @build/sources.txt
"$BT/d8" --release --min-api 29 --lib "$PLAT" --output build/dex $(find build/classes -name '*.class')
cp build/base.apk build/app-unsigned.apk
"$JDK/bin/jar" --update --file build/app-unsigned.apk -C build/dex classes.dex
"$BT/zipalign" -f -p 4 build/app-unsigned.apk build/app-aligned.apk
if [ ! -f debug.keystore ]; then
  echo "No debug.keystore here: making a new one. (An app already installed with a different key must be uninstalled first.)"
  "$JDK/bin/keytool" -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Optic Music Debug,O=zedward,C=US" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --out build/optic-music.apk build/app-aligned.apk
echo "BUILT: $ROOT/build/optic-music.apk"
if [ "${1:-}" = install ]; then
  "$ADB" -s "${SERIAL:-6afe8752}" install -r build/optic-music.apk
  "$ADB" -s "${SERIAL:-6afe8752}" shell 'pm grant com.zedward.music android.permission.READ_MEDIA_AUDIO; pm grant com.zedward.music android.permission.POST_NOTIFICATIONS'
fi
