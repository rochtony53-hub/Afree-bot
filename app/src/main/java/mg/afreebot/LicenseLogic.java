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

    /** Applique un jeton deja verifie (signature OK). Modifie state seulement si A_OK. */
    static int activate(State s, LicenseCodec.Token t, byte[] myDeviceTag, long now) {
        if (t.isDeviceBound() && !Arrays.equals(t.device, myDeviceTag)) return A_WRONG_DEVICE;
        if (s.exp != 0L && now + CLOCK_TOLERANCE_MS < s.last) return A_CLOCK;
        if (s.hasUsed(t.idHex())) return A_ALREADY_USED;
        long base = s.exp > now ? s.exp : now;      // licence en cours : les jours s'ajoutent
        s.exp = base + t.days * DAY_MS;
        s.act = now;
        s.last = Math.max(s.last, now);
        s.used = s.used.isEmpty() ? t.idHex() : s.used + "," + t.idHex();
        return A_OK;
    }
}
