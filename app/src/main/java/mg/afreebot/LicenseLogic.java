package mg.afreebot;

import java.util.Arrays;

/**
 * Regles de la licence (Java pur, testable) : duree a partir de l'activation, jeton a usage
 * unique, cumul des jours, detection d'une horloge reculee, jeton lie a un appareil.
 */
final class LicenseLogic {

    // Etats
    static final int NONE = 0;
    static final int ACTIVE = 1;
    static final int EXPIRED = 2;
    static final int CLOCK = 3;

    // Resultats d'activation
    static final int A_OK = 0;
    static final int A_WRONG_DEVICE = 3;
    static final int A_ALREADY_USED = 4;
    static final int A_CLOCK = 5;
    static final int A_DATE_PASSED = 7;
    static final int A_OLD_TOKEN = 8;       // jeton de generation 1 : plus accepte (AfreeBot >= 1.9.18)

    static final long DAY_MS = 86400000L;
    static final long CLOCK_TOLERANCE_MS = 5 * 60 * 1000L;

    private LicenseLogic() {}

    static final class State {
        long exp;                 // fin de la licence (ms), 0 = jamais activee
        long act;                 // derniere activation
        long last;                // dernier instant vu (anti-recul d'horloge)
        String used = "";         // identifiants de jetons deja utilises (separes par des virgules)

        boolean hasUsed(String id) {
            if (used.isEmpty()) return false;
            for (String p : used.split(",")) if (p.equals(id)) return true;
            return false;
        }
    }

    /** Etat a l'instant now. Fait avancer state.last (jamais reculer). */
    static int status(State s, long now) {
        if (s.exp == 0L) return NONE;
        if (now + CLOCK_TOLERANCE_MS < s.last) return CLOCK;
        if (now > s.last) s.last = now;
        return now < s.exp ? ACTIVE : EXPIRED;
    }

    /** Fin du dernier jour valable (inclus) d'un jeton a date limite, a l'heure locale (tzOffsetMs). */
    static long endOfDayMs(long untilEpochDay, long tzOffsetMs) {
        return (untilEpochDay + 1) * DAY_MS - tzOffsetMs;
    }

    /**
     * Applique un jeton deja verifie (signature OK). Modifie state seulement si A_OK.
     * Jeton a duree : les jours comptent depuis l'activation, usage unique, cumul.
     * Jeton a date limite : valable jusqu'a cette date quelle que soit l'activation ; reutilisable
     * sans effet (on ne peut pas gagner de temps en le ressaisissant), refuse apres la date.
     */
    static int activate(State s, LicenseCodec.Token t, byte[] myDeviceTag, long now, long tzOffsetMs) {
        if (t.legacy) return A_OLD_TOKEN;     // anciens jetons : plus d'activation (une licence deja active reste valable)
        if (t.isDeviceBound() && !Arrays.equals(t.device, myDeviceTag)) return A_WRONG_DEVICE;
        if (s.exp != 0L && now + CLOCK_TOLERANCE_MS < s.last) return A_CLOCK;
        if (t.absolute) {
            long end = endOfDayMs(t.untilEpochDay, tzOffsetMs);
            if (now >= end) return A_DATE_PASSED;
            s.exp = Math.max(s.exp, end);
            s.act = now;
            s.last = Math.max(s.last, now);
            return A_OK;
        }
        if (s.hasUsed(t.idHex())) return A_ALREADY_USED;
        long base = s.exp > now ? s.exp : now;      // licence en cours : les jours s'ajoutent
        s.exp = base + t.days * DAY_MS;
        s.act = now;
        s.last = Math.max(s.last, now);
        s.used = s.used.isEmpty() ? t.idHex() : s.used + "," + t.idHex();
        return A_OK;
    }

    /** Compatibilite : fuseau UTC. */
    static int activate(State s, LicenseCodec.Token t, byte[] myDeviceTag, long now) {
        return activate(s, t, myDeviceTag, now, 0L);
    }
}
