#!/usr/bin/env bash
# Check the installed Darts Scorer app without changing it or printing credentials.
set -eu
pkg=com.evang2.dartsscorer
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}
adb="$sdk/platform-tools/adb"
if [[ ! -x "$adb" ]]; then adb=$(command -v adb || true); fi
if [[ -z "$adb" ]]; then echo "Missing Android SDK platform-tools"; exit 1; fi
# Use a private temporary directory and remove the copied APK on exit.
umask 077
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
base=$("$adb" -d shell pm path "$pkg" | tr -d '\r' | sed -n 's/^package:\(.*\/base.apk\)$/\1/p' | head -1)
if [[ -z "$base" ]]; then echo "Connect the unlocked USB phone and allow debugging."; exit 1; fi
"$adb" -d pull "$base" "$tmp/check.apk" >/dev/null
signer=$(find "$sdk/build-tools" -type f -name apksigner | sort -V | tail -1)
if [[ -x "$signer" ]]; then
    actual=$("$signer" verify --print-certs "$tmp/check.apk" | awk '/Signer #1 certificate SHA-1 digest:/ {print toupper($NF)}')
    case "$actual" in
      43160372BFFAA1BCAD8AC7F2AD65B871420BFBA8) echo "Signature matches your release key";;
      CE56D80BA06AD8FCB05A155E630BCBDB7037D16C) echo "Installed app is debug-signed";;
      *) echo "Unexpected signing fingerprint: $actual";;
    esac
else echo "Signature check unavailable (apksigner missing)"; fi
# Compare the public ID locally. No token, account, client secret or full file is printed.
python3 - "$tmp/check.apk" <<'PY'
import os,sys,zipfile,re
from pathlib import Path
p=Path(os.environ.get("GRADLE_USER_HOME", Path.home()/".gradle"))/"gradle.properties"
ids=re.findall(r"^\s*DARTS_WEB_CLIENT_ID\s*=\s*(\S+)",p.read_text() if p.exists() else "",re.M)
pattern=rb"[0-9]+-[A-Za-z0-9_-]+\.apps\.googleusercontent\.com"
with zipfile.ZipFile(sys.argv[1]) as apk:
    values={v for f in apk.namelist() if re.fullmatch(r"classes\d*\.dex",f) for v in re.findall(pattern,apk.read(f))}
print("OAuth ID found in installed app:", bool(values))
if ids:
    print("Matches your Gradle client ID:", ids[-1].encode() in values)
else:
    print("User Gradle client ID not found")
if len(ids)>1: print("Duplicate client ID settings found")
PY
