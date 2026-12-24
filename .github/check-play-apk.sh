#!/usr/bin/env bash
# Fails if a Play version APK has something Google Play restricts, or internet access,
# which its consent screen says it doesn't have.
# Usage: check-play-apk.sh <aapt2> <apk> <package>
set -uo pipefail
AAPT=$1 APK=$2 PKG=$3
stop() { echo "::error::$APK: $1"; exit 1; }
perms=$("$AAPT" dump permissions "$APK" | tr -d '\r') || stop "couldn't read the permissions"
echo "$perms"
grep -qx "package: $PKG" <<< "$perms" || stop "it isn't $PKG"
grep -E 'permission\.(INTERNET|QUERY_ALL_PACKAGES|REQUEST_INSTALL_PACKAGES)' <<< "$perms" \
  && stop "asks for a permission it must not have"
# The release build gives resource files short names: look up the service's settings.
file=$("$AAPT" dump resources "$APK" | tr -d '\r' | grep -A1 'xml/autotap_config$' | grep -oE 'res/[^ ]+\.xml')
[ -n "$file" ] || stop "couldn't find the service's settings"
service=$("$AAPT" dump xmltree --file "$file" "$APK") || stop "couldn't read the service's settings"
grep -q canRetrieveWindowContent <<< "$service" || stop "the service's settings look wrong"
grep isAccessibilityTool <<< "$service" && stop "calls itself an accessibility tool"
echo "$APK: fine"
