#!/bin/sh
# Signs an APK with the private release key, as the successor of the public debug key: sign.sh KEY.p12 IN.apk OUT.apk
set -eu
cd "$(dirname "$0")"
sdk="${ANDROID_HOME:?}"
"$sdk/build-tools/36.0.0/apksigner" sign \
  --ks app/debug.keystore --ks-key-alias androiddebugkey --ks-pass pass:android \
  --next-signer --ks "$1" --ks-key-alias kuroiru --ks-pass pass:kuroiru \
  --lineage app/signing-lineage.bin --rotation-min-sdk-version 28 --out "$3" "$2"
"$sdk/build-tools/36.0.0/apksigner" verify --min-sdk-version 28 --print-certs "$3" | grep -q 71709e1bd1bbba3aa501ae0650ec140f93e03f22b4f251c0e8ddf577ccf6c67f
