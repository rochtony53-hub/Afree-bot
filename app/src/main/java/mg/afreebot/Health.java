package mg.afreebot;

/**
 * v1.11.0 : taux de reussite du j'aime sur les dernieres videos (fenetre glissante).
 * Un appui confirme (ou envoye sans preuve possible) = reussite ; abandon apres 14 s = echec.
 * « Deja aime » n'entre pas dans le calcul. Classe pure (testable sans Android).
 */
final class Health {
    static final int WINDOW = 15;          // nombre de videos prises en compte
    static final int MIN_SAMPLES = 10;     // pas de decision avant 10 videos
    static final int MIN_RATE_PCT = 60;    // en dessous : arret automatique (si le reglage est actif)

    private final boolean[] ring = new boolean[WINDOW];
    private int count;
    private int pos;
    private int total;
    private int totalOk;

    synchronized void add(boolean ok) {
        ring[pos] = ok;
        pos = (pos + 1) % WINDOW;
        if (count < WINDOW) count++;
        total++;
        if (ok) totalOk++;
    }

    synchronized void reset() { count = 0; pos = 0; }
    synchronized void resetAll() { count = 0; pos = 0; total = 0; totalOk = 0; }

    synchronized int size() { return count; }

    synchronized int okCount() {
        int n = 0;
        for (int i = 0; i < count; i++) if (ring[i]) n++;
        return n;
    }

    /** Pourcentage de reussite dans la fenetre, -1 s'il n'y a encore rien. */
    synchronized int ratePct() { return count == 0 ? -1 : Math.round(okCount() * 100f / count); }

    synchronized int sessionTotal() { return total; }
    synchronized int sessionOk() { return totalOk; }

    /** Vrai si la fenetre contient assez de videos et que le taux est sous le seuil. */
    synchronized boolean tooLow() { return tooLow(okCount(), count, MIN_SAMPLES, MIN_RATE_PCT); }

    static boolean tooLow(int ok, int size, int minSamples, int minPct) {
        if (size < minSamples) return false;
        return ok * 100 < minPct * size;
    }

    synchronized String text() {
        if (count == 0) return "-";
        return okCount() + "/" + count + " (" + ratePct() + " %)";
    }
}
