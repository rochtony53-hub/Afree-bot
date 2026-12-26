package mg.afreebot;

import java.util.Locale;

/**
 * Regles de reconnaissance de texte, sans aucune dependance Android
 * (donc testables sur une simple JVM).
 */
final class TextRules {

    private TextRules() {}

    // ---- v1.11.0 : mots AJOUTES en ligne (rules.json), jamais en remplacement des listes integrees ----
    private static final String[] NONE = new String[0];
    private static volatile String[] xLike = NONE, xNotLike = NONE, xLiked = NONE, xAd = NONE;

    static void setExtras(String[] like, String[] notLike, String[] liked, String[] ad) {
        xLike = like == null ? NONE : like;
        xNotLike = notLike == null ? NONE : notLike;
        xLiked = liked == null ? NONE : liked;
        xAd = ad == null ? NONE : ad;
    }

    static int extrasCount() { return xLike.length + xNotLike.length + xLiked.length + xAd.length; }

    private static boolean hasAny(String s, String[] a, String[] extra) {
        for (String w : a) if (s.contains(w)) return true;
        for (String w : extra) if (s.contains(w)) return true;
        return false;
    }

    /** Mots qui designent un bouton "j'aime". */
    private static final String[] LIKE_WORDS = {
            "j'aime", "jaime", "like", "aimer", "love", "me gusta", "tiako",
            "heart", "coeur", "c\u0153ur", "favori", "favorite", "curtir", "gef\u00e4llt", "mag ich", "mi piace"
    };

    /**
     * Mots qui annulent la correspondance : bouton deja active (ne pas
     * "dé-aimer"), commentaires, partage, abonnement...
     */
    private static final String[] NOT_LIKE_WORDS = {
            "unlike", "dislike", "n'aime plus", "n'aime pas", "d\u00e9j\u00e0", "deja",
            "already", "liked", "aim\u00e9", "retirer", "supprimer", "comment",
            "partag", "share", "follow", "abonn"
    };

    // ---- v1.10.15 : mode unique « pro » (attendre le coeur disponible, appuyer, confirmer orange, puis defiler) ----
    static final int PRO_WAIT = 0, PRO_TAP = 1, PRO_CONFIRMED = 2, PRO_ALREADY = 3, PRO_GIVEUP = 4, PRO_SENT = 5;
    static final long PRO_DWELL_MS = 0;            // v1.11.2 : plus d'attente du demarrage de la video : des que le coeur est la, actif, stable (2 lectures identiques) et vide, on appuie (avant : 0,8 s)
    static final long PRO_DWELL_BLIND_MS = 400;    // v1.11.2 : Android sans lecture du coeur : 0,4 s apres l'arrivee de la video (avant : 1,2 s)
    static final long PRO_CONFIRM_MS = 1000;       // un coeur « pas orange » ne compte qu'apres 1 s (le coloriage peut tarder)
    static final long PRO_SENT_MS = 800;           // sans aucune preuve possible : « envoye » apres 0,8 s
    static final long PRO_MAX_MS = 14000;          // (v1.11.1 : plus utilise pour abandonner ; conserve pour les anciens tests)
    static final int PRO_MAX_TAPS = 4;
    static final long PRO_RETRY_ROUND_MS = 20000;  // v1.11.1 : apres 4 appuis sans orange, on attend 20 s avant d'en redonner (jamais d'abandon)
    static final long PRO_AFTER_LIKE_MS = 100;     // v1.11.1 : delai maximal entre le j'aime (confirme ou deja la) et le defilement

    /**
     * Decision du mode unique. ready = bouton present + actif + ecran stable ; sinceStart = ms depuis l'arrivee de la video ;
     * taps = appuis deja donnes ; sinceTap = ms depuis le dernier ; liked = 1 orange / 0 vide / -1 inconnu ;
     * emptyReads = lectures « vide » (au moins PRO_CONFIRM_MS apres l'appui) depuis le dernier appui.
     */
    static int proDecide(boolean ready, long sinceStart, int taps, long sinceTap, int liked, int emptyReads, long dwellMs) {
        if (liked == 1) return taps > 0 ? PRO_CONFIRMED : PRO_ALREADY;
        // v1.11.1 : AUCUNE limite de temps : on attend aussi longtemps qu'il faut (secondes ou minutes) ; on ne defile jamais sans j'aime
        if (taps == 0) return ready && sinceStart >= dwellMs ? PRO_TAP : PRO_WAIT;
        if (liked < 0) return sinceTap >= PRO_SENT_MS ? PRO_SENT : PRO_WAIT;          // aucune preuve possible apres l'appui
        // coeur vide apres au moins un appui : on attend 2 lectures espacees, puis on rappuie (le bouton n'etait pas pret)
        if (sinceTap < PRO_CONFIRM_MS || emptyReads < 2) return PRO_WAIT;
        if (taps >= PRO_MAX_TAPS && sinceTap < PRO_RETRY_ROUND_MS) return PRO_WAIT;   // v1.11.1 : plus d'abandon : pas de rafale, une nouvelle serie d'appuis toutes les 20 s
        return ready ? PRO_TAP : PRO_WAIT;
    }

    /** Libelles qui disent que le j'aime est DEJA donne (le bouton devient « Unlike », « Aimé », « Je n'aime plus »...). v1.10.13. */
    private static final String[] LIKED_LABELS = {
            "unlike", "liked", "already liked", "remove like", "n'aime plus", "j'aime d\u00e9j\u00e0", "d\u00e9j\u00e0 aim\u00e9",
            "deja aime", "retirer le j'aime", "retirer j'aime", "supprimer le j'aime", "aim\u00e9", "me gusta ya"
    };

    /** Vrai si le libelle court (description ou texte, normalises) dit que le coeur est deja actif. Pas « dislike », pas un commentaire. */
    static boolean looksLikedLabel(String desc, String text) {
        return likedLabel(desc, 40) || likedLabel(text, 24);
    }

    private static boolean likedLabel(String s, int maxLen) {
        if (s == null || s.isEmpty() || s.length() > maxLen) return false;
        if (s.contains("dislike") || s.contains("n'aime pas") || s.contains("comment") || s.contains("partag") || s.contains("share")) return false;
        if (s.startsWith("aim\u00e9 par") || s.startsWith("liked by")) return false;      // « Aimé par X » : legende, pas le bouton
        return hasAny(s, LIKED_LABELS, xLiked);
    }

    /** Normalise : null-safe, apostrophes typographiques, minuscules. */
    static String norm(CharSequence cs) {
        if (cs == null) return "";
        String s = cs.toString()
                .replace('\u2019', '\'')
                .replace('\u2018', '\'')
                .replace('\u00A0', ' ')
                .trim();
        return s.toLowerCase(Locale.ROOT);
    }

    /** Vrai si la description ou le texte (deja normalises) evoquent le bouton j'aime. */
    static boolean looksLikeLikeButton(String desc, String text) {
        return candidate(desc, 40) || candidate(text, 24);
    }

    private static boolean candidate(String s, int maxLen) {
        if (s == null || s.isEmpty() || s.length() > maxLen) return false;
        if (!hasAny(s, LIKE_WORDS, xLike)) return false;
        return !hasAny(s, NOT_LIKE_WORDS, xNotLike);
    }

    /** Vrai si le libelle (normalise) est l'onglet "Shorts". */
    static boolean isShortsLabel(String s) {
        return "shorts".equals(s) || "short".equals(s);
    }

    // ---- Actualisation du fil (bouton "refresh" tout en haut de l'ecran) ----

    private static final String[] REFRESH_WORDS = {
            "refresh", "actualis", "recharg", "reload", "rafra"
    };

    /** Bouton « Réessayer » / Retry / Try again affiche seul (libelle court, pas une phrase d'erreur). */
    static boolean isRetryLabel(String s) {
        if (s == null || s.isEmpty() || s.length() > 16) return false;
        return s.equals("reessayer") || s.equals("r\u00e9essayer") || s.equals("retry") || s.equals("try again")
                || s.equals("reessayez") || s.equals("r\u00e9essayez") || s.equals("reload");
    }

    /** Vrai si le libelle (normalise) est celui d'un bouton d'actualisation. */
    static boolean isRefreshLabel(String s) {
        if (s == null || s.isEmpty() || s.length() > 24) return false;
        for (String w : REFRESH_WORDS) {
            if (s.contains(w)) return true;
        }
        return false;
    }

    /** Faut-il actualiser ? after = seuil (0 = jamais), consecSkipped = videos deja aimees d'affilee. */
    static boolean shouldRefresh(int after, int consecSkipped) {
        return after > 0 && consecSkipped >= after;
    }

    /**
     * Attente (ms) apres une actualisation. streak = nombre d'actualisations d'affilee sans
     * aucune nouvelle video aimee : 1 -> 2,5 s ; 2 -> 8 s ; 3 et plus -> 20 s (evite de marteler AFree).
     */
    static long refreshWaitMs(int streak) {
        if (streak <= 1) return 2500L;
        if (streak == 2) return 8000L;
        return 20000L;
    }

    /** Message d'erreur d'AFree (ex. "Unable to like the video / Please try again later."). */
    static boolean isLikeErrorDialog(java.util.List<String> texts) {
        for (String t : texts) {
            if (t.contains("unable to update the like") || t.contains("like was saved")
                    || t.contains("refresh the video first") || t.contains("unable to update like")
                    || t.contains("impossible de mettre \u00e0 jour le j'aime")
                    || t.contains("impossible de mettre a jour le j'aime")
                    || t.contains("v\u00e9rifiez votre connexion") && t.contains("j'aime")) return true;
            if (t.contains("unable to like") || t.contains("try again later")
                    || t.contains("impossible d'aimer") || t.contains("r\u00e9essayer plus tard")
                    || t.contains("reessayer plus tard") || t.contains("r\u00e9essayez plus tard")
                    || t.contains("reessayez plus tard")) return true;
        }
        return false;
    }

    /** Message d'erreur d'AFree a l'envoi d'un commentaire (ex. "Unable to post comment / Please try again in a moment."). */
    static boolean isPostErrorDialog(java.util.List<String> texts) {
        for (String t : texts) {
            if (t.contains("unable to post") || t.contains("try again in a moment")
                    || t.contains("impossible de publier") || t.contains("impossible d'envoyer le commentaire")
                    || t.contains("r\u00e9essayez dans un instant") || t.contains("reessayez dans un instant")
                    || t.contains("r\u00e9essayer dans un instant") || t.contains("reessayer dans un instant")) return true;
        }
        return false;
    }

    // ---- Modes Video / Chaine (onglets Videos et Channels) ----

    private static final java.util.regex.Pattern VIDEO_INFO_RE = java.util.regex.Pattern.compile(
            ".*\\d\\s*(?:mentions?\\s+)?(?:likes?|j'aime)\\b.*\\d\\s*(?:comments?|commentaires?|comm\\b)\\S*.*");
    private static final java.util.regex.Pattern FOLLOWERS_RE = java.util.regex.Pattern.compile(
            "^[0-9][0-9.,\\s]*[km]?\\s*(followers?|abonn\u00e9s?|abonnes?)$");
    private static final java.util.regex.Pattern COUNT_ONLY_RE = java.util.regex.Pattern.compile(
            "^[0-9][0-9.,]*\\s?[km]?$");

    /** Ligne d'une carte de la liste Videos : "playgame \u2022 2 likes \u2022 0 comments". */
    static boolean isVideoInfoLine(String t) {
        return t != null && t.length() <= 120 && VIDEO_INFO_RE.matcher(t).matches();
    }

    /** Nom de la chaine dans la ligne d'une carte video (texte avant le 1er separateur). */
    static String infoChannel(String t) {
        if (t == null) return "";
        int cut = t.length();
        for (char sep : new char[]{'\u2022', '\u00b7', '|'}) {
            int i = t.indexOf(sep);
            if (i >= 0 && i < cut) cut = i;
        }
        return t.substring(0, cut).trim();
    }

    /**
     * Version tolerante (autre langue de l'application) : une ligne avec au moins un separateur (\u2022 \u00b7 |) et
     * au moins deux nombres, ex. "playgame \u2022 2 j'aime \u2022 0 bình luận". N'est utilisee que si aucune ligne stricte n'existe.
     */
    static boolean isVideoInfoLineLoose(String t) {
        if (t == null || t.length() > 120) return false;
        int seps = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '\u2022' || c == '\u00b7' || c == '|') seps++;
        }
        if (seps < 1) return false;
        int groups = 0;
        boolean in = false;
        for (int i = 0; i < t.length(); i++) {
            boolean d = Character.isDigit(t.charAt(i));
            if (d && !in) groups++;
            in = d;
        }
        return groups >= 2;
    }

    private static final java.util.regex.Pattern FOLLOWERS_LOOSE_RE = java.util.regex.Pattern.compile(
            "^[0-9][0-9.,]*\\s?[km]?\\s+\\p{L}+$");

    /** Version tolerante d'une ligne de chaine : un nombre suivi d'un seul mot, ex. "116 seguidores". */
    static boolean isFollowersLineLoose(String t) {
        return t != null && t.length() <= 30 && FOLLOWERS_LOOSE_RE.matcher(t.trim()).matches();
    }

    /** Ligne d'une chaine dans la liste Channels : "116 followers". */
    static boolean isFollowersLine(String t) {
        return t != null && t.length() <= 30 && FOLLOWERS_RE.matcher(t.trim()).matches();
    }

    /** Texte qui n'est qu'un compteur : "2", "0", "1.2k". */
    static boolean isCountOnly(String t) {
        return t != null && t.length() <= 8 && COUNT_ONLY_RE.matcher(t.trim()).matches();
    }

    /** Page d'une video ouverte depuis la liste (zone "Add a public comment"). */
    static boolean isVideoDetail(java.util.List<String> texts) {
        for (String t : texts) {
            if (t.contains("add a public comment") || t.contains("commentaire public")) return true;
        }
        return false;
    }

    /** Bouton d'une page de chaine : 1 = "Follow" (pas suivie), 2 = "Following" (suivie), 0 = autre texte. */
    static int channelFollowState(String t) {
        if (t == null || t.isEmpty()) return 0;
        if (isFollowLabel(t)) return 1;
        if (isFollowedLabel(t)) return 2;
        return 0;
    }

    /** Bouton "Suivre" encore a toucher : orange plein (>= 30 % d'orange dans le bouton) ; gris / blanc = deja suivi. */
    static boolean isFollowButtonOrange(int orangePixels, int area) {
        return area > 0 && orangePixels >= 0 && (float) orangePixels / area >= 0.30f;
    }

    /** Vrai si l'ecran est un profil d'utilisateur (et non le fil des Shorts). */
    static boolean isProfileScreen(java.util.List<String> texts) {
        boolean abonnes = false, abonnements = false, followers = false, following = false;
        for (String t : texts) {
            if (t.contains("bloquer l'utilisateur") || t.contains("block user")) return true;
            if (t.equals("abonn\u00e9s") || t.equals("abonnes")) abonnes = true;
            else if (t.equals("abonnements")) abonnements = true;
            else if (t.equals("followers")) followers = true;
            else if (t.equals("following")) following = true;
        }
        return (abonnes && abonnements) || (followers && following);
    }

    /** Description d'une fleche de retour. */
    static boolean isBackDesc(String d) {
        if (d == null || d.isEmpty() || d.length() > 30) return false;
        return d.contains("retour") || d.contains("back") || d.contains("navigate up")
                || d.contains("pr\u00e9c\u00e9dent") || d.contains("precedent")
                || d.contains("arri\u00e8re") || d.contains("arriere");
    }

    /**
     * Empreinte d'une video : texte (pseudo + legende) de la zone basse-gauche.
     * Retourne 0 si aucun pseudo "@..." n'est present (empreinte inutilisable).
     */
    static long videoSignature(java.util.List<String> parts) {
        boolean hasHandle = false;
        boolean strongCaption = false;
        long h = 0xcbf29ce484222325L;
        for (String p : parts) {
            if (p.startsWith("@") && p.length() >= 3) hasHandle = true;
            else if (p.length() >= 8 && !isGenericCaption(p)) strongCaption = true;
            for (int i = 0; i < p.length(); i++) {
                h ^= p.charAt(i);
                h *= 0x100000001b3L;
            }
            h ^= '|';
            h *= 0x100000001b3L;
        }
        // Sans legende propre a la video (ex. "Video sans titre"), le pseudo seul est le meme
        // pour toutes les videos d'un compte : l'empreinte serait fausse et bloquerait des
        // videos nouvelles. Dans ce cas on ne s'en sert pas.
        if (!hasHandle || !strongCaption) return 0L;
        return h == 0L ? 1L : h;
    }

    /** Legende automatique qui ne distingue pas une video d'une autre. */
    static boolean isGenericCaption(String p) {
        return p.contains("sans titre") || p.contains("untitled") || p.contains("no title")
                || p.contains("sin t\u00edtulo") || p.contains("tsy misy lohateny");
    }

    // ---- Compteur de j'aime (texte sous le coeur) : permet de verifier qu'un appui a agi ----

    private static final java.util.regex.Pattern COUNT_RE =
            java.util.regex.Pattern.compile("^(\\d{1,3}([ ,.\\u00A0\\u202F]\\d{3})+|\\d+)$");

    /**
     * Nombre affiche ("53", "1 234", "1,234"), ou -1 s'il est abrege ("1,2 k", "3 M") ou absent :
     * un compteur abrege ne bouge pas a chaque j'aime, donc il ne peut pas servir de preuve.
     */
    static long parseCount(String s) {
        if (s == null) return -1L;
        String t = s.trim();
        if (t.isEmpty() || t.length() > 14 || !COUNT_RE.matcher(t).matches()) return -1L;
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '0' && c <= '9') d.append(c);
        }
        try {
            return Long.parseLong(d.toString());
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    /**
     * Compteur de j'aime : premier nombre (de haut en bas) dans la colonne de droite, entre 22 %
     * et 82 % de la hauteur. texts/cx/cy : textes visibles et leur centre (pixels). -1 si introuvable.
     */
    static long likeCountOf(String[] texts, int[] cx, int[] cy, int w, int h) {
        long best = -1L;
        int bestY = Integer.MAX_VALUE;
        for (int i = 0; i < texts.length; i++) {
            if (cx[i] <= w * 0.78 || cy[i] <= h * 0.22 || cy[i] >= h * 0.82) continue;
            long v = parseCount(texts[i]);
            if (v >= 0 && cy[i] < bestY) {
                bestY = cy[i];
                best = v;
            }
        }
        return best;
    }

    static final int OUT_LIKED = 0;       // le j'aime a bien ete pris en compte
    static final int OUT_UNLIKED = 1;     // un j'aime existant a ete retire par erreur
    static final int OUT_NO_EFFECT = 2;   // l'appui n'a rien change
    static final int OUT_UNKNOWN = 3;     // impossible de savoir

    /**
     * Verdict apres un appui. cb/ca : compteur avant/apres (-1 = inconnu).
     * sb/sa : bouton coche avant/apres (-1 = inconnu, 0 = non, 1 = oui).
     */
    static int likeOutcome(long cb, long ca, int sb, int sa) {
        if (sb >= 0 && sa >= 0 && sb != sa) return sa == 1 ? OUT_LIKED : OUT_UNLIKED;
        if (cb >= 0 && ca >= 0) {
            if (ca == cb + 1) return OUT_LIKED;
            if (ca == cb - 1) return OUT_UNLIKED;
            if (ca == cb) return OUT_NO_EFFECT;
        }
        return OUT_UNKNOWN;
    }

    /** Seuil par defaut : part d'orange du coeur a partir de laquelle le j'aime est considere donne. */
    static final float RATIO_LIKED = 0.15f;
    /** Valeur speciale : couleur ambigue (fond de video orange autour du bouton) : on ne conclut pas. */
    static final float RATIO_AMBIGUOUS = -2f;

    /**
     * Seuil "deja aime". ref = part d'orange mesuree sur un vrai j'aime confirme sur CE telephone
     * (0 = inconnue). Se tromper vers "deja aime" est sans danger (on saute la video) ; se tromper
     * vers "pas aime" retirerait un j'aime : le seuil reste donc bas.
     */
    // ---- Mode Ultra : appuis sur le coeur sans lecture ni verification ----
    /** Vitesses : 0 = Max, 1 = Rapide (defaut), 2 = Sur. */
    static final int ULTRA_SPEEDS = 3;
    static final int ULTRA_TAP_MS = 70;                                   // duree de l'appui (un seul par video)
    private static final int[] ULTRA_SETTLE = {200, 280, 420};           // attente apres le defilement

    /** La video affichee a-t-elle change depuis la derniere video touchee ? (signature pseudo+legende, sinon empreinte de l'ecran) */
    static boolean ultraVideoChanged(long sigNow, long sigLast, long fpNow, long fpLast) {
        if (sigNow != 0L && sigLast != 0L) return sigNow != sigLast;
        return fpNow == 0L || fpNow != fpLast;
    }

    static final int ULTRA_WAIT = 0, ULTRA_RESWIPE = 1, ULTRA_GIVEUP = 2;
    static final int ULTRA_SAME_READS = 9;       // ~1,1 s d'attente de la nouvelle video (avant 12) : on reagit plus vite si elle ne bouge pas
    static final int ULTRA_MAX_RESWIPES = 2;

    /** Video inchangee apres le defilement : attendre, redefiler (jamais un 2e appui sur la meme video), puis laisser la logique du fil. */
    static int ultraSameAction(int sameReads, int reswipes) {
        // v1.10.10 : attente complete avant le 1er defilement refait, puis moitie moins (on insiste, on n'attend pas)
        int limit = reswipes == 0 ? ULTRA_SAME_READS : ULTRA_SAME_READS / 2;
        if (sameReads <= limit) return ULTRA_WAIT;
        return reswipes < ULTRA_MAX_RESWIPES ? ULTRA_RESWIPE : ULTRA_GIVEUP;
    }

    // ---- v1.10.10 : la video ne defile pas (telephone lent) -> defilement renforce, jamais un 2e appui sur la meme video ----
    /** Defilements renforces de suite sans nouvelle video avant d'actualiser le fil (bouton ↻). */
    static final int STUCK_REFRESH_AFTER = 6;

    /** Niveau du defilement selon le nombre d'echecs de suite : 0 habituel, 1 long et lent, 2 tres lent, 3 action d'accessibilite. */
    static int swipeLevelFor(int stuck) { return stuck <= 0 ? 0 : Math.min(3, stuck); }

    /** Duree du geste (ms). rnd = 0..99. Niveau 0 : la duree habituelle donnee par l'appelant, inchangee. */
    static int swipeMs(int level, int normalMs, int rnd) {
        int r = Math.max(0, Math.min(99, rnd));
        if (level <= 0) return normalMs;
        if (level == 1) return 300 + r;                  // 300-399 ms
        return 520 + r * 3 / 2;                          // 520-668 ms
    }

    /**
     * Arrivee du balayage, en fraction de la hauteur (0 = haut). rnd01 = 0..1.
     * v1.10.11 : balayage plus LONG (le depart ne change pas, l'arrivee monte plus haut) :
     * niveau 0 = 0,10-0,14 (avant : 0,26-0,32), niveau 1 = 0,065-0,095, niveaux 2-3 = 0,035-0,065.
     * Avec un depart vers 0,84 le doigt parcourt ~0,72-0,74 de la hauteur : plus de la moitie de la page, donc la video
     * « prend » meme si le telephone est lent ou perd la vitesse du geste (sinon elle bouge un peu puis revient).
     */
    static float swipeEndY(int level, float rnd01) {
        float r = Math.max(0f, Math.min(1f, rnd01));
        if (level <= 0) return 0.10f + r * 0.04f;
        if (level == 1) return 0.065f + r * 0.03f;
        return 0.035f + r * 0.03f;
    }

    /** Depart vertical du balayage (fraction de la hauteur), du plus bas au plus haut candidat. v1.10.12. */
    static float swipeStartY(float rnd01) {
        float r = Math.max(0f, Math.min(1f, rnd01));
        return 0.84f + r * 0.03f;
    }

    /** Duree habituelle (niveau 0) allongee avec la distance : meme vitesse de doigt qu'avant. v1.10.11. */
    static int swipeBaseMs(boolean ultra, boolean fast, int rnd) {
        if (ultra) return 160 + Math.max(0, rnd % 50);              // 160-209 (avant 90-129) : geste ~1,6 x plus long
        if (fast) return 190 + Math.max(0, rnd % 75);               // 190-264 (avant 110-179)
        return 280 + Math.max(0, rnd % 190);                        // 280-469 (avant 220-399)
    }

    /**
     * Depart horizontal prefere (fraction de la largeur) d'un defilement renforce : on change de zone a chaque niveau
     * (si le doigt tombait toujours sur une zone qui avale le geste, il faut aller ailleurs). 0 = niveau 0 : habituel.
     */
    static float swipeAltX(int level) {
        if (level <= 0) return 0f;
        if (level == 1) return 0.50f;
        if (level == 2) return 0.30f;
        return 0.62f;
    }

    static boolean stuckShouldRefresh(int stuck) { return stuck >= STUCK_REFRESH_AFTER; }

    /** Ultra (Rapide / Sur) : le coeur est-il deja orange ? Illisible ou ambigu = on appuie quand meme (le j'aime reste prioritaire). */
    // ---- v1.10.9 : garde-fou « toujours liker » : N videos de suite sans aucun appui = lecture suspecte -> on appuie quand meme ----
    static final int FORCE_AFTER_NOTAP = 4;       // videos d'affilee sans appui avant de forcer
    static final int FORCE_MAX_TAPS = 8;          // appuis forces au plus, tant qu'aucun j'aime n'est confirme

    /** Faut-il forcer l'appui (ecran « sans video » reconnu comme une video) ? v1.10.11 : jamais pour passer outre « deja aime ». */
    static boolean shouldForceLike(int noTapStreak) { return noTapStreak >= FORCE_AFTER_NOTAP; }

    /**
     * v1.10.11 : une video laissee VOLONTAIREMENT sans appui parce qu'elle est deja aimee (outcome 2 : coeur orange, bouton coche,
     * memoire des videos) ne compte jamais dans le garde-fou « toujours liker » : forcer l'appui retirerait le j'aime.
     */
    static boolean noTapIsSuspicious(int outcome) { return outcome != 2 && outcome != 1; }

    static final int SKIP_NONE = 0, SKIP_CHECKED = 1, SKIP_MEMORY = 2;

    /**
     * v1.10.11 : Ultra ne touche JAMAIS un coeur deja donne. Raison de ne pas appuyer : le bouton accessible est coche
     * (etat fiable, tous les Android), ou la video a deja ete aimee par le bot (memoire, si « eviter les doublons » est actif).
     * La lecture de couleur (Android 11+) vient en plus dans le service.
     */
    static int ultraSkipReason(boolean nodeChecked, boolean seenInMemory, boolean dedupe) {
        if (nodeChecked) return SKIP_CHECKED;
        if (seenInMemory && dedupe) return SKIP_MEMORY;
        return SKIP_NONE;
    }

    static boolean ultraSkipLiked(float ratio, float threshold) {
        return ratio >= 0f && ratio >= threshold;
    }

    // ---- Suivre : on reste sur la page jusqu'a ce que le suivi soit VALIDE ----
    static final long FOLLOW_HOLD_MS = 1200;      // « Following » doit rester affiche ce temps-la avant de quitter
    static final long FOLLOW_RETAP_MS = 7000;     // jamais de 2e appui avant (un appui pendant le chargement annulerait le suivi)
    static final int F_WAIT = 0, F_CONFIRM = 1, F_RETAP = 2, F_GIVEUP = 3;

    /**
     * state : 1 = bouton encore « Follow » (ou orange), 2 = « Following » (ou gris). sinceClickMs = depuis le dernier appui,
     * taps = appuis donnes, seenFollowingMs = depuis combien de temps « Following » est affiche (0 = pas encore).
     */
    static int followDecision(int state, long sinceClickMs, int taps, long seenFollowingMs) {
        if (state == 2) return seenFollowingMs >= FOLLOW_HOLD_MS ? F_CONFIRM : F_WAIT;
        if (sinceClickMs < FOLLOW_RETAP_MS) return F_WAIT;
        return taps < 2 ? F_RETAP : F_GIVEUP;
    }

    // ---- v1.10.12 : un commentaire n'est « parti » que quand il est vraiment parti (comme « Following » pour suivre) ----
    static final int C_WAIT = 0, C_CONFIRM = 1, C_RETAP = 2, C_GIVEUP = 3;
    static final long COMMENT_LISTED_MS = 1200;      // champ vide ET commentaire visible dans la liste : confirme apres ce delai
    static final long COMMENT_EMPTY_MS = 3500;       // champ vide mais commentaire pas (encore) visible : on patiente jusque-la
    static final long COMMENT_POST_WAIT_MS = 6000;   // texte encore dans le champ : l'envoi est en cours, on attend jusque-la

    /**
     * Decide quoi faire APRES l'appui sur « envoyer » : on ne quitte la feuille de commentaires que lorsque c'est parti.
     * fieldHasText = le texte est encore dans le champ ; listed = le commentaire est visible dans la liste (ou la feuille s'est
     * fermee d'elle-meme) ; sinceTapMs = depuis le dernier appui ; taps = appuis donnes.
     */
    static int commentDecision(boolean fieldHasText, boolean listed, long sinceTapMs, int taps) {
        if (fieldHasText) {
            if (sinceTapMs < COMMENT_POST_WAIT_MS) return C_WAIT;       // en cours d'envoi : ni quitter ni rappuyer
            return taps < 2 ? C_RETAP : C_GIVEUP;
        }
        if (listed) return sinceTapMs >= COMMENT_LISTED_MS ? C_CONFIRM : C_WAIT;
        return sinceTapMs >= COMMENT_EMPTY_MS ? C_CONFIRM : C_WAIT;
    }

    static int ultraSpeed(int v) { return v < 0 || v >= ULTRA_SPEEDS ? 1 : v; }
    static int ultraSettleMs(int speed) { return ULTRA_SETTLE[ultraSpeed(speed)]; }

    static float likedThreshold(float ref) {
        if (ref <= 0.05f) return RATIO_LIKED;
        return Math.max(0.08f, Math.min(0.35f, ref * 0.5f));
    }

    /**
     * Part d'orange retenue a partir du coeur (center) et de l'anneau autour du bouton (ring).
     * Si le fond autour est aussi orange, la couleur du coeur ne prouve rien : RATIO_AMBIGUOUS.
     */
    static float effectiveRatio(float center, float ring) {
        if (center < 0f) return -1f;
        if (ring >= 0.30f && center - ring < 0.15f) return RATIO_AMBIGUOUS;
        return center;
    }

    /**
     * Verdict d'apres la couleur du coeur avant/apres l'appui (capture d'ecran, Android 11+).
     * before < 0 = couleur d'avant inconnue (alors seul un coeur orange apres l'appui prouve un j'aime).
     * Un coeur qui gagne >= 8 points d'orange = aime ; qui en perd >= 8 points = j'aime retire ;
     * couleur quasi inchangee (+/- 3 points) = l'appui n'a rien fait.
     */
    static int ratioOutcome(float before, float after, float threshold) {
        if (after < 0f) return OUT_UNKNOWN;
        if (before < 0f) return after >= threshold ? OUT_LIKED : OUT_UNKNOWN;
        float d = after - before;
        if (d >= 0.08f) return OUT_LIKED;
        if (d <= -0.08f) return OUT_UNLIKED;
        if (Math.abs(d) <= 0.03f) return OUT_NO_EFFECT;
        return OUT_UNKNOWN;
    }

    static int ratioOutcome(float before, float after) {
        return ratioOutcome(before, after, RATIO_LIKED);
    }

    /** Fusionne deux verdicts : s'ils se contredisent, on n'en tire aucune conclusion. */
    static int mergeOutcome(int a, int b) {
        if (a == OUT_UNKNOWN) return b;
        if (b == OUT_UNKNOWN) return a;
        return a == b ? a : OUT_UNKNOWN;
    }

    /** Orange d'AFree (~255,122,1) : coeur du bouton j'aime quand la video est deja aimee. */
    static boolean isOrange(int argb) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        return r >= 215 && g >= 80 && g <= 190 && b <= 80 && (r - g) >= 45;
    }

    /**
     * Bouton orange (ex. "envoyer") dans une zone : nombre de pixels orange et leur centre, en coordonnees
     * d'ecran. px = zone ARGB de largeur w et hauteur h dont l'origine est (ox, oy). Retourne
     * {nombre, centreX, centreY}, ou {0, -1, -1} s'il y a moins de minCount pixels orange.
     */
    static int[] orangeBlob(int[] px, int w, int h, int ox, int oy, int minCount) {
        long sx = 0, sy = 0;
        int n = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (isOrange(px[y * w + x])) {
                    n++;
                    sx += x;
                    sy += y;
                }
            }
        }
        if (n < Math.max(1, minCount)) return new int[]{0, -1, -1};
        return new int[]{n, ox + (int) (sx / n), oy + (int) (sy / n)};
    }

    /**
     * Part de pixels orange dans le disque (cx, cy, rad). px = zone ARGB de largeur w et
     * hauteur h dont l'origine est (ox, oy) a l'ecran. Retourne -1 si le disque est hors zone.
     */
    static float orangeRatio(int[] px, int w, int h, int ox, int oy, int cx, int cy, int rad) {
        int total = 0, orange = 0;
        for (int y = cy - rad; y <= cy + rad; y++) {
            for (int x = cx - rad; x <= cx + rad; x++) {
                int dx = x - cx, dy = y - cy;
                if (dx * dx + dy * dy > rad * rad) continue;
                int ix = x - ox, iy = y - oy;
                if (ix < 0 || iy < 0 || ix >= w || iy >= h) continue;
                total++;
                if (isOrange(px[iy * w + ix])) orange++;
            }
        }
        return total == 0 ? -1f : (float) orange / total;
    }

    /** Part de pixels orange dans l'anneau rad1 < distance <= rad2 (fond autour du bouton). */
    static float orangeRingRatio(int[] px, int w, int h, int ox, int oy, int cx, int cy, int rad1, int rad2) {
        int total = 0, orange = 0;
        for (int y = cy - rad2; y <= cy + rad2; y++) {
            for (int x = cx - rad2; x <= cx + rad2; x++) {
                int dx = x - cx, dy = y - cy;
                int d2 = dx * dx + dy * dy;
                if (d2 > rad2 * rad2 || d2 <= rad1 * rad1) continue;
                int ix = x - ox, iy = y - oy;
                if (ix < 0 || iy < 0 || ix >= w || iy >= h) continue;
                total++;
                if (isOrange(px[iy * w + ix])) orange++;
            }
        }
        return total == 0 ? -1f : (float) orange / total;
    }

    // =====================================================================
    //  Ecran de video ou non (publicite, fil vide) : on ne touche RIEN hors d'une vraie video
    // =====================================================================

    static final int KIND_VIDEO = 0;      // une publication video (pseudo, compteurs, boutons)
    static final int KIND_NONE = 1;       // rien (fil vide, chargement, fin de liste)
    static final int KIND_AD = 2;         // publicite

    private static final String[] AD_WORDS = {
            "sponsor", "publicit", "advert", "annonce sponsoris", "learn more", "en savoir plus",
            "install now", "installer maintenant", "shop now", "acheter maintenant", "visit site",
            "visiter le site", "ad choices", "adchoices"
    };

    /** Un libelle court qui trahit une publicite. */
    static boolean isAdLabel(String s) {
        if (s == null || s.isEmpty() || s.length() > 40) return false;
        if ("ad".equals(s) || "ads".equals(s) || "pub".equals(s)) return true;
        return hasAny(s, AD_WORDS, xAd);
    }

    static boolean isAdScreen(java.util.List<String> texts) {
        for (String t : texts) if (isAdLabel(t)) return true;
        return false;
    }

    /**
     * Preuves qu'une vraie video est affichee : pseudo "@..." en bas a gauche (1) et au moins deux
     * compteurs empiles dans la colonne de droite (j'aime, commentaires) (2). Retourne le nombre
     * de preuves (0 = aucune).
     */
    static int videoEvidence(String[] texts, int[] cx, int[] cy, int w, int h) {
        boolean handle = false;
        int counters = 0;
        for (int i = 0; i < texts.length; i++) {
            String t = texts[i];
            if (t == null) continue;
            if (t.startsWith("@") && t.length() >= 3 && cx[i] < w * 0.72 && cy[i] > h * 0.50 && cy[i] < h * 0.90) {
                handle = true;
            }
            if (cx[i] > w * 0.78 && cy[i] > h * 0.22 && cy[i] < h * 0.85 && parseCount(t) >= 0) counters++;
        }
        return (handle ? 1 : 0) + (counters >= 2 ? 1 : 0);
    }

    /**
     * Ecran lu comme video, publicite ou rien. Un pseudo "@..." SEUL ne suffit pas (une publicite peut en
     * afficher un) : il faut le bouton j'aime, OU 2 preuves (pseudo + compteurs), OU 1 preuve accompagnee
     * d'au moins 2 icones cliquables dans la colonne de droite (j'aime, commentaires, enregistrer...).
     */
    static int classifyScreen(boolean adText, boolean likeNode, int evidence, int colIcons) {
        if (adText) return KIND_AD;
        if (likeNode || evidence >= 2 || (evidence == 1 && colIcons >= 2)) return KIND_VIDEO;
        return KIND_NONE;
    }

    /** Empreinte de tout l'ecran (hors barre d'etat et heure) : detecte un fil qui ne bouge plus. */
    static long screenFingerprint(String[] texts, int[] cy, int h) {
        long hh = 0xcbf29ce484222325L;
        int n = 0;
        for (int i = 0; i < texts.length; i++) {
            String t = texts[i];
            if (t == null || t.isEmpty() || cy[i] < h * 0.06) continue;
            if (t.matches("^\\d{1,2}[:.]\\d{2}$")) continue;
            n++;
            for (int k = 0; k < t.length(); k++) {
                hh ^= t.charAt(k);
                hh *= 0x100000001b3L;
            }
            hh ^= '|';
            hh *= 0x100000001b3L;
        }
        return n == 0 ? 0L : (hh == 0L ? 1L : hh);
    }

    /** Fil bloque : meme ecran apres 3 defilements d'affilee = fin de la liste, il faut actualiser. */
    static boolean feedStuck(int sameCount) { return sameCount >= 3; }

    // =====================================================================
    //  Packages : navigateurs / clavier
    // =====================================================================

    private static final String[] BROWSER_HINTS = {
            "chrome", "browser", "firefox", "opera", "brave", "edge", "duckduckgo", "vending",
            "webview", "ucmobile", "vivaldi", "samsung.android.app.sbrowser", "chromium"
    };

    static boolean isBrowserPackage(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        for (String h : BROWSER_HINTS) if (p.contains(h)) return true;
        return false;
    }

    /** Ecran d'accueil (lanceur) ou boite systeme (« l'application s'est arretee ») : AFree n'est plus affiche. */
    static boolean isLauncherPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.equals("android") || p.contains("launcher") || p.endsWith(".home") || p.contains("trebuchet")
                || p.equals("com.miui.home") || p.equals("com.sec.android.app.launcher");
    }

    static boolean isImePackage(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.contains("inputmethod") || p.contains("keyboard") || p.contains("swiftkey")
                || p.contains("gboard") || p.contains("ime");
    }

    // =====================================================================
    //  Taches : j'aime / suivre / commentaires / aleatoire
    // =====================================================================

    static final int T_LIKE = 1;
    static final int T_FOLLOW = 2;
    static final int T_COMMENT = 4;

    /**
     * Taches a faire sur CETTE video. Sans mode aleatoire : toutes les taches cochees. Avec le mode
     * aleatoire : un melange au hasard des taches cochees (au moins une). Aucune tache cochee = j'aime.
     */
    static int planTasks(boolean like, boolean follow, boolean comment, boolean random, java.util.Random rnd) {
        int all = (like ? T_LIKE : 0) | (follow ? T_FOLLOW : 0) | (comment ? T_COMMENT : 0);
        if (all == 0) return T_LIKE;
        if (!random || Integer.bitCount(all) == 1) return all;
        int m = 0;
        int[] bits = {T_LIKE, T_COMMENT, T_FOLLOW};
        for (int b : bits) if ((all & b) != 0 && rnd.nextBoolean()) m |= b;
        if (m == 0) {
            int[] have = new int[3];
            int n = 0;
            for (int b : bits) if ((all & b) != 0) have[n++] = b;
            m = have[rnd.nextInt(n)];
        }
        return m;
    }


    /** Ordre des taches d'une video : les bits de mask, melanges au hasard si shuffle (sinon j'aime, commentaire, suivre). */
    static int[] orderTasks(int mask, boolean shuffle, java.util.Random rnd) {
        int[] bits = {T_LIKE, T_COMMENT, T_FOLLOW};
        int[] out = new int[Integer.bitCount(mask & 7)];
        int n = 0;
        for (int b : bits) if ((mask & b) != 0) out[n++] = b;
        if (shuffle) {
            for (int i = out.length - 1; i > 0; i--) {
                int j = rnd.nextInt(i + 1);
                int t = out[i]; out[i] = out[j]; out[j] = t;
            }
        }
        return out;
    }

    /**
     * Ordre EQUILIBRE des taches d'une video : toutes les permutations des taches sont utilisees une fois
     * (sac melange) avant qu'une revienne, et la 1re tache n'est jamais la meme que celle de la video
     * precedente (ni le meme ordre). Ex. 3 taches : j'aime-suivre-commentaire, puis suivre-commentaire-j'aime...
     * bag = sac courant (vide au depart, rempli ici) ; last = ordre de la video precedente (ou null).
     */
    static int[] balancedOrder(int mask, java.util.List<int[]> bag, int[] last, java.util.Random rnd) {
        int[] base = orderTasks(mask, false, rnd);
        if (base.length <= 1) return base;
        if (!bag.isEmpty()) {            // sac d'un autre ensemble de taches : on le jette
            int sum = 0;
            for (int b : bag.get(0)) sum |= b;
            if (sum != (mask & 7)) bag.clear();
        }
        if (bag.isEmpty()) {
            permute(base, 0, bag);
            java.util.Collections.shuffle(bag, rnd);
        }
        int pick = 0;
        if (last != null) {
            pick = -1;
            for (int attempt = 0; attempt < 2 && pick < 0; attempt++) {
                for (int i = 0; i < bag.size(); i++) {
                    int[] c = bag.get(i);
                    if (c[0] != last[0] && !java.util.Arrays.equals(c, last)) { pick = i; break; }
                }
                if (pick < 0) {      // il ne reste que des ordres qui commencent comme le precedent : nouveau sac a la suite
                    java.util.ArrayList<int[]> more = new java.util.ArrayList<>();
                    permute(base, 0, more);
                    java.util.Collections.shuffle(more, rnd);
                    bag.addAll(more);
                }
            }
            if (pick < 0) pick = 0;
        }
        return bag.remove(pick);
    }

    private static void permute(int[] a, int k, java.util.List<int[]> out) {
        if (k == a.length) { out.add(a.clone()); return; }
        for (int i = k; i < a.length; i++) {
            int t = a[k]; a[k] = a[i]; a[i] = t;
            permute(a, k + 1, out);
            t = a[k]; a[k] = a[i]; a[i] = t;
        }
    }

    /** Prochaine tache a faire : premiere de l'ordre encore presente dans mask, 0 si aucune. */
    static int nextTask(int[] order, int mask) {
        if (order == null) return 0;
        for (int b : order) if ((mask & b) != 0) return b;
        return 0;
    }

    /**
     * "Sac" de commentaires : tous les modeles sont utilises une fois (ordre au hasard) avant qu'un
     * modele revienne ; le 1er du nouveau sac n'est jamais le dernier utilise quand il y a le choix.
     */
    static java.util.ArrayList<String> refillBag(java.util.List<String> pool, java.util.Random rnd, String last) {
        java.util.ArrayList<String> bag = new java.util.ArrayList<>(pool);
        java.util.Collections.shuffle(bag, rnd);
        if (bag.size() > 1 && bag.get(0).equals(last)) {
            int j = 1 + rnd.nextInt(bag.size() - 1);
            String t = bag.get(0); bag.set(0, bag.get(j)); bag.set(j, t);
        }
        return bag;
    }

    static final String[] DEFAULT_COMMENTS = {
            "Super vid\u00e9o, bravo !",
            "J'adore, continue comme \u00e7a",
            "Tr\u00e8s belle vid\u00e9o",
            "Magnifique, merci pour le partage",
            "Trop bien, j'aime beaucoup",
            "G\u00e9nial, bon courage",
            "Tsara be ity video ity",
            "Mahafinaritra, misaotra be",
            "Bravo, tiako be",
            "Top, belle publication"
    };

    static String defaultCommentsText() {
        StringBuilder b = new StringBuilder();
        for (String c : DEFAULT_COMMENTS) {
            if (b.length() > 0) b.append('\n');
            b.append(c);
        }
        return b.toString();
    }

    /** Un commentaire par ligne ; lignes vides ignorees ; 100 commentaires et 200 caracteres au plus. */
    static java.util.ArrayList<String> parseComments(String raw) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (raw == null) return out;
        for (String line : raw.split("\\r?\\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.length() > 200) t = t.substring(0, 200);
            out.add(t);
            if (out.size() >= 100) break;
        }
        return out;
    }

    /** Commentaire au hasard, different du precedent quand il y a le choix. */
    static String pickComment(java.util.List<String> pool, java.util.Random rnd, String last) {
        if (pool == null || pool.isEmpty()) return "";
        if (pool.size() == 1) return pool.get(0);
        for (int i = 0; i < 8; i++) {
            String c = pool.get(rnd.nextInt(pool.size()));
            if (!c.equals(last)) return c;
        }
        return pool.get(0).equals(last) ? pool.get(1) : pool.get(0);
    }

    // ---- Commentaires : feuille de commentaires, champ, envoi, fermeture ----

    static boolean isCommentSheet(java.util.List<String> texts) {
        for (String t : texts) {
            if (t.contains("write a comment") || t.contains("be the first to leave a comment")
                    || t.contains("\u00e9crire un commentaire") || t.contains("ecrire un commentaire")
                    || t.contains("ajouter un commentaire") || t.contains("soyez le premier")
                    || t.contains("manorata") || t.contains("add a comment")) return true;
        }
        return false;
    }

    static boolean isSendLabel(String s) {
        if (s == null || s.isEmpty() || s.length() > 20) return false;
        return s.contains("send") || s.contains("envoy") || s.contains("publier") || s.contains("poster")
                || s.contains("post") || s.contains("submit") || s.contains("valider") || s.contains("alefa");
    }

    static boolean isCloseLabel(String s) {
        if (s == null || s.isEmpty() || s.length() > 20) return false;
        return s.equals("x") || s.equals("\u2715") || s.equals("\u00d7") || s.contains("close")
                || s.contains("fermer") || s.contains("dismiss") || s.contains("annuler") || s.contains("hidio");
    }

    static boolean isCommentTitle(String s) {
        return "comments".equals(s) || "commentaires".equals(s) || "comment".equals(s)
                || "commentaire".equals(s) || "fanehoan-kevitra".equals(s);
    }

    // ---- Suivre ----

    /** Libelle EXACT d'un bouton "suivre" (jamais "Following" / "Abonne" : ce serait se desabonner). */
    static boolean isFollowLabel(String s) {
        if (s == null) return false;
        return s.equals("follow") || s.equals("suivre") || s.equals("s'abonner") || s.equals("sabonner")
                || s.equals("+ follow") || s.equals("+ suivre") || s.equals("subscribe")
                || s.equals("tohano");
    }

    static boolean isFollowedLabel(String s) {
        if (s == null) return false;
        return s.equals("following") || s.equals("unfollow") || s.equals("abonn\u00e9") || s.equals("abonne")
                || s.equals("suivi") || s.equals("se d\u00e9sabonner") || s.equals("se desabonner")
                || s.equals("subscribed") || s.equals("friends") || s.equals("amis");
    }

    /** Cle stable (jamais 0) d'un texte : memoire des videos commentees / comptes suivis. */
    static long keyOf(String s) {
        if (s == null || s.isEmpty()) return 0L;
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) {
            h ^= s.charAt(i);
            h *= 0x100000001b3L;
        }
        return h == 0L ? 1L : h;
    }

    /** Remplace les retours a la ligne et coupe : pour le dump et le journal. */
    static String clip(CharSequence cs, int max) {
        if (cs == null) return "";
        String s = cs.toString().replace('\n', ' ').replace('\r', ' ').replace('"', '\'');
        return s.length() <= max ? s : s.substring(0, max) + "\u2026";
    }

    /** Nom court d'une classe : android.widget.TextView -> TextView. */
    static String simpleName(String cls) {
        if (cls == null) return "?";
        int i = cls.lastIndexOf('.');
        return i >= 0 ? cls.substring(i + 1) : cls;
    }
}
