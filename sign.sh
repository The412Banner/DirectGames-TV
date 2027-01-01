#!/bin/sh
# sign.sh IN.apk OUT.apk - gives a finished app its own key (DGTV_KEYSTORE, DGTV_KEYSTORE_PASSWORD).
set -e
apksigner sign --ks "$DGTV_KEYSTORE" --ks-type PKCS12 --ks-pass env:DGTV_KEYSTORE_PASSWORD --ks-key-alias directgames-tv --min-sdk-version 28 --v2-signing-enabled true --v3-signing-enabled true --out "$2" "$1"
# The older form (v2) as well: some boxes' own installers look for it.
apksigner verify --min-sdk-version 28 --print-certs "$2" | grep -q f739f438180316655c66f0c3de55d09eb5495d3792885c009daf97b87b5a4176
rm -f "$2.idsig"
