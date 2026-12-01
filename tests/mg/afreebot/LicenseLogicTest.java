package mg.afreebot;

import java.util.Arrays;

/** Regles de licence : duree depuis l'activation, usage unique, cumul, horloge, appareil. */
public class LicenseLogicTest {
    static int total = 0, fails = 0;
    static void check(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC: " + name); } }
    static final long D = LicenseLogic.DAY_MS;

    static LicenseCodec.Token tok(int idByte, int days, byte[] dev) {
        byte[] id = new byte[8]; Arrays.fill(id, (byte) idByte);
        return new LicenseCodec.Token(id, days, dev);
    }

    public static void main(String[] a) {
        byte[] any = new byte[4];
        byte[] me = {1, 2, 3, 4};
        byte[] other = {9, 9, 9, 9};
        long t0 = 1_800_000_000_000L;

        // --- jamais active ---
        LicenseLogic.State s = new LicenseLogic.State();
        check("neuf : aucune licence", LicenseLogic.status(s, t0) == LicenseLogic.NONE);

        // --- un jeton jamais utilise n'expire pas : peu importe quand il a ete cree ---
        LicenseCodec.Token t30 = tok(1, 30, any);
        long muchLater = t0 + 400 * D;               // active plus d'un an apres sa creation
        check("jeton ancien mais neuf : active", LicenseLogic.activate(s, t30, me, muchLater) == LicenseLogic.A_OK);
        check("duree comptee depuis l'activation", s.exp == muchLater + 30 * D);
        check("actif juste apres", LicenseLogic.status(s, muchLater + 1) == LicenseLogic.ACTIVE);
        check("actif le dernier jour", LicenseLogic.status(s, muchLater + 30 * D - 1000) == LicenseLogic.ACTIVE);
        check("expire a l'echeance exacte", LicenseLogic.status(s, muchLater + 30 * D) == LicenseLogic.EXPIRED);
        check("expire apres", LicenseLogic.status(s, muchLater + 31 * D) == LicenseLogic.EXPIRED);

        // --- usage unique : meme apres expiration ---
        check("meme jeton refuse (expire)", LicenseLogic.activate(s, t30, me, muchLater + 40 * D) == LicenseLogic.A_ALREADY_USED);
        check("rien n'a change apres le refus", s.exp == muchLater + 30 * D);
        LicenseLogic.State s2 = new LicenseLogic.State();
        check("1re fois OK", LicenseLogic.activate(s2, t30, me, t0) == LicenseLogic.A_OK);
        check("meme jeton refuse (encore actif)", LicenseLogic.activate(s2, tok(1, 30, any), me, t0 + D) == LicenseLogic.A_ALREADY_USED);
        check("autre jeton accepte", LicenseLogic.activate(s2, tok(2, 4, any), me, t0 + D) == LicenseLogic.A_OK);

        // --- cumul : un jeton active pendant une licence en cours ajoute ses jours ---
        LicenseLogic.State s3 = new LicenseLogic.State();
        LicenseLogic.activate(s3, tok(1, 30, any), me, t0);
        LicenseLogic.activate(s3, tok(2, 4, any), me, t0 + 10 * D);
        check("cumul : 30 j + 4 j", s3.exp == t0 + 34 * D);
        // jeton active apres expiration : repart de maintenant (pas de jours perdus ni gagnes)
        LicenseLogic.State s4 = new LicenseLogic.State();
        LicenseLogic.activate(s4, tok(1, 4, any), me, t0);
        LicenseLogic.status(s4, t0 + 20 * D);
        LicenseLogic.activate(s4, tok(2, 7, any), me, t0 + 20 * D);
        check("apres expiration : repart de maintenant", s4.exp == t0 + 27 * D);
        check("puis actif", LicenseLogic.status(s4, t0 + 21 * D) == LicenseLogic.ACTIVE);

        // --- appareil ---
        LicenseLogic.State s5 = new LicenseLogic.State();
        check("jeton lie, mauvais appareil", LicenseLogic.activate(s5, tok(5, 30, other), me, t0) == LicenseLogic.A_WRONG_DEVICE);
        check("rien d'enregistre apres refus", s5.exp == 0L && s5.used.isEmpty());
        check("jeton lie, bon appareil", LicenseLogic.activate(s5, tok(5, 30, me), me, t0) == LicenseLogic.A_OK);
        check("jeton libre, n'importe quel appareil", LicenseLogic.activate(new LicenseLogic.State(), tok(6, 30, any), other, t0) == LicenseLogic.A_OK);
        // un jeton refuse a cause de l'appareil n'est PAS brule : il reste utilisable ailleurs
        LicenseLogic.State s6 = new LicenseLogic.State();
        LicenseLogic.activate(s6, tok(7, 30, other), me, t0);
        check("jeton non brule apres refus d'appareil", !s6.hasUsed(tok(7, 30, other).idHex()));

        // --- horloge reculee ---
        LicenseLogic.State s7 = new LicenseLogic.State();
        LicenseLogic.activate(s7, tok(1, 30, any), me, t0);
        LicenseLogic.status(s7, t0 + 10 * D);                       // on a vu le jour 10
        check("retour au jour 2 : horloge reculee", LicenseLogic.status(s7, t0 + 2 * D) == LicenseLogic.CLOCK);
        check("l'heure ne recule jamais", s7.last == t0 + 10 * D);
        check("activation refusee pendant le recul", LicenseLogic.activate(s7, tok(2, 30, any), me, t0 + 2 * D) == LicenseLogic.A_CLOCK);
        check("tolerance de 4 min", LicenseLogic.status(s7, t0 + 10 * D - 4 * 60000L) == LicenseLogic.ACTIVE);
        check("hors tolerance (6 min)", LicenseLogic.status(s7, t0 + 10 * D - 6 * 60000L) == LicenseLogic.CLOCK);
        check("retour a l'heure : de nouveau actif", LicenseLogic.status(s7, t0 + 10 * D + 1000) == LicenseLogic.ACTIVE);
        // reculer l'horloge pour prolonger ne marche pas : on ne peut pas "regagner" des jours
        LicenseLogic.State s8 = new LicenseLogic.State();
        LicenseLogic.activate(s8, tok(1, 4, any), me, t0);
        LicenseLogic.status(s8, t0 + 5 * D);                        // expire
        check("expire", LicenseLogic.status(s8, t0 + 5 * D) == LicenseLogic.EXPIRED);
        check("recul vers la periode valide : bloque", LicenseLogic.status(s8, t0 + 1 * D) == LicenseLogic.CLOCK);

        // --- identifiants ---
        LicenseLogic.State s9 = new LicenseLogic.State();
        for (int i = 1; i <= 50; i++) LicenseLogic.activate(s9, tok(i, 1, any), me, t0 + i);
        boolean all = true;
        for (int i = 1; i <= 50; i++) all &= s9.hasUsed(tok(i, 1, any).idHex());
        check("50 identifiants memorises", all && !s9.hasUsed(tok(99, 1, any).idHex()));
        check("pas de confusion de prefixe", !s9.hasUsed("01"));

        System.out.println("Licence : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
