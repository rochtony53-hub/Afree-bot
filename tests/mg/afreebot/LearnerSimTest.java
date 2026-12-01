package mg.afreebot;

/**
 * Simule differents telephones : seules certaines methodes d'appui agissent vraiment.
 * Verifie que le bot trouve la bonne methode en quelques videos, puis s'y tient.
 */
public class LearnerSimTest {
    static int total = 0, fails = 0;
    static void check(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC: " + name); } }

    /** works[s] : la methode s agit vraiment ; app : methodes possibles ; observable : le resultat est verifiable. */
    static int[] run(boolean[] works, boolean[] app, boolean observable, int videos, LikeLearner l) {
        int likes = 0, firstGoodAt = -1;
        for (int v = 0; v < videos; v++) {
            int s = l.choose(app);
            boolean verify = l.wantsVerification();
            boolean effect = works[s];
            if (effect) { likes++; if (firstGoodAt < 0) firstGoodAt = v; }
            if (verify) l.report(s, observable ? (effect ? TextRules.OUT_LIKED : TextRules.OUT_NO_EFFECT) : TextRules.OUT_UNKNOWN);
        }
        return new int[]{likes, firstGoodAt};
    }

    public static void main(String[] a) {
        boolean[] all = {true, true, true, true, true};
        boolean[] noCal = {false, true, true, true, true};
        boolean[] noNode = {false, true, false, true, true};
        boolean[] none = {false, false, false, false, false};

        // A) telephone "normal" : la methode standard marche
        LikeLearner l = new LikeLearner(-1);
        int[] r = run(new boolean[]{false, true, false, false, false}, noCal, true, 100, l);
        check("A: 100 j'aime sur 100 videos", r[0] == 100);
        check("A: methode standard retenue", l.locked() == LikeLearner.LEGACY);

        // B) le clic d'accessibilite est ignore, l'appui sur le bouton marche
        l = new LikeLearner(-1);
        r = run(new boolean[]{false, false, true, false, false}, noCal, true, 100, l);
        check("B: methode retenue = appui sur le bouton", l.locked() == LikeLearner.NODE_TAP);
        check("B: bonne methode trouvee en 4 videos max (" + r[1] + ")", r[1] >= 0 && r[1] <= 4);
        check("B: >= 95 j'aime sur 100 (" + r[0] + ")", r[0] >= 95);

        // C) bouton introuvable par description : seule la colonne de droite marche
        l = new LikeLearner(-1);
        r = run(new boolean[]{false, false, false, true, false}, noNode, true, 100, l);
        check("C: methode retenue = colonne de droite", l.locked() == LikeLearner.STRUCT_TAP);
        check("C: >= 95 j'aime sur 100 (" + r[0] + ")", r[0] >= 95);

        // D) positions par defaut fausses, mais l'utilisateur a calibre : la position calibree marche
        l = new LikeLearner(-1);
        r = run(new boolean[]{true, false, false, false, false}, all, true, 100, l);
        check("D: position calibree retenue d'emblee", l.locked() == LikeLearner.CALIB && r[0] == 100);

        // E) seul l'appui long aux coordonnees marche, sans bouton ni colonne
        l = new LikeLearner(-1);
        r = run(new boolean[]{false, false, false, false, true}, noNode, true, 100, l);
        check("E: appui long retenu", l.locked() == LikeLearner.COORD_LONG);
        check("E: >= 90 j'aime sur 100 (" + r[0] + ")", r[0] >= 90);

        // F) resultat non verifiable : on garde la methode standard (aucun saut au hasard)
        l = new LikeLearner(-1);
        r = run(new boolean[]{false, true, false, false, false}, noCal, false, 100, l);
        check("F: non verifiable -> reste sur la methode standard", l.locked() == -1 && r[0] == 100);

        // G) rien ne marche : jamais de blocage ni d'exception, et on essaie tout
        l = new LikeLearner(-1);
        r = run(none, all, true, 60, l);
        check("G: aucun j'aime mais pas de blocage", r[0] == 0);

        // H) la methode retenue cesse de marcher (mise a jour d'AFree) : on reapprend
        l = new LikeLearner(LikeLearner.LEGACY);
        run(new boolean[]{false, true, false, false, false}, noCal, true, 30, l);
        check("H: retenue avant la panne", l.locked() == LikeLearner.LEGACY);
        r = run(new boolean[]{false, false, true, false, false}, noCal, true, 60, l);
        check("H: nouvelle methode retrouvee", l.locked() == LikeLearner.NODE_TAP);
        check("H: >= 45 j'aime sur 60 apres la panne (" + r[0] + ")", r[0] >= 45);

        System.out.println("Simulation : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
