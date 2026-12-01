package mg.afreebot;

import java.util.Locale;

/**
 * Regles de reconnaissance de texte, sans aucune dependance Android
 * (donc testables sur une simple JVM).
 */
final class TextRules {

    private TextRules() {}

    /** Mots qui designent un bouton "j'aime". */
    private static final String[] LIKE_WORDS = {
            "j'aime", "jaime", "like", "aimer", "love", "me gusta", "tiako",
            "heart", "coeur", "c\u0153ur"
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
        boolean positive = false;
        for (String w : LIKE_WORDS) {
            if (s.contains(w)) { positive = true; break; }
        }
        if (!positive) return false;
        for (String w : NOT_LIKE_WORDS) {
            if (s.contains(w)) return false;
        }
        return true;
    }

    /** Vrai si le libelle (normalise) est l'onglet "Shorts". */
    static boolean isShortsLabel(String s) {
        return "shorts".equals(s) || "short".equals(s);
    }

    // ---- Actualisation du fil (bouton "refresh" tout en haut de l'ecran) ----

    private static final String[] REFRESH_WORDS = {
            "refresh", "actualis", "recharg", "reload", "rafra"
    };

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
            if (t.contains("unable to like") || t.contains("try again later")
                    || t.contains("impossible d'aimer") || t.contains("r\u00e9essayer plus tard")
                    || t.contains("reessayer plus tard") || t.contains("r\u00e9essayez plus tard")
                    || t.contains("reessayez plus tard")) return true;
        }
        return false;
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

    /** Part d'orange du coeur a partir de laquelle on considere le j'aime donne. */
    static final float RATIO_LIKED = 0.35f;

    /**
     * Verdict d'apres la couleur du coeur avant/apres l'appui (capture d'ecran, Android 11+).
     * -1 = couleur illisible. Un coeur qui devient orange (ou gagne 20 points d'orange) = aime ;
     * une couleur quasi inchangee = l'appui n'a rien fait.
     */
    static int ratioOutcome(float before, float after) {
        if (before < 0f || after < 0f) return OUT_UNKNOWN;
        if (after >= RATIO_LIKED || after - before >= 0.20f) return OUT_LIKED;
        if (after <= before + 0.05f) return OUT_NO_EFFECT;
        return OUT_UNKNOWN;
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
