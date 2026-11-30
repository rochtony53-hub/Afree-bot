# AfreeBot

Application Android qui ouvre **AFree**, appuie sur **J'aime** et fait **défiler** les vidéos Shorts
en boucle. Aucun login : il suffit d'activer la tâche. Rien n'est envoyé hors du téléphone.

## Utilisation

1. Installez l'APK (artefact `afreebot-debug` de GitHub Actions).
2. Ouvrez AfreeBot → **Activer l'accessibilité** → choisissez *AfreeBot* → activez.
   - Android 13+ : si l'option est grisée, *Infos de l'app* → ⋮ → **Autoriser les paramètres restreints**.
3. **Choisir l'application AFree** (détectée automatiquement si elle s'appelle « AFree »).
4. **Autoriser l'arrière-plan (batterie)**. Sur Xiaomi/MIUI, activez aussi « Démarrage automatique ».
5. Appuyez sur **ACTIVER LA TÂCHE** : AFree s'ouvre et la boucle démarre.
   Un bouton rouge ■ flottant permet d'arrêter sans quitter AFree (déplaçable). L'écran reste allumé pendant la tâche.
6. **DÉSACTIVER LA TÂCHE** (ou le bouton ■) arrête tout.

La tâche ne fait rien tant qu'AFree n'est pas au premier plan : si vous quittez AFree, elle se met en pause.

## Boucle

`[appuis sur l'onglet Shorts au départ] → J'aime → attente aléatoire → défilement → ...`

Réglages : attente min/max, probabilité de j'aime, limite par session, pause longue toutes les N vidéos,
position du bouton ❤ (en %), identifiant du bouton (facultatif).

## Calibrer le bouton ❤ (si le j'aime ne marche pas du premier coup)

1. Ouvrez une vidéo Shorts dans AFree.
2. Dans AfreeBot : **Dump de l'écran (dans 6 s)**, puis retournez sur l'écran Shorts d'AFree.
3. Le dump est copié ; **Partager le dernier dump** l'envoie où vous voulez. On y lit l'identifiant et
   la description du bouton ❤ : renseignez-les, ou corrigez les % X/Y.

Position par défaut : X 91,4 % · Y 46,9 % (mesurée sur un écran 1080×2400).

## Design et icône

Thème neon (cyan / rose / violet) assorti à l'icône : un petit robot neon adorable avec un cœur sur la poitrine.
Les sources sont dans `branding/` (`icon.svg`, `robot.svg`, aperçu `icon-512.png`). L'icône est fournie en
adaptative (Android 8+), ronde, et monochrome (icônes thématiques Android 13+).

## Sécurités de la boucle

- Un bouton déjà actif (case cochée) n'est jamais re-touché : pas de « dé-aimer ».
- Si le bouton ❤ est dans un grand conteneur cliquable (la vidéo), on tape au centre du bouton
  au lieu de cliquer le conteneur (ce qui mettrait la vidéo en pause).
- Si l'onglet Shorts disparaît après un appui, la boucle continue tout de suite.
- **Détection par la couleur du cœur** (Android 11+) : avant chaque j'aime, une petite capture d'écran vérifie si le
  cœur est orange (déjà aimé) ou vide. Orange → on ne touche pas ; vide → on aime. Rien n'est enregistré : seule la part
  de pixels orange est calculée. Si la capture est indisponible, le bot se rabat sur le texte et la mémoire des vidéos.
  Après une mise à jour, désactivez puis réactivez l'accessibilité pour que la permission de capture soit prise en compte.
- Anti-doublons : chaque vidéo aimée est mémorisée (pseudo + légende, 400 dernières). Si elle revient dans le fil,
  le bot ne la touche pas (un 2e appui retirerait le j'aime). Case « anti-doublons » et bouton « Oublier » dans Réglages.
- Si AFree affiche « Unable to like the video », le message est fermé (OK) et le compteur est corrigé.
- Si un profil d'utilisateur s'ouvre par erreur, le bot revient en arrière (retour système, puis flèche de retour).
- Le texte « love/like/heart » d'une légende n'est jamais pris pour le bouton ❤ (seule la colonne de droite compte).
- Le défilement démarre à droite de la légende pour ne jamais toucher le pseudo/avatar.
- Arrêt automatique après 5 gestes refusés ou 8 erreurs internes consécutives.

## Build et signature

- Push sur `main` → GitHub Actions construit `AfreeBot.apk`.
- Signature stable (mises à jour sans désinstaller) : lancez **une fois** `bash setup-signing.sh` dans Termux.
  Il crée la clé, enregistre les secrets `AFREEBOT_KEYSTORE_BASE64` et `AFREEBOT_KS_PASS`, et sauvegarde la clé
  dans `Download/`. **Conservez cette sauvegarde** : sans elle, impossible de mettre l'APK à jour.

## Avertissement

AFree peut détecter l'automatisation et restreindre un compte. Utilisation sous votre responsabilité.
