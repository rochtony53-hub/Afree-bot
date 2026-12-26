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

        // ---- AFree ferme : ecran d'accueil / boite systeme ----
        check("lanceur Samsung", TextRules.isLauncherPackage("com.sec.android.app.launcher"));
        check("lanceur Xiaomi", TextRules.isLauncherPackage("com.miui.home"));
        check("lanceur Pixel", TextRules.isLauncherPackage("com.google.android.apps.nexuslauncher"));
        check("boite systeme", TextRules.isLauncherPackage("android"));
        check("AFree n'est pas un lanceur", !TextRules.isLauncherPackage("com.afree.app"));
        check("WhatsApp n'est pas un lanceur", !TextRules.isLauncherPackage("com.whatsapp"));
        check("vide n'est pas un lanceur", !TextRules.isLauncherPackage(""));

        // ---- bouton Reessayer (fil qui ne charge pas) ----
        check("Reessayer", TextRules.isRetryLabel(TextRules.norm("R\u00e9essayer")));
        check("Retry", TextRules.isRetryLabel(TextRules.norm("Retry")));
        check("Try again", TextRules.isRetryLabel(TextRules.norm("Try again")));
        check("phrase d'erreur n'est pas un bouton", !TextRules.isRetryLabel(TextRules.norm("R\u00e9essayez plus tard s'il vous pla\u00eet")));
        check("Commentaires n'est pas Reessayer", !TextRules.isRetryLabel(TextRules.norm("Commentaires")));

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

        // ---- ordre des taches melange + sac de commentaires ----
        {
            Random r2 = new Random(7);
            boolean seen[] = new boolean[6];
            boolean allOk = true;
            for (int i = 0; i < 300; i++) {
                int[] o = TextRules.orderTasks(7, true, r2);
                int sum = 0; for (int b : o) sum |= b;
                if (o.length != 3 || sum != 7) allOk = false;
                seen[(o[0] == 1 ? 0 : o[0] == 4 ? 2 : 4) + (o[1] > o[2] ? 1 : 0)] = true;
            }
            check("ordre melange : 3 taches, toujours completes", allOk);
            int distinct = 0; for (boolean b : seen) if (b) distinct++;
            check("ordre melange : plusieurs ordres differents", distinct >= 5);
            int[] fixed = TextRules.orderTasks(7, false, r2);
            check("sans melange : j'aime, commentaire, suivre", fixed[0] == 1 && fixed[1] == 4 && fixed[2] == 2);
            check("une seule tache", TextRules.orderTasks(2, true, r2).length == 1);
            int[] ord = {4, 1, 2};
            check("prochaine tache suit l'ordre", TextRules.nextTask(ord, 7) == 4 && TextRules.nextTask(ord, 3) == 1 && TextRules.nextTask(ord, 2) == 2 && TextRules.nextTask(ord, 0) == 0);
            List<String> pool = Arrays.asList("a", "b", "c", "d", "e", "f", "g", "h", "i", "j");
            boolean bagOk = true;
            String last = "";
            Set<String> used = new HashSet<>();
            for (int k = 0; k < 50; k++) {
                List<String> bag = TextRules.refillBag(pool, r2, last);
                if (bag.size() != 10 || new HashSet<>(bag).size() != 10) bagOk = false;
                if (bag.get(0).equals(last)) bagOk = false;
                last = bag.get(bag.size() - 1);
                used.addAll(bag);
            }
            check("sac : chaque modele une fois par tour, pas de repetition au raccord", bagOk && used.size() == 10);
            check("sac d'un seul modele", TextRules.refillBag(Arrays.asList("x"), r2, "x").size() == 1);
        }

        // ---- ordre equilibre des taches (3 taches : toutes les permutations, jamais la meme 1re tache d'affilee) ----
        {
            Random rb = new Random(11);
            ArrayList<int[]> bag = new ArrayList<>();
            int[] last = null;
            boolean firstDiffers = true, notSame = true, complete = true;
            Set<String> seen6 = new HashSet<>();
            for (int i = 0; i < 600; i++) {
                int[] o = TextRules.balancedOrder(7, bag, last, rb);
                int sum = 0; for (int b : o) sum |= b;
                if (o.length != 3 || sum != 7) complete = false;
                if (last != null && o[0] == last[0]) firstDiffers = false;
                if (last != null && Arrays.equals(o, last)) notSame = false;
                if (i < 6) seen6.add(Arrays.toString(o));
                last = o;
            }
            check("ordre equilibre : 3 taches completes", complete);
            check("ordre equilibre : 1re tache jamais identique a la video precedente", firstDiffers);
            check("ordre equilibre : jamais le meme ordre deux fois de suite", notSame);
            check("ordre equilibre : les 6 ordres sortent dans les 6 premieres videos ou presque", seen6.size() >= 5);
            // equilibre : sur 600 videos, chaque tache est 1re environ 1 fois sur 3
            int[] firsts = new int[8];
            bag.clear(); last = null;
            for (int i = 0; i < 600; i++) { last = TextRules.balancedOrder(7, bag, last, rb); firsts[last[0]]++; }
            check("ordre equilibre : chaque tache est 1re ~200 fois sur 600", firsts[1] > 160 && firsts[2] > 160 && firsts[4] > 160);
            // 2 taches : alternance stricte
            bag.clear(); last = null;
            boolean alt = true;
            for (int i = 0; i < 40; i++) {
                int[] o = TextRules.balancedOrder(5, bag, last, rb);
                if (o.length != 2 || (o[0] | o[1]) != 5) alt = false;
                if (last != null && o[0] == last[0]) alt = false;
                last = o;
            }
            check("ordre equilibre : 2 taches alternent", alt);
            // changement d'ensemble de taches : le sac est renouvele
            int[] o3 = TextRules.balancedOrder(3, bag, last, rb);
            check("ordre equilibre : sac renouvele quand les taches changent", o3.length == 2 && (o3[0] | o3[1]) == 3);
            check("ordre equilibre : 1 tache", TextRules.balancedOrder(2, new ArrayList<int[]>(), null, rb).length == 1);
        }

        // ---- bouton orange (envoyer) dans une zone de capture ----
        {
            int w = 100, h = 40;
            int[] px = new int[w * h];
            Arrays.fill(px, 0xFF101010);
            int[] none = TextRules.orangeBlob(px, w, h, 500, 2000, 50);
            check("zone sans orange : 0", none[0] == 0 && none[1] == -1);
            for (int y = 10; y < 30; y++) for (int x = 70; x < 90; x++) px[y * w + x] = 0xFFFF7A01;   // bouton 20x20
            int[] blob = TextRules.orangeBlob(px, w, h, 500, 2000, 50);
            check("bouton orange : 400 pixels", blob[0] == 400);
            check("bouton orange : centre en coordonnees d'ecran", blob[1] == 500 + 79 && blob[2] == 2000 + 19);
            int[] tiny = TextRules.orangeBlob(px, w, h, 0, 0, 1000);
            check("trop peu d'orange : ignore", tiny[0] == 0);
        }

        // ---- erreur d'envoi du commentaire + couleur du bouton Suivre ----
        check("Unable to post comment", TextRules.isPostErrorDialog(Arrays.asList("unable to post comment", "please try again in a moment.", "ok")));
        check("Please try again in a moment seul", TextRules.isPostErrorDialog(Arrays.asList("please try again in a moment.")));
        check("Unable to update the like", TextRules.isLikeErrorDialog(Arrays.asList("unable to update the like",
                "check your connection and try again. if the connection was interrupted, refresh the video first to check whether your like was saved.", "ok")));
        check("Unable to update the like n'est pas erreur commentaire", !TextRules.isPostErrorDialog(Arrays.asList("unable to update the like",
                "check your connection and try again. if the connection was interrupted, refresh the video first to check whether your like was saved.", "ok")));
        check("pas d'erreur j'aime sur une page video normale", !TextRules.isLikeErrorDialog(Arrays.asList("2 likes \u2022 0 comments", "add a public comment")));
        check("erreur j'aime n'est pas erreur commentaire", !TextRules.isPostErrorDialog(Arrays.asList("unable to like the video", "please try again later.")));
        check("feuille de commentaires normale : pas d'erreur", !TextRules.isPostErrorDialog(Arrays.asList("commentaires", "write a comment")));
        check("erreur commentaire n'est pas erreur j'aime", !TextRules.isLikeErrorDialog(Arrays.asList("unable to post comment", "please try again in a moment.")));
        check("Suivre orange plein (77 %) : a toucher", TextRules.isFollowButtonOrange(5644, 7316));
        check("Suivre gris (0 %) : deja suivi", !TextRules.isFollowButtonOrange(0, 7316));
        check("Suivre : contour orange seul (5 %) : deja suivi", !TextRules.isFollowButtonOrange(360, 7316));
        check("Suivre : zone vide", !TextRules.isFollowButtonOrange(10, 0));

        // ---- modes Video / Chaine : lecture des listes (textes vus sur les captures d'AFree) ----
        check("carte video : playgame \u2022 2 likes \u2022 0 comments", TextRules.isVideoInfoLine("playgame \u2022 2 likes \u2022 0 comments"));
        check("carte video : Larcam \u2022 33 likes \u2022 0 comments", TextRules.isVideoInfoLine("larcam \u2022 33 likes \u2022 0 comments"));
        check("carte video : 1 like \u2022 1 comment", TextRules.isVideoInfoLine("bob \u2022 1 like \u2022 1 comment"));
        check("detail video : '2 likes \u2022 0 comments' sans chaine est quand meme une ligne info", TextRules.isVideoInfoLine("2 likes \u2022 0 comments"));
        check("titre n'est pas une ligne info", !TextRules.isVideoInfoLine("untitled video") && !TextRules.isVideoInfoLine("k\u00ednh c\u01b0\u1eddng l\u1ef1c"));
        check("chaine de la carte", "playgame".equals(TextRules.infoChannel("playgame \u2022 2 likes \u2022 0 comments")));
        check("carte video en francais : Betto \u2022 95 mentions J'aime \u2022 0 commentaires",
                TextRules.isVideoInfoLine("betto \u2022 95 mentions j'aime \u2022 0 commentaires")
                && TextRules.isVideoInfoLine("user_de47b6033aefcf08be47 \u2022 8 mentions j'aime \u2022 0 comm\u2026")
                && TextRules.isVideoInfoLine("8 mentions j'aime \u2022 0 commentaires"));
        check("titre francais n'est pas une ligne info", !TextRules.isVideoInfoLine("vid\u00e9o sans titre"));
        check("followers francais : abonn\u00e9s", TextRules.isFollowersLine("2.8k abonn\u00e9s") && TextRules.isFollowersLine("547 abonn\u00e9s")
                && TextRules.isFollowersLine("6 abonn\u00e9s"));
        check("info tolerante : autre langue", TextRules.isVideoInfoLineLoose("playgame \u2022 2 me gusta \u2022 0 comentarios")
                && TextRules.isVideoInfoLineLoose("bob | 12 | 3") && !TextRules.isVideoInfoLineLoose("untitled video")
                && !TextRules.isVideoInfoLineLoose("2 likes"));
        check("chaine tolerante : autre langue", TextRules.isFollowersLineLoose("116 seguidores") && TextRules.isFollowersLineLoose("2.1k abonn\u00e9s")
                && !TextRules.isFollowersLineLoose("catherine") && !TextRules.isFollowersLineLoose("12 jours de suite ici"));
        check("lignes followers", TextRules.isFollowersLine("116 followers") && TextRules.isFollowersLine("2.1k followers") && TextRules.isFollowersLine("0 followers") && TextRules.isFollowersLine("1 follower"));
        check("followers : pas un libelle seul", !TextRules.isFollowersLine("followers") && !TextRules.isFollowersLine("following") && !TextRules.isFollowersLine("catherine"));
        check("compteurs seuls", TextRules.isCountOnly("2") && TextRules.isCountOnly("0") && TextRules.isCountOnly("1.2k") && !TextRules.isCountOnly("00:00") && !TextRules.isCountOnly("2 likes"));
        check("page video detail", TextRules.isVideoDetail(Arrays.asList("playgame", "add a public comment", "2 likes \u2022 0 comments")));
        check("liste videos : pas une page detail", !TextRules.isVideoDetail(Arrays.asList("shorts", "videos", "channels")));
        check("bouton chaine : Follow", TextRules.channelFollowState("follow") == 1);
        check("bouton chaine : Following", TextRules.channelFollowState("following") == 2);
        check("bouton chaine : autre", TextRules.channelFollowState("2.1k") == 0 && TextRules.channelFollowState("afree official") == 0);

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
        check("5% -> 20% (+15 pts) = aime (coeur seul orange)", TextRules.ratioOutcome(0.05f, 0.20f) == TextRules.OUT_LIKED);
        check("60% -> 3% = j'aime retire", TextRules.ratioOutcome(0.60f, 0.03f) == TextRules.OUT_UNLIKED);
        check("20% -> 2% = j'aime retire (coeur seul orange)", TextRules.ratioOutcome(0.20f, 0.02f) == TextRules.OUT_UNLIKED);
        check("5% -> 9% = incertain", TextRules.ratioOutcome(0.05f, 0.09f) == TextRules.OUT_UNKNOWN);
        check("avant inconnu, apres orange = aime", TextRules.ratioOutcome(-1f, 0.5f, 0.15f) == TextRules.OUT_LIKED);
        check("avant inconnu, apres pale = inconnu (jamais conclure)", TextRules.ratioOutcome(-1f, 0.02f, 0.15f) == TextRules.OUT_UNKNOWN);
        check("apres illisible = inconnu", TextRules.ratioOutcome(0.1f, -1f) == TextRules.OUT_UNKNOWN && TextRules.ratioOutcome(-1f, -1f) == TextRules.OUT_UNKNOWN);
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


        // ---- seuil "deja aime" adaptatif et couleur ambigue ----
        check("seuil par defaut", TextRules.likedThreshold(0f) == TextRules.RATIO_LIKED);
        check("seuil : coeur seul orange (19%) -> 9,5%", Math.abs(TextRules.likedThreshold(0.19f) - 0.095f) < 0.001f);
        check("seuil : cercle orange (62%) -> 31%", Math.abs(TextRules.likedThreshold(0.62f) - 0.31f) < 0.001f);
        check("seuil : plafonne a 35%", TextRules.likedThreshold(0.95f) == 0.35f);
        check("seuil : jamais sous 8%", TextRules.likedThreshold(0.06f) >= 0.08f);
        check("fond neutre : ratio du coeur garde", TextRules.effectiveRatio(0.60f, 0.02f) == 0.60f);
        check("fond orange et coeur pas plus orange : ambigu", TextRules.effectiveRatio(0.40f, 0.45f) == TextRules.RATIO_AMBIGUOUS);
        check("fond orange mais coeur nettement plus orange : garde", TextRules.effectiveRatio(0.80f, 0.35f) == 0.80f);
        check("capture illisible", TextRules.effectiveRatio(-1f, 0.5f) == -1f);
        int[] ring = new int[41 * 41];
        for (int i = 0; i < ring.length; i++) ring[i] = 0xFF101010;
        check("anneau neutre", TextRules.orangeRingRatio(ring, 41, 41, 0, 0, 20, 20, 8, 18) == 0f);
        for (int i = 0; i < ring.length; i++) ring[i] = 0xFFFF7A01;
        check("anneau orange", TextRules.orangeRingRatio(ring, 41, 41, 0, 0, 20, 20, 8, 18) > 0.99f);

        // ---- publicite / ecran sans video : aucun clic ----
        check("Sponsored = pub", TextRules.isAdLabel("sponsored"));
        check("Publicite = pub", TextRules.isAdLabel(TextRules.norm("Publicit\u00e9")));
        check("En savoir plus = pub", TextRules.isAdLabel("en savoir plus"));
        check("legende normale n'est pas une pub", !TextRules.isAdLabel("recette de gateau au chocolat"));
        check("texte long ignore", !TextRules.isAdLabel("ceci est un texte tres long qui parle de publicite et de plein de choses"));
        // ecran des captures (1080x2400) : pseudo en bas a gauche, compteurs 30 et 0 a droite
        String[] vt = {"shorts", "videos", "channels", "@curlyronde_mg", "vid\u00e9o sans titre", "30", "0"};
        int[] vx = {180, 540, 900, 340, 180, 985, 985};
        int[] vy = {2065, 2065, 2065, 1842, 1945, 1226, 1451};
        check("vraie video : 2 preuves", TextRules.videoEvidence(vt, vx, vy, 1080, 2400) == 2);
        check("pseudo seul : 1 preuve", TextRules.videoEvidence(new String[]{"@alice"}, new int[]{300}, new int[]{1800}, 1080, 2400) == 1);
        check("un seul compteur : pas de preuve", TextRules.videoEvidence(new String[]{"12"}, new int[]{985}, new int[]{1200}, 1080, 2400) == 0);
        String[] at = {"sponsoris\u00e9", "installer", "ouvrir"};
        check("publicite sans bouton/compteurs : aucune preuve", TextRules.videoEvidence(at, new int[]{500, 500, 500}, new int[]{900, 1500, 1900}, 1080, 2400) == 0);
        check("classe : video", TextRules.classifyScreen(false, false, 2, 0) == TextRules.KIND_VIDEO);
        check("classe : bouton coeur seul suffit", TextRules.classifyScreen(false, true, 0, 0) == TextRules.KIND_VIDEO);
        check("classe : rien = pas de video", TextRules.classifyScreen(false, false, 0, 0) == TextRules.KIND_NONE);
        check("classe : pub prioritaire meme avec preuves", TextRules.classifyScreen(true, true, 2, 5) == TextRules.KIND_AD);
        check("pseudo seul (publicite avec @marque) : aucun clic", TextRules.classifyScreen(false, false, 1, 0) == TextRules.KIND_NONE);
        check("pseudo seul + 1 icone : aucun clic", TextRules.classifyScreen(false, false, 1, 1) == TextRules.KIND_NONE);
        check("pseudo + 2 icones de colonne : video", TextRules.classifyScreen(false, false, 1, 2) == TextRules.KIND_VIDEO);
        check("pub detectee dans la liste", TextRules.isAdScreen(Arrays.asList("sponsored", "x")) && !TextRules.isAdScreen(Arrays.asList("shorts")));

        // ---- fin du fil : empreinte d'ecran ----
        String[] f1 = {"8:31", "@a", "vid\u00e9o sans titre", "30", "0"};
        int[] fy = {60, 1842, 1945, 1226, 1451};
        long fa = TextRules.screenFingerprint(f1, fy, 2400);
        check("heure de la barre d'etat ignoree", fa == TextRules.screenFingerprint(new String[]{"8:32", "@a", "vid\u00e9o sans titre", "30", "0"}, fy, 2400));
        check("compteur different = ecran different", fa != TextRules.screenFingerprint(new String[]{"8:31", "@a", "vid\u00e9o sans titre", "31", "0"}, fy, 2400));
        check("ecran vide = 0", TextRules.screenFingerprint(new String[]{"8:31"}, new int[]{60}, 2400) == 0L);
        check("fil bloque apres 3", !TextRules.feedStuck(2) && TextRules.feedStuck(3));

        // ---- packages ----
        check("Chrome = navigateur", TextRules.isBrowserPackage("com.android.chrome"));
        check("Play Store = a quitter", TextRules.isBrowserPackage("com.android.vending"));
        check("Firefox", TextRules.isBrowserPackage("org.mozilla.firefox"));
        check("WhatsApp n'est pas un navigateur", !TextRules.isBrowserPackage("com.whatsapp"));
        check("Gboard = clavier", TextRules.isImePackage("com.google.android.inputmethod.latin"));
        check("AFree n'est pas un clavier", !TextRules.isImePackage("com.afree.app"));

        // ---- taches ----
        java.util.Random rr = new java.util.Random(7);
        check("aucune tache cochee = j'aime", TextRules.planTasks(false, false, false, false, rr) == TextRules.T_LIKE);
        check("tout coche sans hasard = tout", TextRules.planTasks(true, true, true, false, rr) == 7);
        check("j'aime seul", TextRules.planTasks(true, false, false, true, rr) == TextRules.T_LIKE);
        boolean sawAll = false, sawPartial = false, neverEmpty = true, onlyChecked = true;
        for (int i = 0; i < 300; i++) {
            int m = TextRules.planTasks(true, false, true, true, rr);
            if (m == 0) neverEmpty = false;
            if ((m & TextRules.T_FOLLOW) != 0) onlyChecked = false;
            if (m == 5) sawAll = true; else sawPartial = true;
        }
        check("aleatoire : jamais vide", neverEmpty);
        check("aleatoire : jamais une tache non cochee", onlyChecked);
        check("aleatoire : melanges varies", sawAll && sawPartial);

        // ---- commentaires ----
        check("10 exemples standard", TextRules.DEFAULT_COMMENTS.length == 10 && TextRules.parseComments(TextRules.defaultCommentsText()).size() == 10);
        check("lignes vides ignorees", TextRules.parseComments("a\n\n  \nb\r\nc ").size() == 3);
        check("commentaire coupe a 200", TextRules.parseComments(new String(new char[500]).replace('\0', 'x')).get(0).length() == 200);
        check("limite 100", TextRules.parseComments(new String(new char[300]).replace("\0", "a\n")).size() == 100);
        java.util.List<String> pool = Arrays.asList("un", "deux", "trois");
        boolean noRepeat = true;
        String last = "";
        for (int i = 0; i < 200; i++) { String c = TextRules.pickComment(pool, rr, last); if (c.equals(last)) noRepeat = false; last = c; }
        check("jamais deux fois le meme d'affilee", noRepeat);
        check("un seul commentaire possible", TextRules.pickComment(Arrays.asList("seul"), rr, "seul").equals("seul"));
        check("liste vide", TextRules.pickComment(new ArrayList<String>(), rr, "").isEmpty());
        check("feuille : champ", TextRules.isCommentSheet(Arrays.asList("write a comment...")));
        check("feuille : vide", TextRules.isCommentSheet(Arrays.asList("be the first to leave a comment")));
        check("feuille : fr", TextRules.isCommentSheet(Arrays.asList("\u00e9crire un commentaire...")));
        check("fil normal : pas une feuille", !TextRules.isCommentSheet(Arrays.asList("30", "0", "@a", "vid\u00e9o sans titre")));
        check("titre", TextRules.isCommentTitle("comments") && TextRules.isCommentTitle("commentaires") && !TextRules.isCommentTitle("0"));
        check("envoyer", TextRules.isSendLabel("send") && TextRules.isSendLabel("envoyer") && !TextRules.isSendLabel("partager"));
        check("fermer", TextRules.isCloseLabel("close") && TextRules.isCloseLabel("fermer") && TextRules.isCloseLabel("x") && !TextRules.isCloseLabel("comments"));

        // ---- suivre : jamais "se desabonner" ----
        check("Follow = suivre", TextRules.isFollowLabel("follow") && TextRules.isFollowLabel("suivre"));
        check("Following n'est pas Suivre", !TextRules.isFollowLabel("following") && TextRules.isFollowedLabel("following"));
        check("Followers n'est pas Suivre", !TextRules.isFollowLabel("followers"));
        check("Abonnements n'est pas Suivre", !TextRules.isFollowLabel("abonnements") && !TextRules.isFollowLabel("abonn\u00e9s"));
        check("Unfollow n'est pas Suivre", !TextRules.isFollowLabel("unfollow"));
        check("cle de pseudo stable et non nulle", TextRules.keyOf("@a") == TextRules.keyOf("@a") && TextRules.keyOf("@a") != 0L && TextRules.keyOf("") == 0L && TextRules.keyOf("@a") != TextRules.keyOf("@b"));


        // ---- scenarios "j'aime deja donne" : on ne doit JAMAIS laisser un j'aime retire ----
        // 1) coeur deja orange (cercle entier, 62 %) : saute avant tout appui
        check("S1: 62% >= seuil par defaut -> deja aime", 0.62f >= TextRules.likedThreshold(0f));
        // 2) coeur deja orange mais seul le coeur est colore (19 %) : saute aussi
        check("S2: 19% >= seuil par defaut -> deja aime", 0.19f >= TextRules.likedThreshold(0f));
        // 3) coeur blanc (3 %) : pas aime, on appuie
        check("S3: 3% < seuil -> on appuie", 0.03f < TextRules.likedThreshold(0f));
        // 4) etat inconnu avant l'appui, la video etait deja aimee : l'appui retire le j'aime
        int c4 = TextRules.mergeOutcome(TextRules.ratioOutcome(-1f, 0.02f, 0.15f), TextRules.likeOutcome(31, 30, -1, -1));
        check("S4: inconnu + compteur 31 -> 30 = j'aime retire (a remettre)", c4 == TextRules.OUT_UNLIKED);
        // 5) la couleur n'avait pas ete reconnue (coeur seul 20 %), le compteur confirme le retrait
        int c5 = TextRules.mergeOutcome(TextRules.ratioOutcome(0.20f, 0.02f, 0.15f), TextRules.likeOutcome(31, 30, -1, -1));
        check("S5: 20% -> 2% et compteur -1 = retire", c5 == TextRules.OUT_UNLIKED);
        // 6) vrai nouveau j'aime
        int c6 = TextRules.mergeOutcome(TextRules.ratioOutcome(0.02f, 0.60f, 0.15f), TextRules.likeOutcome(30, 31, -1, -1));
        check("S6: vrai j'aime confirme par couleur et compteur", c6 == TextRules.OUT_LIKED);
        // 7) preuves contradictoires : on ne conclut pas (mais on ne compte pas de faux "retire")
        int c7 = TextRules.mergeOutcome(TextRules.ratioOutcome(0.02f, 0.60f, 0.15f), TextRules.likeOutcome(30, 29, -1, -1));
        check("S7: contradiction = inconnu", c7 == TextRules.OUT_UNKNOWN);
        // 8) appui sans effet (compteur et couleur inchanges)
        int c8 = TextRules.mergeOutcome(TextRules.ratioOutcome(0.02f, 0.03f, 0.15f), TextRules.likeOutcome(30, 30, -1, -1));
        check("S8: sans effet", c8 == TextRules.OUT_NO_EFFECT);
        // 9) apprentissage : apres un vrai j'aime a 19 %, un coeur a 12 % est deja aime
        float thr9 = TextRules.likedThreshold(0.19f);
        check("S9: seuil appris < 12 % et > 5 %", thr9 < 0.12f && thr9 > 0.05f);

        // 10) mode Ultra : vitesses (un seul appui par video)
        check("U1: vitesse inconnue -> Rapide", TextRules.ultraSpeed(-1) == 1 && TextRules.ultraSpeed(3) == 1 && TextRules.ultraSpeed(99) == 1);
        check("U2: vitesses 0/1/2 conservees", TextRules.ultraSpeed(0) == 0 && TextRules.ultraSpeed(1) == 1 && TextRules.ultraSpeed(2) == 2);
        for (int sp = 0; sp < TextRules.ULTRA_SPEEDS; sp++) check("U3: attente positive (vitesse " + sp + ")", TextRules.ultraSettleMs(sp) > 0);
        check("U4: Max plus rapide que Rapide plus rapide que Sur",
                TextRules.ultraSettleMs(0) < TextRules.ultraSettleMs(1) && TextRules.ultraSettleMs(1) < TextRules.ultraSettleMs(2));

        // 11) Ultra : la video a-t-elle change ? (jamais 2 appuis sur la meme video)
        check("V1: meme signature = pas change", !TextRules.ultraVideoChanged(111L, 111L, 5L, 6L));
        check("V2: autre signature = change (meme si l'empreinte est pareille)", TextRules.ultraVideoChanged(222L, 111L, 5L, 5L));
        check("V3: sans signature, meme empreinte = pas change", !TextRules.ultraVideoChanged(0L, 111L, 5L, 5L));
        check("V4: sans signature, empreinte differente = change", TextRules.ultraVideoChanged(0L, 0L, 5L, 6L));
        check("V5: ecran illisible (empreinte 0) = on ne bloque pas", TextRules.ultraVideoChanged(0L, 0L, 0L, 6L));
        check("V6: on attend d'abord", TextRules.ultraSameAction(1, 0) == TextRules.ULTRA_WAIT
                && TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS, 0) == TextRules.ULTRA_WAIT);
        check("V7: puis on redefile (jamais un 2e appui)", TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS + 1, 0) == TextRules.ULTRA_RESWIPE
                && TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS + 1, 1) == TextRules.ULTRA_RESWIPE);
        check("V8: apres 2 defilements inutiles on laisse la logique du fil",
                TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS + 1, TextRules.ULTRA_MAX_RESWIPES) == TextRules.ULTRA_GIVEUP);

        // 12) Ultra : ne pas retirer un j'aime deja pose
        float thr = TextRules.likedThreshold(0.6f);
        // v1.10.9 : garde-fou « toujours liker »
        check("F1: 3 videos sans appui -> pas encore force", !TextRules.shouldForceLike(3));
        check("F2: 4 videos sans appui -> force", TextRules.shouldForceLike(4) && TextRules.shouldForceLike(20));
        check("F3: aucun appui = compteur 0 -> pas force", !TextRules.shouldForceLike(0));
        check("F4: bouton « Favori » / « Curtir » reconnus comme j'aime", TextRules.looksLikeLikeButton("favori", "") && TextRules.looksLikeLikeButton("curtir", ""));
        check("F5: « Déjà aimé » / « Unlike » jamais pris pour le bouton", !TextRules.looksLikeLikeButton("déjà aimé", "") && !TextRules.looksLikeLikeButton("unlike", ""));
        check("L1: coeur orange -> on ne touche pas", TextRules.ultraSkipLiked(0.9f, thr));
        check("L2: coeur vide -> on appuie", !TextRules.ultraSkipLiked(0.02f, thr));
        check("L3: illisible (-1) -> on appuie", !TextRules.ultraSkipLiked(-1f, thr));
        check("L4: ambigu -> on appuie", !TextRules.ultraSkipLiked(TextRules.RATIO_AMBIGUOUS, thr));

        // 13) Suivre : on reste jusqu'a validation, jamais de 2e appui pendant le chargement
        check("F1: Following pas encore stable -> attendre", TextRules.followDecision(2, 300, 1, 0) == TextRules.F_WAIT
                && TextRules.followDecision(2, 900, 1, TextRules.FOLLOW_HOLD_MS - 1) == TextRules.F_WAIT);
        check("F2: Following stable -> confirme", TextRules.followDecision(2, 2000, 1, TextRules.FOLLOW_HOLD_MS) == TextRules.F_CONFIRM);
        check("F3: encore Follow apres 2 s -> on attend (chargement)", TextRules.followDecision(1, 2200, 1, 0) == TextRules.F_WAIT
                && TextRules.followDecision(1, TextRules.FOLLOW_RETAP_MS - 1, 1, 0) == TextRules.F_WAIT);
        check("F4: encore Follow apres 7 s -> 2e appui", TextRules.followDecision(1, TextRules.FOLLOW_RETAP_MS, 1, 0) == TextRules.F_RETAP);
        check("F5: 2 appuis puis 7 s -> abandon", TextRules.followDecision(1, TextRules.FOLLOW_RETAP_MS, 2, 0) == TextRules.F_GIVEUP);

        // 14) v1.10.10 : la video ne defile pas -> defilement renforce, jamais un 2e appui sur la meme video
        check("S1: niveau 0 = geste habituel", TextRules.swipeLevelFor(0) == 0 && TextRules.swipeLevelFor(-3) == 0);
        check("S2: les niveaux montent puis plafonnent a 3", TextRules.swipeLevelFor(1) == 1 && TextRules.swipeLevelFor(2) == 2
                && TextRules.swipeLevelFor(3) == 3 && TextRules.swipeLevelFor(9) == 3);
        check("S3: niveau 0 : duree donnee inchangee, arrivee 0,10-0,14 (v1.10.12 : bien plus long qu'avant, 0,26-0,32)",
                TextRules.swipeMs(0, 117, 50) == 117 && Math.abs(TextRules.swipeEndY(0, 0f) - 0.10f) < 1e-6f
                && Math.abs(TextRules.swipeEndY(0, 1f) - 0.14f) < 1e-6f && TextRules.swipeEndY(0, 1f) < 0.26f);
        check("S4: niveau 1 = long et lent (300-399 ms, arrivee 0,065-0,095)",
                TextRules.swipeMs(1, 117, 0) == 300 && TextRules.swipeMs(1, 117, 99) == 399
                && TextRules.swipeEndY(1, 0f) >= 0.065f - 1e-6f && TextRules.swipeEndY(1, 1f) <= 0.095f + 1e-6f);
        check("S5: niveaux 2 et 3 = tres lent (520-668 ms, arrivee 0,035-0,065)",
                TextRules.swipeMs(2, 117, 0) == 520 && TextRules.swipeMs(3, 117, 99) == 668
                && TextRules.swipeEndY(2, 0f) >= 0.035f - 1e-6f && TextRules.swipeEndY(3, 1f) <= 0.065f + 1e-6f);
        boolean slower = true, longer = true;
        for (int lv = 1; lv <= 3; lv++) {
            slower &= TextRules.swipeMs(lv, 117, 0) > 209;                               // plus lent que le geste Ultra (160-209 ms)
            longer &= TextRules.swipeEndY(lv, 1f) < TextRules.swipeEndY(0, 0f);          // plus long que le geste habituel
        }
        check("S6: chaque niveau renforce est plus lent ET plus long que l'habituel", slower && longer);
        check("S7: valeurs aleatoires hors plage = pas de depassement",
                TextRules.swipeMs(1, 117, 500) == 399 && TextRules.swipeMs(2, 117, -4) == 520
                && TextRules.swipeEndY(1, 5f) <= 0.095f + 1e-6f && TextRules.swipeEndY(1, -5f) >= 0.065f - 1e-6f);
        check("S8: on actualise le fil apres 6 defilements renforces",
                !TextRules.stuckShouldRefresh(TextRules.STUCK_REFRESH_AFTER - 1) && TextRules.stuckShouldRefresh(TextRules.STUCK_REFRESH_AFTER));
        check("S9: apres un 1er defilement refait, on attend moitie moins avant d'insister",
                TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS / 2, 1) == TextRules.ULTRA_WAIT
                && TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS / 2 + 1, 1) == TextRules.ULTRA_RESWIPE
                && TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS / 2 + 1, 0) == TextRules.ULTRA_WAIT);
        check("S10: apres 2 defilements refaits : on abandonne l'attente (la video n'est pas retouchee, defilement renforce)",
                TextRules.ultraSameAction(TextRules.ULTRA_SAME_READS / 2 + 1, TextRules.ULTRA_MAX_RESWIPES) == TextRules.ULTRA_GIVEUP);
        // escalade complete : 2 defilements refaits (niveaux 1, 2) puis 4 passes bloquees (niveaux 3, 3, 3 puis actualisation)
        int stuck = 0, refreshAt = -1;
        StringBuilder ladder = new StringBuilder();
        for (int i = 0; i < 12 && refreshAt < 0; i++) {
            stuck++;
            if (TextRules.stuckShouldRefresh(stuck)) refreshAt = stuck; else ladder.append(TextRules.swipeLevelFor(stuck));
        }
        check("S11: l'escalade monte 1,2,3,3,3 puis actualise (sans boucle infinie) : " + ladder, ladder.toString().equals("12333") && refreshAt == 6);

        // 15) v1.10.11 : balayage plus long, jamais d'appui sur un coeur deja donne
        boolean baseOk = true;
        for (int rq = 0; rq < 1000; rq++) {
            int bu = TextRules.swipeBaseMs(true, false, rq), bf = TextRules.swipeBaseMs(false, true, rq), bn = TextRules.swipeBaseMs(false, false, rq);
            baseOk &= bu >= 160 && bu <= 209 && bf >= 190 && bf <= 264 && bn >= 280 && bn <= 469;
        }
        check("W1: durees du geste habituel : Ultra 160-209, rapide 190-264, normal 280-469 ms", baseOk);
        check("W2: le geste habituel (<= 209 ms en Ultra) reste plus rapide que le niveau 1 (>= 300 ms)",
                TextRules.swipeBaseMs(true, false, 999) < TextRules.swipeMs(1, 0, 0));
        boolean startOk = true;
        for (int i = 0; i <= 10; i++) {
            float sy = TextRules.swipeStartY(i / 10f);
            startOk &= sy >= 0.84f - 1e-6f && sy <= 0.87f + 1e-6f && (sy - TextRules.swipeEndY(0, 1f)) >= 0.70f;
        }
        check("W4: le doigt parcourt au moins 70 % de la hauteur (plus de la moitie de la page : la video « prend »)", startOk);
        check("W3: depart de zone : niveau 0 = habituel (0), puis 3 zones differentes (centre, gauche, droite)",
                TextRules.swipeAltX(0) == 0f && TextRules.swipeAltX(1) == 0.50f && TextRules.swipeAltX(2) == 0.30f
                && TextRules.swipeAltX(3) == 0.62f && TextRules.swipeAltX(7) == 0.62f);
        check("K1: video deja aimee (outcome 2) ou appui fait (outcome 1) : jamais « suspect »", !TextRules.noTapIsSuspicious(2) && !TextRules.noTapIsSuspicious(1));
        check("K2: aucune action (outcome 0) : suspect", TextRules.noTapIsSuspicious(0));
        check("K3: bouton coche -> on ne touche pas, meme si « eviter les doublons » est coupe",
                TextRules.ultraSkipReason(true, false, false) == TextRules.SKIP_CHECKED
                && TextRules.ultraSkipReason(true, true, true) == TextRules.SKIP_CHECKED);
        check("K4: video deja aimee par le bot (memoire) -> on ne touche pas",
                TextRules.ultraSkipReason(false, true, true) == TextRules.SKIP_MEMORY);
        check("K5: memoire ignoree si « eviter les doublons » est coupe ; video nouvelle -> on appuie",
                TextRules.ultraSkipReason(false, true, false) == TextRules.SKIP_NONE
                && TextRules.ultraSkipReason(false, false, true) == TextRules.SKIP_NONE
                && TextRules.ultraSkipReason(false, false, false) == TextRules.SKIP_NONE);
        // fil qui boucle sur des videos deja aimees : 40 videos de suite sans appui VOLONTAIRE -> le mode « toujours liker » ne se declenche jamais
        int streak = 0;
        boolean forced = false;
        for (int i = 0; i < 40; i++) {
            int outcome = 2;                                                    // « deja aimee »
            if (TextRules.noTapIsSuspicious(outcome)) streak++;
            if (TextRules.shouldForceLike(streak)) forced = true;
        }
        check("K6: 40 videos deja aimees de suite : aucun appui force (aucun j'aime retire)", !forced && streak == 0);
        streak = 0;
        for (int i = 0; i < 4; i++) if (TextRules.noTapIsSuspicious(0)) streak++;
        check("K7: 4 ecrans sans action inexpliquee de suite : le garde-fou reste actif", TextRules.shouldForceLike(streak));


        // 16) v1.10.12 : le commentaire doit etre VRAIMENT parti avant de quitter la feuille
        check("C1: texte encore dans le champ : on attend (jamais de sortie anticipee), meme apres 5,9 s",
                TextRules.commentDecision(true, false, 0, 1) == TextRules.C_WAIT && TextRules.commentDecision(true, false, 5900, 1) == TextRules.C_WAIT);
        check("C2: texte toujours la apres 6 s : 2e appui (une seule fois), puis abandon sans compter",
                TextRules.commentDecision(true, false, 6000, 1) == TextRules.C_RETAP && TextRules.commentDecision(true, false, 6000, 2) == TextRules.C_GIVEUP);
        check("C3: champ vide + commentaire visible dans la liste : confirme apres 1,2 s (pas avant)",
                TextRules.commentDecision(false, true, 1100, 1) == TextRules.C_WAIT && TextRules.commentDecision(false, true, 1200, 1) == TextRules.C_CONFIRM);
        check("C4: champ vide mais pas encore visible : on patiente jusqu'a 3,5 s puis on confirme",
                TextRules.commentDecision(false, false, 3400, 1) == TextRules.C_WAIT && TextRules.commentDecision(false, false, 3500, 1) == TextRules.C_CONFIRM);
        boolean noEarly = true;
        for (long ms = 0; ms < 1200; ms += 100)
            noEarly &= TextRules.commentDecision(false, true, ms, 1) != TextRules.C_CONFIRM && TextRules.commentDecision(true, true, ms, 1) != TextRules.C_CONFIRM;
        check("C5: jamais de confirmation avant 1,2 s apres l'appui", noEarly);
        // v1.10.13 : libelles « deja aime »
        check("L1: Unlike / Liked / Aime / Je n'aime plus = deja aime",
                TextRules.looksLikedLabel("unlike", "") && TextRules.looksLikedLabel("liked", "") && TextRules.looksLikedLabel("aim\u00e9", "")
                && TextRules.looksLikedLabel("je n'aime plus", "") && TextRules.looksLikedLabel("", "d\u00e9j\u00e0 aim\u00e9") && TextRules.looksLikedLabel("remove like", ""));
        check("L2: J'aime / Like / Cœur (non aime) ne sont PAS « deja aime »",
                !TextRules.looksLikedLabel("j'aime", "") && !TextRules.looksLikedLabel("like", "") && !TextRules.looksLikedLabel("c\u0153ur", "") && !TextRules.looksLikedLabel("", ""));
        check("L3: Dislike, Commentaires, Partager, « Aime par X » ne sont pas le bouton aime",
                !TextRules.looksLikedLabel("dislike", "") && !TextRules.looksLikedLabel("liked comments", "") && !TextRules.looksLikedLabel("partager", "")
                && !TextRules.looksLikedLabel("aim\u00e9 par marie et 12 autres personnes qui aiment", "") && !TextRules.looksLikedLabel("liked by marie", ""));
        check("L4: un long texte de legende n'est jamais pris pour le bouton", !TextRules.looksLikedLabel("cette video m'a vraiment aim\u00e9e merci beaucoup a tous", ""));
        check("L5: le libelle « Unlike » n'est PAS un bouton j'aime a toucher (avant : perdu puis 1re icone touchee)",
                !TextRules.looksLikeLikeButton("unlike", "") && TextRules.looksLikedLabel("unlike", ""));
        check("L6: bouton deja aime (via libelle) => ultra saute, meme sans memoire", TextRules.ultraSkipReason(true, false, true) == TextRules.SKIP_CHECKED);
        // v1.10.15 : mode unique « pro »
        final long D = TextRules.PRO_DWELL_MS;
        check("P1: v1.11.2 coeur vide present, actif et stable : appui tout de suite, sans attendre que la video demarre", TextRules.proDecide(true, 0, 0, 0, 0, 0, D) == TextRules.PRO_TAP
                && TextRules.proDecide(true, 100, 0, 0, 0, 0, D) == TextRules.PRO_TAP);
        check("P1b: v1.11.2 coeur pas pret (absent / inactif / ecran qui bouge) : jamais d'appui", TextRules.proDecide(false, 0, 0, 0, 0, 0, D) == TextRules.PRO_WAIT
                && TextRules.proDecide(false, 2000, 0, 0, 0, 0, D) == TextRules.PRO_WAIT);
        check("P2: bouton pas disponible (inactif / absent) : on attend, jamais d'appui", TextRules.proDecide(false, 5000, 0, 0, 0, 0, D) == TextRules.PRO_WAIT);
        check("P3: video prete et coeur vide : appui", TextRules.proDecide(true, 900, 0, 0, 0, 0, D) == TextRules.PRO_TAP);
        check("P4: deja orange avant tout appui : on ne touche pas", TextRules.proDecide(true, 100, 0, 0, 1, 0, D) == TextRules.PRO_ALREADY);
        check("P5: orange apres l'appui : confirme (on peut defiler)", TextRules.proDecide(true, 1500, 1, 500, 1, 0, D) == TextRules.PRO_CONFIRMED);
        check("P6: pas orange 0,6 s apres l'appui : on NE rappuie PAS (le coeur peut tarder)", TextRules.proDecide(true, 1500, 1, 600, 0, 1, D) == TextRules.PRO_WAIT);
        check("P7: 1 seule lecture vide apres 1 s : on attend encore une lecture", TextRules.proDecide(true, 2500, 1, 1100, 0, 1, D) == TextRules.PRO_WAIT);
        check("P8: 2 lectures vides apres 1 s : bouton pas pret, on rappuie", TextRules.proDecide(true, 3000, 1, 1600, 0, 2, D) == TextRules.PRO_TAP);
        check("P9: 2 lectures vides mais bouton inactif : on attend", TextRules.proDecide(false, 3000, 1, 1600, 0, 2, D) == TextRules.PRO_WAIT);
        check("P10: v1.11.1 apres 4 appuis sans orange : plus d'abandon, on attend 20 s puis une nouvelle serie",
                TextRules.proDecide(true, 9000, 4, 2000, 0, 2, D) == TextRules.PRO_WAIT
                && TextRules.proDecide(true, 90000, 4, 19999, 0, 2, D) == TextRules.PRO_WAIT
                && TextRules.proDecide(true, 90000, 4, 20000, 0, 2, D) == TextRules.PRO_TAP
                && TextRules.proDecide(false, 90000, 4, 25000, 0, 2, D) == TextRules.PRO_WAIT);
        check("P11: v1.11.1 AUCUNE limite de temps : 14 s, 5 min, 1 h : on attend (jamais d'abandon, jamais de defilement sans j'aime)",
                TextRules.proDecide(false, 14001, 0, 0, 0, 0, D) == TextRules.PRO_WAIT
                && TextRules.proDecide(false, 300000, 0, 0, 0, 0, D) == TextRules.PRO_WAIT
                && TextRules.proDecide(true, 15000, 1, 500, 0, 0, D) == TextRules.PRO_WAIT
                && TextRules.proDecide(false, 3600000, 0, 0, -1, 0, D) == TextRules.PRO_WAIT);
        check("P11b: v1.11.1 le bouton devient disponible apres 5 min : appui, puis confirmation orange",
                TextRules.proDecide(true, 300000, 0, 0, 0, 0, D) == TextRules.PRO_TAP
                && TextRules.proDecide(true, 301000, 1, 500, 1, 0, D) == TextRules.PRO_CONFIRMED);
        check("P11c: v1.11.1 delai entre le j'aime et le defilement : 0,1 s au plus", TextRules.PRO_AFTER_LIKE_MS == 100);
        check("P12: aucune preuve possible apres l'appui : « envoye » seulement apres 0,8 s", TextRules.proDecide(true, 2000, 1, 400, -1, 0, D) == TextRules.PRO_WAIT
                && TextRules.proDecide(true, 2000, 1, 900, -1, 0, D) == TextRules.PRO_SENT);
        check("P13: orange tardif (1,7 s) apres un rappui : confirme, pas de 3e appui", TextRules.proDecide(true, 4000, 2, 1700, 1, 0, D) == TextRules.PRO_CONFIRMED);
        check("P14: coeur inconnu avant appui, video prete : appui (Android sans lecture)", TextRules.proDecide(true, 500, 0, 0, -1, 0, TextRules.PRO_DWELL_BLIND_MS) == TextRules.PRO_TAP
                && TextRules.proDecide(true, 300, 0, 0, -1, 0, TextRules.PRO_DWELL_BLIND_MS) == TextRules.PRO_WAIT);
        System.out.println("Regles : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
