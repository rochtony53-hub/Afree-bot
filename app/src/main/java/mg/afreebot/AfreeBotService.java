package mg.afreebot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.Random;

/**
 * Service d'accessibilite d'AfreeBot.
 *
 * Boucle : [entree onglet Shorts] -> J'aime -> attente -> defilement -> ...
 * Il n'agit QUE si l'application cible (AFree) est au premier plan et que la
 * tache est activee. Aucune donnee n'est lue ni envoyee ailleurs : la seule
 * lecture d'ecran hors action est le "dump" demande explicitement.
 */
public class AfreeBotService extends AccessibilityService {

    private static final String TAG = "AfreeBot";
    private static final int PH_ENTRY = 0;
    private static final int PH_LIKE = 1;
    private static final int PH_SWIPE = 2;
    private static final int PH_PROBE = 3;
    private static final int PH_REFRESH = 4;
    private static final int PH_VERIFY = 5;
    static final int CAL_LIKE = 0;
    static final int CAL_REFRESH = 1;
    private static final int NO_MATCH = Integer.MIN_VALUE;
    private static final int MAX_NODES = 3000;
    private static final int MAX_DEPTH = 70;

    // ---------- Etat partage avec l'interface (lu sur le thread principal) ----------
    static volatile AfreeBotService instance;
    static volatile String status = "Inactif";
    static volatile int sessionLikes;
    static volatile int sessionSwipes;
    static volatile int sessionRefreshes;
    static volatile long sessionStartMs;
    private static final ArrayDeque<String> LOG = new ArrayDeque<>();

    // ---------- Etat interne ----------
    private Handler handler;
    private Prefs prefs;
    private final Random rnd = new Random();

    private volatile boolean running;
    private int phase;
    private int entryLeft;
    private int entryWait;
    private int entryClicked;
    private int profileTries;
    private long lastLikeSig;
    private boolean likePending;
    private int probeState;          // 0 = rien, 1 = capture en cours, 2 = reponse recue
    private int probeToken;
    private float probeRatio;
    private long probeStartedAt;
    private long probeSig;
    private long lastShotAt;
    private int shotFails;
    private boolean shotDisabled;
    private int consecSkipped;       // videos deja aimees d'affilee
    private int refreshStreak;        // actualisations d'affilee sans nouveau j'aime
    private LicenseManager license;
    private LikeLearner learner;
    private Screen curScreen;
    private boolean vPending;
    private float vRatioBefore = -1f;
    private float vRatioAfter = -1f;
    private int vStage;
    private long vStartedAt;
    private int vX;
    private int vY;
    private int vStrategy;
    private long vCountBefore;
    private int vStateBefore;
    private View calibView;
    private long licenseCheckedAt;
    private int errors;
    private int gestureFails;
    private int nullRoots;
    private boolean gestureBusy;
    private long gestureStartedAt;
    private View overlay;

    private final Runnable tick = new Runnable() {
        @Override public void run() { onTick(); }
    };
    private final Runnable dumpTask = new Runnable() {
        @Override public void run() { doDump(); }
    };

    // =====================================================================
    //  API statique utilisee par MainActivity
    // =====================================================================

    static boolean isConnected() { return instance != null; }

    static boolean isRunning() {
        AfreeBotService s = instance;
        return s != null && s.running;
    }

    static boolean startBot() {
        AfreeBotService s = instance;
        return s != null && s.startInternal();
    }

    static void stopBot(String why) {
        AfreeBotService s = instance;
        if (s != null) s.stopInternal(why);
    }

    static boolean scheduleDump(int seconds) {
        AfreeBotService s = instance;
        if (s == null || s.handler == null) return false;
        s.handler.removeCallbacks(s.dumpTask);
        s.handler.postDelayed(s.dumpTask, Math.max(1, seconds) * 1000L);
        log("Dump programmé dans " + seconds + " s");
        return true;
    }

    /** Calibrage : l'utilisateur touche une fois le coeur (ou le bouton d'actualisation). */
    static boolean startCalibration(final int kind, int delayMs) {
        final AfreeBotService s = instance;
        if (s == null || s.handler == null) return false;
        s.handler.postDelayed(new Runnable() {
            @Override public void run() { s.showCalibration(kind); }
        }, Math.max(0, delayMs));
        return true;
    }

    static String logText() {
        StringBuilder sb = new StringBuilder();
        synchronized (LOG) {
            Iterator<String> it = LOG.descendingIterator();
            while (it.hasNext()) sb.append(it.next()).append('\n');
        }
        return sb.toString();
    }

    static File dumpFile(Context c) { return new File(c.getFilesDir(), "dump.txt"); }

    private static void log(String msg) {
        String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + msg;
        synchronized (LOG) {
            LOG.addLast(line);
            while (LOG.size() > 150) LOG.removeFirst();
        }
        Log.d(TAG, msg);
    }

    private static void setStatus(String s) {
        if (!s.equals(status)) {
            status = s;
            log(s);
        }
    }

    // =====================================================================
    //  Cycle de vie du service
    // =====================================================================

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        handler = new Handler(Looper.getMainLooper());
        prefs = new Prefs(this);
        license = new LicenseManager(this);
        learner = new LikeLearner(prefs.likeStrategy());
        instance = this;
        status = "Service prêt";
        log("Service d'accessibilité connecté");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Volontairement vide : la boucle est pilotee par le minuteur, et rien
        // n'est lu sur les autres applications.
    }

    @Override
    public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent intent) {
        stopInternal("service désactivé");
        hideCalibration();
        instance = null;
        status = "Service d'accessibilité désactivé";
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        stopInternal("service détruit");
        hideCalibration();
        instance = null;
        super.onDestroy();
    }

    // =====================================================================
    //  Demarrage / arret
    // =====================================================================

    private boolean startInternal() {
        if (handler == null || prefs == null) return false;
        if (running) return true;
        if (prefs.targetPackage().isEmpty()) {
            setStatus("Aucune application AFree choisie");
            return false;
        }
        if (license == null || !license.isActive()) {
            setStatus("Licence requise ou expirée");
            return false;
        }
        running = true;
        licenseCheckedAt = SystemClock.uptimeMillis();
        consecSkipped = 0;
        refreshStreak = 0;
        sessionRefreshes = 0;
        vPending = false;
        vStage = 0;
        phase = PH_ENTRY;
        entryLeft = prefs.entryTaps();
        entryWait = 0;
        entryClicked = 0;
        profileTries = 0;
        lastLikeSig = 0L;
        likePending = false;
        probeState = 0;
        probeToken++;
        lastShotAt = 0L;
        shotFails = 0;
        shotDisabled = false;
        errors = 0;
        gestureFails = 0;
        nullRoots = 0;
        gestureBusy = false;
        sessionLikes = 0;
        sessionSwipes = 0;
        sessionStartMs = SystemClock.elapsedRealtime();
        showOverlay();
        status = "Démarrage…";
        log("Tâche activée (cible : " + prefs.targetPackage() + ")");
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 800);
        return true;
    }

    private void stopInternal(String why) {
        boolean was = running;
        running = false;
        if (handler != null) handler.removeCallbacks(tick);
        hideOverlay();
        if (was) {
            status = "Arrêté : " + why;
            log("Tâche arrêtée : " + why);
        }
    }

    // =====================================================================
    //  Boucle principale
    // =====================================================================

    private void onTick() {
        if (!running) return;
        long next;
        try {
            next = step();
            errors = 0;
        } catch (Throwable t) {
            errors++;
            log("Erreur interne : " + t.getClass().getSimpleName() + " " + t.getMessage());
            if (errors >= 8) {
                stopInternal("trop d'erreurs internes");
                return;
            }
            next = 2000;
        }
        if (running) handler.postDelayed(tick, Math.max(120L, next));
    }

    /** Une etape de la boucle. Retourne le delai (ms) avant la suivante. */
    private long step() {
        long now = SystemClock.uptimeMillis();

        if (now - licenseCheckedAt > 5000L) {
            licenseCheckedAt = now;
            if (license == null || !license.isActive()) {
                stopInternal("licence expirée ou invalide : demandez un nouveau jeton");
                return 1000;
            }
        }

        if (gestureBusy) {
            if (now - gestureStartedAt > 4000) {
                gestureBusy = false;
                gestureFails++;
                log("Geste sans réponse");
            } else {
                return 250;
            }
        }
        if (gestureFails >= 5) {
            stopInternal("gestes refusés (vérifiez les réglages d'accessibilité)");
            return 1000;
        }

        String target = prefs.targetPackage();
        if (target.isEmpty()) {
            stopInternal("aucune application AFree choisie");
            return 1000;
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            nullRoots++;
            setStatus("Écran illisible, nouvel essai…");
            return 1500;
        }
        try {
            nullRoots = 0;
            CharSequence pkgCs = root.getPackageName();
            String pkg = pkgCs == null ? "" : pkgCs.toString();
            if (!target.equals(pkg)) {
                setStatus("En pause : AFree n'est pas au premier plan");
                return 1500;
            }
            return inApp(root);
        } finally {
            safeRecycle(root);
        }
    }

    private long inApp(AccessibilityNodeInfo root) {
        Screen scr = scan(root);
        curScreen = scr;
        try {
            long r = handleInterrupts(scr);
            if (r > 0) return r;
            switch (phase) {
                case PH_ENTRY: return stepEntry(root);
                case PH_LIKE:  return stepLike(root, scr);
                case PH_PROBE: return stepProbe(root);
                case PH_REFRESH: return stepRefresh(root);
                case PH_VERIFY: return stepVerify(root);
                default:       return stepSwipe();
            }
        } finally {
            curScreen = null;
            releaseScreen(scr);
        }
    }

    private long stepEntry(AccessibilityNodeInfo root) {
        if (entryLeft <= 0) {
            phase = PH_LIKE;
            setStatus("En cours : j'aime et défilement");
            return 600;
        }
        Found f = find(root, shortsMatcher());
        if (f == null && entryClicked > 0) {
            log("Onglet Shorts déjà touché : on continue");
            entryLeft = 0;
            phase = PH_LIKE;
            setStatus("En cours : j'aime et défilement");
            return 600;
        }
        if (f == null) {
            entryWait++;
            setStatus("Recherche de l'onglet Shorts… (" + entryWait + "/12)");
            if (entryWait >= 12) {
                log("Onglet Shorts introuvable : on continue sans");
                entryLeft = 0;
                phase = PH_LIKE;
            }
            return 1000;
        }
        boolean ok = click(f);
        log("Onglet Shorts touché (" + (ok ? "ok" : "échec") + ") " + f.info);
        release(f);
        entryClicked++;
        entryLeft--;
        return 1800;
    }

    private static final float LIKED_RATIO = 0.35f;   // >= 35 % d'orange dans le coeur = deja aime

    private boolean canProbe() {
        return Build.VERSION.SDK_INT >= 30 && !shotDisabled;
    }

    private long stepLike(AccessibilityNodeInfo root, Screen scr) {
        int max = prefs.maxLikes();
        if (max > 0 && sessionLikes >= max) {
            stopInternal("limite de " + max + " j'aime atteinte");
            return 1000;
        }
        boolean probing = canProbe();
        if (probing) {
            // Android limite les captures d'ecran (~1 toutes les 333 ms)
            long wait = 450 - (SystemClock.uptimeMillis() - lastShotAt);
            if (wait > 0) return wait + 20;
        }
        boolean skipped = false;
        if (rnd.nextInt(100) < prefs.likePercent()) {
            long sig = prefs.dedupe() ? signatureOf(scr) : 0L;
            if (probing && startProbe(root, sig)) {
                phase = PH_PROBE;
                return 120;
            }
            skipped = doLike(root, sig, -1f);
        }
        return afterLike(skipped);
    }

    /** Lance la lecture de la couleur du coeur (asynchrone). false = indisponible. */
    private boolean startProbe(AccessibilityNodeInfo root, long sig) {
        Targets t = findTargets(root);
        int[] p = heartPoint(t);
        releaseTargets(t);
        return launchProbe(p[0], p[1], sig);
    }

    /**
     * Position du coeur la plus fiable : calibree par l'utilisateur, sinon bouton trouve,
     * sinon 1re icone de la colonne de droite, sinon coordonnees par defaut.
     */
    private int[] heartPoint(Targets t) {
        float w = t.sc[0];
        float h = t.sc[1];
        if (prefs.hasLikeCalibration()) {
            return new int[]{Math.round(w * prefs.likeCalXPermille() / 1000f),
                    Math.round(h * prefs.likeCalYPermille() / 1000f)};
        }
        if (t.node != null) return new int[]{t.node.bounds.centerX(), t.node.bounds.centerY()};
        if (t.struct != null) return new int[]{t.struct.bounds.centerX(), t.struct.bounds.centerY()};
        return new int[]{Math.round(w * prefs.likeXPermille() / 1000f),
                Math.round(h * prefs.likeYPermille() / 1000f)};
    }

    /** Lance la lecture de la couleur du coeur en (cx, cy) (asynchrone). false = indisponible. */
    private boolean launchProbe(int cx, int cy, long sig) {
        int[] sc = screen();
        int rad = Math.round(sc[0] * 0.045f);
        final int token = ++probeToken;
        probeState = 1;
        probeStartedAt = SystemClock.uptimeMillis();
        lastShotAt = probeStartedAt;
        probeSig = sig;
        try {
            ScreenProbe.orangeRatioAt(this, cx, cy, rad, new ScreenProbe.Callback() {
                @Override public void done(float ratio) {
                    if (token != probeToken) return;
                    probeRatio = ratio;
                    probeState = 2;
                }
            });
            return true;
        } catch (Throwable t) {
            probeState = 0;
            shotDisabled = true;
            log("Capture d'écran indisponible (" + t.getClass().getSimpleName()
                    + ") : détection par texte et anti-doublons. Réactivez l'accessibilité après une mise à jour.");
            return false;
        }
    }

    private long stepProbe(AccessibilityNodeInfo root) {
        long now = SystemClock.uptimeMillis();
        if (probeState == 1) {
            if (now - probeStartedAt < 2000) return 100;
            probeToken++;                  // une reponse tardive sera ignoree
            probeState = 0;
            registerShotFailure("sans réponse");
        }
        float ratio = -1f;
        if (probeState == 2) {
            ratio = probeRatio;
            if (ratio < 0f) registerShotFailure("illisible");
            else shotFails = 0;
        }
        probeState = 0;
        boolean skipped = doLike(root, probeSig, ratio);
        return afterLike(skipped);
    }

    private void registerShotFailure(String why) {
        shotFails++;
        log("Capture d'écran " + why + " (" + shotFails + "/3)");
        if (shotFails >= 3) {
            shotDisabled = true;
            log("Capture d'écran désactivée : détection par texte et anti-doublons");
        }
    }

    /**
     * Donne (ou non) le j'aime. ratio = part d'orange du coeur : >= 35 % = deja aime,
     * 0..35 % = pas aime, -1 = inconnu (on se fie au texte et a la memoire des videos).
     * Retourne true si rien n'a ete touche (deja aime / doublon).
     */
    private boolean doLike(AccessibilityNodeInfo root, long sig, float ratio) {
        if (ratio >= LIKED_RATIO) {
            if (sig != 0L) prefs.markSeen(sig);
            consecSkipped++;
            log("Cœur déjà orange : on ne touche pas (" + consecSkipped + " d'affilée)");
            return true;
        }
        if (ratio < 0f && sig != 0L && prefs.hasSeen(sig)) {
            // Un 2e appui retirerait le j'aime
            consecSkipped++;
            log("Vidéo déjà traitée : pas de j'aime (doublon, " + consecSkipped + " d'affilée)");
            return true;
        }
        Targets t = findTargets(root);
        if (t.node != null && t.node.checked) {
            consecSkipped++;
            if (sig != 0L) prefs.markSeen(sig);
            log("Déjà aimé : on ne touche pas " + t.node.info + " (" + consecSkipped + " d'affilée)");
            releaseTargets(t);
            return true;
        }
        int[] hp = heartPoint(t);
        int strat = learner.choose(applicability(t));
        boolean verify = learner.wantsVerification();
        long countBefore = verify ? currentLikeCount() : -1L;
        int stateBefore = (t.node != null && t.node.checkable) ? (t.node.checked ? 1 : 0) : -1;
        StringBuilder how = new StringBuilder();
        boolean liked = doStrategy(strat, t, how);
        releaseTargets(t);
        if (!liked && strat != LikeLearner.LEGACY && !prefs.coordFallback()) {
            setStatus("Bouton j'aime introuvable");
        }
        if (liked) {
            consecSkipped = 0;
            refreshStreak = 0;
            sessionLikes++;
            prefs.addLikes(1);
            if (sig != 0L) prefs.markSeen(sig);
            lastLikeSig = sig;
            likePending = true;
            setStatus("En cours : j'aime et défilement");
            log("J'aime #" + sessionLikes + " via " + how);
            if (verify) {
                vPending = true;
                vStrategy = strat;
                vCountBefore = countBefore;
                vStateBefore = stateBefore;
                vRatioBefore = ratio;
                vRatioAfter = -1f;
                vStage = 0;
                vX = hp[0];
                vY = hp[1];
            }
        }
        return false;
    }

    // ---- Cibles possibles du bouton j'aime et methodes d'appui ----

    private static final class Targets {
        Found node;      // bouton trouve par description / identifiant
        Found struct;    // 1re icone cliquable de la colonne de droite
        int[] sc;
    }

    private Targets findTargets(AccessibilityNodeInfo root) {
        Targets t = new Targets();
        t.sc = screen();
        t.node = find(root, likeMatcher(t.sc[0], t.sc[1], prefs.likeIdPart()));
        if (t.node == null) t.struct = find(root, columnMatcher(t.sc[0], t.sc[1]));
        return t;
    }

    private void releaseTargets(Targets t) {
        if (t == null) return;
        release(t.node);
        release(t.struct);
    }

    private boolean[] applicability(Targets t) {
        boolean[] app = new boolean[LikeLearner.COUNT];
        app[LikeLearner.CALIB] = prefs.hasLikeCalibration();
        app[LikeLearner.LEGACY] = t.node != null || prefs.coordFallback();
        app[LikeLearner.NODE_TAP] = t.node != null;
        app[LikeLearner.STRUCT_TAP] = t.struct != null;
        app[LikeLearner.COORD_LONG] = prefs.coordFallback();
        return app;
    }

    /** Execute la methode d'appui choisie. how recoit une description pour le journal. */
    private boolean doStrategy(int st, Targets t, StringBuilder how) {
        how.append(LikeLearner.name(st)).append(" ");
        float w = t.sc[0];
        float h = t.sc[1];
        switch (st) {
            case LikeLearner.CALIB: {
                float x = w * prefs.likeCalXPermille() / 1000f;
                float y = h * prefs.likeCalYPermille() / 1000f;
                how.append(Math.round(x)).append(',').append(Math.round(y));
                return tap(x, y);
            }
            case LikeLearner.NODE_TAP:
                if (t.node == null) return false;
                how.append(t.node.info);
                return tap(t.node.bounds.centerX(), t.node.bounds.centerY());
            case LikeLearner.STRUCT_TAP:
                if (t.struct == null) return false;
                how.append(t.struct.info);
                return tap(t.struct.bounds.centerX(), t.struct.bounds.centerY());
            case LikeLearner.COORD_LONG: {
                float x = w * prefs.likeXPermille() / 1000f;
                float y = h * prefs.likeYPermille() / 1000f;
                how.append(Math.round(x)).append(',').append(Math.round(y));
                return tapLong(x, y);
            }
            default:   // methode standard (historique)
                if (t.node != null) {
                    how.append(t.node.info);
                    return click(t.node);
                }
                if (prefs.coordFallback()) {
                    float x = w * prefs.likeXPermille() / 1000f;
                    float y = h * prefs.likeYPermille() / 1000f;
                    how.append(Math.round(x)).append(',').append(Math.round(y));
                    return tap(x, y);
                }
                return false;
        }
    }

    /** Compteur de j'aime visible a l'ecran (colonne de droite), -1 si introuvable. */
    private long currentLikeCount() {
        Screen s = curScreen;
        if (s == null) return -1L;
        int n = s.items.size();
        String[] tx = new String[n];
        int[] cx = new int[n];
        int[] cy = new int[n];
        for (int i = 0; i < n; i++) {
            Item it = s.items.get(i);
            tx[i] = it.t;
            cx[i] = it.b.centerX();
            cy[i] = it.b.centerY();
        }
        return TextRules.likeCountOf(tx, cx, cy, s.w, s.h);
    }

    /** 1re icone de la colonne de droite (cliquable, de la taille d'un bouton). */
    private Matcher columnMatcher(final int screenW, final int screenH) {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                if (!n.isClickable()) return NO_MATCH;
                int cx = b.centerX();
                int cy = b.centerY();
                if (cx <= screenW * 0.80 || cy <= screenH * 0.22 || cy >= screenH * 0.78) return NO_MATCH;
                int minSide = Math.round(screenW * 0.05f);
                int maxSide = Math.round(screenW * 0.25f);
                if (b.width() < minSide || b.height() < minSide
                        || b.width() > maxSide || b.height() > maxSide) return NO_MATCH;
                return screenH - cy;     // plus haut = meilleur : c'est le coeur
            }
        };
    }

    /**
     * Apres un appui : le j'aime a-t-il vraiment ete pris en compte ?
     * Preuves utilisees (la premiere disponible, ou leur accord) : couleur du coeur apres l'appui
     * (Android 11+), etat coche du bouton, compteur de j'aime. Jamais de nouvel appui "pour voir" :
     * un 2e appui retirerait le j'aime.
     */
    private long stepVerify(AccessibilityNodeInfo root) {
        long now = SystemClock.uptimeMillis();
        if (vStage == 0 && vRatioBefore >= 0f && canProbe()) {
            long wait = 450 - (now - lastShotAt);
            if (wait > 0) return wait + 20;
            if (launchProbe(vX, vY, 0L)) {
                vStage = 1;
                vStartedAt = now;
                return 120;
            }
        }
        if (vStage == 1) {
            if (probeState == 1 && now - vStartedAt < 2000) return 100;
            if (probeState == 1) {
                probeToken++;
                probeState = 0;
                registerShotFailure("sans réponse");
            } else if (probeState == 2) {
                vRatioAfter = probeRatio;
                probeState = 0;
                if (vRatioAfter < 0f) registerShotFailure("illisible");
                else shotFails = 0;
            }
        }
        vStage = 0;
        vPending = false;

        long after = currentLikeCount();
        int stateAfter = -1;
        if (vStateBefore >= 0) {
            int[] sc = screen();
            Found f2 = find(root, likeMatcher(sc[0], sc[1], prefs.likeIdPart()));
            if (f2 != null && f2.checkable) stateAfter = f2.checked ? 1 : 0;
            release(f2);
        }
        int byColor = TextRules.ratioOutcome(vRatioBefore, vRatioAfter);
        int byCount = TextRules.likeOutcome(vCountBefore, after, vStateBefore, stateAfter);
        int out = TextRules.mergeOutcome(byColor, byCount);
        learner.report(vStrategy, out);
        prefs.setLikeStrategy(learner.locked());
        String name = LikeLearner.name(vStrategy);
        String proof = "couleur " + pct(vRatioBefore) + " → " + pct(vRatioAfter)
                + ", compteur " + vCountBefore + " → " + after;
        if (out == TextRules.OUT_LIKED) {
            log("J'aime confirmé (" + name + " ; " + proof + ")");
        } else if (out == TextRules.OUT_UNLIKED) {
            log("Un j'aime existant avait été retiré (" + name + ") : on le remet");
            Targets t = findTargets(root);
            boolean[] app = applicability(t);
            int st = app[vStrategy] ? vStrategy : learner.choose(app);
            doStrategy(st, t, new StringBuilder());
            releaseTargets(t);
        } else if (out == TextRules.OUT_NO_EFFECT) {
            if (sessionLikes > 0) sessionLikes--;
            prefs.addLikes(-1);
            if (lastLikeSig != 0L) prefs.forgetSeen(lastLikeSig);
            log("J'aime sans effet (" + name + " ; " + proof + ") : autre méthode au prochain essai");
        } else {
            log("J'aime envoyé, non vérifiable (" + name + " ; " + proof + ")");
        }
        phase = PH_SWIPE;
        return randomDelayMs();
    }

    private static String pct(float r) {
        return r < 0f ? "?" : Math.round(r * 100f) + "%";
    }

    /** Apres le traitement d'une video : actualiser le fil, ou defiler vers la suivante. */
    private long afterLike(boolean skipped) {
        if (vPending) {
            phase = PH_VERIFY;
            return 650;
        }
        if (skipped && TextRules.shouldRefresh(prefs.refreshAfter(), consecSkipped)) {
            phase = PH_REFRESH;
            return 250;
        }
        phase = PH_SWIPE;
        long d = randomDelayMs();
        return skipped ? Math.min(d, 1200L) : d;
    }

    /** Bouton d'actualisation : tout en haut de l'ecran, a droite. */
    private Matcher refreshMatcher(final int screenW, final int screenH) {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String d = TextRules.norm(n.getContentDescription());
                String t = TextRules.norm(n.getText());
                if (!TextRules.isRefreshLabel(d) && !TextRules.isRefreshLabel(t)) return NO_MATCH;
                if (b.centerY() > screenH * 0.20) return NO_MATCH;
                return b.centerX() > screenW * 0.55 ? 200 : 100;
            }
        };
    }

    /**
     * Les videos reviennent en boucle (toutes deja aimees) : on appuie sur le bouton
     * d'actualisation en haut de l'ecran pour recharger le fil, puis on laisse le temps
     * de charger. Si l'actualisation ne ramene aucune nouvelle video, l'attente s'allonge.
     */
    private long stepRefresh(AccessibilityNodeInfo root) {
        int[] sc = screen();
        Found f = find(root, refreshMatcher(sc[0], sc[1]));
        boolean ok;
        String how;
        if (f != null) {
            ok = click(f);
            how = "bouton " + f.info;
        } else {
            int x = clampInt(Math.round(sc[0] * prefs.refreshXPermille() / 1000f), 1, sc[0] - 1);
            int y = clampInt(Math.round(sc[1] * prefs.refreshYPermille() / 1000f), 1, sc[1] - 1);
            ok = tap(x, y);
            how = "coordonnées " + x + "," + y;
        }
        release(f);
        int before = consecSkipped;
        consecSkipped = 0;
        refreshStreak++;
        likePending = false;
        phase = PH_LIKE;
        if (ok) {
            sessionRefreshes++;
            setStatus("Actualisation du fil…");
            log("Actualisation #" + sessionRefreshes + " après " + before + " vidéos déjà aimées (" + how + ")");
        } else {
            log("Actualisation échouée (" + how + ")");
        }
        long wait = TextRules.refreshWaitMs(refreshStreak);
        if (refreshStreak > 1) log("Peu de nouvelles vidéos : attente de " + (wait / 1000) + " s");
        return wait;
    }

    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private long stepSwipe() {
        if (!swipeUp()) return 800;
        sessionSwipes++;
        likePending = false;
        prefs.addSwipes(1);
        phase = PH_LIKE;
        long settle = prefs.fastMode() ? 400 + rnd.nextInt(250) : 1200 + rnd.nextInt(600);
        int pe = prefs.pauseEvery();
        if (pe > 0 && sessionSwipes % pe == 0) {
            int lo = prefs.pauseMinS();
            int hi = prefs.pauseMaxS();
            int sec = lo + rnd.nextInt(hi - lo + 1);
            setStatus("Pause de " + sec + " s");
            log("Pause de " + sec + " s après " + sessionSwipes + " vidéos");
            return settle + sec * 1000L;
        }
        return settle;
    }

    private long randomDelayMs() {
        int lo = prefs.minDelayMs();
        int hi = prefs.maxDelayMs();
        return lo + rnd.nextInt(hi - lo + 1);
    }

    // =====================================================================
    //  Recherche de noeuds
    // =====================================================================

    private interface Matcher {
        /** Score du noeud, ou NO_MATCH. Plus grand = meilleur. */
        int score(AccessibilityNodeInfo n, Rect bounds);
    }

    private static final class Found {
        AccessibilityNodeInfo clickable;   // copie du noeud cliquable (a recycler)
        final Rect bounds = new Rect();
        int score = NO_MATCH;
        String info = "";
        boolean checked;                   // bouton deja actif (j'aime deja donne)
        boolean checkable;                 // le bouton expose un etat coche / non coche
        int maxClickW, maxClickH;          // un ancetre cliquable plus grand est ignore
    }

    private Matcher likeMatcher(final int screenW, final int screenH, final String idPart) {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String id = n.getViewIdResourceName();
                boolean idHit = idPart.length() > 0 && id != null
                        && id.toLowerCase(Locale.ROOT).contains(idPart);
                String d = TextRules.norm(n.getContentDescription());
                String t = TextRules.norm(n.getText());
                if (!idHit && !TextRules.looksLikeLikeButton(d, t)) return NO_MATCH;
                int cx = b.centerX();
                int cy = b.centerY();
                // Le bouton j'aime est dans la colonne de droite : un texte "love"/"like"
                // ailleurs (legende, pseudo...) n'est jamais le bouton.
                if (!idHit && cx <= screenW * 0.55) return NO_MATCH;
                int s = cx / 4;
                if (cx > screenW * 0.55) s += 1000;
                if (cy > screenH * 0.20 && cy < screenH * 0.85) s += 200;
                if (idHit) s += 5000;
                return s;
            }
        };
    }

    private Matcher shortsMatcher() {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String d = TextRules.norm(n.getContentDescription());
                String t = TextRules.norm(n.getText());
                if (!TextRules.isShortsLabel(t) && !TextRules.isShortsLabel(d)) return NO_MATCH;
                return n.isClickable() ? 100 : 50;
            }
        };
    }

    private Found find(AccessibilityNodeInfo root, Matcher m) {
        Found f = new Found();
        int[] sc = screen();
        f.maxClickW = Math.round(sc[0] * 0.5f);
        f.maxClickH = Math.round(sc[1] * 0.3f);
        walk(root, null, 0, m, f, new int[]{0});
        if (f.score == NO_MATCH) {
            release(f);
            return null;
        }
        return f;
    }

    @SuppressWarnings("deprecation")
    private void walk(AccessibilityNodeInfo n, AccessibilityNodeInfo clickAncestor,
                      int depth, Matcher m, Found f, int[] counter) {
        if (n == null || depth > MAX_DEPTH || counter[0] >= MAX_NODES) return;
        counter[0]++;
        AccessibilityNodeInfo clickTarget = n.isClickable() ? n : clickAncestor;
        if (n.isVisibleToUser()) {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            if (b.width() > 0 && b.height() > 0) {
                int s = m.score(n, b);
                if (s != NO_MATCH && s > f.score) {
                    f.score = s;
                    f.bounds.set(b);
                    f.info = "[" + TextRules.simpleName(String.valueOf(n.getClassName()))
                            + " " + TextRules.clip(n.getContentDescription() != null
                            ? n.getContentDescription() : n.getText(), 24) + "]";
                    if (f.clickable != null) {
                        safeRecycle(f.clickable);
                        f.clickable = null;
                    }
                    f.checked = isOn(n) || (clickTarget != null && isOn(clickTarget));
                    f.checkable = n.isCheckable() || (clickTarget != null && clickTarget.isCheckable());
                    if (clickTarget != null) {
                        // Un grand conteneur cliquable (la video entiere) : cliquer dessus
                        // mettrait la video en pause au lieu d'aimer. On tapera au centre du bouton.
                        Rect cb = new Rect();
                        clickTarget.getBoundsInScreen(cb);
                        boolean tooBig = cb.width() > f.maxClickW && cb.height() > f.maxClickH;
                        if (!tooBig) f.clickable = AccessibilityNodeInfo.obtain(clickTarget);
                    }
                }
            }
        }
        int cc = n.getChildCount();
        for (int i = 0; i < cc; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            try {
                walk(c, clickTarget, depth + 1, m, f, counter);
            } finally {
                safeRecycle(c);
            }
        }
    }

    private static boolean isOn(AccessibilityNodeInfo n) {
        return n != null && n.isCheckable() && n.isChecked();
    }

    private void release(Found f) {
        if (f != null && f.clickable != null) {
            safeRecycle(f.clickable);
            f.clickable = null;
        }
    }

    @SuppressWarnings("deprecation")
    private static void safeRecycle(AccessibilityNodeInfo n) {
        try {
            if (n != null && Build.VERSION.SDK_INT < 33) n.recycle();
        } catch (Throwable ignored) { }
    }

    // =====================================================================
    //  Analyse de l'ecran : messages d'erreur, profil utilisateur, doublons
    // =====================================================================

    private static final class Item {
        final String t;
        final Rect b;
        Item(String t, Rect b) { this.t = t; this.b = b; }
    }

    private static final class Screen {
        final ArrayList<String> texts = new ArrayList<>();
        final ArrayList<Item> items = new ArrayList<>();
        AccessibilityNodeInfo okNode;
        Rect okBounds;
        AccessibilityNodeInfo backNode;
        Rect backBounds;
        int w, h;
    }

    private Screen scan(AccessibilityNodeInfo root) {
        Screen s = new Screen();
        int[] sc = screen();
        s.w = sc[0];
        s.h = sc[1];
        scanNode(root, null, 0, s, new int[]{0});
        return s;
    }

    @SuppressWarnings("deprecation")
    private void scanNode(AccessibilityNodeInfo n, AccessibilityNodeInfo clickAncestor,
                          int depth, Screen s, int[] counter) {
        if (n == null || depth > MAX_DEPTH || counter[0] >= MAX_NODES) return;
        counter[0]++;
        AccessibilityNodeInfo clickTarget = n.isClickable() ? n : clickAncestor;
        if (n.isVisibleToUser()) {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            if (b.width() > 0 && b.height() > 0) {
                String t = TextRules.norm(n.getText());
                String d = TextRules.norm(n.getContentDescription());
                if (!t.isEmpty()) {
                    s.texts.add(t);
                    s.items.add(new Item(t, b));
                }
                if (!d.isEmpty()) s.texts.add(d);
                if (s.okBounds == null && ("ok".equals(t) || "ok".equals(d))) {
                    s.okBounds = b;
                    if (clickTarget != null) s.okNode = AccessibilityNodeInfo.obtain(clickTarget);
                }
                if (s.backBounds == null && TextRules.isBackDesc(d)
                        && b.top < s.h * 0.15 && b.left < s.w * 0.3) {
                    s.backBounds = b;
                    if (clickTarget != null) s.backNode = AccessibilityNodeInfo.obtain(clickTarget);
                }
            }
        }
        int cc = n.getChildCount();
        for (int i = 0; i < cc; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            try {
                scanNode(c, clickTarget, depth + 1, s, counter);
            } finally {
                safeRecycle(c);
            }
        }
    }

    private void releaseScreen(Screen s) {
        if (s == null) return;
        safeRecycle(s.okNode);
        safeRecycle(s.backNode);
        s.okNode = null;
        s.backNode = null;
    }

    /** Empreinte de la video affichee (pseudo + legende), ou 0 si illisible. */
    private long signatureOf(Screen s) {
        ArrayList<Item> sel = new ArrayList<>();
        for (Item it : s.items) {
            int cx = it.b.centerX();
            int cy = it.b.centerY();
            if (cy > s.h * 0.55 && cy < s.h * 0.835 && cx < s.w * 0.72) sel.add(it);
        }
        Collections.sort(sel, new Comparator<Item>() {
            @Override public int compare(Item x, Item y) {
                if (x.b.top != y.b.top) return x.b.top < y.b.top ? -1 : 1;
                if (x.b.left != y.b.left) return x.b.left < y.b.left ? -1 : 1;
                return 0;
            }
        });
        ArrayList<String> parts = new ArrayList<>();
        for (Item it : sel) parts.add(it.t);
        return TextRules.videoSignature(parts);
    }

    /**
     * Situations hors du fil des Shorts : message d'erreur a fermer, profil
     * d'utilisateur a quitter. Retourne un delai > 0 si une action a ete faite.
     */
    private long handleInterrupts(Screen sc) {
        // 1) "Unable to like the video" : on ferme le message (bouton OK)
        if (TextRules.isLikeErrorDialog(sc.texts)) {
            boolean ok = false;
            if (sc.okNode != null) {
                try {
                    ok = sc.okNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                } catch (Throwable ignored) { }
            }
            if (!ok && sc.okBounds != null) ok = tap(sc.okBounds.centerX(), sc.okBounds.centerY());
            if (!ok) ok = performGlobalAction(GLOBAL_ACTION_BACK);
            if (likePending) {
                likePending = false;
                if (sessionLikes > 0) sessionLikes--;
                prefs.addLikes(-1);
                if (lastLikeSig != 0L) prefs.forgetSeen(lastLikeSig);
                log("J'aime refusé par AFree : compteur corrigé");
            }
            log("Message d'erreur fermé (" + (ok ? "ok" : "échec") + ")");
            return 900;
        }
        // 2) Profil d'utilisateur ouvert par erreur : retour
        if (TextRules.isProfileScreen(sc.texts)) {
            profileTries++;
            if (profileTries > 8) {
                stopInternal("bloqué sur un profil (retour impossible)");
                return 1000;
            }
            boolean ok;
            String how;
            if (profileTries % 2 == 1) {
                ok = performGlobalAction(GLOBAL_ACTION_BACK);
                how = "retour système";
            } else {
                ok = clickBackArrow(sc);
                how = "flèche de retour";
            }
            setStatus("Retour depuis un profil…");
            log("Profil utilisateur détecté : " + how + " (" + (ok ? "ok" : "échec") + ")");
            return 1200;
        }
        profileTries = 0;
        return 0;
    }

    private boolean clickBackArrow(Screen sc) {
        boolean ok = false;
        if (sc.backNode != null) {
            try {
                ok = sc.backNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            } catch (Throwable ignored) { }
        }
        if (!ok) {
            float x = sc.backBounds != null ? sc.backBounds.centerX() : sc.w * 0.07f;
            float y = sc.backBounds != null ? sc.backBounds.centerY() : sc.h * 0.075f;
            ok = tap(x, y);
        }
        return ok;
    }

    // =====================================================================
    //  Actions : clic, tap, balayage
    // =====================================================================

    private boolean click(Found f) {
        boolean ok = false;
        if (f.clickable != null) {
            try {
                ok = f.clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            } catch (Throwable ignored) { }
        }
        if (!ok) ok = tap(f.bounds.centerX(), f.bounds.centerY());
        return ok;
    }

    private boolean tap(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        return gesture(p, 60);
    }

    /** Appui un peu plus long (certains telephones ignorent les appuis tres courts). */
    private boolean tapLong(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        p.lineTo(x, y + 0.5f);
        return gesture(p, 110);
    }

    private boolean swipeUp() {
        int[] sc = screen();
        float w = sc[0];
        float h = sc[1];
        float x0 = w * (0.72f + rnd.nextFloat() * 0.10f);
        float x1 = x0 + w * (rnd.nextFloat() * 0.06f - 0.03f);
        float y0 = h * (0.74f + rnd.nextFloat() * 0.06f);
        float y1 = h * (0.26f + rnd.nextFloat() * 0.06f);
        Path p = new Path();
        p.moveTo(x0, y0);
        p.lineTo(x1, y1);
        return gesture(p, prefs.fastMode() ? 110 + rnd.nextInt(70) : 220 + rnd.nextInt(180));
    }

    private boolean gesture(Path p, long durationMs) {
        GestureDescription.Builder b = new GestureDescription.Builder();
        b.addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(1L, durationMs)));
        gestureBusy = true;
        gestureStartedAt = SystemClock.uptimeMillis();
        boolean accepted;
        try {
            accepted = dispatchGesture(b.build(), new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) {
                    gestureBusy = false;
                    gestureFails = 0;
                }
                @Override public void onCancelled(GestureDescription d) {
                    gestureBusy = false;
                    gestureFails++;
                    log("Geste annulé par le système");
                }
            }, handler);
        } catch (Throwable t) {
            accepted = false;
            log("dispatchGesture a échoué : " + t.getMessage());
        }
        if (!accepted) {
            gestureBusy = false;
            gestureFails++;
        }
        return accepted;
    }

    @SuppressWarnings("deprecation")
    private int[] screen() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    // =====================================================================
    //  Bouton flottant "stop" (garde aussi l'ecran allume pendant la tache)
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void showOverlay() {
        if (overlay != null) return;
        try {
            final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            TextView tv = new TextView(this);
            tv.setText("\u25A0");
            tv.setTextColor(0xFFFF4D8D);
            tv.setShadowLayer(dp(6), 0, 0, 0xFFFF2BD6);
            tv.setTextSize(18);
            tv.setGravity(Gravity.CENTER);
            tv.setContentDescription("Arrêter AfreeBot");
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0xE60B1220);
            bg.setStroke(dp(2), 0xFFFF2BD6);
            tv.setBackground(bg);

            final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    dp(48), dp(48),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = dp(6);
            lp.y = Math.round(screen()[1] * 0.62f);

            final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
            tv.setOnTouchListener(new View.OnTouchListener() {
                private float downX, downY;
                private int startX, startY;
                private boolean moved;

                @Override public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getRawX();
                            downY = e.getRawY();
                            startX = lp.x;
                            startY = lp.y;
                            moved = false;
                            return true;
                        case MotionEvent.ACTION_MOVE: {
                            float dx = e.getRawX() - downX;
                            float dy = e.getRawY() - downY;
                            if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                            if (moved) {
                                lp.x = startX + Math.round(dx);
                                lp.y = startY + Math.round(dy);
                                try { wm.updateViewLayout(v, lp); } catch (Throwable ignored) { }
                            }
                            return true;
                        }
                        case MotionEvent.ACTION_UP:
                            if (!moved) {
                                handler.post(new Runnable() {
                                    @Override public void run() { stopInternal("arrêt manuel (bouton flottant)"); }
                                });
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
            wm.addView(tv, lp);
            overlay = tv;
        } catch (Throwable t) {
            overlay = null;
            log("Bouton flottant indisponible : " + t.getMessage());
        }
    }

    private void hideOverlay() {
        View o = overlay;
        overlay = null;
        if (o == null) return;
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            wm.removeViewImmediate(o);
        } catch (Throwable ignored) { }
    }

    // =====================================================================
    //  Dump de l'ecran (pour trouver l'identifiant du bouton j'aime)
    // =====================================================================

    // =====================================================================
    //  Calibrage : un seul appui sur le bouton, quel que soit le telephone
    // =====================================================================

    private void showCalibration(final int kind) {
        hideCalibration();
        try {
            final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            FrameLayout root = new FrameLayout(this);
            root.setBackgroundColor(0x99000000);

            TextView msg = new TextView(this);
            msg.setText(kind == CAL_LIKE
                    ? "Touchez le bouton ❤ (J'aime) d'une vidéo AFree"
                    : "Touchez le bouton d'actualisation ↻ d'AFree");
            msg.setTextColor(0xFFFFFFFF);
            msg.setTextSize(18);
            msg.setGravity(Gravity.CENTER);
            msg.setPadding(dp(24), dp(16), dp(24), dp(16));
            GradientDrawable mbg = new GradientDrawable();
            mbg.setColor(0xDD0E1730);
            mbg.setCornerRadius(dp(16));
            mbg.setStroke(dp(1), 0xFF22E4FF);
            msg.setBackground(mbg);
            FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            mlp.setMargins(dp(24), dp(96), dp(24), 0);
            root.addView(msg, mlp);

            TextView cancel = new TextView(this);
            cancel.setText("Annuler");
            cancel.setTextColor(0xFFFFFFFF);
            cancel.setTextSize(16);
            cancel.setGravity(Gravity.CENTER);
            cancel.setPadding(dp(32), dp(14), dp(32), dp(14));
            GradientDrawable cbg = new GradientDrawable();
            cbg.setColor(0xFFFF3B6B);
            cbg.setCornerRadius(dp(14));
            cancel.setBackground(cbg);
            cancel.setClickable(true);
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    hideCalibration();
                    log("Calibrage annulé");
                }
            });
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            clp.setMargins(0, 0, 0, dp(96));
            root.addView(cancel, clp);

            root.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        int[] sc = screen();
                        int px = clampInt(Math.round(e.getRawX() * 1000f / sc[0]), 0, 1000);
                        int py = clampInt(Math.round(e.getRawY() * 1000f / sc[1]), 0, 1000);
                        if (kind == CAL_LIKE) {
                            prefs.setLikeCalibration(px, py);
                            if (learner != null) learner.reset();
                            log("Cœur calibré : " + (px / 10f) + " % / " + (py / 10f) + " %");
                        } else {
                            prefs.saveRefresh(prefs.refreshAfter(), px, py);
                            log("Bouton d'actualisation calibré : " + (px / 10f) + " % / " + (py / 10f) + " %");
                        }
                        Toast.makeText(getApplicationContext(), "Position enregistrée : "
                                + (px / 10f) + " % / " + (py / 10f) + " %", Toast.LENGTH_LONG).show();
                        hideCalibration();
                    }
                    return true;
                }
            });

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            wm.addView(root, lp);
            calibView = root;
            log("Calibrage en cours : touchez le bouton dans AFree");
        } catch (Throwable t) {
            calibView = null;
            log("Calibrage indisponible : " + t.getMessage());
        }
    }

    private void hideCalibration() {
        View v = calibView;
        calibView = null;
        if (v == null) return;
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            wm.removeViewImmediate(v);
        } catch (Throwable ignored) { }
    }

    /** Resume de ce que le bot voit : sert a comprendre pourquoi le j'aime ne marche pas sur un telephone. */
    private String diagnostics(AccessibilityNodeInfo root) {
        StringBuilder sb = new StringBuilder();
        sb.append("--- diagnostic AfreeBot ---\n");
        sb.append("capture ecran possible=").append(Build.VERSION.SDK_INT >= 30)
                .append(" desactivee=").append(shotDisabled).append('\n');
        sb.append("methode apprise=").append(learner == null || learner.locked() < 0
                ? "aucune" : LikeLearner.name(learner.locked())).append('\n');
        sb.append("calibrage coeur=").append(prefs.hasLikeCalibration()
                ? (prefs.likeCalXPermille() / 10f) + "% / " + (prefs.likeCalYPermille() / 10f) + "%" : "non").append('\n');
        sb.append("coordonnees par defaut coeur=").append(prefs.likeXPermille() / 10f).append("% / ")
                .append(prefs.likeYPermille() / 10f).append("%\n");
        sb.append("licence etat=").append(license == null ? "?" : String.valueOf(license.status())).append('\n');
        try {
            Targets t = findTargets(root);
            sb.append("bouton coeur (description/id): ")
                    .append(t.node == null ? "introuvable" : t.node.info + " " + t.node.bounds.toShortString()
                            + " coche=" + t.node.checked + " cochable=" + t.node.checkable).append('\n');
            sb.append("1re icone colonne de droite: ")
                    .append(t.struct == null ? "introuvable" : t.struct.info + " " + t.struct.bounds.toShortString()).append('\n');
            releaseTargets(t);
            Screen sc = scan(root);
            try {
                curScreen = sc;
                sb.append("compteur de j'aime lu=").append(currentLikeCount()).append('\n');
            } finally {
                curScreen = null;
                releaseScreen(sc);
            }
            int[] dm = screen();
            Found rf = find(root, refreshMatcher(dm[0], dm[1]));
            sb.append("bouton actualiser (noeud): ")
                    .append(rf == null ? "introuvable" : rf.info + " " + rf.bounds.toShortString()).append('\n');
            release(rf);
        } catch (Throwable th) {
            sb.append("erreur diagnostic: ").append(th).append('\n');
        }
        sb.append("actualiser apres=").append(prefs.refreshAfter()).append(" videos deja aimees ; position ")
                .append(prefs.refreshXPermille() / 10f).append("% / ").append(prefs.refreshYPermille() / 10f).append("%\n");
        sb.append("---\n");
        return sb.toString();
    }

    private void doDump() {
        String text;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            text = "Aucune fenêtre active lisible au moment du dump.\n";
        } else {
            try {
                text = buildDump(root);
            } catch (Throwable t) {
                text = "Erreur pendant le dump : " + t + "\n";
            } finally {
                safeRecycle(root);
            }
        }
        try (FileOutputStream out = new FileOutputStream(dumpFile(this))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) {
            log("Écriture du dump impossible : " + t.getMessage());
        }
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("afreebot-dump", text));
        } catch (Throwable ignored) { }
        log("Dump enregistré (" + text.length() + " caractères)");
        Toast.makeText(getApplicationContext(),
                "Dump copié (" + text.length() + " car.). Collez-le ou partagez-le.",
                Toast.LENGTH_LONG).show();
    }

    private String buildDump(AccessibilityNodeInfo root) {
        int[] sc = screen();
        StringBuilder sb = new StringBuilder(8192);
        sb.append("AfreeBot dump\n");
        sb.append("date=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append('\n');
        sb.append("package=").append(root.getPackageName()).append('\n');
        sb.append("cible=").append(prefs.targetPackage()).append('\n');
        sb.append("ecran=").append(sc[0]).append('x').append(sc[1])
                .append(" sdk=").append(Build.VERSION.SDK_INT)
                .append(" appareil=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append(diagnostics(root));
        sb.append("legende: C=cliquable L=clic long S=defilable V=visible\n---\n");
        int[] counter = {0};
        dumpNode(root, 0, sb, counter);
        sb.append("---\nnoeuds=").append(counter[0]).append('\n');
        return sb.toString();
    }

    private void dumpNode(AccessibilityNodeInfo n, int depth, StringBuilder sb, int[] counter) {
        if (n == null || depth > MAX_DEPTH || counter[0] >= MAX_NODES || sb.length() > 140000) return;
        counter[0]++;
        Rect b = new Rect();
        n.getBoundsInScreen(b);
        for (int i = 0; i < depth && i < 30; i++) sb.append(' ');
        sb.append(TextRules.simpleName(n.getClassName() == null ? null : n.getClassName().toString()));
        String id = n.getViewIdResourceName();
        if (id != null) sb.append(" id=").append(id);
        CharSequence t = n.getText();
        if (t != null && t.length() > 0) sb.append(" text=\"").append(TextRules.clip(t, 60)).append('"');
        CharSequence d = n.getContentDescription();
        if (d != null && d.length() > 0) sb.append(" desc=\"").append(TextRules.clip(d, 60)).append('"');
        sb.append(" [").append(b.left).append(',').append(b.top).append(',')
                .append(b.right).append(',').append(b.bottom).append("] ");
        if (n.isClickable()) sb.append('C');
        if (n.isLongClickable()) sb.append('L');
        if (n.isScrollable()) sb.append('S');
        if (n.isVisibleToUser()) sb.append('V');
        sb.append('\n');
        int cc = n.getChildCount();
        for (int i = 0; i < cc; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            try {
                dumpNode(c, depth + 1, sb, counter);
            } finally {
                safeRecycle(c);
            }
        }
    }
}
