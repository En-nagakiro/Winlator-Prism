#!/usr/bin/env bash
# Restore the Winlator Prism (com.winlator.prism) release signing keystore in GitHub Actions.
# Store PRISM_KEYSTORE_B64 and PRISM_STORE_PASSWORD as repository secrets; never commit keystores.
set -euo pipefail

sign_dir="${RUNNER_TEMP:?}/prism-signing"
mkdir -p "$sign_dir"

: "${PRISM_KEYSTORE_B64:?Configure PRISM_KEYSTORE_B64 secret with base64-encoded PKCS12 keystore}"
: "${PRISM_STORE_PASSWORD:?Configure PRISM_STORE_PASSWORD secret with keystore password}"
key_alias="${PRISM_KEY_ALIAS:-prism}"

echo "::add-mask::$PRISM_STORE_PASSWORD"
printf '%s' "$PRISM_KEYSTORE_B64" | base64 -d > "$sign_dir/winlator-prism-release.jks"
chmod 600 "$sign_dir/winlator-prism-release.jks"

keytool -J-Duser.language=en -J-Duser.country=US -J-Dfile.encoding=UTF-8 \
    -list -storetype PKCS12 \
    -keystore "$sign_dir/winlator-prism-release.jks" \
    -storepass "$PRISM_STORE_PASSWORD" \
    -alias "$key_alias" >/dev/null

{
    echo "PRISM_KEYSTORE_PATH=$sign_dir/winlator-prism-release.jks"
    echo "PRISM_STORE_PASSWORD=$PRISM_STORE_PASSWORD"
    echo "PRISM_KEY_ALIAS=$key_alias"
} >> "${GITHUB_ENV:?}"
