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
        // --- anciens jetons (generation 1) : plus d'activation ; une licence deja active reste valable ---
        {
            byte[] anyDev = new byte[4];
            byte[] idO = new byte[8]; Arrays.fill(idO, (byte) 5);
            long now0 = 1_800_000_000_000L;
            LicenseLogic.State so = new LicenseLogic.State();
            LicenseCodec.Token oldDur = new LicenseCodec.Token(idO, 30, anyDev, true);
            check("ancien jeton duree : refuse", LicenseLogic.activate(so, oldDur, anyDev, now0, 0L) == LicenseLogic.A_OLD_TOKEN);
            check("ancien jeton : etat inchange", so.exp == 0L && so.used.isEmpty());
            long dayO = (now0 / LicenseLogic.DAY_MS) + 20;
            LicenseCodec.Token oldUntil = LicenseCodec.Token.until(idO, dayO, anyDev, true);
            check("ancien jeton date : refuse", LicenseLogic.activate(so, oldUntil, anyDev, now0, 0L) == LicenseLogic.A_OLD_TOKEN);
            check("ancien jeton date : etat inchange", so.exp == 0L);
            check("ancien jeton lie a un autre appareil : refuse comme ancien",
                    LicenseLogic.activate(so, new LicenseCodec.Token(idO, 7, new byte[]{9, 9, 9, 9}, true), anyDev, now0, 0L) == LicenseLogic.A_OLD_TOKEN);
            // licence deja active (activee avec un jeton actuel) : un ancien jeton ne la modifie pas, elle continue
            LicenseCodec.Token fresh = new LicenseCodec.Token(new byte[]{1, 1, 1, 1, 1, 1, 1, 1}, 10, anyDev, false);
            check("jeton actuel : accepte", LicenseLogic.activate(so, fresh, anyDev, now0, 0L) == LicenseLogic.A_OK);
            long expBefore = so.exp;
            check("ancien jeton sur licence active : refuse", LicenseLogic.activate(so, oldDur, anyDev, now0 + 1000L, 0L) == LicenseLogic.A_OLD_TOKEN);
            check("licence active inchangee par un ancien jeton", so.exp == expBefore
                    && LicenseLogic.status(so, now0 + 2000L) == LicenseLogic.ACTIVE);
        }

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


        // --- jetons a date limite : la date compte, pas le jour d'activation ---
        long tz = 3 * 3600_000L;                                            // Madagascar : UTC+3
        long day = java.time.LocalDate.of(2026, 12, 30).toEpochDay();
        LicenseCodec.Token until = LicenseCodec.Token.until(new byte[]{7, 7, 7, 7, 7, 7, 7, 7}, day, any);
        long endLocal = LicenseLogic.endOfDayMs(day, tz);
        check("fin du 30/12 a minuit local (21h00 UTC)", endLocal == java.time.LocalDate.of(2026, 12, 31).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli() - tz);
        long dec1 = java.time.LocalDate.of(2026, 12, 1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli();
        LicenseLogic.State d1 = new LicenseLogic.State();
        check("client neuf le 1er dec : active", LicenseLogic.activate(d1, until, me, dec1, tz) == LicenseLogic.A_OK);
        check("valable jusqu'a la date, pas 30 jours", d1.exp == endLocal);
        check("actif le 29/12", LicenseLogic.status(d1, endLocal - 2 * D) == LicenseLogic.ACTIVE);
        check("actif le 30/12 a 23h59", LicenseLogic.status(d1, endLocal - 60000L) == LicenseLogic.ACTIVE);
        check("expire a minuit", LicenseLogic.status(d1, endLocal) == LicenseLogic.EXPIRED);
        check("expire le 31/12", LicenseLogic.status(d1, endLocal + 1000L) == LicenseLogic.EXPIRED);
        // client qui active tard : la meme date de fin, pas plus
        LicenseLogic.State d2 = new LicenseLogic.State();
        long dec28 = dec1 + 27 * D;
        check("client neuf le 28/12 : active", LicenseLogic.activate(d2, until, me, dec28, tz) == LicenseLogic.A_OK);
        check("meme fin (2 jours seulement)", d2.exp == endLocal);
        // reinstallation / reactivation : aucun gain
        long before = d2.exp;
        check("re-saisie du meme jeton : accepte sans effet", LicenseLogic.activate(d2, until, me, dec28 + D, tz) == LicenseLogic.A_OK && d2.exp == before);
        LicenseLogic.State d3 = new LicenseLogic.State();   // donnees effacees
        LicenseLogic.activate(d3, until, me, dec28 + 1000, tz);
        check("apres effacement des donnees : meme fin", d3.exp == endLocal);
        // apres la date : refuse (client neuf OU ancien)
        long jan2 = endLocal + 2 * D;
        check("client neuf apres la date : refuse", LicenseLogic.activate(new LicenseLogic.State(), until, me, jan2, tz) == LicenseLogic.A_DATE_PASSED);
        check("ancien client apres la date : refuse", LicenseLogic.activate(d1, until, me, jan2, tz) == LicenseLogic.A_DATE_PASSED);
        check("rien n'est enregistre apres refus", new LicenseLogic.State().exp == 0L);
        // le jeton a date n'est jamais "brule"
        check("jeton a date non memorise comme utilise", !d1.hasUsed(until.idHex()));
        // lie a un appareil
        LicenseCodec.Token untilBound = LicenseCodec.Token.until(new byte[]{8, 8, 8, 8, 8, 8, 8, 8}, day, other);
        check("date limite liee : mauvais appareil", LicenseLogic.activate(new LicenseLogic.State(), untilBound, me, dec1, tz) == LicenseLogic.A_WRONG_DEVICE);
        // cumul avec une licence a duree plus longue : on garde la plus lointaine
        LicenseLogic.State d4 = new LicenseLogic.State();
        LicenseLogic.activate(d4, tok(1, 90, any), me, dec1, tz);
        long longExp = d4.exp;
        LicenseLogic.activate(d4, until, me, dec1 + D, tz);
        check("duree plus longue conservee", d4.exp == longExp);
        // licence courte puis date plus lointaine : etendue
        LicenseLogic.State d5 = new LicenseLogic.State();
        LicenseLogic.activate(d5, tok(1, 4, any), me, dec1, tz);
        LicenseLogic.activate(d5, until, me, dec1 + D, tz);
        check("date plus lointaine : etendue", d5.exp == endLocal);
        // horloge reculee : le 'recul' ne permet pas de depasser la date
        LicenseLogic.State d6 = new LicenseLogic.State();
        LicenseLogic.activate(d6, until, me, dec28, tz);
        LicenseLogic.status(d6, endLocal + D);
        check("apres la date : expire", LicenseLogic.status(d6, endLocal + D) == LicenseLogic.EXPIRED);
        check("recul apres la date : bloque (horloge)", LicenseLogic.status(d6, dec28) == LicenseLogic.CLOCK);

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
