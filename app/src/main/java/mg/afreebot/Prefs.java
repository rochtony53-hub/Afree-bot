package mg.afreebot;

import android.content.Context;
import android.content.SharedPreferences;

/** Reglages et compteurs persistants. Toutes les valeurs lues sont bornees. */
final class Prefs {

    private static final String FILE = "afreebot";

    // Valeurs par defaut
    static final int DEF_MIN_DELAY_MS = 300;     // 0,3 s : vitesse par defaut
    static final int DEF_MAX_DELAY_MS = 300;
    static final boolean DEF_FAST_MODE = true;
    static final int DEF_LIKE_PERCENT = 100;
    static final int DEF_MAX_LIKES = 0;          // 0 = illimite
    static final int DEF_PAUSE_EVERY = 0;        // 0 = pas de pause
    static final int DEF_PAUSE_MIN_S = 20;
    static final int DEF_PAUSE_MAX_S = 60;
    static final int DEF_ENTRY_TAPS = 2;
    static final int DEF_LIKE_X_PERMILLE = 914;  // 91,4 % de la largeur
    static final int DEF_LIKE_Y_PERMILLE = 469;  // 46,9 % de la hauteur
    static final boolean DEF_COORD_FALLBACK = true;
    static final int DEF_REFRESH_AFTER = 10;     // actualiser apres 10 videos deja aimees d'affilee (0 = jamais)
    static final int DEF_REFRESH_X_PERMILLE = 907;   // bouton actualiser : 90,7 % de la largeur
    static final int DEF_REFRESH_Y_PERMILLE = 80;    // 8,0 % de la hauteur (tout en haut)

    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---- Application cible ----
    String targetPackage() { return sp.getString("package", ""); }
    void setTargetPackage(String v) {
        sp.edit().putString("package", v == null ? "" : v.trim()).apply();
    }

    // ---- Delais (ms) ----
    int minDelayMs() { return clamp(sp.getInt("min_delay", DEF_MIN_DELAY_MS), 200, 300000); }
    int maxDelayMs() { return Math.max(minDelayMs(), clamp(sp.getInt("max_delay", DEF_MAX_DELAY_MS), 200, 600000)); }

    // ---- Comportement ----
    int likePercent() { return clamp(sp.getInt("like_percent", DEF_LIKE_PERCENT), 0, 100); }
    int maxLikes() { return clamp(sp.getInt("max_likes", DEF_MAX_LIKES), 0, 1000000); }
    int pauseEvery() { return clamp(sp.getInt("pause_every", DEF_PAUSE_EVERY), 0, 10000); }
    int pauseMinS() { return clamp(sp.getInt("pause_min_s", DEF_PAUSE_MIN_S), 1, 3600); }
    int pauseMaxS() { return Math.max(pauseMinS(), clamp(sp.getInt("pause_max_s", DEF_PAUSE_MAX_S), 1, 7200)); }
    // ---- Videos deja traitees (anti-doublons, memoire persistante) ----
    boolean dedupe() { return sp.getBoolean("dedupe", true); }
    void setDedupe(boolean v) { sp.edit().putBoolean("dedupe", v).apply(); }

    private java.util.ArrayList<String> seenList() {
        java.util.ArrayList<String> l = new java.util.ArrayList<>();
        String s = sp.getString("seen", "");
        if (s != null && !s.isEmpty()) {
            for (String p : s.split(",")) if (!p.isEmpty()) l.add(p);
        }
        return l;
    }

    private void saveSeen(java.util.ArrayList<String> l) {
        while (l.size() > 400) l.remove(0);
        StringBuilder b = new StringBuilder();
        for (String p : l) {
            if (b.length() > 0) b.append(',');
            b.append(p);
        }
        sp.edit().putString("seen", b.toString()).apply();
    }

    boolean hasSeen(long sig) { return seenList().contains(Long.toHexString(sig)); }

    void markSeen(long sig) {
        java.util.ArrayList<String> l = seenList();
        String h = Long.toHexString(sig);
        l.remove(h);
        l.add(h);
        saveSeen(l);
    }

    void forgetSeen(long sig) {
        java.util.ArrayList<String> l = seenList();
        l.remove(Long.toHexString(sig));
        saveSeen(l);
    }

    int seenCount() { return seenList().size(); }
    void clearSeen() { sp.edit().putString("seen", "").apply(); }

    boolean fastMode() { return sp.getBoolean("fast_mode", DEF_FAST_MODE); }
    void setFastMode(boolean v) { sp.edit().putBoolean("fast_mode", v).apply(); }
    int entryTaps() { return clamp(sp.getInt("entry_taps", DEF_ENTRY_TAPS), 0, 3); }

    // ---- Actualisation du fil quand les videos reviennent en boucle ----
    int refreshAfter() { return clamp(sp.getInt("refresh_after", DEF_REFRESH_AFTER), 0, 1000); }
    int refreshXPermille() { return clamp(sp.getInt("refresh_x", DEF_REFRESH_X_PERMILLE), 0, 1000); }
    int refreshYPermille() { return clamp(sp.getInt("refresh_y", DEF_REFRESH_Y_PERMILLE), 0, 1000); }

    void saveRefresh(int after, int xPermille, int yPermille) {
        sp.edit()
                .putInt("refresh_after", after)
                .putInt("refresh_x", xPermille)
                .putInt("refresh_y", yPermille)
                .apply();
    }

    // ---- Apprentissage du bouton j'aime (par telephone) ----
    int likeStrategy() { return sp.getInt("like_strategy", -1); }
    void setLikeStrategy(int v) { sp.edit().putInt("like_strategy", v).apply(); }

    /** Position calibree du coeur (1 appui de l'utilisateur), -1 = non calibree. */
    boolean hasLikeCalibration() { return sp.getInt("like_cal_x", -1) >= 0 && sp.getInt("like_cal_y", -1) >= 0; }
    int likeCalXPermille() { return clamp(sp.getInt("like_cal_x", 0), 0, 1000); }
    int likeCalYPermille() { return clamp(sp.getInt("like_cal_y", 0), 0, 1000); }
    void setLikeCalibration(int xPermille, int yPermille) {
        sp.edit().putInt("like_cal_x", xPermille).putInt("like_cal_y", yPermille).putInt("like_strategy", -1).apply();
    }
    void clearLikeCalibration() {
        sp.edit().remove("like_cal_x").remove("like_cal_y").putInt("like_strategy", -1).apply();
    }

    // ---- Bouton j'aime ----
    int likeXPermille() { return clamp(sp.getInt("like_x", DEF_LIKE_X_PERMILLE), 0, 1000); }
    int likeYPermille() { return clamp(sp.getInt("like_y", DEF_LIKE_Y_PERMILLE), 0, 1000); }
    boolean coordFallback() { return sp.getBoolean("coord_fallback", DEF_COORD_FALLBACK); }
    /** Morceau d'identifiant de vue (facultatif), en minuscules. */
    String likeIdPart() { return sp.getString("like_id", "").trim().toLowerCase(java.util.Locale.ROOT); }

    void saveAll(int minDelayMs, int maxDelayMs, int likePercent, int maxLikes,
                 int pauseEvery, int pauseMinS, int pauseMaxS, int entryTaps,
                 int likeXPermille, int likeYPermille, boolean coordFallback, String likeId) {
        sp.edit()
                .putInt("min_delay", minDelayMs)
                .putInt("max_delay", maxDelayMs)
                .putInt("like_percent", likePercent)
                .putInt("max_likes", maxLikes)
                .putInt("pause_every", pauseEvery)
                .putInt("pause_min_s", pauseMinS)
                .putInt("pause_max_s", pauseMaxS)
                .putInt("entry_taps", entryTaps)
                .putInt("like_x", likeXPermille)
                .putInt("like_y", likeYPermille)
                .putBoolean("coord_fallback", coordFallback)
                .putString("like_id", likeId == null ? "" : likeId.trim())
                .apply();
    }

    void resetDefaults() {
        saveAll(DEF_MIN_DELAY_MS, DEF_MAX_DELAY_MS, DEF_LIKE_PERCENT, DEF_MAX_LIKES,
                DEF_PAUSE_EVERY, DEF_PAUSE_MIN_S, DEF_PAUSE_MAX_S, DEF_ENTRY_TAPS,
                DEF_LIKE_X_PERMILLE, DEF_LIKE_Y_PERMILLE, DEF_COORD_FALLBACK, "");
        setFastMode(DEF_FAST_MODE);
        setDedupe(true);
        clearLikeCalibration();
        saveRefresh(DEF_REFRESH_AFTER, DEF_REFRESH_X_PERMILLE, DEF_REFRESH_Y_PERMILLE);
    }

    // ---- Compteurs cumules ----
    long totalLikes() { return sp.getLong("total_likes", 0L); }
    long totalSwipes() { return sp.getLong("total_swipes", 0L); }
    void addLikes(int n) { sp.edit().putLong("total_likes", Math.max(0L, totalLikes() + n)).apply(); }
    void addSwipes(int n) { sp.edit().putLong("total_swipes", totalSwipes() + n).apply(); }
}
