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
