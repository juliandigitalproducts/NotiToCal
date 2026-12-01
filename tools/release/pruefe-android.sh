#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Julian Digital Products
#
# Checks the Android release files before they are published (CI and local test builds):
#   tools/release/pruefe-android.sh apk <dir> <version> <versionCode-base> <cert-sha256>
#   tools/release/pruefe-android.sh aab <file> <version> <versionCode-base> <cert-sha256>
# apk: exactly NotiToCal-Android-arm64-v8a-<version>.apk and NotiToCal-Android-armeabi-v7a-<version>.apk, both signed
#      with the expected certificate (apksigner), versionName = <version>, versionCode = base*10+2 (arm64-v8a) /
#      base*10+1 (armeabi-v7a), native code only for that ABI.
# aab: signed with the expected certificate (keytool), versionCode = base*10+3 and versionName = <version> (aapt2 on
#      the base module's proto manifest), native code exactly arm64-v8a + armeabi-v7a (no x86/x86_64).
# Needs ANDROID_HOME (or ANDROID_SDK_ROOT) with build-tools. Prints no secrets (only public certificate digests).
set -euo pipefail

die() { echo "::error::$*" >&2; exit 1; }
[ $# -eq 5 ] || die "Aufruf: pruefe-android.sh apk|aab <dir|file> <version> <versionCode-base> <cert-sha256>"
MODE=$1 ZIEL=$2 VERSION=$3 BASE=$4 CERT=$(printf '%s' "$5" | tr -d ': ' | tr '[:upper:]' '[:lower:]')
[[ "$BASE" =~ ^[0-9]+$ ]] || die "versionCode-base '$BASE' is not a number"
[[ "$CERT" =~ ^[0-9a-f]{64}$ ]] || die "certificate digest is not SHA-256 hex"

SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
[ -n "$SDK" ] && [ -d "$SDK/build-tools" ] || die "ANDROID_HOME/build-tools not found"
BT=$(ls -d "$SDK"/build-tools/*/ | sort -V | tail -1)
APKSIGNER="${BT}apksigner"
AAPT2="${BT}aapt2"
[ -x "$APKSIGNER" ] && [ -x "$AAPT2" ] || die "apksigner/aapt2 missing in $BT"

case "$MODE" in
  apk)
    [ -d "$ZIEL" ] || die "folder missing: $ZIEL"
    expected="NotiToCal-Android-arm64-v8a-${VERSION}.apk NotiToCal-Android-armeabi-v7a-${VERSION}.apk"
    found=$(cd "$ZIEL" && ls -1 *.apk 2>/dev/null | sort | tr '\n' ' ' | sed 's/ $//')
    [ "$found" = "$(echo "$expected" | tr ' ' '\n' | sort | tr '\n' ' ' | sed 's/ $//')" ] \
      || die "APKs in $ZIEL: '$found', expected: '$expected'"
    for abi in arm64-v8a armeabi-v7a; do
      f="$ZIEL/NotiToCal-Android-${abi}-${VERSION}.apk"
      case "$abi" in arm64-v8a) code=$((BASE * 10 + 2)) ;; armeabi-v7a) code=$((BASE * 10 + 1)) ;; esac
      sig=$("$APKSIGNER" verify --print-certs "$f" 2>/dev/null) || die "$(basename "$f"): signature invalid"
      digests=$(printf '%s\n' "$sig" | sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' | sort -u)
      [ "$digests" = "$CERT" ] || die "$(basename "$f"): signed with $(echo $digests), expected $CERT"
      badging=$("$AAPT2" dump badging "$f")
      got_code=$(printf '%s\n' "$badging" | sed -n "s/^package: .* versionCode='\([0-9]*\)'.*/\1/p")
      got_name=$(printf '%s\n' "$badging" | sed -n "s/^package: .* versionName='\([^']*\)'.*/\1/p")
      native=$(printf '%s\n' "$badging" | sed -n "s/^native-code: //p" | tr -d "'")
      [ "$got_code" = "$code" ] || die "$(basename "$f"): versionCode $got_code, expected $code"
      [ "$got_name" = "$VERSION" ] || die "$(basename "$f"): versionName $got_name, expected $VERSION"
      [ "$native" = "$abi" ] || die "$(basename "$f"): native code '$native', expected '$abi'"
      echo "OK $(basename "$f"): versionCode $got_code, versionName $got_name, native $native, cert ${CERT:0:8}…${CERT: -6}"
    done
    ;;
  aab)
    [ -s "$ZIEL" ] || die "file missing: $ZIEL"
    [ "$(basename "$ZIEL")" = "NotiToCal-PlayStore-${VERSION}.aab" ] || die "AAB name $(basename "$ZIEL"), expected NotiToCal-PlayStore-${VERSION}.aab"
    jarsigner -verify "$ZIEL" >/dev/null 2>&1 || die "$(basename "$ZIEL"): jar signature invalid"
    digest=$(keytool -printcert -jarfile "$ZIEL" 2>/dev/null | sed -n 's/^[[:space:]]*SHA256: //p' | head -1 | tr -d ': ' | tr '[:upper:]' '[:lower:]')
    [ "$digest" = "$CERT" ] || die "$(basename "$ZIEL"): signed with ${digest:-?}, expected $CERT"
    if unzip -l "$ZIEL" | grep -qE ' base/lib/(x86|x86_64)/'; then die "$(basename "$ZIEL") contains x86/x86_64 libraries"; fi
    abis=$(unzip -l "$ZIEL" | sed -n 's|.* base/lib/\([^/]*\)/.*|\1|p' | sort -u | tr '\n' ' ' | sed 's/ $//')
    [ "$abis" = "arm64-v8a armeabi-v7a" ] || die "$(basename "$ZIEL"): ABIs '$abis', expected 'arm64-v8a armeabi-v7a'"
    code=$((BASE * 10 + 3))
    # aapt2 cannot open an .aab directly ("could not identify format of APK"). The base module's manifest and
    # resources.pb, put at the root of a zip, form a proto-format APK that aapt2 can dump.
    probe=$(mktemp -d)
    trap 'rm -rf "$probe"' EXIT
    python3 - "$ZIEL" "$probe/base-proto.apk" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as aab, zipfile.ZipFile(sys.argv[2], "w") as out:
    out.writestr("AndroidManifest.xml", aab.read("base/manifest/AndroidManifest.xml"))
    out.writestr("resources.pb", aab.read("base/resources.pb"))
PY
    if xml=$("$AAPT2" dump xmltree --file AndroidManifest.xml "$probe/base-proto.apk" 2>/dev/null); then
      got_code=$(printf '%s\n' "$xml" | sed -n 's/.*android:versionCode([^)]*)=\([0-9]*\).*/\1/p' | head -1)
      got_name=$(printf '%s\n' "$xml" | sed -n 's/.*android:versionName([^)]*)="\([^"]*\)".*/\1/p' | head -1)
      [ "$got_code" = "$code" ] || die "$(basename "$ZIEL"): versionCode ${got_code:-?}, expected $code"
      [ "$got_name" = "$VERSION" ] || die "$(basename "$ZIEL"): versionName ${got_name:-?}, expected $VERSION"
    else
      die "$(basename "$ZIEL"): aapt2 cannot read the bundle manifest"
    fi
    echo "OK $(basename "$ZIEL"): versionCode $got_code, versionName $got_name, ABIs $abis, cert ${CERT:0:8}…${CERT: -6}"
    ;;
  *) die "unknown mode $MODE" ;;
esac
