# AfreeBot

Application Android qui ouvre **AFree**, appuie sur **J'aime** et fait **défiler** les vidéos Shorts
en boucle. Aucun login : il suffit d'activer la tâche. Rien n'est envoyé hors du téléphone.

## Utilisation

1. Installez l'APK (artefact `afreebot-debug` de GitHub Actions).
2. **Licence** : collez le jeton reçu de l'administrateur puis **Activer le jeton** (voir « Licence » plus bas).
3. Ouvrez AfreeBot → **Activer l'accessibilité** → choisissez *AfreeBot* → activez.
   - Android 13+ : si l'option est grisée, *Infos de l'app* → ⋮ → **Autoriser les paramètres restreints**.
4. **Choisir l'application AFree** (détectée automatiquement si elle s'appelle « AFree »).
5. **Autoriser l'arrière-plan (batterie)**. Sur Xiaomi/MIUI, activez aussi « Démarrage automatique ».
6. Appuyez sur **ACTIVER LA TÂCHE** : AFree s'ouvre et la boucle démarre.
   Un bouton rouge ■ flottant permet d'arrêter sans quitter AFree (déplaçable). L'écran reste allumé pendant la tâche.
7. **DÉSACTIVER LA TÂCHE** (ou le bouton ■) arrête tout.

La tâche ne fait rien tant qu'AFree n'est pas au premier plan : si vous quittez AFree, elle se met en pause.

## Boucle

`[appuis sur l'onglet Shorts au départ] → J'aime → attente aléatoire → défilement → ...`

Vitesse par défaut : **0,3 s** d'attente et mode rapide activé (réglable).

**Fil qui tourne en boucle** : quand peu de nouvelles vidéos arrivent, le bot voit que les vidéos sont déjà aimées.
Après **10 vidéos déjà aimées d'affilée** (réglable, 0 = jamais), il appuie sur le bouton d'**actualisation** tout en haut
de l'écran (↻), attend le rechargement, puis reprend. Si l'actualisation ne ramène aucune nouvelle vidéo, l'attente
s'allonge (2,5 s → 8 s → 20 s) pour ne pas marteler AFree.

Réglages : attente min/max, probabilité de j'aime, limite par session, pause longue toutes les N vidéos,
actualisation (seuil et position du bouton ↻), position du bouton ❤ (en %), identifiant du bouton (facultatif).

## Compatibilité avec tous les téléphones

Les téléphones n'affichent pas AFree de la même façon (barre de navigation, ratio d'écran, accessibilité). Le bot
s'adapte tout seul :

1. Il essaie plusieurs **méthodes d'appui** sur le ❤ : position calibrée, clic d'accessibilité, appui au centre du
   bouton, 1re icône de la colonne de droite, appui long aux coordonnées par défaut.
2. Après un appui, il **vérifie le résultat** : couleur du cœur (Android 11+), état coché du bouton, compteur de
   j'aime sous le cœur. Il ne re-touche jamais « pour voir » : un 2e appui retirerait le j'aime.
3. Il **retient la méthode qui marche** sur ce téléphone et ne re-vérifie qu'une vidéo sur 10. Si elle cesse de marcher
   (mise à jour d'AFree), il réapprend.
4. Si un j'aime déjà donné est retiré par erreur (compteur −1), il le remet.

Le journal indique ce qui est fait : « J'aime confirmé (méthode … ; couleur 3 % → 62 %, compteur 53 → 54) ».

### Calibrage en un appui (solution universelle)

**Outils → Calibrer le bouton ❤ (1 appui)** : AFree s'ouvre, une consigne apparaît ; touchez le ❤ d'une vidéo.
La position exacte de CE téléphone est enregistrée et utilisée en priorité. Même chose pour le bouton ↻
(**Calibrer le bouton actualiser**). **Effacer le calibrage** remet l'apprentissage à zéro.

### Diagnostic

**Dump de l'écran** copie l'arbre de l'écran ET un résumé « diagnostic AfreeBot » (méthode apprise, bouton ❤ trouvé ou non,
compteur lu, bouton actualiser…). Collez-le pour comprendre pourquoi un téléphone se comporte autrement.

Positions par défaut : ❤ X 91,4 % · Y 46,9 % ; ↻ X 90,7 % · Y 8,0 % (mesurées sur un écran 1080×2400).

## Licence

AfreeBot demande un **jeton** fourni par l'administrateur (application **AfreeBot Admin**, dépôt `Afreebot-admi`).

Deux types de jetons :

- **Durée** (ex. 4 ou 30 jours) : les jours **commencent à l'activation** ; un jeton jamais utilisé n'expire jamais ;
  il **ne sert qu'une fois** (mémorisé, il ne peut plus être réutilisé) ; un nouveau jeton activé pendant une licence
  en cours **ajoute** ses jours.
- **Date limite** (ex. « jusqu'au 30 décembre ») : valable jusqu'à cette date **incluse**, pour tous les téléphones,
  nouveaux ou déjà activés. La date compte, pas le jour d'activation : ressaisir le jeton (réinstallation, données
  effacées) ne rallonge rien. Après la date, le jeton est refusé. Pratique à partager à plusieurs.

Dans les deux cas :
- Un jeton peut être **lié à un téléphone** (code appareil `A1B2-C3D4` affiché dans l'écran Licence).
- Le jeton est **signé** (ECDSA P-256) : AfreeBot ne contient que la clé publique, il peut vérifier un jeton mais
  jamais en fabriquer. Reculer l'heure du téléphone suspend la licence.
- Licence expirée ? Le bouton **Demander un jeton sur WhatsApp** ouvre la discussion avec le code appareil déjà inscrit.

**Installer la clé publique (une seule fois)** : dans AfreeBot Admin → *Clé de signature* → *Copier la commande Termux*,
collez-la dans Termux (elle écrit `app/src/main/assets/license_pubkey.txt`, commit et push). Tant que ce fichier
contient `NON_CONFIGUREE`, l'application reste verrouillée.

Limite honnête : sans serveur, le « jeton déjà utilisé » (jetons à durée) est mémorisé sur le téléphone du client ; effacer
les données ou réinstaller permet de le ressaisir et de repartir pour la même durée. Les jetons à **date limite** n'ont pas ce
défaut. Pour une protection totale des jetons à durée il faut un registre en ligne.
Gardez ce dépôt **privé** : un dépôt public permet à n'importe qui de reconstruire l'application sans licence.

## Tests

`bash tests/run-tests.sh` (JVM, sans Android) : règles de texte, verdicts d'appui, apprentissage de la méthode,
simulation de plusieurs téléphones, format et signature des jetons, règles de licence. Lancé aussi par GitHub Actions
avant chaque build.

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
- Anti-doublons : chaque vidéo aimée est mémorisée (pseudo + légende propre à la vidéo, 400 dernières). Si elle revient
  dans le fil, le bot ne la touche pas (un 2e appui retirerait le j'aime). Une légende automatique du type
  « Vidéo sans titre » ne permet pas de distinguer deux vidéos : dans ce cas la vidéo n'est jamais ignorée à tort.
  Case « anti-doublons » et bouton « Oublier » dans Réglages.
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
