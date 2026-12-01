package mg.afreebot;

import java.util.*;

/** Tests JVM des regles de texte, du verdict d'appui et du choix de methode. */
public class RulesTest {
    static int total = 0, fails = 0;
    static void check(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC: " + name); } }
    static boolean like(String d, String t) { return TextRules.looksLikeLikeButton(TextRules.norm(d), TextRules.norm(t)); }

    public static void main(String[] a) {
        // ---- bouton j'aime (regles existantes) ----
        check("J'aime", like("J'aime", null));
        check("apostrophe typographique", like("J\u2019aime", null));
        check("Like", like("Like", null));
        check("53 likes", like("53 likes", null));
        check("Liked refuse", !like("Liked", null));
        check("Unlike refuse", !like("Unlike", null));
        check("Je n'aime plus refuse", !like("Je n'aime plus", null));
        check("Commentaires refuse", !like("Commentaires", null));
        check("legende longue avec love refusee", !like(null, "I love this amazing video about cooking today"));
        check("Shorts", TextRules.isShortsLabel("shorts"));
        check("Videos n'est pas Shorts", !TextRules.isShortsLabel("vid\u00e9os"));

        // ---- actualisation ----
        check("refresh", TextRules.isRefreshLabel("refresh"));
        check("Actualiser", TextRules.isRefreshLabel(TextRules.norm("Actualiser")));
        check("Actualiser la page", TextRules.isRefreshLabel(TextRules.norm("Actualiser la page")));
        check("Recharger", TextRules.isRefreshLabel(TextRules.norm("Recharger")));
        check("reload", TextRules.isRefreshLabel("reload"));
        check("Rafra\u00eechir", TextRules.isRefreshLabel(TextRules.norm("Rafra\u00eechir")));
        check("Actualites n'est pas actualiser", !TextRules.isRefreshLabel(TextRules.norm("Actualit\u00e9s")));
        check("texte long refuse", !TextRules.isRefreshLabel("ceci est une longue phrase qui contient refresh"));
        check("vide", !TextRules.isRefreshLabel("") && !TextRules.isRefreshLabel(null));
        check("seuil 0 = jamais", !TextRules.shouldRefresh(0, 99));
        check("9 sur 10 : non", !TextRules.shouldRefresh(10, 9));
        check("10 sur 10 : oui", TextRules.shouldRefresh(10, 10));
        check("12 sur 10 : oui", TextRules.shouldRefresh(10, 12));
        check("attente 1", TextRules.refreshWaitMs(1) == 2500L);
        check("attente 2", TextRules.refreshWaitMs(2) == 8000L);
        check("attente 3+", TextRules.refreshWaitMs(3) == 20000L && TextRules.refreshWaitMs(50) == 20000L);

        // ---- signature de video : jamais sur un pseudo seul ----
        check("pseudo + 'Video sans titre' => pas d'empreinte", TextRules.videoSignature(Arrays.asList("@user_b23c618ebd7e632b6c17", "vid\u00e9o sans titre")) == 0L);
        check("pseudo seul => pas d'empreinte", TextRules.videoSignature(Arrays.asList("@user_b23c618ebd7e632b6c17")) == 0L);
        check("legende propre => empreinte", TextRules.videoSignature(Arrays.asList("@alice", "recette de gateau au chocolat")) != 0L);
        check("pas de pseudo => pas d'empreinte", TextRules.videoSignature(Arrays.asList("recette de gateau au chocolat")) == 0L);
        long s1 = TextRules.videoSignature(Arrays.asList("@alice", "recette de gateau au chocolat"));
        long s2 = TextRules.videoSignature(Arrays.asList("@alice", "voyage a nosy be en famille"));
        check("deux legendes => deux empreintes", s1 != s2);
        check("empreinte stable", s1 == TextRules.videoSignature(Arrays.asList("@alice", "recette de gateau au chocolat")));

        // ---- compteur ----
        check("53", TextRules.parseCount("53") == 53);
        check("1 234", TextRules.parseCount("1 234") == 1234);
        check("1,234", TextRules.parseCount("1,234") == 1234);
        check("1.234.567", TextRules.parseCount("1.234.567") == 1234567);
        check("espace insecable", TextRules.parseCount("1\u00A0234") == 1234);
        check("0", TextRules.parseCount("0") == 0);
        check("1,2 k abrege", TextRules.parseCount("1,2 k") == -1);
        check("3M abrege", TextRules.parseCount("3M") == -1);
        check("texte", TextRules.parseCount("abc") == -1 && TextRules.parseCount("") == -1 && TextRules.parseCount(null) == -1);
        check("12 34 refuse", TextRules.parseCount("12 34") == -1);
        // colonne de droite de l'ecran d'exemple (1080x2400) : coeur 53, commentaire 1, plus bas = autres
        String[] tx = {"53", "1", "12", "@user_b23", "99"};
        int[] cx = {985, 985, 985, 200, 100};
        int[] cy = {1222, 1446, 2200, 2000, 1300};
        check("compteur de j'aime = 1er nombre de la colonne", TextRules.likeCountOf(tx, cx, cy, 1080, 2400) == 53);
        check("aucun nombre a droite", TextRules.likeCountOf(new String[]{"99"}, new int[]{100}, new int[]{1300}, 1080, 2400) == -1);
        check("nombre trop haut ignore", TextRules.likeCountOf(new String[]{"7"}, new int[]{985}, new int[]{200}, 1080, 2400) == -1);

        // ---- verdict d'un appui ----
        check("53 -> 54 = aime", TextRules.likeOutcome(53, 54, -1, -1) == TextRules.OUT_LIKED);
        check("53 -> 52 = retire", TextRules.likeOutcome(53, 52, -1, -1) == TextRules.OUT_UNLIKED);
        check("53 -> 53 = sans effet", TextRules.likeOutcome(53, 53, -1, -1) == TextRules.OUT_NO_EFFECT);
        check("53 -> 60 = inconnu", TextRules.likeOutcome(53, 60, -1, -1) == TextRules.OUT_UNKNOWN);
        check("compteur illisible = inconnu", TextRules.likeOutcome(-1, -1, -1, -1) == TextRules.OUT_UNKNOWN);
        check("etat 0 -> 1 = aime", TextRules.likeOutcome(-1, -1, 0, 1) == TextRules.OUT_LIKED);
        check("etat 1 -> 0 = retire", TextRules.likeOutcome(-1, -1, 1, 0) == TextRules.OUT_UNLIKED);
        check("etat prioritaire sur compteur", TextRules.likeOutcome(10, 10, 0, 1) == TextRules.OUT_LIKED);
        check("etat identique + compteur +1", TextRules.likeOutcome(10, 11, 0, 0) == TextRules.OUT_LIKED);

        // ---- verdict d'apres la couleur du coeur ----
        check("0% -> 70% = aime", TextRules.ratioOutcome(0.0f, 0.70f) == TextRules.OUT_LIKED);
        check("5% -> 30% (+25 pts) = aime", TextRules.ratioOutcome(0.05f, 0.30f) == TextRules.OUT_LIKED);
        check("2% -> 3% = sans effet", TextRules.ratioOutcome(0.02f, 0.03f) == TextRules.OUT_NO_EFFECT);
        check("10% -> 10% = sans effet", TextRules.ratioOutcome(0.10f, 0.10f) == TextRules.OUT_NO_EFFECT);
        check("5% -> 20% = incertain", TextRules.ratioOutcome(0.05f, 0.20f) == TextRules.OUT_UNKNOWN);
        check("couleur illisible = inconnu", TextRules.ratioOutcome(-1f, 0.5f) == TextRules.OUT_UNKNOWN && TextRules.ratioOutcome(0.1f, -1f) == TextRules.OUT_UNKNOWN);
        check("fusion : un seul connu", TextRules.mergeOutcome(TextRules.OUT_UNKNOWN, TextRules.OUT_LIKED) == TextRules.OUT_LIKED);
        check("fusion : accord", TextRules.mergeOutcome(TextRules.OUT_NO_EFFECT, TextRules.OUT_NO_EFFECT) == TextRules.OUT_NO_EFFECT);
        check("fusion : contradiction = inconnu", TextRules.mergeOutcome(TextRules.OUT_LIKED, TextRules.OUT_NO_EFFECT) == TextRules.OUT_UNKNOWN);
        check("fusion : tout inconnu", TextRules.mergeOutcome(TextRules.OUT_UNKNOWN, TextRules.OUT_UNKNOWN) == TextRules.OUT_UNKNOWN);

        // ---- apprentissage de la methode ----
        boolean[] all = {true, true, true, true, true};
        boolean[] noCal = {false, true, true, true, true};
        boolean[] noNode = {false, true, false, true, true};
        LikeLearner l = new LikeLearner(-1);
        check("sans calibrage : commence par la methode standard", l.choose(noCal) == LikeLearner.LEGACY);
        check("avec calibrage : commence par la position calibree", new LikeLearner(-1).choose(all) == LikeLearner.CALIB);
        check("on verifie tant qu'rien n'est retenu", l.wantsVerification());
        l.report(LikeLearner.LEGACY, TextRules.OUT_NO_EFFECT);
        check("1 echec : on garde", l.choose(noCal) == LikeLearner.LEGACY);
        l.report(LikeLearner.LEGACY, TextRules.OUT_NO_EFFECT);
        check("2 echecs : methode suivante", l.choose(noCal) == LikeLearner.NODE_TAP);
        l.report(LikeLearner.NODE_TAP, TextRules.OUT_UNKNOWN);
        check("inconnu : on garde", l.choose(noCal) == LikeLearner.NODE_TAP);
        l.report(LikeLearner.NODE_TAP, TextRules.OUT_LIKED);
        check("reussite : methode retenue", l.locked() == LikeLearner.NODE_TAP && l.choose(noCal) == LikeLearner.NODE_TAP);
        int verifs = 0;
        for (int i = 0; i < 45; i++) if (l.wantsVerification()) verifs++;
        check("retenue : verification 1 video sur " + LikeLearner.VERIFY_EVERY + " (" + verifs + ")", verifs == 45 / LikeLearner.VERIFY_EVERY);
        check("methode retenue inapplicable -> repli", l.choose(new boolean[]{false, true, false, true, true}) != LikeLearner.NODE_TAP);
        check("la retenue n'est pas perdue pour autant", l.locked() == LikeLearner.NODE_TAP);
        l.report(LikeLearner.NODE_TAP, TextRules.OUT_NO_EFFECT);
        check("1 echec retenue : on verifie a chaque video", l.wantsVerification());
        l.report(LikeLearner.NODE_TAP, TextRules.OUT_NO_EFFECT);
        l.report(LikeLearner.NODE_TAP, TextRules.OUT_NO_EFFECT);
        check("3 echecs : on oublie et on change", l.locked() == -1 && l.choose(all) != LikeLearner.NODE_TAP);
        LikeLearner u = new LikeLearner(-1);
        u.report(LikeLearner.COORD_LONG, TextRules.OUT_UNLIKED);
        check("un j'aime retire prouve que l'appui agit", u.locked() == LikeLearner.COORD_LONG);
        check("lecture depuis les preferences", new LikeLearner(3).locked() == 3 && new LikeLearner(9).locked() == -1 && new LikeLearner(-5).locked() == -1);
        // jamais de blocage : toutes methodes inapplicables
        check("rien d'applicable : repli standard", new LikeLearner(-1).choose(new boolean[5]) == LikeLearner.LEGACY);
        LikeLearner r = new LikeLearner(2); r.reset();
        check("reset", r.locked() == -1);
        // parcours complet sans calibrage ni noeud : toutes les methodes applicables sont essayees
        LikeLearner w = new LikeLearner(-1);
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < 12; i++) { int s = w.choose(noNode); seen.add(s); w.report(s, TextRules.OUT_NO_EFFECT); }
        check("toutes les methodes possibles sont essayees", seen.containsAll(Arrays.asList(LikeLearner.LEGACY, LikeLearner.STRUCT_TAP, LikeLearner.COORD_LONG)));
        check("jamais une methode inapplicable", !seen.contains(LikeLearner.CALIB) && !seen.contains(LikeLearner.NODE_TAP));

        System.out.println("Regles : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
