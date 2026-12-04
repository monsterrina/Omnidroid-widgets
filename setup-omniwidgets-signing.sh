#!/usr/bin/env bash
# Generate ONCE, locally/in the user's private Codespace. Never upload these files to Git.
set -euo pipefail
set +x
cd "$(git rev-parse --show-toplevel)"
command -v keytool >/dev/null || { echo 'Java JDK requis (keytool). Sous Codespaces : sudo apt-get update && sudo apt-get install -y openjdk-17-jdk' >&2; exit 1; }
command -v openssl >/dev/null || { echo 'openssl est requis.' >&2; exit 1; }
backup=omniwidgets-signing-backup
exclude="$(git rev-parse --git-path info/exclude)"
mkdir -p "$(dirname "$exclude")"
touch "$exclude"
if ! grep -Fxq "/$backup/" "$exclude"; then printf '\n/%s/\n' "$backup" >> "$exclude"; fi
if [[ -n "$(git ls-files -- "$backup")" ]]; then
  echo 'Le dossier de signature est déjà suivi par Git. Arrêt pour éviter une fuite de clé.' >&2
  exit 1
fi
umask 077
mkdir -p "$backup"
chmod 700 "$backup"
if ! git check-ignore -q "$backup/debug.keystore"; then
  echo 'Le fichier de clé ne serait pas ignoré par Git. Arrêt.' >&2
  exit 1
fi
if [[ -e "$backup/debug.keystore" || -e "$backup/password.txt" ]]; then
  if [[ ! -s "$backup/debug.keystore" || ! -s "$backup/password.txt" ]]; then
    echo 'Sauvegarde de clé incomplète. Ne la supprime pas ni ne la remplace si elle a déjà signé des APK.' >&2
    exit 1
  fi
  echo 'Clé existante conservée : aucune nouvelle signature générée.'
else
  printf '%s' "$(openssl rand -hex 24)" > "$backup/password.txt"
  export OMNIDROID_DEBUG_STORE_PASSWORD="$(cat "$backup/password.txt")"
  keytool -genkeypair -noprompt -storetype JKS \
    -keystore "$backup/debug.keystore" -alias androiddebugkey \
    -storepass:env OMNIDROID_DEBUG_STORE_PASSWORD \
    -keypass:env OMNIDROID_DEBUG_STORE_PASSWORD \
    -keyalg RSA -keysize 2048 -sigalg SHA256withRSA -validity 10000 \
    -dname 'CN=OmniWidgets, O=Personal Android build, C=FR'
fi
export OMNIDROID_DEBUG_STORE_PASSWORD="$(cat "$backup/password.txt")"
keytool -list -keystore "$backup/debug.keystore" -alias androiddebugkey -storepass:env OMNIDROID_DEBUG_STORE_PASSWORD >/dev/null
base64 -w0 "$backup/debug.keystore" > "$backup/keystore-base64.txt"
chmod 600 "$backup/"{debug.keystore,password.txt,keystore-base64.txt}
unset OMNIDROID_DEBUG_STORE_PASSWORD
echo 'Clé prête. Le dossier omniwidgets-signing-backup est ignoré par Git.'
echo 'Sauvegarde debug.keystore et password.txt sur ton ordinateur dans un emplacement privé.'
echo 'Dans GitHub > Settings > Secrets and variables > Actions, crée les secrets :'
echo '  OMNIWIDGETS_KEYSTORE_B64       ← contenu de keystore-base64.txt'
echo '  OMNIWIDGETS_KEYSTORE_PASSWORD  ← contenu de password.txt'
echo 'Si ces secrets existent déjà, ne les remplace pas sans avoir identifié la clé utilisée.'
