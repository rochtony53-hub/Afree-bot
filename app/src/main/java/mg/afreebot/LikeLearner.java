package mg.afreebot;

/**
 * Choix automatique de la methode d'appui sur le coeur (Java pur, testable).
 *
 * Les telephones n'exposent pas tous AFree de la meme facon : sur certains, le clic
 * d'accessibilite fonctionne ; sur d'autres seul un appui a l'ecran agit, et la position
 * du coeur varie (barre de navigation, ratio d'ecran). Le bot essaie donc plusieurs
 * methodes, VERIFIE le resultat (compteur de j'aime / etat du bouton) et retient celle
 * qui marche sur CE telephone.
 */
final class LikeLearner {

    static final int CALIB = 0;        // position calibree par l'utilisateur (1 appui sur le coeur)
    static final int LEGACY = 1;       // comportement historique : bouton trouve -> clic, sinon coordonnees
    static final int NODE_TAP = 2;     // appui au centre du bouton trouve
    static final int STRUCT_TAP = 3;   // appui sur la 1re icone de la colonne de droite
    static final int COORD_LONG = 4;   // appui un peu plus long aux coordonnees par defaut
    static final int COUNT = 5;

    /** Une fois la methode retenue, on re-verifie une video sur N pour detecter un changement. */
    static final int VERIFY_EVERY = 10;
    private static final int NO_EFFECT_TO_SWITCH = 2;
    private static final int LOCKED_FAILS_TO_UNLOCK = 3;

    private int locked = -1;
    private int cursor = 0;
    private int noEffectStreak = 0;
    private int lockedFails = 0;
    private int sinceVerify = 0;

    LikeLearner(int lockedFromPrefs) {
        locked = (lockedFromPrefs >= 0 && lockedFromPrefs < COUNT) ? lockedFromPrefs : -1;
    }

    int locked() { return locked; }

    void reset() {
        locked = -1;
        cursor = 0;
        noEffectStreak = 0;
        lockedFails = 0;
        sinceVerify = 0;
    }

    /** Methode a utiliser maintenant. applicable[i] : la methode i est possible sur cet ecran. */
    int choose(boolean[] applicable) {
        if (locked >= 0 && applicable[locked]) return locked;
        for (int k = 0; k < COUNT; k++) {
            int s = (cursor + k) % COUNT;
            if (applicable[s]) return s;
        }
        return LEGACY;
    }

    /** Faut-il verifier le resultat de cet appui ? */
    boolean wantsVerification() {
        if (locked < 0 || lockedFails > 0) return true;
        if (++sinceVerify >= VERIFY_EVERY) {
            sinceVerify = 0;
            return true;
        }
        return false;
    }

    void report(int strategy, int outcome) {
        switch (outcome) {
            case TextRules.OUT_LIKED:
            case TextRules.OUT_UNLIKED:      // l'appui agit physiquement : la methode fonctionne
                locked = strategy;
                noEffectStreak = 0;
                lockedFails = 0;
                break;
            case TextRules.OUT_NO_EFFECT:
                if (strategy == locked) {
                    lockedFails++;
                    if (lockedFails >= LOCKED_FAILS_TO_UNLOCK) {
                        locked = -1;
                        lockedFails = 0;
                        cursor = (strategy + 1) % COUNT;
                        noEffectStreak = 0;
                    }
                } else if (locked < 0) {
                    noEffectStreak++;
                    if (noEffectStreak >= NO_EFFECT_TO_SWITCH) {
                        cursor = (strategy + 1) % COUNT;
                        noEffectStreak = 0;
                    }
                }
                break;
            default:
                break;                        // inconnu : on ne change rien
        }
    }

    static String name(int s) {
        switch (s) {
            case CALIB: return "position calibrée";
            case LEGACY: return "méthode standard";
            case NODE_TAP: return "appui sur le bouton";
            case STRUCT_TAP: return "appui colonne de droite";
            case COORD_LONG: return "appui long aux coordonnées";
            default: return "?";
        }
    }
}
