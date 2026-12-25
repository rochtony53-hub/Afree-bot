package mg.afreebot;

import android.content.Context;
import android.content.SharedPreferences;

/** Reglages et compteurs persistants. Toutes les valeurs lues sont bornees. */
final class Prefs {

    private static final String FILE = "afreebot";

    // Valeurs par defaut
    static final int DEF_MIN_DELAY_MS = 100;     // 0,1 s : vitesse par defaut
    static final int DEF_MAX_DELAY_MS = 100;
    static final boolean DEF_FAST_MODE = true;
    static final boolean DEF_ULTRA = true;       // mode Ultra (Shorts) actif par defaut
    static final boolean DEF_ULTRA_CHECK = true; // Ultra : attendre que la video change avant d'appuyer
    static final boolean DEF_ULTRA_LOOK = true;  // Rapide/Sur : controler le coeur (pas de nouvel appui si deja aime) et verifier que le j'aime est pris
    static final boolean DEF_ULTRA_BLIND = true;  // Max : mode eclair (coeur -> defilement -> coeur, sans lire l'ecran a chaque video)
    static final boolean DEF_HUD = true;         // petit HUD (pause, vitesse, action) a l'ecran
    static final int DEF_ULTRA_SPEED = 1;        // 0 Max, 1 Rapide, 2 Sur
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

    // ---- Langue de l'interface ("fr" par defaut, ou "en") ----
    String lang() { return Lang.EN.equals(sp.getString("lang", Lang.FR)) ? Lang.EN : Lang.FR; }
    void setLang(String v) { sp.edit().putString("lang", Lang.EN.equals(v) ? Lang.EN : Lang.FR).apply(); }

    // ---- Mode de travail : 0 = courtes videos (Shorts), 1 = onglet Videos, 2 = onglet Channels ----
    static final int MODE_SHORTS = 0, MODE_VIDEO = 1, MODE_CHANNEL = 2;
    int mode() { int m = sp.getInt("mode", MODE_SHORTS); return m < 0 || m > 2 ? MODE_SHORTS : m; }
    void setMode(int m) { sp.edit().putInt("mode", m < 0 || m > 2 ? MODE_SHORTS : m).apply(); }

    // ---- Application cible ----
    String targetPackage() { return sp.getString("package", ""); }
    void setTargetPackage(String v) {
        sp.edit().putString("package", v == null ? "" : v.trim()).apply();
    }

    // ---- Delais (ms) ----
    int minDelayMs() { return clamp(sp.getInt("min_delay", DEF_MIN_DELAY_MS), 50, 300000); }
    int maxDelayMs() { return Math.max(minDelayMs(), clamp(sp.getInt("max_delay", DEF_MAX_DELAY_MS), 50, 600000)); }

    // ---- Comportement ----
    int likePercent() { return clamp(sp.getInt("like_percent", DEF_LIKE_PERCENT), 0, 100); }
    int maxLikes() { return clamp(sp.getInt("max_likes", DEF_MAX_LIKES), 0, 1000000); }
    int pauseEvery() { return clamp(sp.getInt("pause_every", DEF_PAUSE_EVERY), 0, 10000); }
    int pauseMinS() { return clamp(sp.getInt("pause_min_s", DEF_PAUSE_MIN_S), 1, 3600); }
    int pauseMaxS() { return Math.max(pauseMinS(), clamp(sp.getInt("pause_max_s", DEF_PAUSE_MAX_S), 1, 7200)); }
    // ---- Videos deja traitees (anti-doublons, memoire persistante) ----
    /** Mode Turbo (Shorts), OPTIONNEL (defaut : non) : ~1 j'aime/s, verification d'1 j'aime sur 4 seulement. */
    boolean turbo() { return false; }                 // v1.10.15 : mode unique, plus de Turbo
    void setTurbo(boolean v) { sp.edit().putBoolean("turbo", v).apply(); }
    /** Mode Ultra (Shorts) : 1 appui sur le coeur a chaque video, sans lecture de la couleur ni verification. */
    boolean ultra() { return false; }                 // v1.10.15 : mode unique, plus d'Ultra (Max / Rapide / Sur / eclair)
    void setUltra(boolean v) { sp.edit().putBoolean("ultra", v).apply(); }
    boolean ultraCheck() { return sp.getBoolean("ultra_check", DEF_ULTRA_CHECK); }
    void setUltraCheck(boolean v) { sp.edit().putBoolean("ultra_check", v).apply(); }
    boolean ultraBlind() { return sp.getBoolean("ultra_blind", DEF_ULTRA_BLIND); }
    void setUltraBlind(boolean v) { sp.edit().putBoolean("ultra_blind", v).apply(); }
    boolean ultraLook() { return sp.getBoolean("ultra_look3", DEF_ULTRA_LOOK); }
    void setUltraLook(boolean v) { sp.edit().putBoolean("ultra_look3", v).apply(); }
    /** v1.10.12 : theme clair (panneaux orange) par defaut ; decoche = theme sombre d'origine. */
    boolean lightTheme() { return sp.getBoolean("light_theme", true); }
    void setLightTheme(boolean v) { sp.edit().putBoolean("light_theme", v).apply(); }
    boolean hud() { return sp.getBoolean("hud", DEF_HUD); }
    void setHud(boolean v) { sp.edit().putBoolean("hud", v).apply(); }
    int ultraSpeed() { return TextRules.ultraSpeed(sp.getInt("ultra_speed", DEF_ULTRA_SPEED)); }
    void setUltraSpeed(int v) { sp.edit().putInt("ultra_speed", TextRules.ultraSpeed(v)).apply(); }
    // v1.11.0
    boolean autoStopLowRate() { return sp.getBoolean("auto_stop_rate", true); }
    void setAutoStopLowRate(boolean v) { sp.edit().putBoolean("auto_stop_rate", v).apply(); }
    boolean keepScreen() { return sp.getBoolean("keep_screen", true); }
    void setKeepScreen(boolean v) { sp.edit().putBoolean("keep_screen", v).apply(); }
    boolean rulesOnline() { return sp.getBoolean("rules_online", true); }
    void setRulesOnline(boolean v) { sp.edit().putBoolean("rules_online", v).apply(); }
    String rulesJson() { return sp.getString("rules_json", ""); }
    long rulesFetchedAt() { return sp.getLong("rules_fetched_at", 0L); }
    void saveRules(String json, long at) { sp.edit().putString("rules_json", json == null ? "" : json).putLong("rules_fetched_at", at).apply(); }
    void touchRulesFetch(long at) { sp.edit().putLong("rules_fetched_at", at).apply(); }

    boolean dedupe() { return sp.getBoolean("dedupe", true); }
    void setDedupe(boolean v) { sp.edit().putBoolean("dedupe", v).apply(); }

    // Memoire des videos : ensemble en memoire (recherche instantanee), enregistre toutes les 15 entrees
    // et a l'arret (flushMemory). Grande capacite : sur une longue session le fil boucle et une video deja
    // aimee ne doit JAMAIS etre oubliee (un 2e appui retirerait le j'aime).
    private static final int MAX_KEYS = 8000;
    private static final int FLUSH_EVERY = 15;
    private final java.util.HashMap<String, java.util.LinkedHashSet<String>> memSets = new java.util.HashMap<>();
    private final java.util.HashMap<String, String> memRaw = new java.util.HashMap<>();
    private final java.util.HashMap<String, Integer> memPending = new java.util.HashMap<>();

    private synchronized java.util.LinkedHashSet<String> setOf(String key) {
        String raw = sp.getString(key, "");
        if (raw == null) raw = "";
        java.util.LinkedHashSet<String> set = memSets.get(key);
        String known = memRaw.get(key);
        if (set == null || known == null || !known.equals(raw)) {     // 1re lecture, ou memoire modifiee ailleurs (remise a zero)
            set = new java.util.LinkedHashSet<>();
            if (!raw.isEmpty()) {
                for (String p : raw.split(",")) if (!p.isEmpty()) set.add(p);
            }
            memSets.put(key, set);
            memRaw.put(key, raw);
            memPending.put(key, 0);
        }
        return set;
    }

    private synchronized void persist(String key) {
        java.util.LinkedHashSet<String> set = setOf(key);
        while (set.size() > MAX_KEYS) {
            java.util.Iterator<String> it = set.iterator();
            it.next();
            it.remove();
        }
        StringBuilder b = new StringBuilder();
        for (String p : set) {
            if (b.length() > 0) b.append(',');
            b.append(p);
        }
        String out = b.toString();
        sp.edit().putString(key, out).apply();
        memRaw.put(key, out);
        memPending.put(key, 0);
    }

    /** Enregistre les entrees en attente (appele a l'arret du bot). */
    synchronized void flushMemory() {
        for (String key : new String[]{"seen", "commented", "followed"}) {
            Integer p = memPending.get(key);
            if (p != null && p > 0) persist(key);
        }
    }

    private synchronized boolean keyHas(String key, long k) { return setOf(key).contains(Long.toHexString(k)); }

    private synchronized void keyAdd(String key, long k) {
        java.util.LinkedHashSet<String> set = setOf(key);
        String h = Long.toHexString(k);
        set.remove(h);
        set.add(h);                         // le plus recent en dernier
        int p = (memPending.get(key) == null ? 0 : memPending.get(key)) + 1;
        memPending.put(key, p);
        if (p >= FLUSH_EVERY || set.size() > MAX_KEYS) persist(key);
    }

    private synchronized void keyRemove(String key, long k) {
        java.util.LinkedHashSet<String> set = setOf(key);
        if (set.remove(Long.toHexString(k))) persist(key);
    }

    boolean hasSeen(long sig) { return keyHas("seen", sig); }
    void markSeen(long sig) { keyAdd("seen", sig); }
    void forgetSeen(long sig) { keyRemove("seen", sig); }
    int seenCount() { return setOf("seen").size(); }

    /** Videos deja commentees / comptes deja suivis (evite de recommencer quand le fil boucle). */
    boolean hasCommented(long k) { return keyHas("commented", k); }
    void markCommented(long k) { keyAdd("commented", k); }
    boolean hasFollowed(long k) { return keyHas("followed", k); }
    void markFollowed(long k) { keyAdd("followed", k); }

    /** Efface toute la memoire des videos (j'aime, commentaires, suivis) : retourne le nombre d'entrees. */
    int clearSeen() {
        int n = setOf("seen").size() + setOf("commented").size() + setOf("followed").size();
        sp.edit().putString("seen", "").putString("commented", "").putString("followed", "").apply();
        return n;
    }

    // ---- Taches : j'aime / suivre / commentaires / aleatoire ----
    boolean taskLike() { return sp.getBoolean("task_like", true); }
    /** Ordre des taches melange video par video (defaut : oui). */
    boolean taskShuffle() { return sp.getBoolean("task_shuffle", true); }
    void setTaskShuffle(boolean v) { sp.edit().putBoolean("task_shuffle", v).apply(); }
    boolean taskFollow() { return sp.getBoolean("task_follow", false); }
    boolean taskComment() { return sp.getBoolean("task_comment", false); }   // defaut : j'aime seul
    boolean taskRandom() { return sp.getBoolean("task_random", false); }

    void saveTasks(boolean like, boolean follow, boolean comment, boolean random) {
        sp.edit().putBoolean("task_like", like).putBoolean("task_follow", follow)
                .putBoolean("task_comment", comment).putBoolean("task_random", random).apply();
    }

    /** Texte brut des commentaires (un par ligne). Vide = les 10 exemples standard. */
    String commentsText() {
        String s = sp.getString("comments_text", "");
        return (s == null || s.trim().isEmpty()) ? TextRules.defaultCommentsText() : s;
    }
    void setCommentsText(String v) { sp.edit().putString("comments_text", v == null ? "" : v).apply(); }
    java.util.ArrayList<String> comments() {
        java.util.ArrayList<String> l = TextRules.parseComments(commentsText());
        if (l.isEmpty()) l = TextRules.parseComments(TextRules.defaultCommentsText());
        return l;
    }

    // ---- Couleur du coeur "aime" apprise sur ce telephone (millieme de la surface) ----
    int likedRefPermille() { return clamp(sp.getInt("liked_ref", 0), 0, 1000); }
    void learnLikedRef(float ratio) {
        if (ratio < 0.05f) return;
        int old = likedRefPermille();
        int v = Math.round(ratio * 1000f);
        sp.edit().putInt("liked_ref", old == 0 ? v : Math.round(old * 0.7f + v * 0.3f)).apply();
    }
    void clearLikedRef() { sp.edit().putInt("liked_ref", 0).apply(); }

    boolean fastMode() { return false; }             // v1.10.15 : mode unique, plus de mode rapide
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
        sp.edit().remove("like_cal_x").remove("like_cal_y").putInt("like_strategy", -1).putInt("liked_ref", 0).apply();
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
        saveTasks(true, false, false, false);
        setTurbo(false);
        setUltra(DEF_ULTRA);
        setUltraSpeed(DEF_ULTRA_SPEED);
        setUltraCheck(DEF_ULTRA_CHECK);
        setUltraLook(DEF_ULTRA_LOOK);
        setUltraBlind(DEF_ULTRA_BLIND);
        setHud(DEF_HUD);
        setTaskShuffle(true);
        setCommentsText("");
        clearLikedRef();
    }

    // ---- Compteurs cumules ----
    long totalLikes() { return sp.getLong("total_likes", 0L); }
    long totalSwipes() { return sp.getLong("total_swipes", 0L); }
    void addLikes(int n) { sp.edit().putLong("total_likes", Math.max(0L, totalLikes() + n)).apply(); }
    void addSwipes(int n) { sp.edit().putLong("total_swipes", totalSwipes() + n).apply(); }
    long totalComments() { return sp.getLong("total_comments", 0L); }
    long totalFollows() { return sp.getLong("total_follows", 0L); }
    void addComments(int n) { sp.edit().putLong("total_comments", Math.max(0L, totalComments() + n)).apply(); }
    void addFollows(int n) { sp.edit().putLong("total_follows", Math.max(0L, totalFollows() + n)).apply(); }
    void resetTotals() {
        sp.edit().putLong("total_likes", 0L).putLong("total_swipes", 0L).putLong("total_comments", 0L)
                .putLong("total_follows", 0L).apply();
    }
}
