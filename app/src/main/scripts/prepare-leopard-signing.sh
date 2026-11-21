#!/usr/bin/env bash
# Restore the Winlator Leopard (com.winlator.leopard) release signing keystore in GitHub Actions.
# Store LEOPARD_KEYSTORE_B64 and LEOPARD_STORE_PASSWORD as repository secrets; never commit keystores.
set -euo pipefail

sign_dir="${RUNNER_TEMP:?}/leopard-signing"
mkdir -p "$sign_dir"

: "${LEOPARD_KEYSTORE_B64:?Configure LEOPARD_KEYSTORE_B64 secret with base64-encoded PKCS12 keystore}"
: "${LEOPARD_STORE_PASSWORD:?Configure LEOPARD_STORE_PASSWORD secret with keystore password}"
key_alias="${LEOPARD_KEY_ALIAS:-leopard}"

echo "::add-mask::$LEOPARD_STORE_PASSWORD"
printf '%s' "$LEOPARD_KEYSTORE_B64" | base64 -d > "$sign_dir/winlator-leopard-release.jks"
chmod 600 "$sign_dir/winlator-leopard-release.jks"

keytool -J-Duser.language=en -J-Duser.country=US -J-Dfile.encoding=UTF-8 \
    -list -storetype PKCS12 \
    -keystore "$sign_dir/winlator-leopard-release.jks" \
    -storepass "$LEOPARD_STORE_PASSWORD" \
    -alias "$key_alias" >/dev/null

{
    echo "LEOPARD_KEYSTORE_PATH=$sign_dir/winlator-leopard-release.jks"
    echo "LEOPARD_STORE_PASSWORD=$LEOPARD_STORE_PASSWORD"
    echo "LEOPARD_KEY_ALIAS=$key_alias"
} >> "${GITHUB_ENV:?}"
