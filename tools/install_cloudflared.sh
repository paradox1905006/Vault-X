#!/bin/sh
# Usage: tools/install_cloudflared.sh /path/to/cloudflared-binary
# Copies an ARM64 cloudflared binary into the app as libcloudflared.so
# so Android extracts it to nativeLibraryDir where it can be executed.
set -e
SRC="$1"
[ -f "$SRC" ] || { echo "Usage: $0 /path/to/cloudflared"; exit 1; }
DST="$(dirname "$0")/../app/src/main/jniLibs/arm64-v8a/libcloudflared.so"
mkdir -p "$(dirname "$DST")"
cp "$SRC" "$DST"
chmod 755 "$DST"
echo "Installed -> $DST  (rebuild the app)"
