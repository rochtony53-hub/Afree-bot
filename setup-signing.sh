#!/data/data/com.termux/files/usr/bin/bash
# Cree la cle de signature d AfreeBot et l enregistre dans les secrets GitHub.
# A lancer UNE SEULE FOIS, depuis le dossier du projet, dans Termux.
set -euo pipefail
cd "$(dirname "$0")"

REPO="rochtony53-hub/Afree-bot"

command -v gh >/dev/null || { echo "gh introuvable : pkg install gh"; exit 1; }
command -v keytool >/dev/null || pkg install -y openjdk-21

WHO=$(gh api user --jq .login 2>/dev/null || true)
if [ "$WHO" != "rochtony53-hub" ]; then
  echo "Le compte gh actif est \"$WHO\". Lancez : gh auth switch -u rochtony53-hub"
  exit 1
fi

if [ -f app/afreebot.keystore ]; then
  echo "app/afreebot.keystore existe déjà : je ne l écrase pas."
  echo "Supprimez-le d abord si vous voulez vraiment en créer un nouveau."
  exit 1
fi

PASS=$(head -c 24 /dev/urandom | base64 | tr -d '=+/\n')
[ "${#PASS}" -ge 16 ] || { echo "Génération du mot de passe échouée"; exit 1; }

keytool -genkeypair -storetype PKCS12 -keystore app/afreebot.keystore \
  -alias afreebot -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=AfreeBot, O=AfreeBot, C=MG"

SIZE=$(stat -c%s app/afreebot.keystore)
[ "$SIZE" -gt 1000 ] || { echo "Keystore invalide ($SIZE octets)"; exit 1; }

base64 -w0 app/afreebot.keystore | gh secret set AFREEBOT_KEYSTORE_BASE64 --repo "$REPO"
printf "%s" "$PASS" | gh secret set AFREEBOT_KS_PASS --repo "$REPO"

# Sauvegarde (indispensable : sans elle, impossible de mettre l APK à jour)
DEST="$HOME/storage/shared/Download"
if [ -d "$DEST" ]; then
  cp app/afreebot.keystore "$DEST/afreebot.keystore"
  printf "alias: afreebot\nmot de passe: %s\n" "$PASS" > "$DEST/afreebot-keystore-motdepasse.txt"
  echo "Sauvegarde copiée dans Download/ (afreebot.keystore + mot de passe)."
  echo "Mettez ces 2 fichiers en lieu sûr (Drive, Telegram Messages enregistrés), puis supprimez-les de Download."
else
  echo "Dossier Download introuvable : lancez termux-setup-storage puis copiez app/afreebot.keystore à la main."
  echo "Mot de passe (à noter) : $PASS"
fi
echo "Terminé : secrets AFREEBOT_KEYSTORE_BASE64 et AFREEBOT_KS_PASS enregistrés dans $REPO."
