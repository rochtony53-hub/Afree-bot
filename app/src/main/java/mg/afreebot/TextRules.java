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
        long h = 0xcbf29ce484222325L;
        for (String p : parts) {
            if (p.startsWith("@") && p.length() >= 3) hasHandle = true;
            for (int i = 0; i < p.length(); i++) {
                h ^= p.charAt(i);
                h *= 0x100000001b3L;
            }
            h ^= '|';
            h *= 0x100000001b3L;
        }
        if (!hasHandle) return 0L;
        return h == 0L ? 1L : h;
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
