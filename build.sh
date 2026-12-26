#!/usr/bin/env bash
# Builds and signs the module. See README.md for the tools it needs.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)

# Point TOOLS at a directory that contains:
#   jdk/                       Temurin JDK 21
#   bt/android-37.0/           Android build-tools 37.0.0
#   platform/android-37.0/     Android platform 37.0 (android.jar)
#   lib/api-102.0.0.aar        io.github.libxposed:api:102.0.0 (Maven Central)
tools=${TOOLS:-$here/.build-tools}
keys=${KEYSTORE_DIR:-$here/.keystore}

bt=$tools/bt/android-37.0
android=$tools/platform/android-37.0/android.jar
aar=$tools/lib/api-102.0.0.aar
for f in "$tools/jdk/bin/javac" "$bt/d8" "$android" "$aar"; do
    [ -e "$f" ] || { echo "missing: $f -- set TOOLS (see README.md)" >&2; exit 1; }
done
export JAVA_HOME=$tools/jdk PATH=$tools/jdk/bin:$bt:$PATH

version=$(sed -n 's/.*versionName="\([^"]*\)".*/\1/p' "$here/AndroidManifest.xml")
mkdir -p "$here/dist"
apk=$here/dist/all-screenshots-$version.apk
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT

unzip -qo "$aar" classes.jar -d "$out"
mkdir "$out/classes" "$out/dex"
javac -Xlint:all,-classfile,-options --release 21 -cp "$android:$out/classes.jar" \
    -d "$out/classes" $(find "$here/src" -name '*.java')
d8 --release --min-api 36 --lib "$android" --classpath "$out/classes.jar" \
    --output "$out/dex" $(find "$out/classes" -name '*.class')
aapt2 compile --dir "$here/res" -o "$out/res.zip"
aapt2 link -I "$android" --manifest "$here/AndroidManifest.xml" -o "$out/m.apk" "$out/res.zip"
(cd "$out/dex" && zip -q "$out/m.apk" classes.dex)
(cd "$here/resources" && zip -qr "$out/m.apk" META-INF)
zipalign -f 4 "$out/m.apk" "$out/aligned.apk"

# The key must stay the same, or Android refuses to update the installed module.
# Keep .keystore/ backed up somewhere safe; it is not in git.
if [ ! -f "$keys/module.p12" ]; then
    mkdir -p "$keys"; chmod 700 "$keys"
    (umask 077; head -c 24 /dev/urandom | base64 > "$keys/password")
    keytool -genkeypair -keystore "$keys/module.p12" -storetype PKCS12 \
        -storepass:file "$keys/password" -alias module -keyalg RSA -keysize 3072 \
        -validity 10000 -dname "CN=All Screenshots"
fi
apksigner sign --ks "$keys/module.p12" --ks-pass "file:$keys/password" \
    --out "$apk" "$out/aligned.apk"
rm -f "$apk.idsig"
apksigner verify "$apk"
sha256sum "$apk"
