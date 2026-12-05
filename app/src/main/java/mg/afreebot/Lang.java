package mg.afreebot;

import android.content.Context;

/** Langue de l'interface (francais par defaut, anglais en option). Choix enregistre dans Prefs. */
final class Lang {

    static final String FR = "fr";
    static final String EN = "en";

    /** Langue courante : lue une fois au demarrage (activite ou service), changee par le choix dans les parametres. */
    static volatile boolean en = false;

    private Lang() { }

    static void load(Context c) {
        en = EN.equals(new Prefs(c).lang());
    }

    /** Renvoie le texte francais ou anglais selon la langue choisie. */
    static String t(String fr, String enText) {
        return en ? enText : fr;
    }
}
