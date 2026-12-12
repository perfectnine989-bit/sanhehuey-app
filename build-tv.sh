#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if [[ -z "${SANHEHUEY_TV_SECRET:-}" ]]; then
  read -rsp 'TV server provisioning secret: ' SANHEHUEY_TV_SECRET
  echo
  export SANHEHUEY_TV_SECRET
fi
[[ -n "$SANHEHUEY_TV_SECRET" ]] || { echo 'Missing TV server secret'; exit 1; }
command -v gradle >/dev/null || { echo 'Gradle 8.11.1 required'; exit 1; }
[[ -n "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" ]] || { echo 'Android SDK required (platform 36)'; exit 1; }
mkdir -p app/libs out
if [[ ! -s app/libs/libv2ray.aar ]]; then
  curl -fL --retry 3 -o app/libs/libv2ray.aar https://github.com/2dust/AndroidLibXrayLite/releases/latest/download/libv2ray.aar
fi
gradle --no-daemon assembleDebug
cp app/build/outputs/apk/debug/app-debug.apk out/sanhehuey-tv.apk
chmod 600 out/sanhehuey-tv.apk
echo 'Private APK: out/sanhehuey-tv.apk. Do not publish it.'
