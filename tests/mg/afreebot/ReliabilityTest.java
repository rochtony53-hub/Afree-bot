package mg.afreebot;

/** v1.11.0 : taux de reussite, regles en ligne (rules.json), Rapport (masquage du jeton), mots ajoutes. */
public class ReliabilityTest {
    static int total = 0, fails = 0;
    static void check(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC: " + name); } }

    public static void main(String[] a) {
        // ---- Health ----
        Health h = new Health();
        check("H1 vide : pas de taux", h.ratePct() == -1 && !h.tooLow() && h.text().equals("-"));
        for (int i = 0; i < 9; i++) h.add(false);
        check("H2 9 echecs : pas encore de decision (10 videos minimum)", !h.tooLow() && h.size() == 9);
        h.add(false);
        check("H3 10 echecs : taux trop bas", h.tooLow() && h.ratePct() == 0);
        h.reset();
        check("H4 reset de la fenetre", h.size() == 0 && !h.tooLow() && h.sessionTotal() == 10);
        for (int i = 0; i < 10; i++) h.add(i < 6);
        check("H5 6/10 = 60 % : accepte (seuil 60)", !h.tooLow() && h.ratePct() == 60);
        h.reset();
        for (int i = 0; i < 10; i++) h.add(i < 5);
        check("H6 5/10 = 50 % : trop bas", h.tooLow());
        h.resetAll();
        for (int i = 0; i < 40; i++) h.add(true);
        check("H7 fenetre glissante de 15, tout reussi", h.size() == 15 && h.ratePct() == 100 && h.sessionTotal() == 40 && h.sessionOk() == 40);
        for (int i = 0; i < 15; i++) h.add(false);
        check("H8 les anciennes reussites sortent de la fenetre", h.okCount() == 0 && h.tooLow());
        check("H9 tooLow statique", Health.tooLow(3, 15, 10, 60) && !Health.tooLow(9, 15, 10, 60) && !Health.tooLow(0, 5, 10, 60) && !Health.tooLow(6, 10, 10, 60));
        check("H10 texte", new Health().text().equals("-"));
        Health hh = new Health(); hh.add(true); hh.add(false);
        check("H11 texte avec valeurs", hh.text().equals("1/2 (50 %)"));

        // ---- RulesJson ----
        String ok = "{\"version\":3,\"like_words\":[\"Mi Piace\",\"  gostei \",\"x\",\"ab\"],\"not_like_words\":[\"reporter\"],"
                + "\"liked_labels\":[\"J\\u2019aime d\\u00e9j\\u00e0\"],\"ad_words\":[\"promoted\",\"promoted\"],\"inconnu\":{\"a\":[1,2,{\"b\":null}]}}";
        RulesJson r = RulesJson.parse(ok);
        check("R1 version lue", r != null && r.version == 3);
        check("R2 mots nettoyes (minuscules, trim, >= 3 caracteres)", r != null && r.list("like_words").length == 2
                && r.list("like_words")[0].equals("mi piace") && r.list("like_words")[1].equals("gostei"));
        check("R3 apostrophe typographique normalisee", r != null && r.list("liked_labels")[0].equals("j'aime d\u00e9j\u00e0"));
        check("R4 doublons supprimes", r != null && r.list("ad_words").length == 1);
        check("R5 cle inconnue ignoree, liste absente = vide", r != null && r.list("liked_labels").length == 1 && RulesJson.parse("{\"version\":1}").list("like_words").length == 0);
        check("R6 JSON invalide refuse", RulesJson.parse("{") == null && RulesJson.parse("") == null && RulesJson.parse(null) == null
                && RulesJson.parse("[1,2]") == null && RulesJson.parse("{\"version\":1} xx") == null && RulesJson.parse("{\"version\":\"1\"}") == null);
        check("R7 version obligatoire (>= 1)", RulesJson.parse("{\"like_words\":[\"coucou\"]}") == null && RulesJson.parse("{\"version\":0}") == null);
        StringBuilder many = new StringBuilder("{\"version\":2,\"like_words\":[");
        for (int i = 0; i < 100; i++) many.append(i > 0 ? "," : "").append("\"mot").append(100 + i).append("\"");
        many.append("]}");
        check("R8 60 mots au maximum par liste", RulesJson.parse(many.toString()).list("like_words").length == RulesJson.MAX_WORDS);
        check("R9 mot trop long refuse", RulesJson.parse("{\"version\":1,\"like_words\":[\"" + "a".repeat(41) + "\"]}").list("like_words").length == 0);
        StringBuilder big = new StringBuilder("{\"version\":1,\"like_words\":[");
        for (int i = 0; i < 3000; i++) big.append("\"abcdefgh\",");
        big.append("\"zzz\"]}");
        check("R10 fichier trop gros refuse (> 20 Ko)", RulesJson.parse(big.toString()) == null);
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 50; i++) deep.append('[');
        check("R11 imbrication excessive refusee", RulesJson.parse("{\"version\":1,\"x\":" + deep + "}") == null);
        check("R12 sequences d'echappement", RulesJson.parse("{\"version\":1,\"like_words\":[\"gef\\u00e4llt mir\",\"a\\tb c\"]}").list("like_words")[0].equals("gef\u00e4llt mir"));

        // ---- mots ajoutes dans TextRules ----
        check("T0 sans ajout : « mi piace » est reconnu comme integre, « gostei » non", TextRules.looksLikeLikeButton("mi piace", "") && !TextRules.looksLikeLikeButton("gostei", ""));
        TextRules.setExtras(new String[]{"gostei", "mi sono piaciuti"}, new String[]{"reporter"}, new String[]{"adorado"}, new String[]{"promoted"});
        check("T1 mot ajoute reconnu comme bouton j'aime", TextRules.looksLikeLikeButton("gostei", ""));
        check("T2 mot ajoute « pas j'aime » respecte", !TextRules.looksLikeLikeButton("gostei reporter", ""));
        check("T3 libelle deja-aime ajoute", TextRules.looksLikedLabel("adorado", "") && !TextRules.looksLikedLabel("autre", ""));
        check("T4 mot de pub ajoute", TextRules.isAdLabel("promoted by x") && !TextRules.isAdLabel("hello world"));
        check("T5 les mots integres marchent toujours", TextRules.looksLikeLikeButton("j'aime", "") && !TextRules.looksLikeLikeButton("liked", "") && TextRules.isAdLabel("sponsorisé") );
        check("T6 compteur", TextRules.extrasCount() == 5);
        TextRules.setExtras(null, null, null, null);
        check("T7 retour a zero", TextRules.extrasCount() == 0 && !TextRules.looksLikeLikeButton("gostei", ""));

        // ---- ReportBuilder ----
        String tok = "ABCDEFGH-ABCDEFGH-ABCDEFGH-ABCDEFGH-ABCDEFGH-ABCDEFGH-ABCDEFGH-ABCDEFGH-ABCDEFGH-AB";
        String rep = new ReportBuilder().title("Rapport").kv("Jeton", tok).kv("Code appareil", "A1B2-C3D4").block("ligne avec " + tok + " au milieu").build();
        check("P1 jeton masque", !rep.contains("ABCDEFGH-ABCDEFGH") && rep.contains("[jeton masqué]"));
        check("P2 code appareil conserve", rep.contains("A1B2-C3D4"));
        check("P3 texte normal intact", ReportBuilder.redact("Cœur lu : like actif=true").equals("Cœur lu : like actif=true"));
        check("P4 firstLines", ReportBuilder.firstLines("a\nb\nc\nd\n", 2).equals("a\nb\n") && ReportBuilder.firstLines("a\nb", 5).equals("a\nb") && ReportBuilder.firstLines(null, 3).isEmpty());
        check("P5 mise en forme", new ReportBuilder().section("X").kv("k", null).build().contains("--- X ---") );

        System.out.println("Fiabilite : " + total + " verifications, " + fails + " echec(s)");
        if (fails > 0) System.exit(1);
    }
}
