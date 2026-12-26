package mg.afreebot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Bundle;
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
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
    private static final int PH_C_TYPE = 6;     // commentaires : ecriture du texte
    private static final int PH_C_SEND = 7;     // commentaires : envoi
    private static final int PH_C_CLOSE = 8;    // commentaires : fermeture de la feuille
    private static final int PH_F_CLICK = 9;    // suivre : profil ouvert, bouton Suivre
    private static final int PH_F_SCROLL = 10;  // suivre : defilement du profil
    private static final int PH_F_BACK = 11;    // suivre : retour vers le fil
    private static final int PH_L_LIST = 12;    // modes Video / Chaine : liste (onglet Videos ou Channels)
    private static final int PH_L_ITEM = 13;    // modes Video / Chaine : page ouverte (j'aime ou suivre)
    private static final int PH_L_BACK = 14;    // modes Video / Chaine : retour vers la liste
    static final int CAL_LIKE = 0;
    static final int CAL_REFRESH = 1;
    private static final int NO_MATCH = Integer.MIN_VALUE;
    private static final int MAX_NODES = 3000;
    private static final int MAX_DEPTH = 70;

    // ---------- Etat partage avec l'interface (lu sur le thread principal) ----------
    static volatile AfreeBotService instance;
    static volatile String status = "";
    static volatile int sessionLikes;
    static volatile int sessionUnverified;
    static volatile int sessionSwipes;
    static volatile int sessionRefreshes;
    static volatile int sessionComments;
    static volatile int sessionFollows;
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
    private float probeRing;
    private boolean planned;             // la video courante a deja son plan de taches
    private int tasksMask;               // taches restantes sur la video courante
    private int[] taskOrder = new int[0]; // ordre des taches de la video courante
    private final ArrayList<int[]> orderBag = new ArrayList<>();   // sac d'ordres (ordre equilibre)
    private int[] lastOrder;             // ordre de la video precedente
    private final ArrayList<String> commentBag = new ArrayList<>();
    private int outcome;                 // 0 = neutre, 1 = une action a ete faite, 2 = tout etait deja fait
    private int lastKind = TextRules.KIND_VIDEO;
    private int noVideoStreak;
    private boolean adBackTried;
    private long lastFp;
    private int sameFp;
    private boolean swipedSince;
    private long inTargetAt;
    private long lastTapAt;
    private int leftTries;
    private int imeTicks;
    private String videoHandle = "";
    private long videoKey;
    private long handleKey;
    private String curComment = "";
    private String lastComment = "";
    private int flowTicks;
    private int flowTries;
    private int sendAttempts;
    private int closeTries;
    private boolean sendChecked;
    private int sendStage;               // envoi : 0 chercher le bouton orange, 1 attente, 2 verifier, 3 envoi classique, 4 attente verif.
    private boolean pasteTried;
    private int mode;                    // 0 = Shorts, 1 = onglet Videos, 2 = onglet Channels
    private final java.util.HashSet<Long> skipKeys = new java.util.HashSet<>();   // elements abandonnes (session)
    private int listWait, listTabTries, listEnd;
    private long lastBackAt;            // dernier retour (fleche, X, retour systeme) envoye par le bot
    private int selfExitTries;           // relances d'AFree apres une sortie provoquee par un retour
    private int unexpTries;            // pages inattendues (profil / chaine / video) : tentatives de retour
    private long lastListSig;
    private boolean scrollFirst;
    private long curKey;
    private String curName = "";
    private int curX, curY, curAx, curAy;
    private float itemRatioBefore = -1f;
    private long itemStartedAt, itemClickAt;
    private long itemInfoBefore = -1L;
    private boolean itemRestoring;       // mode sans capture : on remet un j'aime que nous venons de retirer
    private int itemLikeErrors;          // messages "Unable to update the like" rencontres sur cette video
    private int itemReads;
    private int itemTicks, itemStage, itemTaps, itemClickTick, itemOpenTries, itemArea;
    private boolean itemClicked, itemNoProbe;
    private long itemSeenAt;             // chaine : depuis quand « Following » est affiche (0 = pas encore)
    private int postErrors;             // erreurs "Unable to post comment" pour ce commentaire
    private long sendTapAt;             // v1.10.12 : instant du dernier appui sur « envoyer »
    private int commentWaitTicks;       // v1.10.12 : attentes de confirmation (pour ne journaliser qu'une fois)
    private long settleUntil;            // envoi : delai d'attente avant de compter le commentaire
    private int followStage;             // suivre : 0 chercher le bouton, 1 lire sa couleur
    private static final long SHOT_GAP = 380;   // ecart minimal entre deux captures d'ecran (Android : ~333 ms)
    private static final int TURBO_SAMPLE = 4;   // mode Turbo : 1 j'aime sur 4 est reverifie (capture apres l'appui)
    private int turboStreak;             // j'aime Turbo consecutifs sans verification
    private int turboOffUntil;           // Turbo suspendu tant que sessionLikes < cette valeur (apres un j'aime sans effet)
    static volatile int sessionUltra;    // j'aime envoyes en mode Ultra (1 appui, non verifie) pendant la session
    private int ultraWait;               // Ultra : relectures avant d'utiliser les coordonnees (bouton pas encore affiche)
    private int ultraFail;
    private int ultraVerify;                // 0 rien, 1 appui donne (attente du controle), 2 lecture du coeur en cours
    private long ultraVerifyAt, ultraVerifySig;
    private int ultraRetaps, ultraConfirm;
    private long ultraKey;               // Ultra : lecture precedente (video + position du coeur) : on touche quand l'ecran ne bouge plus
    private int ultraSteady;             // Ultra : relectures en attendant que l'ecran se stabilise
    private long ultraLastSig;           // Ultra : signature de la derniere video touchee
    private boolean ultraTapped;         // Ultra : la derniere video a ete touchee (on attend que l'ecran change)
    private int ultraSame;               // Ultra : lectures de suite avec la meme video apres un defilement
    private int ultraReswipes;           // Ultra : defilements refaits parce que la video n'a pas change
    // v1.10.10 : la video ne defile pas (telephone lent) -> defilement renforce, jamais un 2e appui sur la meme video
    private int swipeLevel;              // 0 = geste habituel ; 1 = long et lent ; 2 = tres lent ; 3 = action d'accessibilite
    private int stuckSwipes;             // defilements renforces de suite sans nouvelle video
    private int stuckAlt;                // alternance action d'accessibilite / geste lent (niveau 3)
    private boolean ultraStuck;          // la derniere video touchee est restee a l'ecran : on ne la retouche PAS
    // HUD
    private boolean paused;
    private ImageView hudPauseBtn;
    private TextView hudSpeedBtn, hudTitle, hudStats, hudRate, hudAction;
    private HudBars hudBars;
    private GradientDrawable hudCardBg;
    private LinearGradient hudShader;
    private Matrix hudMat;
    private Runnable hudShimmerRun;
    private float hudPhase;
    private long hudAt;
    private final long[] hudVid = new long[256];    // instants des videos traitees (statistiques du HUD)
    private int hudVidN;
    private final long[] hudLike = new long[256];   // instants des j'aime donnes
    private int hudLikeN;
    static volatile int sessionUltraLiked;          // Ultra : videos deja aimees, non retouchees
    static volatile int sessionUltraNoVideo;   // Ultra : ecrans sans video reconnue (non touches : publicite, chargement)               // Ultra : gestes refuses de suite sur la video courante
    static volatile int sessionTurbo;    // j'aime envoyes en Turbo (non reverifies) pendant la session
    private int probeConfirm;            // relectures de la couleur du coeur sur une video deja vue
    private int recoverCount;            // reprises automatiques dans la fenetre courante
    private long recoverWindowAt;
    // ---- v1.11.0 : taux de reussite, surveillance de la video, ecran allume, auto-test ----
    final Health health = new Health();
    private long lastNewVideoAt;
    private long proPrevSig;
    private int stuckResets;
    private View keepAwakeView;
    static volatile String lastSelfTest = "";
    static volatile boolean selfTestPending;
    private boolean stRunning;
    private long stStartAt;
    private int stNull;
    private long awaySince;              // depuis quand AFree n'est plus affiche (ecran d'accueil, plantage)
    private int listUpNeeded;            // balayages vers le haut restant a faire apres une fin de liste
    private int listEndCycles;           // fins de liste atteintes (modes Video / Chaine) : on recharge et on attend
    private long lastRetryTapAt;        // dernier appui sur « Réessayer »
    private int likeRetries;             // j'aime : nouveaux essais sur la video courante
    private long lastActAt;              // dernier geste envoye (surveillance anti-blocage)
    private long idleOkUntil;            // attente voulue (pause, actualisation) : pas d'alerte avant
    private int stallResets;
    private long followStartedAt;        // suivre : heure d'ouverture du profil
    private int followOpenTries;
    private boolean followAbandoned;     // suivre : profil jamais reconnu, on s'en echappe
    private int noVideoRescans;          // ecran sans video reconnue : nouvelles lectures avant de defiler
    private boolean followNoProbe;       // suivre : capture indisponible pour ce profil
    private int followTaps;
    private long followPressAt, followGrayAt;   // suivi : dernier appui / depuis quand le bouton est gris
    private int followArea;
    private int probeX, probeY, probeRetried;
    private long probeRetryAt;   // j'aime : relecture de la couleur du coeur
    private boolean sawOrange;           // un bouton orange "envoyer" a ete vu avant l'appui (sinon "plus d'orange" ne prouve rien)
    private int sendTaps;
    private int verifyRounds;
    private volatile int blobState;      // 0 = rien, 1 = capture en cours, 2 = reponse recue
    private int blobToken;
    private volatile int blobCount;
    private volatile int blobX;
    private volatile int blobY;
    private long blobStartedAt;
    private boolean followClicked;
    private int scrollLeft;
    private int backTries;
    private boolean vRestoring;
    private long vSig;
    private boolean vPreKnown;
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
    private WindowManager.LayoutParams overlayLp;
    private View menuView;
    private boolean overlayHidden;
    private final Runnable menuTimeout = new Runnable() {
        @Override public void run() { hideMenu(); }
    };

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
            while (LOG.size() > 300) LOG.removeFirst();
        }
        Log.d(TAG, msg);
    }

    private static void setStatus(String s) {
        if (!s.equals(status)) {
            status = s;
            log(s);
            AfreeBotService i = instance;
            if (i != null) i.hudRefresh(false);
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
        Lang.load(this);
        learner = new LikeLearner(prefs.likeStrategy());
        instance = this;
        status = Lang.t("Service prêt", "Service ready");
        try {   // v1.10.18 : permet de retrouver la fenetre d'AFree meme quand Android ne la declare pas « active »
            AccessibilityServiceInfo si = getServiceInfo();
            if (si != null) {
                si.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                setServiceInfo(si);
            }
        } catch (Throwable t) {
            log("Fenêtres interactives indisponibles : " + t.getMessage());
        }
        try { RulesSync.applyCached(prefs); RulesSync.refreshAsync(this, false); } catch (Throwable t) { log("Règles en ligne : " + t.getClass().getSimpleName()); }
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
        stopInternal(Lang.t("service désactivé", "service disabled"));
        hideCalibration();
        instance = null;
        status = Lang.t("Service d'accessibilité désactivé", "Accessibility service disabled");
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        stopInternal(Lang.t("service détruit", "service destroyed"));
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
            setStatus(Lang.t("Aucune application AFree choisie", "No AFree app selected"));
            return false;
        }
        if (license == null || !license.isActive()) {
            setStatus(Lang.t("Licence requise ou expirée", "License required or expired"));
            return false;
        }
        running = true;
        licenseCheckedAt = SystemClock.uptimeMillis();
        lastActAt = licenseCheckedAt;
        health.resetAll();
        lastNewVideoAt = licenseCheckedAt;
        proPrevSig = 0L;
        stuckResets = 0;
        setKeepAwake(prefs.keepScreen());
        noShotNoted = false;
        idleOkUntil = 0L;
        stallResets = 0;
        likeRetries = 0;
        noVideoRescans = 0;
        followAbandoned = false;
        consecSkipped = 0;
        refreshStreak = 0;
        sessionRefreshes = 0;
        vPending = false;
        vStage = 0;
        phase = PH_ENTRY;
        entryLeft = prefs.entryTaps();
        entryWait = 0;
        entryClicked = 0;
        mode = prefs.mode();
        resetList();
        if (mode != Prefs.MODE_SHORTS) phase = PH_L_LIST;
        profileTries = 0;
        lastLikeSig = 0L;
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
        noTapStreak = 0;
        forceLike = false;
        forceTaps = 0;
        sessionUnverified = 0;
        sessionTurbo = 0;
        sessionUltra = 0; heartLogN = 0;
        ultraWait = 0;
        ultraFail = 0;
        ultraKey = 0L;
        ultraSteady = 0;
        ultraLastSig = 0L;
        ultraTapped = false;
        hudVidN = 0;
        ultraVerify = 0;
        ultraConfirm = 0;
        blindHave = false;
        blindWasActive = false;
        blindDisabled = false;
        blindOffUntil = 0;
        blindFailTotal = 0;
        blindBad = 0;
        blindTaps = 0;
        hudLikeN = 0;
        sessionUltraLiked = 0;
        ultraSame = 0;
        ultraReswipes = 0;
        swipeLevel = 0;
        stuckSwipes = 0;
        stuckAlt = 0;
        ultraStuck = false;
        paused = false;
        sessionUltraNoVideo = 0;
        turboStreak = 0;
        turboOffUntil = 0;
        recoverCount = 0;
        recoverWindowAt = 0L;
        awaySince = 0L;
        listEndCycles = 0;
        sessionSwipes = 0;
        sessionComments = 0;
        sessionFollows = 0;
        planned = false;
        tasksMask = 0;
        taskOrder = new int[0];
        commentBag.clear();
        outcome = 0;
        lastKind = TextRules.KIND_VIDEO;
        noVideoStreak = 0;
        adBackTried = false;
        lastFp = 0L;
        sameFp = 0;
        swipedSince = false;
        inTargetAt = SystemClock.uptimeMillis();
        lastTapAt = 0L;
        leftTries = 0;
        vRestoring = false;
        sessionStartMs = SystemClock.elapsedRealtime();
        showOverlay();
        status = Lang.t("Démarrage…", "Starting…");
        String ver = "?";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Throwable ignored) { }
        int[] dsc = screen();
        log("AfreeBot " + ver + " · " + Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE
                + " (API " + Build.VERSION.SDK_INT + ") · écran " + dsc[0] + "x" + dsc[1]
                + " · capture écran " + (Build.VERSION.SDK_INT >= 30 ? "oui" : "non"));
        log("Tâche activée (cible : " + prefs.targetPackage() + ")");
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 800);
        return true;
    }

    private void stopInternal(String why) {
        boolean was = running;
        running = false;
        try { if (prefs != null) prefs.flushMemory(); } catch (Throwable ignored) { }
        if (handler != null) handler.removeCallbacks(tick);
        hideMenu();
        hideOverlay();
        setKeepAwake(false);
        if (was) {
            status = Lang.t("Arrêté : ", "Stopped: ") + why;
            log("Tâche arrêtée : " + why);
        }
    }

    // =====================================================================
    //  Boucle principale
    // =====================================================================

    private void onTick() {
        if (!running) return;
        if (paused) {                                   // pause du HUD : on ne touche a rien, on ne declenche aucune reprise
            long t = SystemClock.uptimeMillis();
            lastActAt = t;
            lastNewVideoAt = t;
            idleOkUntil = t + 6000L;
            setStatus(Lang.t("En pause", "Paused"));
            hudRefresh(false);
            handler.postDelayed(tick, 300);
            return;
        }
        long next;
        try {
            next = step();
            errors = 0;
        } catch (Throwable t) {
            errors++;
            log("Erreur interne : " + t.getClass().getSimpleName() + " " + t.getMessage());
            if (errors >= 8) {
                next = recover(Lang.t("trop d'erreurs internes", "too many internal errors"));
                if (!running) return;
            } else {
                next = 2000;
            }
        }
        hudRefresh(false);
        if (running) handler.postDelayed(tick, Math.max(ultraOn() ? 25L : 60L, next));
    }


    /**
     * v1.10.18 : la fenetre « active » d'Android est parfois nulle alors qu'AFree est bien affiche (changement de fenetre,
     * video lourde...). On cherche alors la fenetre d'application d'AFree dans la liste des fenetres interactives.
     */
    private AccessibilityNodeInfo rootOrFallback(String target) {
        AccessibilityNodeInfo r = getRootInActiveWindow();
        if (r != null) return r;
        try {
            java.util.List<AccessibilityWindowInfo> ws = getWindows();
            if (ws == null) return null;
            for (AccessibilityWindowInfo w : ws) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo wr = w.getRoot();
                if (wr == null) continue;
                CharSequence p = wr.getPackageName();
                if (p != null && target.equals(p.toString())) {
                    if (nullRoots == 0 || nullRoots % 20 == 0) log("Fenêtre d'AFree lue par la liste des fenêtres (fenêtre active indisponible)");
                    return wr;
                }
                safeRecycle(wr);
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** Journal : quelles fenetres Android voit-il quand l'ecran est illisible (aide au diagnostic). */
    private void logWindows(int n) {
        StringBuilder sb = new StringBuilder("Écran illisible (" + n + ") ; fenêtres : ");
        try {
            java.util.List<AccessibilityWindowInfo> ws = getWindows();
            if (ws == null || ws.isEmpty()) {
                sb.append("aucune");
            } else {
                for (AccessibilityWindowInfo w : ws) {
                    if (w == null) continue;
                    AccessibilityNodeInfo wr = w.getRoot();
                    String p = "?";
                    if (wr != null) { CharSequence c = wr.getPackageName(); p = c == null ? "?" : c.toString(); safeRecycle(wr); }
                    sb.append("[type ").append(w.getType()).append(w.isActive() ? " actif" : "").append(w.isFocused() ? " focus" : "")
                            .append(" ").append(p).append("] ");
                }
            }
        } catch (Throwable t) {
            sb.append("indisponible (").append(t.getClass().getSimpleName()).append(")");
        }
        log(sb.toString());
    }


    // =====================================================================
    //  v1.11.0 : taux de reussite, ecran allume, auto-test, statistiques pour le Rapport
    // =====================================================================

    /** Enregistre le resultat d'un j'aime (true = confirme/envoye, false = abandon). Retourne true si le bot vient de s'arreter. */
    private boolean noteOutcome(boolean ok) {
        health.add(ok);
        int n = health.sessionTotal();
        if (n <= 3 || n % 10 == 0) log("Réussite du j'aime : " + health.text() + " (session " + health.sessionOk() + "/" + n + ")");
        if (prefs.autoStopLowRate() && health.tooLow()) {
            String t = health.text();
            health.reset();
            log("Taux de réussite trop bas : " + t + ". Arrêt automatique (réglage modifiable). Envoyez le Rapport.");
            stopInternal(Lang.t("taux de réussite trop bas (" + t + ") : envoyez le Rapport", "success rate too low (" + t + "): send the Report"));
            return true;
        }
        return false;
    }

    /** Garde l'ecran allume tant que le bot tourne : fenetre invisible 1x1 avec FLAG_KEEP_SCREEN_ON. */
    private void setKeepAwake(boolean on) {
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            if (!on) {
                if (keepAwakeView != null) { wm.removeViewImmediate(keepAwakeView); keepAwakeView = null; }
                return;
            }
            if (keepAwakeView != null) return;
            View v = new View(this);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            wm.addView(v, lp);
            keepAwakeView = v;
        } catch (Throwable t) {
            keepAwakeView = null;
            log("Écran toujours allumé indisponible : " + t.getClass().getSimpleName());
        }
    }

    /** Pour les autres classes (RulesSync) : ecrit une ligne dans le journal. */
    static void note(String msg) { log(msg); }

    static boolean isBotRunning() { AfreeBotService s = instance; return s != null && s.running; }

    /** Resume du travail en cours pour le Rapport. */
    static String statsText() {
        AfreeBotService s = instance;
        if (s == null) return "service non connecté";
        return "actif=" + s.running + ", j'aime session=" + s.sessionLikes + ", réussite=" + s.health.text()
                + ", session ok/total=" + s.health.sessionOk() + "/" + s.health.sessionTotal()
                + ", non vérifiés=" + s.sessionUnverified + ", déjà aimés=" + s.sessionUltraLiked + ", phase=" + s.phase
                + ", stratégie apprise=" + (s.learner == null ? "?" : String.valueOf(s.learner.locked()));
    }

    // ---- auto-test « 1 video » : ouvre AFree, verifie l'ecran / le coeur, puis revient avec une checklist ----

    static String startSelfTest() {
        AfreeBotService s = instance;
        if (s == null || s.handler == null) return Lang.t("Activez d'abord le service d'accessibilité", "Enable the accessibility service first");
        return s.selfTestBegin();
    }

    private String selfTestBegin() {
        if (running) return Lang.t("Arrêtez d'abord le bot", "Stop the bot first");
        if (stRunning) return Lang.t("Un test est déjà en cours", "A test is already running");
        if (prefs.targetPackage().isEmpty()) return Lang.t("Choisissez d'abord l'application AFree", "Choose the AFree app first");
        stRunning = true;
        stStartAt = SystemClock.uptimeMillis();
        stNull = 0;
        boolean ok = relaunchTarget();
        setStatus(Lang.t("Test en cours : ouverture d'AFree…", "Test running: opening AFree…"));
        log("Test 1 vidéo : démarrage (relance d'AFree " + (ok ? "ok" : "échec") + ")");
        handler.removeCallbacks(stTick);
        handler.postDelayed(stTick, 3000);
        return null;
    }

    private final Runnable stTick = new Runnable() {
        @Override public void run() {
            try {
                selfTestStep();
            } catch (Throwable t) {
                selfTestFinish(false, false, null, "Erreur interne du test : " + t.getClass().getSimpleName() + " " + t.getMessage(), "", "", null);
            }
        }
    };

    private void selfTestStep() {
        if (!stRunning) return;
        String target = prefs.targetPackage();
        long el = SystemClock.uptimeMillis() - stStartAt;
        AccessibilityNodeInfo root = rootOrFallback(target);
        if (root == null) {
            stNull++;
            if (el < 15000L) { handler.postDelayed(stTick, 1000); return; }
            logWindows(stNull);
            selfTestFinish(false, false, null, "", "", "", null);
            return;
        }
        String pkg = "";
        Targets t = null;
        try {
            CharSequence c = root.getPackageName();
            pkg = c == null ? "" : c.toString();
            if (!target.equals(pkg)) {
                if (el < 15000L) { handler.postDelayed(stTick, 1000); return; }
                selfTestFinish(true, false, null, "", pkg, "", null);
                return;
            }
            t = findTargets(root);
            boolean have = t.node != null || t.struct != null;
            boolean enabled = t.node == null || t.node.enabled;
            if ((!have || !enabled) && el < 18000L) {          // la video peut encore charger
                releaseTargets(t);
                handler.postDelayed(stTick, 1000);
                return;
            }
            String heart = t.node != null ? t.node.info + " actif=" + t.node.enabled + " coché=" + t.node.checked
                    + " cochable=" + t.node.checkable : (t.struct != null ? "trouvé par la structure de l'écran" : "");
            String state = t.liked ? "déjà aimé (" + t.likedWhy + ")" : "pas encore aimé";
            selfTestFinish(true, true, t, "", pkg, heart, state);
        } finally {
            if (t != null) releaseTargets(t);
            safeRecycle(root);
        }
    }

    private static String mark(boolean ok) { return ok ? "✓ " : "✗ "; }

    private void selfTestFinish(boolean readable, boolean foreground, Targets t, String err, String wrongPkg, String heart, String state) {
        stRunning = false;
        String target = prefs.targetPackage();
        StringBuilder sb = new StringBuilder();
        boolean good = true;
        sb.append(mark(true)).append(Lang.t("Service d'accessibilité connecté", "Accessibility service connected")).append('\n');
        String ver = "?";
        try { ver = getPackageManager().getPackageInfo(target, 0).versionName; } catch (Throwable ignored) { }
        sb.append(mark(true)).append(Lang.t("Application AFree choisie : ", "AFree app chosen: ")).append(target).append(" (").append(ver).append(")\n");
        boolean lic = license != null && license.isActive();
        good &= lic;
        sb.append(mark(lic)).append(Lang.t("Licence active", "License active")).append('\n');
        boolean gest = true;
        try {
            AccessibilityServiceInfo si = getServiceInfo();
            gest = si != null && (si.getCapabilities() & AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES) != 0;
        } catch (Throwable ignored) { }
        good &= gest;
        sb.append(mark(gest)).append(Lang.t("Gestes autorisés (appuis et défilements)", "Gestures allowed (taps and swipes)")).append('\n');
        sb.append(mark(readable)).append(Lang.t("Écran d'AFree lisible", "AFree screen readable")).append(readable ? "" : Lang.t(
                " : Android ne donne aucune fenêtre (voir Rapport, lignes « fenêtres »)", " : Android gives no window (see the Report, « fenêtres » lines)")).append('\n');
        good &= readable;
        if (readable) {
            sb.append(mark(foreground)).append(Lang.t("AFree au premier plan", "AFree in the foreground"))
                    .append(foreground ? "" : " : " + wrongPkg).append('\n');
            good &= foreground;
        }
        if (foreground && t != null) {
            boolean have = t.node != null || t.struct != null;
            boolean enabled = t.node == null || t.node.enabled;
            sb.append(mark(have)).append(Lang.t("Bouton ❤ trouvé", "❤ button found")).append(have ? " : " + heart : "").append('\n');
            if (have) sb.append(enabled ? "✓ " : "✗ ").append(Lang.t("❤ disponible (actif)", "❤ available (enabled)")).append('\n');
            good &= have && enabled;
            if (have) sb.append("ℹ ").append(Lang.t("État du ❤ : ", "❤ state: ")).append(state).append('\n');
            boolean verif = canProbe() || (t.node != null && t.node.checkable);
            sb.append(verif ? "✓ " : "⚠ ").append(verif
                    ? Lang.t("Le bot peut vérifier que le ❤ devient orange", "The bot can check that the ❤ turns orange")
                    : Lang.t("Vérification de la couleur impossible (Android 10 ou capture désactivée) : le bot se fie au compteur", "Colour check unavailable (Android 10 or screenshots off): the bot relies on the counter")).append('\n');
        }
        if (!err.isEmpty()) { sb.append("✗ ").append(err).append('\n'); good = false; }
        sb.append(prefs.hasLikeCalibration() ? "ℹ " : "ℹ ").append(Lang.t(prefs.hasLikeCalibration() ? "Calibrage du ❤ : présent" : "Calibrage du ❤ : aucun (facultatif)",
                prefs.hasLikeCalibration() ? "❤ calibration: present" : "❤ calibration: none (optional)")).append('\n');
        sb.append('\n').append(good
                ? Lang.t("RÉSULTAT : PRÊT. Vous pouvez démarrer le bot.", "RESULT: READY. You can start the bot.")
                : Lang.t("RÉSULTAT : PROBLÈME. Touchez « Partager le Rapport » et envoyez-le.", "RESULT: PROBLEM. Tap « Share the Report » and send it."));
        lastSelfTest = sb.toString();
        selfTestPending = true;
        log("Test 1 vidéo terminé : " + (good ? "PRÊT" : "PROBLÈME") + "\n" + lastSelfTest);
        setStatus(good ? Lang.t("Test terminé : prêt", "Test finished: ready") : Lang.t("Test terminé : problème", "Test finished: problem"));
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(i);
        } catch (Throwable ignored) {
            Toast.makeText(getApplicationContext(), good ? "AfreeBot : test OK" : "AfreeBot : test en échec (ouvrez AfreeBot)", Toast.LENGTH_LONG).show();
        }
    }

    /** Une etape de la boucle. Retourne le delai (ms) avant la suivante. */
    private long step() {
        long now = SystemClock.uptimeMillis();

        if (now - licenseCheckedAt > 5000L) {
            licenseCheckedAt = now;
            if (license == null || !license.isActive()) {
                stopInternal(Lang.t("licence expirée ou invalide : demandez un nouveau jeton", "license expired or invalid: ask for a new token"));
                return 1000;
            }
        }

        if (gestureBusy) {
            if (now - gestureStartedAt > 4000) {
                gestureBusy = false;
                gestureFails++;
                gestureRefuseStreak++;
                log("Geste sans réponse");
            } else {
                return ultraOn() ? 15 : 250;
            }
        }
        if (gestureFails >= 5) {
            return recover(Lang.t("gestes refusés (vérifiez les réglages d'accessibilité)", "gestures refused (check the accessibility settings)"));
        }

        String target = prefs.targetPackage();
        if (target.isEmpty()) {
            stopInternal(Lang.t("aucune application AFree choisie", "no AFree app selected"));
            return 1000;
        }

        if (blindActive()) {                       // Max « eclair » : pas de lecture d'ecran a chaque video
            long br = blindStep(target);
            if (br >= 0) return br;
        } else {
            blindWasActive = false;
        }

        AccessibilityNodeInfo root = rootOrFallback(target);
        if (root == null) {
            nullRoots++;
            setStatus(Lang.t("Écran illisible, nouvel essai…", "Screen unreadable, retrying…"));
            if (nullRoots == 3 || nullRoots % 10 == 0) logWindows(nullRoots);
            if (nullRoots == 5 || nullRoots == 12) {            // v1.10.18 : reactive la fenetre d'AFree (pas de balayage, pas d'appui)
                boolean ok = relaunchTarget();
                log("Écran illisible depuis " + nullRoots + " essais : AFree remis au premier plan (" + (ok ? "ok" : "échec") + ")");
                return 2500;
            }
            if (nullRoots >= 20) {
                nullRoots = 0;
                return recover(Lang.t("l'écran d'AFree reste illisible", "the AFree screen stays unreadable"));
            }
            return 1000;
        }
        try {
            if (nullRoots >= 3) log("Écran de nouveau lisible après " + nullRoots + " essais");
            nullRoots = 0;
            CharSequence pkgCs = root.getPackageName();
            String pkg = pkgCs == null ? "" : pkgCs.toString();
            if (!target.equals(pkg)) {
                if (TextRules.isImePackage(pkg)) {                // clavier a l'ecran : transitoire
                    imeTicks++;
                    if (imeTicks % 8 == 0) performGlobalAction(GLOBAL_ACTION_BACK);   // le masquer
                    return 400;
                }
                return handleLeftTarget(pkg, target, now);
            }
            inTargetAt = now;
            leftTries = 0;
            awaySince = 0L;
            if (now - lastBackAt > 6000L) selfExitTries = 0;
            imeTicks = 0;
            return inApp(root);
        } finally {
            safeRecycle(root);
        }
    }

    /**
     * AFree n'est plus au premier plan. Si on vient de toucher l'ecran (clic sur une publicite ?) ou si un
     * navigateur / le Play Store s'est ouvert, on revient en arriere (retour systeme, puis relance d'AFree).
     * Sinon (l'utilisateur est parti de lui-meme) : simple pause, on ne touche a rien.
     */
    private long handleLeftTarget(String pkg, String target, long now) {
        boolean ours = pkg.equals(getPackageName()) || pkg.equals("com.android.systemui") || pkg.isEmpty();
        long sinceIn = now - inTargetAt;
        // Sortie d'AFree provoquee par NOTRE retour (ex. 2 retours de suite) : on relance AFree tout de suite
        if (now - lastBackAt <= 3500L && selfExitTries < 3) {
            selfExitTries++;
            boolean ok = false;
            try {
                Intent li = getPackageManager().getLaunchIntentForPackage(target);
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(li);
                    ok = true;
                }
            } catch (Throwable t) {
                log("Relance d'AFree impossible : " + t.getMessage());
            }
            setStatus(Lang.t("Retour vers AFree…", "Going back to AFree…"));
            log("Sortie d'AFree provoquée par un retour (" + pkg + ") : relance d'AFree (" + (ok ? "ok" : "échec")
                    + ", " + selfExitTries + "/3)");
            lastBackAt = 0L;
            return 1500;
        }
        // Une application s'ouvre dans les 3,5 s qui suivent un de NOS appuis = clic sur une publicite.
        // Un navigateur / le Play Store qui s'ouvre dans les 15 s qui suivent la sortie d'AFree aussi.
        // Une fois le retour commence (leftTries > 0), on le poursuit. Les defilements ne comptent pas.
        boolean suspect = !ours && (leftTries > 0 || now - lastTapAt <= 3500L
                || (TextRules.isBrowserPackage(pkg) && sinceIn <= 15000L));
        if (suspect && leftTries < 6) {
            leftTries++;
            String how;
            boolean ok = false;
            if (leftTries <= 3) {
                ok = performGlobalAction(GLOBAL_ACTION_BACK);
                how = "retour système";
            } else {
                how = "relance d'AFree";
                try {
                    Intent li = getPackageManager().getLaunchIntentForPackage(target);
                    if (li != null) {
                        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(li);
                        ok = true;
                    }
                } catch (Throwable t) {
                    log("Relance d'AFree impossible : " + t.getMessage());
                }
            }
            setStatus(Lang.t("Retour vers AFree…", "Going back to AFree…"));
            log("Autre application ouverte (" + pkg + ") juste après un appui, publicité ? : "
                    + how + " (" + (ok ? "ok" : "échec") + ", essai " + leftTries + "/6)");
            return 1500;
        }
        // AFree ferme (plantage, tue par Android) : ecran d'accueil ou boite « l'application s'est arretee » au premier plan
        if (TextRules.isLauncherPackage(pkg)) {
            if (awaySince == 0L) awaySince = now;
            if (now - awaySince >= 20000L) {
                awaySince = 0L;
                return recover(Lang.t("AFree n'est plus affiché (fermé ou planté)", "AFree is no longer displayed (closed or crashed)"));
            }
            setStatus(Lang.t("AFree fermé : relance dans quelques secondes…", "AFree closed: restarting shortly…"));
            return 1500;
        }
        setStatus(Lang.t("En pause : AFree n'est pas au premier plan", "Paused: AFree is not in the foreground"));
        return 1500;
    }

    /** Relance AFree (intent de lancement). */
    private boolean relaunchTarget() {
        try {
            Intent li = getPackageManager().getLaunchIntentForPackage(prefs.targetPackage());
            if (li != null) {
                li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(li);
                return true;
            }
        } catch (Throwable t) {
            log("Relance d'AFree impossible : " + t.getMessage());
        }
        return false;
    }

    /**
     * Reprise automatique : au lieu de s'arreter sur un blocage (liste introuvable, page impossible a quitter, erreurs,
     * AFree ferme...), le bot remet son etat a zero, relance AFree et repart du debut du mode choisi. Il ne s'arrete
     * qu'apres 6 reprises en 10 minutes (probleme qui ne se resout pas).
     */
    private long recover(String why) {
        long now = SystemClock.uptimeMillis();
        if (now - recoverWindowAt > 600000L) {
            recoverWindowAt = now;
            recoverCount = 0;
        }
        recoverCount++;
        if (recoverCount > 6) {
            stopInternal(why);
            return 1000;
        }
        log("Reprise automatique " + recoverCount + "/6 : " + why);
        setStatus(Lang.t("Reprise automatique (", "Automatic recovery (") + recoverCount + "/6)…");
        planned = false;
        tasksMask = 0;
        vPending = false;
        vStage = 0;
        vRestoring = false;
        probeState = 0;
        probeToken++;
        blobToken++;
        blobState = 0;
        likeRetries = 0;
        noVideoStreak = 0;
        noVideoRescans = 0;
        followAbandoned = false;
        unexpTries = 0;
        backTries = 0;
        closeTries = 0;
        profileTries = 0;
        leftTries = 0;
        gestureBusy = false;
        gestureFails = 0;
        errors = 0;
        nullRoots = 0;
        stallResets = 0;
        lastActAt = now;
        idleOkUntil = now + 8000L;
        if (mode == Prefs.MODE_SHORTS) {
            phase = PH_ENTRY;
            entryLeft = prefs.entryTaps();
            entryWait = 0;
            entryClicked = 0;
        } else {
            resetList();
            phase = PH_L_LIST;
        }
        relaunchTarget();
        return 3000;
    }

    private long inApp(AccessibilityNodeInfo root) {
        Screen scr = scan(root);
        curScreen = scr;
        try {
            if (watchdog(SystemClock.uptimeMillis())) return 250;
            long r = handleInterrupts(scr);
            if (r > 0) return r;
            switch (phase) {
                case PH_ENTRY: return stepEntry(root);
                case PH_LIKE:  return stepLike(root, scr);
                case PH_PROBE: return stepProbe(root);
                case PH_REFRESH: return stepRefresh(root);
                case PH_VERIFY: return stepVerify(root);
                case PH_C_TYPE: return stepCommentType(root, scr);
                case PH_C_SEND: return stepCommentSend(root, scr);
                case PH_C_CLOSE: return stepCommentClose(root, scr);
                case PH_F_CLICK: return stepFollowClick(root, scr);
                case PH_F_SCROLL: return stepFollowScroll();
                case PH_F_BACK: return stepFollowBack(scr);
                case PH_L_LIST: return stepList(scr);
                case PH_L_ITEM: return stepItem(root, scr);
                case PH_L_BACK: return stepListBack(scr);
                default:       return stepSwipe();
            }
        } finally {
            curScreen = null;
            releaseScreen(scr);
        }
    }

    /**
     * Anti-blocage : si le bot est dans la boucle principale (j'aime / defilement) mais n'a plus envoye aucun
     * geste depuis longtemps (hors pause voulue), on repart de zero sur l'ecran courant : nouvelle lecture,
     * nouvel appui ; au 2e blocage de suite, on defile.
     */
    private boolean watchdog(long now) {
        boolean listPhase = phase == PH_L_LIST || phase == PH_L_BACK;
        if (!listPhase && phase != PH_LIKE && phase != PH_PROBE && phase != PH_VERIFY && phase != PH_SWIPE) return false;
        if (now < idleOkUntil || gestureBusy) return false;
        // v1.11.0 : des gestes partent mais la video ne change jamais (defilement sans effet) : on force le changement
        if (phase == PH_SWIPE && mode == Prefs.MODE_SHORTS && prefs.taskLike() && lastNewVideoAt != 0L && now - lastNewVideoAt > 90000L) {   // v1.11.1 : seulement apres un j'aime fait (jamais pendant l'attente du j'aime)
            stuckResets++;
            lastNewVideoAt = now - 45000L;                                  // nouveau controle dans 45 s
            log("Même vidéo depuis plus de 90 s : on force le défilement (" + stuckResets + "/3)");
            planned = false;
            tasksMask = 0;
            vPending = false;
            vStage = 0;
            proReset();
            if (stuckResets >= 3) {
                stuckResets = 0;
                lastNewVideoAt = now;
                recover(Lang.t("la vidéo ne change plus", "the video no longer changes"));
                return true;
            }
            if (stuckResets == 2) relaunchTarget();
            phase = PH_SWIPE;
            return true;
        }
        long limit = Math.max(20000L, prefs.maxDelayMs() * 2L + 10000L);
        if (now - lastActAt < limit) return false;
        int n = stallResets + 1;
        log("Aucune action depuis " + ((now - lastActAt) / 1000) + " s : on relance le travail sur cet écran (" + n + ")");
        lastActAt = now;
        if (n >= 6) {                                                       // v1.11.0 : escalade
            stallResets = 0;
            recover(Lang.t("aucun progrès après " + n + " relances", "no progress after " + n + " restarts"));
            return true;
        }
        if (n >= 3 && n % 2 == 1) {
            boolean ok = relaunchTarget();
            log("Blocage persistant : AFree remis au premier plan (" + (ok ? "ok" : "échec") + ")");
        }
        planned = false;
        tasksMask = 0;
        vPending = false;
        vStage = 0;
        vRestoring = false;
        probeState = 0;
        probeToken++;
        blobState = 0;
        blobToken++;
        noVideoStreak = 0;
        noVideoRescans = 0;
        likeRetries = 0;
        if (listPhase) {
            listWait = 0;
            scrollFirst = true;                 // on reprend la liste par un petit defilement
            backTries = 0;
            phase = PH_L_LIST;
            stallResets = n;
            return true;
        }
        phase = (n % 2 == 0) ? PH_SWIPE : PH_LIKE;
        stallResets = n;
        return true;
    }

    private long stepEntry(AccessibilityNodeInfo root) {
        if (entryLeft <= 0) {
            phase = PH_LIKE;
            setStatus(Lang.t("En cours : j'aime et défilement", "Running: like and scroll"));
            return 600;
        }
        Found f = find(root, shortsMatcher());
        if (f == null && entryClicked > 0) {
            log("Onglet Shorts déjà touché : on continue");
            entryLeft = 0;
            phase = PH_LIKE;
            setStatus(Lang.t("En cours : j'aime et défilement", "Running: like and scroll"));
            return 600;
        }
        if (f == null) {
            entryWait++;
            setStatus(Lang.t("Recherche de l'onglet Shorts… (", "Looking for the Shorts tab… (") + entryWait + "/12)");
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

    private float likedThreshold() {
        return TextRules.likedThreshold(prefs.likedRefPermille() / 1000f);
    }

    private boolean canProbe() {
        return Build.VERSION.SDK_INT >= 30 && !shotDisabled;
    }

    /** Pseudo et legende de la video affichee : sert a la memoire des commentaires / suivis. */
    private void captureVideoIdentity(Screen s) {
        String handle = "";
        StringBuilder cap = new StringBuilder();
        for (Item it : s.items) {
            int cx = it.b.centerX();
            int cy = it.b.centerY();
            if (cx >= s.w * 0.72 || cy <= s.h * 0.50 || cy >= s.h * 0.90) continue;
            if (it.t.startsWith("@") && it.t.length() >= 3) {
                if (handle.isEmpty()) handle = it.t;
            } else {
                cap.append(it.t).append('|');
            }
        }
        videoHandle = handle;
        handleKey = TextRules.keyOf(handle);
        videoKey = handle.isEmpty() ? 0L : TextRules.keyOf(handle + "|" + cap);
    }

    private int classifyScreen(Screen s, boolean likeNode) {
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
        boolean ad = TextRules.isAdScreen(s.texts);
        int ev = TextRules.videoEvidence(tx, cx, cy, s.w, s.h);
        int kind = TextRules.classifyScreen(ad, likeNode, ev, s.colIcons.size());
        // apres 2 lectures sans video reconnue (hors publicite) : un seul indice suffit, on ne defile pas a vide
        if (kind == TextRules.KIND_NONE && !ad && noVideoRescans >= 2 && (ev >= 1 || s.colIcons.size() >= 2)) {
            kind = TextRules.KIND_VIDEO;
        }
        return kind;
    }

    private long fingerprintOf(Screen s) {
        int n = s.items.size();
        String[] tx = new String[n];
        int[] cy = new int[n];
        for (int i = 0; i < n; i++) {
            tx[i] = s.items.get(i).t;
            cy[i] = s.items.get(i).b.centerY();
        }
        return TextRules.screenFingerprint(tx, cy, s.h);
    }

    /**
     * Distribue le travail sur la video courante : (1) on verifie qu'il s'agit bien d'une publication
     * video (sinon aucun clic : publicite / fil vide), (2) j'aime, (3) commentaires, (4) suivre, (5) suivante.
     */
    private long stepLike(AccessibilityNodeInfo root, Screen scr) {
        int max = prefs.maxLikes();
        if (max > 0 && sessionLikes >= max) {
            stopInternal(Lang.en ? "limit of " + max + " likes reached" : "limite de " + max + " j'aime atteinte");
            return 1000;
        }
        if (!planned) {
            Targets t0 = findTargets(root);
            boolean likeNode = t0.node != null;
            // v1.10.9 : une icone cliquable dans la colonne de droite (1re icone = coeur) suffit a reconnaitre une video (hors publicite)
            if (!likeNode && t0.struct != null && !TextRules.isAdScreen(scr.texts)) likeNode = true;
            releaseTargets(t0);
            lastKind = classifyScreen(scr, likeNode);
            if (forceLike && lastKind == TextRules.KIND_NONE && mode == Prefs.MODE_SHORTS) {
                lastKind = TextRules.KIND_VIDEO;              // mode « toujours liker » : un ecran non reconnu (hors publicite) est traite comme une video
                if (noVideoStreak < 3) log("Écran non reconnu traité comme une vidéo (mode « toujours liker »)");
            }
            long fp = fingerprintOf(scr);
            final long prevFp = lastFp;
            if (ultraOn() && prefs.ultraCheck() && ultraTapped && lastKind == TextRules.KIND_VIDEO) {   // v1.10.10 : un ecran illisible ne vaut pas « la video a change »
                // La derniere video a ete touchee : on ne retouche JAMAIS la meme (defilement en retard) ; on attend la nouvelle video.
                long sg = signatureOf(scr);
                if (!TextRules.ultraVideoChanged(sg, ultraLastSig, fp, lastFp)) {
                    int act = TextRules.ultraSameAction(++ultraSame, ultraReswipes);
                    if (act == TextRules.ULTRA_WAIT) {
                        setStatus(Lang.t("Ultra : j'attends la nouvelle vidéo…", "Ultra: waiting for the new video…"));
                        return 90;
                    }
                    ultraSame = 0;
                    if (act == TextRules.ULTRA_RESWIPE) {
                        ultraReswipes++;
                        stuckSwipes++;
                        swipeLevel = TextRules.swipeLevelFor(stuckSwipes);       // v1.10.10 : chaque nouvel essai est plus appuye
                        log("Ultra : la vidéo n'a pas changé, nouveau défilement renforcé niveau " + swipeLevel
                                + " (" + ultraReswipes + "/" + TextRules.ULTRA_MAX_RESWIPES + ")");
                        phase = PH_SWIPE;
                        return 60;
                    }
                    ultraReswipes = 0;
                    ultraTapped = false;                // abandon : la logique habituelle du fil (fil bloque -> actualisation) reprend
                    ultraStuck = true;                  // v1.10.10 : mais cette video-la n'est JAMAIS retouchee tant qu'elle reste a l'ecran
                    log("Ultra : la vidéo ne bouge pas, elle ne sera pas retouchée (défilement renforcé)");
                } else {
                    ultraSame = 0;
                    ultraReswipes = 0;
                    ultraTapped = false;
                }
            }
            if (swipedSince && fp != 0L && fp == lastFp) sameFp++; else sameFp = 0;
            lastFp = fp;
            swipedSince = false;
            if (TextRules.feedStuck(sameFp)) {
                sameFp = 0;
                log("Fin du fil : le défilement ne change plus l'écran, on actualise");
                phase = PH_REFRESH;
                return 250;
            }
            if (lastKind != TextRules.KIND_VIDEO) return stepNoVideo();
            noVideoStreak = 0;
            adBackTried = false;
            if (ultraStuck && !ultraOn()) ultraStuck = false;      // autre mode (Video / Chaine) ou Ultra coupe : plus de regle « video bloquee »
            if (ultraStuck) {
                if (TextRules.ultraVideoChanged(signatureOf(scr), ultraLastSig, fp, prevFp)) {
                    ultraStuck = false;                 // une autre video est la : retour au fonctionnement normal
                    stuckSwipes = 0;
                    swipeLevel = 0;
                    log("Ultra : la vidéo défile de nouveau");
                } else {
                    return stuckSwipe();                // meme video : pas de 2e appui, on defile plus fort
                }
            } else if (stuckSwipes != 0 || swipeLevel != 0) {
                stuckSwipes = 0;
                swipeLevel = 0;
            }
            captureVideoIdentity(scr);
            tasksMask = TextRules.planTasks(prefs.taskLike(), prefs.taskFollow(), prefs.taskComment(),
                    prefs.taskRandom(), rnd);
            if (prefs.taskShuffle()) {
                taskOrder = TextRules.balancedOrder(tasksMask, orderBag, lastOrder, rnd);
                lastOrder = taskOrder;
            } else {
                taskOrder = TextRules.orderTasks(tasksMask, false, rnd);
            }
            planned = true;
            proReset();
            likeRetries = 0;
            outcome = 0;
            if (taskOrder.length > 1) log("Ordre de cette vidéo : " + orderNames(taskOrder));
            if (prefs.taskRandom() || tasksMask != TextRules.T_LIKE) {
                log("Tâches de cette vidéo : " + taskNames(tasksMask)
                        + (videoHandle.isEmpty() ? "" : " (" + videoHandle + ")"));
            }
            setStatus(Lang.t("En cours : ", "Running: ") + taskNames(tasksMask));
        }
        int next = TextRules.nextTask(taskOrder, tasksMask);
        if (next == TextRules.T_LIKE) return proLike(root, scr);      // v1.10.15 : UN SEUL mode (voir proLike)
        if (next == TextRules.T_COMMENT) {
            tasksMask &= ~TextRules.T_COMMENT;
            return startComment(root, scr);
        }
        if (next == TextRules.T_FOLLOW) {
            tasksMask &= ~TextRules.T_FOLLOW;
            return startFollow(root);
        }
        return finishVideo();
    }

    private static String orderNames(int[] order) {
        StringBuilder b = new StringBuilder();
        for (int t : order) {
            if (b.length() > 0) b.append(" → ");
            b.append(t == TextRules.T_LIKE ? Lang.t("j'aime", "like")
                    : t == TextRules.T_COMMENT ? Lang.t("commentaire", "comment") : Lang.t("suivre", "follow"));
        }
        return b.toString();
    }

    private static String taskNames(int mask) {
        StringBuilder b = new StringBuilder();
        if ((mask & TextRules.T_LIKE) != 0) b.append(Lang.t("j'aime", "like"));
        if ((mask & TextRules.T_COMMENT) != 0) b.append(b.length() > 0 ? " + " : "").append(Lang.t("commentaire", "comment"));
        if ((mask & TextRules.T_FOLLOW) != 0) b.append(b.length() > 0 ? " + " : "").append(Lang.t("suivre", "follow"));
        return b.length() == 0 ? Lang.t("défilement", "scrolling") : b.toString();
    }

    /** Aucune publication video a l'ecran (publicite, fil vide) : JAMAIS de clic, on defile. */
    // ---- v1.10.9 : garde-fou « toujours liker » ----
    private int noTapStreak, forceTaps;
    private boolean forceLike;

    /** Un appui sur le coeur est parti. */
    private void noteTap() {
        noTapStreak = 0;
        if (forceLike && ++forceTaps >= TextRules.FORCE_MAX_TAPS) {
            forceLike = false;
            forceTaps = 0;
            log("Mode « toujours liker » terminé (appuis forcés effectués)");
        }
    }

    /** Une video est passee sans aucun appui (deja aimee, ecran non reconnu, doublon...). */
    private void noteNoTap(String why) {
        if (true) return;       // v1.10.15 : plus de mode « toujours liker » : le bot ne touche jamais un coeur deja aime
        if (!prefs.taskLike() || prefs.likePercent() < 100 || mode != Prefs.MODE_SHORTS) return;   // j'aime non voulus / partiels : rien a forcer
        noTapStreak++;
        if (!forceLike && TextRules.shouldForceLike(noTapStreak)) {
            forceLike = true;
            forceTaps = 0;
            log("Aucun appui sur " + noTapStreak + " vidéos de suite (" + why + ") : mode « toujours liker », le ❤ est touché même si la lecture dit « déjà aimé / doublon / écran inconnu »");
            pushHudNote();
        }
    }

    private void pushHudNote() {
        setStatus(Lang.t("Aucun j'aime depuis plusieurs vidéos : j'appuie sur le ❤ de force", "No like for several videos: forcing the ❤ tap"));
    }

    /** Un j'aime est CONFIRME (coeur orange apres l'appui) : la lecture fonctionne, on revient au fonctionnement normal. */
    private void noteConfirmed() {
        noTapStreak = 0;
        if (forceLike) {
            forceLike = false;
            forceTaps = 0;
            log("J'aime confirmé : retour au fonctionnement normal");
        }
    }

    /**
     * v1.10.10 : la derniere video touchee est restee a l'ecran (le defilement n'a rien fait). Jamais un 2e appui sur le ❤ :
     * on defile de plus en plus fort (long et lent, tres lent, action d'accessibilite) puis on actualise le fil.
     */
    private long stuckSwipe() {
        stuckSwipes++;
        planned = false;
        tasksMask = 0;
        if (TextRules.stuckShouldRefresh(stuckSwipes)) {
            log("Ultra : la vidéo reste à l'écran après " + stuckSwipes + " défilements : on actualise le fil");
            stuckSwipes = 0;
            swipeLevel = 0;
            ultraStuck = false;
            phase = PH_REFRESH;
            return 250;
        }
        swipeLevel = TextRules.swipeLevelFor(stuckSwipes);
        setStatus(Lang.t("La vidéo ne défile pas : défilement renforcé", "Video not scrolling: stronger scroll") + " (" + stuckSwipes + ")");
        phase = PH_SWIPE;
        return 60;
    }

    /** Niveau de defilement a employer : le plus haut des signaux « la video ne bouge pas » (0 = geste habituel). */
    private int curSwipeLevel() {
        int noVid = lastKind == TextRules.KIND_AD ? 0 : Math.min(3, noVideoStreak);      // une publicite se passe comme avant
        return Math.max(swipeLevel, Math.max(Math.min(3, sameFp), noVid));
    }

    private long stepNoVideo() {
        boolean ad = lastKind == TextRules.KIND_AD;
        if (!ad && noVideoRescans < (ultraOn() ? 6 : 2)) {
            // video en cours de chargement / retour de profil : on relit l'ecran avant de defiler
            // (Ultra : plus de patience, une video qui charge ne doit pas etre sautee sans j'aime)
            noVideoRescans++;
            setStatus(Lang.t("Lecture de l'écran…", "Reading the screen…"));
            return ultraOn() ? 250 : 300;
        }
        if (ultraOn()) {
            sessionUltraNoVideo++;
            if (sessionUltraNoVideo <= 5 || sessionUltraNoVideo % 10 == 0) {
                log("Ultra : écran sans vidéo reconnue (" + (ad ? "publicité" : "chargement ?") + "), non touché, n°" + sessionUltraNoVideo);
            }
        }
        if (!ad && tapRetryButton(curScreen)) {
            noVideoRescans = 0;
            return 2500;                       // AFree recharge : on lui laisse le temps (reseau lent)
        }
        noVideoStreak++;
        if (!ad) noteNoTap("écran sans vidéo reconnue");
        setStatus(ad ? Lang.t("Publicité détectée : aucun clic", "Ad detected: no click")
                : Lang.t("Pas de publication vidéo : aucun clic", "No video post: no click"));
        log((ad ? "Publicité" : "Écran sans vidéo (ni ❤, ni commentaires)")
                + " : aucun clic, on défile (" + noVideoStreak + ")");
        if (!ad && noVideoStreak >= 4) {
            noVideoStreak = 0;
            log("Toujours pas de vidéo : on actualise le fil");
            phase = PH_REFRESH;
            return 300;
        }
        if (ad && noVideoStreak >= 3 && !adBackTried) {
            adBackTried = true;
            lastTapAt = SystemClock.uptimeMillis();
            boolean ok = performGlobalAction(GLOBAL_ACTION_BACK);
            log("Publicité qui reste : retour système (" + (ok ? "ok" : "échec") + ")");
            return 1500;
        }
        phase = PH_SWIPE;
        noVideoRescans = 0;
        return ad ? 900 : 400;
    }

    /** Fil vide / erreur reseau : bouton « Réessayer » (ou Retry) affiche par AFree -> on appuie dessus. */
    private boolean tapRetryButton(Screen scr) {
        if (scr == null) return false;
        long now = SystemClock.uptimeMillis();
        if (now - lastRetryTapAt < 4000L) return false;
        for (Item it : scr.items) {
            String s = TextRules.norm(it.t);
            if (TextRules.isRetryLabel(s) && it.b.centerY() < scr.h * 0.92f) {
                lastRetryTapAt = now;
                boolean ok = tap(it.b.centerX(), it.b.centerY());
                log("Bouton « " + it.t + " » détecté : appui (" + (ok ? "ok" : "échec") + ")");
                setStatus(Lang.t("AFree ne charge pas : nouvel essai…", "AFree not loading: retrying…"));
                return ok;
            }
        }
        return false;
    }

    /** Fin du travail sur une video : actualiser si tout est deja fait depuis N videos, sinon suivante. */
    private long finishVideo() {
        hudNoteVideo();
        if (outcome == 1) {
            consecSkipped = 0;
            refreshStreak = 0;
        } else {
            // v1.10.11 : « deja aimee / doublon » (outcome 2) est volontaire et ne declenche JAMAIS le mode « toujours liker »
            if (TextRules.noTapIsSuspicious(outcome)) noteNoTap("aucune tâche j'aime");
        }
        if (outcome == 1) {
            // rien de plus
        } else if (outcome == 2) {
            consecSkipped++;
            log("Vidéo déjà traitée (" + consecSkipped + " d'affilée)");
        }
        planned = false;
        if (TextRules.shouldRefresh(prefs.refreshAfter(), consecSkipped)) {
            phase = PH_REFRESH;
            return 250;
        }
        phase = PH_SWIPE;
        return ultraOn() || outcome == 1 || outcome == 2 ? 30 : 120;       // v1.11.1 : j'aime fait (ou deja la) : on defile tout de suite
    }

    // =====================================================================
    //  v1.10.15 : MODE UNIQUE « pro » (remplace Ultra Max/Rapide/Sur, eclair, Turbo, rapide, « toujours liker »)
    //  Pour chaque video : 1) attendre que le coeur soit DISPONIBLE (bouton present, actif, ecran stable, video lancee) ;
    //  2) s'il est deja orange (couleur, bouton coche, libelle) : ne rien toucher ; 3) sinon appuyer ;
    //  4) lire le coeur : orange = confirme ; pas orange apres 2 lectures espacees = le bouton n'etait pas pret, on rappuie
    //  (jamais avant ~1 s : le coeur peut mettre du temps a se colorer) ; 5) seulement apres confirmation on defile.
    //  La memoire « video deja aimee » n'est ecrite qu'apres confirmation.
    // =====================================================================

    private boolean proInit;
    private long proStartAt, proTapAt, proSig, proKey, proCountBefore = -1L;
    private int proTaps, proEmpty, proSteady, proStrat;
    private boolean proSkip, enabledSeenOn;
    private float proRatio = -1f;
    private static final float PRO_PENDING = -5f;
    private long proWaitLogAt;

    private void proReset() {
        proInit = false;
        proTaps = 0;
        proEmpty = 0;
        proSteady = 0;
        proKey = 0L;
        proCountBefore = -1L;
        proRatio = -1f;
        probeToken++;                  // une lecture de couleur de la video precedente est ignoree
        probeState = 0;
    }

    /** Couleur du coeur : PRO_PENDING = lecture en cours, -1 = illisible / indisponible, sinon la part d'orange (0..1). */
    private float proRead(int[] hp, long sig) {
        if (!canProbe()) return -1f;
        long nowL = SystemClock.uptimeMillis();
        if (probeState == 2) {
            float r = probeRatio;
            boolean mine = probeSig == sig;
            probeState = 0;
            if (mine) {
                if (r == TextRules.RATIO_AMBIGUOUS) return -1f;
                if (r < 0f) { registerShotFailure("illisible"); return -1f; }
                shotFails = 0;
                return r;
            }
        }
        if (probeState == 1) {
            if (nowL - probeStartedAt < 900) return PRO_PENDING;
            probeToken++;
            probeState = 0;
            registerShotFailure("sans réponse (pro)");
            return -1f;
        }
        if (SHOT_GAP - (nowL - lastShotAt) > 0) return PRO_PENDING;
        return launchProbe(hp[0], hp[1], sig) ? PRO_PENDING : -1f;
    }

    private long proLike(AccessibilityNodeInfo root, Screen scr) {
        long now = SystemClock.uptimeMillis();
        long sig = signatureOf(scr);
        if (!proInit) {
            proInit = true;
            proStartAt = now;
            proSig = sig;
            if (sig == 0L || sig != proPrevSig) { lastNewVideoAt = now; stuckResets = 0; }     // v1.11.0 : une nouvelle video est arrivee
            proPrevSig = sig;
            proTaps = 0;
            proEmpty = 0;
            proKey = 0L;
            proSteady = 0;
            proSkip = rnd.nextInt(100) >= prefs.likePercent();     // « probabilite de j'aime » (100 % par defaut)
        }
        if (proSkip) {
            tasksMask &= ~TextRules.T_LIKE;
            proReset();
            return afterLike(false);
        }
        Targets t = findTargets(root);
        int[] hp = heartPoint(t);
        boolean have = prefs.hasLikeCalibration() || t.node != null || t.struct != null;
        if (t.node != null && t.node.enabled) enabledSeenOn = true;
        boolean enabledOk = t.node == null || t.node.enabled || !enabledSeenOn;
        long since = now - proStartAt;
        long sinceTap = now - proTapAt;
        boolean verifiableDev = canProbe() || (t.node != null && t.node.checkable);
        long dwell = verifiableDev ? TextRules.PRO_DWELL_MS : TextRules.PRO_DWELL_BLIND_MS;
        if (heartLogN < 4 && t.node != null) {
            heartLogN++;
            log("Cœur lu : " + t.node.info + " actif=" + t.node.enabled + " coché=" + t.node.checked + " cochable=" + t.node.checkable
                    + " sélectionné=" + t.node.selected + " libellé-aimé=" + likedLabelHit + " → " + (t.liked ? "DÉJÀ AIMÉ" : "pas aimé"));
        }

        // 1) pas encore pret a toucher : bouton absent / inactif / ecran qui bouge / video qui vient d'apparaitre
        boolean ready = have && enabledOk;
        if (proTaps == 0) {
            long key = sig * 31L + hp[0] * 1009L + hp[1];
            proSteady = key == proKey ? proSteady + 1 : 0;
            proKey = key;
            if (proSteady < 1) ready = false;                      // 2 lectures identiques de suite (video + position du coeur)
            if (!ready || since < dwell) {
                // v1.11.1 : on attend AUSSI LONGTEMPS QU'IL FAUT (secondes ou minutes) : jamais de defilement tant que le j'aime n'est pas fait
                releaseTargets(t);
                idleOkUntil = now + 10000L;                          // attente voulue : le chien de garde n'intervient pas
                setStatus(!have ? Lang.t("J'attends le bouton ❤…", "Waiting for the ❤ button…")
                        : !enabledOk ? Lang.t("J'attends que le ❤ soit disponible…", "Waiting for the ❤ to be available…")
                        : Lang.t("J'attends que la vidéo soit prête…", "Waiting for the video to be ready…"));
                if (since >= 30000L && now - proWaitLogAt >= 60000L) {
                    proWaitLogAt = now;
                    log("Pro : j'attends toujours le j'aime de cette vidéo (" + (since / 1000) + " s) : " + (!have ? "bouton ❤ introuvable" : !enabledOk ? "bouton ❤ inactif" : "écran pas stable") + " ; je ne défile pas");
                }
                return since < 5000L ? Math.max(60L, Math.min(160L, dwell - since)) : since < 30000L ? 250L : 500L;
            }
        } else if (sinceTap < 350) {
            releaseTargets(t);
            return 350 - sinceTap + 10;                            // laisser l'animation du coeur se terminer
        }

        // 2) etat du coeur : 1 = orange / aime, 0 = vide, -1 = inconnu
        int liked = -1;
        String why = "";
        if (t.liked) {
            liked = 1;
            why = t.likedWhy;
        } else if (t.node != null && t.node.checkable) {
            liked = t.node.checked ? 1 : 0;
            why = Lang.t("bouton coché", "button checked");
        } else if (canProbe()) {
            float r = proRead(hp, sig);
            if (r == PRO_PENDING) {
                releaseTargets(t);
                return 60;
            }
            if (r >= 0f) {
                proRatio = r;
                liked = r >= likedThreshold() ? 1 : 0;
                why = Lang.t("couleur du cœur ", "heart colour ") + pct(r);
            }
        }
        if (liked < 0 && proTaps > 0 && proCountBefore >= 0L) {     // Android sans lecture de couleur : le compteur de j'aime a-t-il monte ?
            long c = currentLikeCount();
            if (c > proCountBefore) {
                liked = 1;
                why = Lang.t("compteur ", "counter ") + proCountBefore + " → " + c;
            }
        }
        if (liked < 0 && proTaps == 0 && sig != 0L && prefs.hasSeen(sig)) {   // aucune lecture possible : la memoire (confirmee) fait foi
            liked = 1;
            why = Lang.t("déjà aimée par le bot (mémoire)", "already liked by the bot (memory)");
        }
        if (liked == 0 && proTaps > 0 && sinceTap >= TextRules.PRO_CONFIRM_MS) proEmpty++;

        int act = TextRules.proDecide(ready, since, proTaps, sinceTap, liked, proEmpty, dwell);
        if (act == TextRules.PRO_WAIT) {
            releaseTargets(t);
            idleOkUntil = now + 10000L;                              // v1.11.1 : attente voulue (pas d'abandon, pas de defilement sans j'aime)
            if (proTaps >= TextRules.PRO_MAX_TAPS && now - proWaitLogAt >= 20000L) {
                proWaitLogAt = now;
                log("Pro : " + proTaps + " appuis sans ❤ orange : j'attends et je réessaie (je ne défile pas)");
            }
            setStatus(proTaps == 0 ? Lang.t("J'attends que la vidéo soit prête…", "Waiting for the video to be ready…")
                    : Lang.t("Je vérifie que le ❤ est orange…", "Checking that the ❤ is orange…"));
            return 120;
        }
        if (act == TextRules.PRO_TAP) {
            StringBuilder how = new StringBuilder();
            int strat = learner.choose(applicability(t));
            boolean ok = doStrategy(strat, t, how);
            if (!ok) {
                ok = clickNoGesture(t.node != null ? t.node : t.struct);
                if (ok) how.append("-> clic d'accessibilité ");
            }
            releaseTargets(t);
            if (!ok) {
                how.append("-> appui direct ");
                lastTapAt = SystemClock.uptimeMillis();
                Path p = new Path();
                p.moveTo(hp[0], hp[1]);
                ok = gesture(p, TextRules.ULTRA_TAP_MS + 20);
            }
            if (!ok) {
                log("Pro : geste refusé, nouvel essai");
                return 200;
            }
            if (proTaps == 0) proCountBefore = currentLikeCount();
            proTaps++;
            proStrat = strat;
            proTapAt = SystemClock.uptimeMillis();
            proEmpty = 0;
            noteTap();
            lastLikeSig = sig;
            if (proTaps == 1 || proTaps >= 2) log("Pro : appui " + proTaps + " sur ❤ via " + how + "après " + (since / 100) / 10.0 + " s : je vérifie");
            setStatus(Lang.t("Appui donné, je vérifie que le ❤ devient orange…", "Tap done, checking that the ❤ turns orange…"));
            return 380;
        }
        releaseTargets(t);
        tasksMask &= ~TextRules.T_LIKE;
        if (act == TextRules.PRO_ALREADY) {
            sessionUltraLiked++;
            if (sig != 0L) prefs.markSeen(sig);
            if (outcome != 1) outcome = 2;
            if (sessionUltraLiked <= 5 || sessionUltraLiked % 10 == 0) {
                log("Pro : cœur déjà aimé [" + why + "] : on ne touche pas, on défile (n°" + sessionUltraLiked + ")");
            }
            setStatus(Lang.t("Déjà aimée : on défile", "Already liked: scrolling"));
            proReset();
            lastNewVideoAt = now;
            return Math.min(afterLike(true), TextRules.PRO_AFTER_LIKE_MS);       // v1.11.1 : defilement presque immediat
        }
        if (act == TextRules.PRO_CONFIRMED || act == TextRules.PRO_SENT) {
            boolean confirmed = act == TextRules.PRO_CONFIRMED;
            if (confirmed) {
                noteConfirmed();
                learner.report(proStrat, TextRules.OUT_LIKED);
                prefs.setLikeStrategy(learner.locked());
                if (proRatio >= 0f) prefs.learnLikedRef(proRatio);
            } else {
                sessionUnverified++;
            }
            sessionLikes++; hudNoteLike();
            sessionUltra++;
            prefs.addLikes(1);
            if (sig != 0L) prefs.markSeen(sig);              // memoire ecrite APRES confirmation seulement
            outcome = 1;
            refreshStreak = 0;
            log(confirmed ? "J'aime confirmé #" + sessionLikes + " (" + why + ", " + proTaps + " appui" + (proTaps > 1 ? "s" : "") + ")"
                    : "J'aime envoyé, non vérifiable sur ce téléphone #" + sessionLikes + " (" + proTaps + " appui)");
            proReset();
            lastNewVideoAt = now;
            if (noteOutcome(true)) return 1000;
            return Math.min(afterLike(false), TextRules.PRO_AFTER_LIKE_MS);      // v1.11.1 : defilement ~0,1 s apres le j'aime
        }
        // PRO_GIVEUP : jamais de j'aime confirme dans le delai ; la video n'est PAS memorisee comme aimee
        if (proTaps > 0) {
            learner.report(proStrat, TextRules.OUT_NO_EFFECT);
            prefs.setLikeStrategy(learner.locked());
        }
        log("Pro : j'aime NON confirmé après " + proTaps + " appui(s) et " + (since / 1000) + " s (" + (have ? (enabledOk ? "cœur pas orange" : "bouton inactif") : "bouton introuvable")
                + ") : vidéo suivante, non comptée");
        proReset();
        if (noteOutcome(false)) return 1000;
        return afterLike(true);
    }

    // =====================================================================
    //  Mode Ultra (Shorts) : le coeur est TOUJOURS touche, une fois par video, sans lire sa couleur
    // =====================================================================

    /** Ultra actif : Shorts uniquement (les modes Video / Chaine gardent la verification). */
    private boolean ultraOn() {
        return prefs != null && prefs.ultra() && mode == Prefs.MODE_SHORTS && !vPending && !vRestoring && ultraReady();
    }

    /**
     * Ultra utilise la methode d'appui APPRISE sur ce telephone (clic du bouton, appui, appui long... : celle qui agit vraiment).
     * Tant qu'elle n'est pas connue, les premieres videos se font en mode normal (avec verification) pour l'apprendre ;
     * au bout de 12 videos sans reponse, Ultra demarre quand meme avec la methode standard.
     */
    private boolean ultraReady() {
        return learner != null && (learner.locked() >= 0 || sessionSwipes >= 12);
    }

    /**
     * UN SEUL appui sur le coeur par video, toujours, sans lire sa couleur, sans capture, sans verification et sans
     * jamais passer une video (regle d'AFree : le j'aime est compte une fois, meme retire ensuite).
     *  - methode d'appui = celle APPRISE sur ce telephone (clic du bouton, appui...), pas des coordonnees au hasard ;
     *  - on touche quand l'ecran ne bouge plus (un appui pendant l'animation du defilement est avale) : la video et la position
     *    du coeur doivent etre identiques sur deux lectures de suite (4 lectures au plus, puis on touche quand meme) ;
     *  - la video doit avoir CHANGE depuis la derniere touchee (voir stepLike) : jamais deux appuis sur la meme video ;
     *  - le bouton est toujours touche : introuvable -> relecture (3 fois), puis appui aux coordonnees du coeur.
     */
    private long ultraLike(AccessibilityNodeInfo root, Screen scr) {
        Targets t = findTargets(root);
        boolean have = prefs.hasLikeCalibration() || t.node != null || t.struct != null;
        int[] hp = heartPoint(t);
        if (!have && ultraWait < 3) {
            releaseTargets(t);
            ultraWait++;
            setStatus(Lang.t("Ultra : bouton ❤ pas encore affiché, relecture…", "Ultra: ❤ button not shown yet, rereading…"));
            return 140;
        }
        ultraWait = 0;
        long sig = signatureOf(scr);
        if (heartLogN < 4 && t.node != null) {             // v1.10.13 : ce que le telephone expose du coeur (aide a regler la detection)
            heartLogN++;
            log("Cœur lu : " + t.node.info + " coché=" + t.node.checked + " cochable=" + t.node.checkable
                    + " sélectionné=" + t.node.selected + " libellé-aimé=" + likedLabelHit + " → " + (t.liked ? "DÉJÀ AIMÉ" : "pas aimé"));
        }
        if (ultraVerify != 0) return ultraVerifyStep(t, hp, sig);
        long key = sig * 31L + hp[0] * 1009L + hp[1];
        boolean stable = key == ultraKey;
        ultraKey = key;
        if (!stable && ultraSteady < 4) {
            releaseTargets(t);
            ultraSteady++;
            return 70;
        }
        ultraSteady = 0;
        boolean repeat = sig != 0L && prefs.hasSeen(sig);
        // v1.10.11 : JAMAIS d'appui sur un coeur deja donne (un appui le retirerait). Valable sur tous les Android et toutes les vitesses :
        // bouton accessible coche, ou video deja aimee par le bot (memoire ; Android 10 ne peut pas lire la couleur du coeur).
        int skipWhy = TextRules.ultraSkipReason(t.liked, repeat, prefs.dedupe());
        if (skipWhy != TextRules.SKIP_NONE) {
            releaseTargets(t);
            return ultraAlreadyLiked(sig, -1f, skipWhy == TextRules.SKIP_CHECKED
                    ? t.likedWhy : Lang.t("déjà aimée par le bot (mémoire)", "already liked by the bot (memory)"));
        }
        // Rapide / Sur : on LIT le coeur (capture rapide, sans bloquer) pour ne pas retirer un j'aime deja pose ; Max reste aveugle.
        // Coeur illisible / ambigu / capture indisponible : on appuie quand meme (le j'aime reste prioritaire).
        if (prefs.ultraLook() && prefs.ultraSpeed() != 0 && canProbe()) {
            long nowL = SystemClock.uptimeMillis();
            if (t.liked) {
                releaseTargets(t);
                return ultraAlreadyLiked(sig, -1f, t.likedWhy);
            }
            if (probeState == 2 && probeSig != sig) probeState = 0;             // resultat d'une autre video : on ignore
            if (probeState == 1) {
                releaseTargets(t);
                if (nowL - probeStartedAt < 900) return 40;
                probeToken++;
                probeState = 0;
                registerShotFailure("sans réponse (Ultra)");
                return 30;
            }
            if (probeState == 2) {
                float ratio = probeRatio;
                probeState = 0;
                if (ratio >= 0f) shotFails = 0;
                if (TextRules.ultraSkipLiked(ratio, likedThreshold())) {
                    if (ultraConfirm < 1) {            // on ne saute une video qu'apres 2 lectures « deja orange » de suite
                        ultraConfirm++;
                        releaseTargets(t);
                        return 30;
                    }
                    ultraConfirm = 0;
                    releaseTargets(t);
                    return ultraAlreadyLiked(sig, ratio, Lang.t("couleur du cœur", "heart colour"));
                }
                ultraConfirm = 0;
                // coeur vide, ambigu ou illisible -> appui ci-dessous
            } else {
                long wait = SHOT_GAP - (nowL - lastShotAt);
                if (wait > 0) {
                    releaseTargets(t);
                    return wait + 10;
                }
                if (launchProbe(hp[0], hp[1], sig)) {
                    releaseTargets(t);
                    return 50;
                }
                // lecture impossible : appui direct
            }
        }
        int strat = learner.choose(applicability(t));
        StringBuilder how = new StringBuilder();
        boolean ok = doStrategy(strat, t, how);
        if (!ok) {                                                   // geste refuse : clic d'accessibilite sur le bouton, sans geste
            ok = clickNoGesture(t.node != null ? t.node : t.struct);
            if (ok) how.append("-> clic d'accessibilité ");
        }
        releaseTargets(t);
        if (!ok) {                                                   // methode inutilisable ici : appui direct sur le coeur
            how.append("-> appui direct ");
            lastTapAt = SystemClock.uptimeMillis();
            Path p = new Path();
            p.moveTo(hp[0], hp[1]);
            ok = gesture(p, TextRules.ULTRA_TAP_MS + 20);
        }
        if (!ok) {
            if (ultraFail < 3) {
                ultraFail++;
                ultraKey = 0L;
                log("Ultra : geste refusé, nouvel essai (" + ultraFail + "/3)");
                return 150;                                          // T_LIKE reste a faire : on retouche le coeur
            }
            log("Ultra : geste refusé 3 fois, vidéo suivante");
        }
        ultraFail = 0;
        ultraKey = 0L;
        tasksMask &= ~TextRules.T_LIKE;
        if (ok) {
            blindX = hp[0];                              // point d'appui connu : sert au mode eclair
            blindY = hp[1];
            blindLong = strat == LikeLearner.COORD_LONG;
            blindHave = true;
            ultraLastSig = sig;
            ultraTapped = true;
            noteTap();
            sessionLikes++; hudNoteLike();
            sessionUltra++;
            prefs.addLikes(1);
            if (sig != 0L) prefs.markSeen(sig);
            if (!repeat) outcome = 1; else if (outcome != 1) outcome = 2;
            refreshStreak = 0;
            if (sessionUltra <= 3 || sessionUltra % 25 == 0) {
                log("Ultra #" + sessionUltra + " : 1 appui sur ❤ via " + how + (repeat ? "(vidéo déjà vue)" : ""));
            }
        }
        if (ok && ultraVerifyWanted()) {                  // on controle que le coeur est bien devenu orange
            tasksMask |= TextRules.T_LIKE;
            ultraVerify = 1;
            ultraVerifySig = sig;
            ultraVerifyAt = SystemClock.uptimeMillis();
            ultraRetaps = 0;
            return 40;
        }
        setStatus(Lang.t("Mode ULTRA : ", "ULTRA mode: ") + sessionUltra + Lang.t(" vidéos", " videos"));
        return 30;
    }

    /** Rapide / Sur avec « controler le coeur » : apres l'appui on verifie que le j'aime est pris. */
    private boolean ultraVerifyWanted() {
        return prefs.ultraLook() && prefs.ultraSpeed() != 0 && canProbe();
    }

    private long ultraVerifyStep(Targets t, int[] hp, long sig) {
        long now = SystemClock.uptimeMillis();
        if (sig != 0L && ultraVerifySig != 0L && sig != ultraVerifySig) {      // la video a deja change : fini
            releaseTargets(t);
            ultraVerify = 0;
            tasksMask &= ~TextRules.T_LIKE;
            return 30;
        }
        setStatus(Lang.t("Ultra : je vérifie le j'aime…", "Ultra: checking the like…"));
        if (ultraVerify == 1) {
            long w = 300L - (now - ultraVerifyAt);                              // laisser l'animation du coeur se terminer
            if (w > 0) {
                releaseTargets(t);
                return w;
            }
            if (t.node != null && t.node.checkable) {
                return ultraVerifyResult(t, hp, t.node.checked ? 1 : 0);
            }
            if (canProbe()) {
                long g = SHOT_GAP - (now - lastShotAt);
                if (g > 0) {
                    releaseTargets(t);
                    return g + 10;
                }
                if (launchProbe(hp[0], hp[1], sig)) {
                    releaseTargets(t);
                    ultraVerify = 2;
                    ultraVerifyAt = now;
                    return 50;
                }
            }
            return ultraVerifyResult(t, hp, -1);                                // impossible a lire : on considere que c'est pris
        }
        if (probeState == 1) {
            releaseTargets(t);
            if (now - probeStartedAt < 900) return 40;
            probeToken++;
            probeState = 0;
            registerShotFailure("sans réponse (contrôle Ultra)");
            ultraVerify = 0;
            tasksMask &= ~TextRules.T_LIKE;
            return 30;
        }
        if (probeState == 2 && probeSig == sig) {
            float ratio = probeRatio;
            probeState = 0;
            if (ratio >= 0f) shotFails = 0;
            return ultraVerifyResult(t, hp, ratio < 0f ? -1 : (ratio >= likedThreshold() ? 1 : 0));
        }
        probeState = 0;
        releaseTargets(t);
        ultraVerify = 0;
        tasksMask &= ~TextRules.T_LIKE;
        return 30;
    }

    /** liked : 1 = coeur orange (pris), 0 = coeur vide (pas pris), -1 = illisible. */
    private long ultraVerifyResult(Targets t, int[] hp, int liked) {
        if (liked == 0 && ultraRetaps < 2) {
            ultraRetaps++;
            StringBuilder how = new StringBuilder();
            int strat = learner.choose(applicability(t));
            boolean ok = doStrategy(strat, t, how);
            releaseTargets(t);
            if (!ok) {
                how.append("-> appui direct ");
                lastTapAt = SystemClock.uptimeMillis();
                Path p = new Path();
                p.moveTo(hp[0], hp[1]);
                gesture(p, TextRules.ULTRA_TAP_MS + 20);
            }
            ultraVerify = 1;
            ultraVerifyAt = SystemClock.uptimeMillis();
            log("Ultra : cœur pas orange après l'appui, nouvel appui " + ultraRetaps + "/2 via " + how);
            return 40;
        }
        releaseTargets(t);
        if (liked == 1) noteConfirmed();
        if (liked == 0) log("Ultra : j'aime non confirmé après 2 nouveaux appuis, vidéo suivante");
        ultraVerify = 0;
        tasksMask &= ~TextRules.T_LIKE;
        return 30;
    }

    // =====================================================================
    //  Max « eclair » : coeur -> defilement -> coeur ... sans relire l'ecran a chaque video.
    //  Toutes les 8 videos : un controle (AFree au premier plan, une video, elle a bien change, le coeur est la ou on appuie,
    //  et l'appui fait bien devenir le coeur orange). Tout doute -> retour a la methode complete.
    // =====================================================================

    private static final int BLIND_CHECK_EVERY = 8;
    private static final long BLIND_SETTLE_MS = 300;     // attente apres le defilement avant d'appuyer (l'animation se termine)
    private boolean fastSwipe;
    private int gestureRefuseStreak;      // gestes refuses / annules / sans reponse d'affilee : on bascule sur les actions d'accessibilite
    private int fallbackSwipes;
    private boolean blindHave, blindLong, blindWasActive, blindVerify, blindDisabled;
    private float blindX, blindY;
    private int blindNoBtn;
    private int blindStage, blindN, blindBad, blindStall, blindNullRoots, blindOffUntil, blindFailTotal, blindTaps;
    private long blindSig0, blindStageAt;

    private boolean blindActive() {
        return prefs != null && prefs.ultra() && prefs.ultraSpeed() == 0 && prefs.ultraBlind() && !blindDisabled
                && blindHave && mode == Prefs.MODE_SHORTS && !vPending && !vRestoring && ultraReady()
                && sessionUltra >= 3 && sessionSwipes >= blindOffUntil
                && prefs.taskLike() && !prefs.taskFollow() && !prefs.taskComment()
                && (phase == PH_LIKE || phase == PH_SWIPE);
    }

    /** Rend la main a la boucle complete (qui relit l'ecran) ; cool = nombre de videos avant de reessayer l'eclair. */
    private long blindDefer(int cool) {
        blindWasActive = false;
        blindOffUntil = sessionSwipes + cool;
        planned = false;
        tasksMask = 0;
        ultraTapped = false;
        ultraKey = 0L;
        return -1L;
    }

    private long blindStep(String target) {
        if (!blindWasActive) {
            blindWasActive = true;
            blindN = BLIND_CHECK_EVERY;                      // premier controle avant de commencer
            blindStall = 0;
            blindNullRoots = 0;
            blindSig0 = 0L;
            blindStage = phase == PH_SWIPE ? 1 : 2;          // video deja traitee -> on defile d'abord
            log("Max éclair : ❤ → défilement sans relire l'écran, contrôle toutes les " + BLIND_CHECK_EVERY + " vidéos");
        }
        int max = prefs.maxLikes();
        if (max > 0 && sessionLikes >= max) {
            stopInternal(Lang.en ? "limit of " + max + " likes reached" : "limite de " + max + " j'aime atteinte");
            return 1000;
        }
        switch (blindStage) {
            case 0: return blindTap(target);
            case 1: return blindSwipe();
            case 2: return blindCheck(target);
            case 3: return blindAfterTap();
            default: return blindProbeWait();
        }
    }

    private long blindTap(String target) {
        AccessibilityNodeInfo r = getRootInActiveWindow();     // controle du premier plan (pas de lecture complete de l'ecran)
        String pkg = "";
        if (r != null) {
            CharSequence c = r.getPackageName();
            pkg = c == null ? "" : c.toString();
        }
        if (r == null || !target.equals(pkg)) {
            safeRecycle(r);
            return blindDefer(0);
        }
        boolean ok;
        Targets t = null;
        StringBuilder how = new StringBuilder();
        try {
            // On utilise la methode d'appui APPRISE sur ce telephone : appui a l'ecran (CALIB / appui long) sans lire l'arbre ;
            // sinon (clic du bouton, appui sur le bouton...) on retrouve le bouton ❤ de CETTE video juste avant d'appuyer.
            int ls = learner.locked();
            if (ls == LikeLearner.CALIB || ls == LikeLearner.COORD_LONG) {
                t = new Targets();
                t.sc = screen();
                ok = doStrategy(ls, t, how);
                t = null;
            } else {
                t = findTargets(r);
                if (t.node == null && t.struct == null && !prefs.hasLikeCalibration()) {
                    if (++blindNoBtn >= 3) {
                        blindNoBtn = 0;
                        return blindDefer(2);                   // bouton introuvable : la boucle complete s'en occupe
                    }
                    return 120;
                }
                blindNoBtn = 0;
                int strat = learner.choose(applicability(t));
                ok = doStrategy(strat, t, how);
                if (!ok) ok = clickNoGesture(t.node != null ? t.node : t.struct);
            }
            if (!ok) {                                           // methode inutilisable : appui direct sur le dernier coeur connu
                Path p = new Path();
                p.moveTo(blindX, blindY);
                lastTapAt = SystemClock.uptimeMillis();
                ok = gesture(p, TextRules.ULTRA_TAP_MS + 20);
            }
        } finally {
            if (t != null) releaseTargets(t);
            safeRecycle(r);
        }
        if (!ok) return 150;
        noTapStreak = 0;
        blindTaps++;
        blindN++;
        sessionLikes++; hudNoteLike();
        sessionUltra++;
        prefs.addLikes(1);
        hudNoteVideo();
        blindStageAt = SystemClock.uptimeMillis();
        blindStage = blindVerify ? 3 : 1;
        blindVerify = false;
        setStatus(Lang.t("Max éclair : ", "Max flash: ") + sessionUltra + Lang.t(" vidéos", " videos"));
        return 15;
    }

    private long blindSwipe() {
        int before = sessionSwipes;
        fastSwipe = true;
        long d;
        try {
            d = stepSwipe();                                   // defilement + compteurs + pauses voulues
        } finally {
            fastSwipe = false;
        }
        if (sessionSwipes == before) return d;                 // geste refuse : on reessaie
        blindStage = blindN >= BLIND_CHECK_EVERY ? 2 : 0;
        // Clic d'accessibilite (LEGACY) : insensible a l'animation ; appui par geste : on laisse finir l'animation du defilement
        boolean gestureFree = learner.locked() == LikeLearner.LEGACY || gestureRefuseStreak >= 2;
        return Math.max(d, (gestureFree ? BLIND_SETTLE_MS - 60 : BLIND_SETTLE_MS + 80) + rnd.nextInt(40));
    }

    /** Controle complet (une lecture d'ecran toutes les 8 videos). */
    private long blindCheck(String target) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            if (++blindNullRoots > 4) return blindDefer(3);
            return 200;
        }
        blindNullRoots = 0;
        Screen scr = null;
        Targets t = null;
        try {
            CharSequence pc = root.getPackageName();
            if (!target.equals(pc == null ? "" : pc.toString())) return blindDefer(0);
            scr = scan(root);
            curScreen = scr;
            long hr = handleInterrupts(scr);
            if (hr > 0) return hr;
            t = findTargets(root);
            int kind = classifyScreen(scr, t.node != null);
            if (kind != TextRules.KIND_VIDEO) return blindDefer(2);       // publicite / ecran sans video : la boucle complete s'en occupe
            long sg = signatureOf(scr);
            if (sg != 0L && sg == blindSig0) {
                blindStall++;
                log("Max éclair : la vidéo n'a pas changé depuis le dernier contrôle (" + blindStall + "/2)");
                if (blindStall >= 2) return blindDefer(15);
                blindStage = 1;
                return 100;
            }
            blindStall = 0;
            blindSig0 = sg;
            if (t.node != null) {                                          // position reelle du coeur
                blindX = t.node.bounds.centerX();
                blindY = t.node.bounds.centerY();
            }
            blindN = 0;
            blindVerify = !t.liked;             // coeur deja orange : cet appui ne prouve rien
            blindStage = 0;
            return 10;
        } finally {
            curScreen = null;
            if (t != null) releaseTargets(t);
            if (scr != null) releaseScreen(scr);
            safeRecycle(root);
        }
    }

    /** Apres l'appui de controle : le coeur est-il devenu orange ? */
    private long blindAfterTap() {
        long wait = 260L - (SystemClock.uptimeMillis() - blindStageAt);
        if (wait > 0) return wait;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            blindStage = 1;
            return 20;
        }
        Targets t = null;
        try {
            t = findTargets(root);
            if (t.node != null && t.node.checkable) {
                blindJudge(t.node.checked ? 1 : 0);
                blindStage = 1;
                return 10;
            }
            if (canProbe()) {
                long w = SHOT_GAP - (SystemClock.uptimeMillis() - lastShotAt);
                if (w > 0) return w + 10;
                if (launchProbe(Math.round(blindX), Math.round(blindY), 0L)) {
                    blindStage = 4;
                    return 60;
                }
            }
            blindStage = 1;                                                // impossible a verifier : on continue
            return 10;
        } finally {
            if (t != null) releaseTargets(t);
            safeRecycle(root);
        }
    }

    private long blindProbeWait() {
        if (probeState == 1) {
            if (SystemClock.uptimeMillis() - probeStartedAt < 900) return 40;
            probeToken++;
            probeState = 0;
            registerShotFailure("sans réponse (Max éclair)");
        } else if (probeState == 2) {
            float ratio = probeRatio;
            probeState = 0;
            if (ratio >= 0f) {
                shotFails = 0;
                blindJudge(TextRules.ultraSkipLiked(ratio, likedThreshold()) ? 1 : 0);
            }
        }
        blindStage = 1;
        return 10;
    }

    /** liked : 1 = le coeur est orange apres l'appui (ca marche), 0 = il ne l'est pas. */
    private void blindJudge(int liked) {
        if (liked == 1) {
            blindFailTotal = 0;
            return;
        }
        blindFailTotal++;
        log("Max éclair : le cœur n'est pas orange après l'appui (" + blindFailTotal + "/3)");
        if (blindFailTotal >= 3) {
            blindDisabled = true;
            log("Max éclair désactivé : l'appui sans lecture n'agit pas ici, Max classique utilisé");
        } else {
            blindOffUntil = sessionSwipes + 12;
            log("Max éclair en pause pour 12 vidéos (méthode complète d'abord)");
        }
        blindWasActive = false;
        planned = false;
        tasksMask = 0;
        ultraTapped = false;
    }

    /** Ultra : le coeur est deja orange, on ne touche pas (un appui retirerait le j'aime) et on defile. */
    private long ultraAlreadyLiked(long sig, float ratio, String why) {
        ultraKey = 0L;
        tasksMask &= ~TextRules.T_LIKE;
        ultraLastSig = sig;
        ultraTapped = true;
        sessionUltraLiked++;
        if (sig != 0L) prefs.markSeen(sig);
        if (outcome != 1) outcome = 2;
        if (sessionUltraLiked <= 5 || sessionUltraLiked % 10 == 0) {
            log("Ultra : cœur déjà aimé" + (ratio >= 0f ? " (" + pct(ratio) + ")" : "") + " [" + why + "] : on ne touche pas, on défile (n°" + sessionUltraLiked + ")");
        }
        setStatus(Lang.t("Ultra : déjà aimée, on défile", "Ultra: already liked, scrolling"));
        return 30;
    }

    /** Lance la lecture de la couleur du coeur (asynchrone). false = indisponible. */
    private boolean startProbe(AccessibilityNodeInfo root, long sig) {
        Targets t = findTargets(root);
        int[] p = heartPoint(t);
        releaseTargets(t);
        probeX = p[0];
        probeY = p[1];
        probeRetried = 0;
        probeConfirm = 0;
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
                @Override public void done(float center, float ring) {
                    if (token != probeToken) return;
                    probeRing = ring;
                    probeRatio = TextRules.effectiveRatio(center, ring);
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
        if (probeState == 3) {             // relecture differee (les captures d'ecran sont espacees par Android)
            if (now < probeRetryAt) return 100;
            if (launchProbe(probeX, probeY, probeSig)) return 150;
            probeState = 0;
        }
        if (probeState == 1) {
            if (now - probeStartedAt < 2000) return 100;
            probeToken++;                  // une reponse tardive sera ignoree
            probeState = 0;
            registerShotFailure("sans réponse");
        }
        float ratio = -1f;
        if (probeState == 2) {
            ratio = probeRatio;
            if (ratio == TextRules.RATIO_AMBIGUOUS) {
                log("Couleur ambiguë (fond orange autour du bouton) : on vérifiera après l'appui");
                ratio = -1f;
            } else if (ratio < 0f) {
                registerShotFailure("illisible");
                if (probeRetried < 1 && canProbe()) {
                    // couleur du coeur illisible : on relit une fois plutot que d'appuyer a l'aveugle
                    // (un appui sur une video deja aimee retire le j'aime)
                    probeRetried++;
                    probeState = 3;
                    probeRetryAt = SystemClock.uptimeMillis() + 650;
                    return 700;
                }
            } else {
                shotFails = 0;
            }
        }
        if (probeState == 2 && ratio >= 0f && ratio < likedThreshold() && probeSig != 0L && prefs.dedupe()
                && prefs.hasSeen(probeSig) && probeConfirm < 1 && canProbe()) {
            // Video deja aimee d'apres la memoire, mais le coeur parait vide : AFree charge parfois l'etat du coeur
            // apres l'affichage. On relit avant d'appuyer (un appui sur une video deja aimee retirerait le j'aime).
            probeConfirm++;
            probeState = 3;
            probeRetryAt = SystemClock.uptimeMillis() + 550;
            log("Vidéo déjà vue mais cœur pas orange (" + pct(ratio) + ") : relecture avant d'appuyer");
            return 600;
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
     * Donne (ou non) le j'aime. ratio = part d'orange du coeur (>= seuil = deja aime), -1 = inconnu
     * (on se fie alors au texte, a la memoire des videos, et surtout a la verification APRES l'appui :
     * si l'appui a retire un j'aime, il est remis aussitot). Retourne true si rien n'a ete touche.
     * Le compteur n'est JAMAIS augmente ici : seulement apres verification (stepVerify).
     */
    private boolean doLike(AccessibilityNodeInfo root, long sig, float ratio) {
        float thr = likedThreshold();
        if (ratio >= thr) {                                   // v1.10.11 : jamais force : un appui retirerait le j'aime
            if (sig != 0L) prefs.markSeen(sig);
            if (outcome != 1) outcome = 2;
            log("Cœur déjà orange (" + pct(ratio) + ") : on ne touche pas");
            return true;
        }
        if (ratio < 0f && sig != 0L && prefs.hasSeen(sig)) {
            // Un 2e appui retirerait le j'aime
            if (outcome != 1) outcome = 2;
            log("Vidéo déjà traitée : pas de j'aime (doublon)");
            return true;
        }
        Targets t = findTargets(root);
        if (t.liked) {
            if (outcome != 1) outcome = 2;
            if (sig != 0L) prefs.markSeen(sig);
            log("Déjà aimé [" + t.likedWhy + "] : on ne touche pas " + (t.node != null ? t.node.info : ""));
            releaseTargets(t);
            return true;
        }
        int[] hp = heartPoint(t);
        int strat = learner.choose(applicability(t));
        long countBefore = currentLikeCount();
        int stateBefore = (t.node != null && t.node.checkable) ? (t.node.checked ? 1 : 0) : -1;
        StringBuilder how = new StringBuilder();
        boolean liked = doStrategy(strat, t, how);
        releaseTargets(t);
        if (!liked && strat != LikeLearner.LEGACY && !prefs.coordFallback()) {
            setStatus(Lang.t("Bouton j'aime introuvable", "Like button not found"));
        }
        if (liked) {
            noteTap();
            lastLikeSig = sig;
            log("Appui j'aime via " + how + (forceLike ? " (forcé)" : "") + " : vérification…");
            // Vérification à CHAQUE appui : seule façon d'avoir un compteur exact et de ne jamais
            // laisser un j'aime retiré par erreur.
            vPending = true;
            vRestoring = false;
            vStrategy = strat;
            vSig = sig;
            vCountBefore = countBefore;
            vStateBefore = stateBefore;
            vRatioBefore = ratio;
            vRatioAfter = -1f;
            vPreKnown = ratio >= 0f || stateBefore >= 0;
            vStage = 0;
            vX = hp[0];
            vY = hp[1];
        } else {
            log("Appui j'aime impossible (" + how + ")");
            if (likeRetries < 2) {
                likeRetries++;
                tasksMask |= TextRules.T_LIKE;      // on retente tout de suite : jamais de video laissee sans j'aime
                log("Nouvel essai du j'aime (" + likeRetries + "/2)");
            }
        }
        return false;
    }

    // ---- Cibles possibles du bouton j'aime et methodes d'appui ----

    private static final class Targets {
        Found node;      // bouton trouve par description / identifiant
        Found struct;    // 1re icone cliquable de la colonne de droite
        int[] sc;
        boolean liked;   // v1.10.13 : le coeur est deja actif (coche, selectionne ou libelle « Unlike / Aime / Je n'aime plus »)
        String likedWhy = "";
    }

    private int heartLogN;              // v1.10.13 : lignes de journal « Cœur lu » deja ecrites (4 au plus par session)
    private boolean likedLabelHit;      // v1.10.13 : un libelle « deja aime » a ete vu dans la colonne de droite (rempli par likeMatcher)
    private boolean selectedSeenOff;    // v1.10.13 : on a deja vu le coeur NON selectionne : « selectionne » veut donc bien dire « aime »

    private Targets findTargets(AccessibilityNodeInfo root) {
        Targets t = new Targets();
        t.sc = screen();
        likedLabelHit = false;
        t.node = find(root, likeMatcher(t.sc[0], t.sc[1], prefs.likeIdPart()));
        if (t.node == null) t.struct = find(root, columnMatcher(t.sc[0], t.sc[1]));
        // v1.10.13 : detection renforcee d'un j'aime DEJA donne (un 2e appui le retirerait). Trois signes, sur tous les Android :
        // (1) bouton coche, (2) libelle du bouton « Unlike / Liked / Aime / Je n'aime plus… » (avant, ce libelle faisait perdre le bouton
        // et le bot touchait alors la 1re icone de la colonne = le coeur), (3) bouton « selectionne » (seulement si on l'a deja vu non selectionne).
        if (t.node != null && t.node.checked) { t.liked = true; t.likedWhy = Lang.t("bouton coché", "button checked"); }
        else if (likedLabelHit) { t.liked = true; t.likedWhy = Lang.t("libellé « déjà aimé »", "label says already liked"); }
        else if (t.node != null && !t.node.checkable) {
            if (t.node.selected && selectedSeenOff) { t.liked = true; t.likedWhy = Lang.t("bouton sélectionné", "button selected"); }
            else if (!t.node.selected) selectedSeenOff = true;
        }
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
                if (t.struct != null && gestureRefuseStreak >= 2) {      // gestes refuses : clic de la 1re icone de la colonne
                    how.append(t.struct.info);
                    return clickNoGesture(t.struct);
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
     * Preuves (leur accord) : couleur du coeur avant/apres (Android 11+), etat coche du bouton, compteur de
     * j'aime. Si l'appui a RETIRE un j'aime existant, on le remet aussitot (un seul essai) et la video est
     * comptee comme "deja aimee", pas comme un j'aime. Jamais de nouvel appui "pour voir".
     */
    private long stepVerify(AccessibilityNodeInfo root) {
        long now = SystemClock.uptimeMillis();
        if (vStage == 0 && canProbe()) {
            long wait = SHOT_GAP - (now - lastShotAt);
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
                if (vRatioAfter == TextRules.RATIO_AMBIGUOUS) vRatioAfter = -1f;
                else if (vRatioAfter < 0f) registerShotFailure("illisible");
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
        float thr = likedThreshold();
        int byColor = TextRules.ratioOutcome(vRatioBefore, vRatioAfter, thr);
        int byCount = TextRules.likeOutcome(vCountBefore, after, vStateBefore, stateAfter);
        int out = TextRules.mergeOutcome(byColor, byCount);
        String name = LikeLearner.name(vStrategy);
        String proof = "couleur " + pct(vRatioBefore) + " → " + pct(vRatioAfter)
                + ", compteur " + vCountBefore + " → " + after;

        if (vRestoring) {
            vRestoring = false;
            if (out == TextRules.OUT_LIKED) {
                log("J'aime remis en place (" + proof + ")");
                prefs.learnLikedRef(vRatioAfter);
            } else {
                log("Remise du j'aime non confirmée (" + proof + ")");
            }
            phase = PH_LIKE;
            return randomDelayMs();
        }

        learner.report(vStrategy, out);
        prefs.setLikeStrategy(learner.locked());
        turboStreak = 0;
        if (out == TextRules.OUT_NO_EFFECT) {
            turboOffUntil = sessionLikes + 10;
            if (prefs.turbo()) log("Turbo suspendu pour 10 j'aime (un appui sans effet)");
        }
        if (out == TextRules.OUT_LIKED) {
            noteConfirmed();
            sessionLikes++; hudNoteLike();
            prefs.addLikes(1);
            outcome = 1;
            refreshStreak = 0;
            if (vSig != 0L) prefs.markSeen(vSig);
            prefs.learnLikedRef(vRatioAfter);
            log("J'aime confirmé #" + sessionLikes + " (" + name + " ; " + proof + ")");
        } else if (out == TextRules.OUT_UNLIKED) {
            // La video etait DEJA aimee : notre appui l'a retiree. On la remet, sans compter de j'aime.
            if (outcome != 1) outcome = 2;
            if (vSig != 0L) prefs.markSeen(vSig);
            prefs.learnLikedRef(vRatioBefore);
            log("Vidéo déjà aimée : le j'aime retiré par erreur est remis (" + name + " ; " + proof + ")");
            Targets t = findTargets(root);
            boolean[] app = applicability(t);
            int st = app[vStrategy] ? vStrategy : learner.choose(app);
            boolean ok = doStrategy(st, t, new StringBuilder());
            releaseTargets(t);
            if (ok) {
                vPending = true;
                vRestoring = true;
                vStateBefore = stateAfter;
                vCountBefore = after;
                vRatioBefore = vRatioAfter;
                vRatioAfter = -1f;
                vStage = 0;
                phase = PH_VERIFY;
                return 650;
            }
            log("Remise du j'aime impossible (geste refusé)");
        } else if (out == TextRules.OUT_NO_EFFECT) {
            if (vSig != 0L) prefs.forgetSeen(vSig);
            log("J'aime sans effet (" + name + " ; " + proof + ") : non compté, autre méthode au prochain essai");
            if (likeRetries < 2) {
                likeRetries++;
                tasksMask |= TextRules.T_LIKE;      // nouvel essai immediat sur cette video
                log("Nouvel essai du j'aime (" + likeRetries + "/2)");
            }
        } else {
            // Aucune preuve (couleur / compteur / etat illisibles) : on NE l'ajoute PAS au compteur de j'aime
            // confirmes (il serait faux si l'appui n'a rien fait). Compteur separe "non verifies".
            sessionUnverified++;
            sessionLikes++; hudNoteLike();                 // l'appui est parti sans erreur : compte comme j'aime (le detail reste visible)
            prefs.addLikes(1);
            outcome = 1;
            refreshStreak = 0;
            if (vSig != 0L) prefs.markSeen(vSig);
            log("J'aime envoyé, non vérifiable, non compté (" + name + " ; " + proof + ")"
                    + (vPreKnown ? "" : " : état d'avant inconnu"));
        }
        phase = PH_LIKE;
        return randomDelayMs();
    }

    private static String pct(float r) {
        return r < 0f ? "?" : Math.round(r * 100f) + "%";
    }

    /** Apres le traitement du j'aime : verification, puis taches suivantes (commentaires, suivre) ou video suivante. */
    private long afterLike(boolean skipped) {
        if (vPending) {
            if (turboOk()) return turboFinish();
            phase = PH_VERIFY;
            return 360;
        }
        phase = PH_LIKE;
        long d = randomDelayMs();
        return skipped ? Math.min(d, 600L) : d;
    }

    /**
     * Mode Turbo (option, desactive par defaut ; Shorts uniquement) : la couleur du coeur AVANT l'appui a ete lue et le
     * coeur n'etait pas orange, donc l'appui ne peut pas retirer un j'aime. On saute la capture de verification (la plus
     * lente) et on passe a la video suivante : ~1 j'aime par seconde. 1 j'aime sur TURBO_SAMPLE est tout de meme verifie ;
     * un j'aime sans effet suspend le Turbo pour les 10 j'aime suivants.
     */
    private boolean turboOk() {
        if (!prefs.turbo() || mode != Prefs.MODE_SHORTS || vRestoring) return false;
        if (sessionLikes < turboOffUntil || turboStreak >= TURBO_SAMPLE - 1) return false;
        return vRatioBefore >= 0f && vRatioBefore < likedThreshold();
    }

    private long turboFinish() {
        vPending = false;
        vStage = 0;
        turboStreak++;
        sessionTurbo++;
        sessionLikes++; hudNoteLike();
        prefs.addLikes(1);
        outcome = 1;
        refreshStreak = 0;
        if (vSig != 0L) prefs.markSeen(vSig);
        log("J'aime turbo #" + sessionLikes + " (cœur " + pct(vRatioBefore) + " avant l'appui, non revérifié)");
        phase = PH_LIKE;
        return randomDelayMs();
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
        } else if (lastKind == TextRules.KIND_AD) {
            // Jamais de clic aux coordonnees sur une publicite : ce serait cliquer dessus
            ok = false;
            how = "publicité à l'écran : pas de clic aux coordonnées";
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
        planned = false;
        tasksMask = 0;
        noVideoStreak = 0;
        sameFp = 0;
        lastFp = 0L;
        swipedSince = false;
        phase = PH_LIKE;
        if (ok) {
            sessionRefreshes++;
            setStatus(Lang.t("Actualisation du fil…", "Refreshing the feed…"));
            log("Actualisation #" + sessionRefreshes + " (" + before + " vidéos déjà traitées d'affilée) (" + how + ")");
        } else {
            log("Actualisation échouée (" + how + ")");
        }
        long wait = TextRules.refreshWaitMs(refreshStreak);
        idleOkUntil = SystemClock.uptimeMillis() + wait + 5000L;
        if (refreshStreak > 1) log("Peu de nouvelles vidéos : attente de " + (wait / 1000) + " s");
        return wait;
    }

    private static int clampInt(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private long stepSwipe() {
        if (!swipeUp()) return 800;
        sessionSwipes++;
        prefs.addSwipes(1);
        planned = false;
        tasksMask = 0;
        swipedSince = true;
        phase = PH_LIKE;
        long settle = 800 + rnd.nextInt(300);        // v1.10.15 : mode unique ; la video suivante est attendue par proLike (dispo + orange)
        if (curSwipeLevel() > 0) settle += 300;                  // v1.10.10 : geste renforce : on laisse le temps a la video de changer
        noVideoRescans = 0;
        int pe = prefs.pauseEvery();
        if (pe > 0 && sessionSwipes % pe == 0) {
            int lo = prefs.pauseMinS();
            int hi = prefs.pauseMaxS();
            int sec = lo + rnd.nextInt(hi - lo + 1);
            setStatus(Lang.t("Pause de ", "Pause of ") + sec + " s");
            log("Pause de " + sec + " s après " + sessionSwipes + " vidéos");
            idleOkUntil = SystemClock.uptimeMillis() + settle + sec * 1000L + 5000L;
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
    //  Tache "commentaires" : ouvrir, ecrire un exemple au hasard, envoyer, fermer
    // =====================================================================

    private boolean inCommentFlow() {
        return phase == PH_C_TYPE || phase == PH_C_SEND || phase == PH_C_CLOSE;
    }

    private boolean inListFlow() {
        return phase == PH_L_LIST || phase == PH_L_ITEM || phase == PH_L_BACK;
    }

    private boolean inFollowFlow() {
        return phase == PH_F_CLICK || phase == PH_F_SCROLL || phase == PH_F_BACK;
    }

    /** La feuille de commentaires est ouverte (champ "Write a comment...", message vide, ou titre). */
    private boolean sheetOpen(Screen sc) {
        return sc.titleBounds != null || TextRules.isCommentSheet(sc.texts);
    }

    private long startComment(AccessibilityNodeInfo root, Screen scr) {
        if (videoKey != 0L && prefs.hasCommented(videoKey)) {
            if (outcome != 1) outcome = 2;
            log("Vidéo déjà commentée : on passe");
            phase = PH_LIKE;
            return 150;
        }
        if (commentBag.isEmpty()) commentBag.addAll(TextRules.refillBag(prefs.comments(), rnd, lastComment));
        curComment = commentBag.isEmpty() ? "" : commentBag.remove(0);
        flowTicks = 0;
        flowTries = 0;
        sendAttempts = 0;
        closeTries = 0;
        sendChecked = false;
        sendStage = 0;
        postErrors = 0;
        pasteTried = false;
        sawOrange = false;
        sendTaps = 0;
        sendTapAt = 0L;
        commentWaitTicks = 0;
        verifyRounds = 0;
        blobToken++;
        blobState = 0;
        int[] sc = screen();
        boolean ok = false;
        String how = "";
        Found f = find(root, commentMatcher(sc[0], sc[1]));
        if (f != null) {
            ok = click(f);
            how = "bouton " + f.info;
            release(f);
        }
        if (!ok) {
            ArrayList<Rect> ic = new ArrayList<>(scr.colIcons);
            Collections.sort(ic, new Comparator<Rect>() {
                @Override public int compare(Rect a, Rect b) { return a.top < b.top ? -1 : (a.top > b.top ? 1 : 0); }
            });
            Item c2 = secondCounter(scr);
            if (c2 != null) {
                // l'icone des commentaires est ~4 % de la hauteur au-dessus de son compteur
                float ty = c2.b.centerY() - sc[1] * 0.04f;
                Rect best = null;
                for (Rect r : ic) {
                    if (Math.abs(r.centerY() - ty) < sc[1] * 0.04f
                            && (best == null || Math.abs(r.centerY() - ty) < Math.abs(best.centerY() - ty))) best = r;
                }
                if (best != null) {
                    ok = tap(best.centerX(), best.centerY());
                    how = "icône au-dessus du 2e compteur";
                } else {
                    ok = tap(c2.b.centerX(), ty);
                    how = "au-dessus du 2e compteur";
                }
            } else if (ic.size() >= 3) {
                // coeur, commentaires, partage... : la 2e icone (seulement si on voit bien la colonne)
                ok = tap(ic.get(1).centerX(), ic.get(1).centerY());
                how = "2e icône de la colonne de droite";
            }
        }
        if (!ok && prefs.coordFallback()) {
            ok = tap(sc[0] * 0.913f, sc[1] * 0.565f);
            how = "coordonnées";
        }
        log("Commentaires : ouverture (" + how + ", " + (ok ? "ok" : "échec") + ")");
        if (!ok) {
            phase = PH_LIKE;
            return 300;
        }
        phase = PH_C_TYPE;
        return 900;
    }

    /** 2e nombre (de haut en bas) de la colonne de droite = compteur de commentaires. */
    private Item secondCounter(Screen scr) {
        ArrayList<Item> l = new ArrayList<>();
        for (Item it : scr.items) {
            if (it.b.centerX() > scr.w * 0.78 && it.b.centerY() > scr.h * 0.22 && it.b.centerY() < scr.h * 0.85
                    && TextRules.parseCount(it.t) >= 0) l.add(it);
        }
        Collections.sort(l, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                return a.b.centerY() < b.b.centerY() ? -1 : (a.b.centerY() > b.b.centerY() ? 1 : 0);
            }
        });
        return l.size() >= 2 ? l.get(1) : null;
    }

    private Matcher commentMatcher(final int screenW, final int screenH) {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String d = TextRules.norm(n.getContentDescription());
                String t = TextRules.norm(n.getText());
                boolean hit = (d.length() > 0 && d.length() <= 30 && (d.contains("comment") || d.contains("kevitra")))
                        || (t.length() > 0 && t.length() <= 30 && (t.contains("comment") || t.contains("kevitra")));
                if (!hit) return NO_MATCH;
                if (b.centerX() <= screenW * 0.70 || b.centerY() <= screenH * 0.22
                        || b.centerY() >= screenH * 0.85) return NO_MATCH;
                return n.isClickable() ? 200 : 100;
            }
        };
    }

    private Matcher hintMatcher() {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String t = TextRules.norm(n.getText());
                String d = TextRules.norm(n.getContentDescription());
                String h = Build.VERSION.SDK_INT >= 26 ? TextRules.norm(n.getHintText()) : "";
                java.util.ArrayList<String> l = new java.util.ArrayList<>();
                l.add(t);
                l.add(d);
                l.add(h);
                return TextRules.isCommentSheet(l) ? 100 : NO_MATCH;
            }
        };
    }

    private Matcher sendMatcher(final int screenW, final int screenH, final Rect input) {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String d = TextRules.norm(n.getContentDescription());
                String t = TextRules.norm(n.getText());
                if ((TextRules.isSendLabel(d) || TextRules.isSendLabel(t)) && b.centerY() > screenH * 0.5) {
                    return 1000 + b.centerX() / 10;
                }
                if (input != null && n.isClickable() && Math.abs(b.centerY() - input.centerY()) < screenH * 0.05
                        && b.centerX() > input.centerX() && b.centerX() > screenW * 0.70
                        && b.width() <= screenW * 0.25 && b.height() <= screenW * 0.25) {
                    return 500 + b.centerX() / 10;
                }
                return NO_MATCH;
            }
        };
    }

    private AccessibilityNodeInfo findInputNode(AccessibilityNodeInfo root) {
        AccessibilityNodeInfo[] best = new AccessibilityNodeInfo[1];
        int[] bestY = {-1};
        walkInput(root, 0, best, bestY, new int[]{0});
        return best[0];
    }

    private void walkInput(AccessibilityNodeInfo n, int depth, AccessibilityNodeInfo[] best,
                           int[] bestY, int[] counter) {
        if (n == null || depth > MAX_DEPTH || counter[0] >= MAX_NODES) return;
        counter[0]++;
        boolean editable = n.isEditable()
                || String.valueOf(n.getClassName()).toLowerCase(Locale.ROOT).contains("edittext");
        if (editable && n.isVisibleToUser()) {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            if (b.width() > 0 && b.height() > 0 && b.centerY() > bestY[0]) {
                bestY[0] = b.centerY();
                safeRecycle(best[0]);
                best[0] = copyNode(n);
            }
        }
        int cc = n.getChildCount();
        for (int i = 0; i < cc; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            try {
                walkInput(c, depth + 1, best, bestY, counter);
            } finally {
                safeRecycle(c);
            }
        }
    }

    /** Ecrit le texte dans le champ : saisie directe, sinon focus puis saisie, sinon coller. */
    private boolean setText(AccessibilityNodeInfo n, String text) {
        try {
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            if (n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return true;
            n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if (n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return true;
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("afreebot-comment", text));
                n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                return n.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            }
        } catch (Throwable t) {
            log("Saisie du commentaire : " + t.getClass().getSimpleName());
        }
        return false;
    }

    private long stepCommentType(AccessibilityNodeInfo root, Screen scr) {
        flowTicks++;
        if (!sheetOpen(scr)) {
            if (flowTicks > 10) {
                log("Feuille de commentaires introuvable : tâche abandonnée");
                phase = PH_LIKE;
                return 300;
            }
            return 450;
        }
        AccessibilityNodeInfo in = findInputNode(root);
        boolean ok = false;
        if (in != null) {
            ok = setText(in, curComment);
            safeRecycle(in);
        }
        if (!ok) {
            flowTries++;
            if (flowTries == 1) {
                // donne le focus au champ par un appui, puis on reessaie
                Found h = find(root, hintMatcher());
                if (h != null) {
                    tap(h.bounds.centerX(), h.bounds.centerY());
                    release(h);
                } else {
                    tap(scr.w * 0.30f, scr.h * 0.91f);
                }
                return 800;
            }
            if (flowTries < 3) return 700;
            log("Impossible d'écrire le commentaire dans le champ : abandon");
            sendAttempts = 0;
            sendChecked = true;
            closeTries = 0;
            phase = PH_C_CLOSE;
            return 300;
        }
        log("Commentaire saisi : « " + TextRules.clip(curComment, 40) + " »");
        flowTries = 0;
        phase = PH_C_SEND;
        return 450;
    }

    /** Zone de recherche du bouton orange "envoyer" : la ligne du champ de saisie, cote droit. */
    private int[] sendRegion(Rect ib, Screen scr) {
        int y0, y1;
        if (ib != null) {
            y0 = ib.top - Math.round(scr.h * 0.03f);
            y1 = ib.bottom + Math.round(scr.h * 0.03f);
        } else {
            y0 = Math.round(scr.h * 0.55f);
            y1 = scr.h;
        }
        return new int[]{Math.round(scr.w * 0.55f), Math.max(0, y0), scr.w, Math.min(scr.h, y1)};
    }

    /** Delai restant avant la prochaine capture d'ecran (Android en limite le rythme). */
    private long shotWait() {
        return SHOT_GAP - (SystemClock.uptimeMillis() - lastShotAt);
    }

    private boolean launchBlob(int[] r, Screen scr) {
        return launchBlob(r, Math.max(120, Math.round(scr.w * 0.012f * scr.w * 0.012f)));
    }

    private boolean launchBlob(int[] r, int minCount) {
        final int token = ++blobToken;
        blobState = 1;
        blobStartedAt = SystemClock.uptimeMillis();
        lastShotAt = blobStartedAt;
        try {
            ScreenProbe.orangeBlobIn(this, r[0], r[1], r[2], r[3], minCount, new ScreenProbe.BlobCallback() {
                @Override public void done(int count, int cx, int cy) {
                    if (token != blobToken) return;
                    blobCount = count;
                    blobX = cx;
                    blobY = cy;
                    blobState = 2;
                }
            });
            return true;
        } catch (Throwable t) {
            blobState = 0;
            shotDisabled = true;
            log("Capture d'écran indisponible pour l'envoi (" + t.getClass().getSimpleName() + ")");
            return false;
        }
    }

    /** Efface le champ puis colle le commentaire (vraie saisie : active le bouton "envoyer" orange). */
    private void pasteComment(AccessibilityNodeInfo n, String text) {
        try {
            Bundle empty = new Bundle();
            empty.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "");
            n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, empty);
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("afreebot-comment", text));
            n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            n.performAction(AccessibilityNodeInfo.ACTION_PASTE);
        } catch (Throwable t) {
            log("Collage du commentaire : " + t.getClass().getSimpleName());
        }
    }

    /**
     * Envoi du commentaire. Avec la capture d'ecran (Android 11+) : on cherche le bouton ORANGE "envoyer"
     * a droite du champ, on appuie dessus, puis on verifie qu'il n'est plus orange (champ vide). Si aucun
     * bouton orange n'apparait, le texte est recolle. Sinon : envoi classique (bouton, puis coordonnees).
     * Un commentaire n'est compte comme envoye qu'apres verification.
     */
    private long stepCommentSend(AccessibilityNodeInfo root, Screen scr) {
        AccessibilityNodeInfo in = findInputNode(root);
        Rect ib = null;
        if (in != null) {
            ib = new Rect();
            in.getBoundsInScreen(ib);
        }
        try {
            switch (sendStage) {
                case 0: {       // chercher le bouton orange avant d'appuyer
                    if (!canProbe()) { sendStage = 3; return 50; }
                    long wait = shotWait();
                    if (wait > 0) return wait + 20;
                    if (!launchBlob(sendRegion(ib, scr), scr)) { sendStage = 3; return 50; }
                    sendStage = 1;
                    return 150;
                }
                case 1:
                case 4: {       // attendre la capture (1 = avant l'appui, 4 = verification apres l'appui)
                    if (blobState == 1) {
                        if (SystemClock.uptimeMillis() - blobStartedAt < 2000) return 100;
                        blobToken++;
                        blobState = 0;
                        registerShotFailure("sans réponse (envoi)");
                        return afterBlobFailure();
                    }
                    if (blobState != 2) {
                        sendStage = (sendStage == 1) ? 0 : 2;
                        return 100;
                    }
                    blobState = 0;
                    int count = blobCount;
                    if (count < 0) {
                        registerShotFailure("illisible (envoi)");
                        return afterBlobFailure();
                    }
                    shotFails = 0;
                    if (sendStage == 1) return afterBlobBeforeTap(count, in);
                    return afterBlobVerify(count);
                }
                case 5: {       // plus d'orange : on attend un instant qu'une erreur eventuelle apparaisse
                    if (SystemClock.uptimeMillis() < settleUntil) return 300;
                    sendChecked = false;              // v1.10.12 : plus d'orange ne suffit pas : la confirmation se fait a l'etape suivante
                    closeTries = 0;
                    phase = PH_C_CLOSE;
                    return 300;
                }
                case 2: {       // verifier apres l'appui
                    if (!canProbe()) return finishSendLegacy();
                    long wait = shotWait();
                    if (wait > 0) return wait + 20;
                    if (!launchBlob(sendRegion(ib, scr), scr)) return finishSendLegacy();
                    sendStage = 4;
                    return 150;
                }
                default:        // 3 : envoi classique
                    return classicSend(root, scr, ib);
            }
        } finally {
            safeRecycle(in);
        }
    }

    private long afterBlobFailure() {
        if (sendStage == 1) { sendStage = 3; return 50; }
        return finishSendLegacy();
    }

    /** Sans verification par capture : on laisse l'ancienne verification (texte resté dans le champ ?). */
    private long finishSendLegacy() {
        sendChecked = false;
        closeTries = 0;
        phase = PH_C_CLOSE;
        return 500;
    }

    private long afterBlobBeforeTap(int count, AccessibilityNodeInfo in) {
        if (count > 0) {
            sawOrange = true;
            boolean ok = tap(blobX, blobY);
            sendTaps++;
            sendAttempts++;
            sendTapAt = SystemClock.uptimeMillis();
            commentWaitTicks = 0;
            verifyRounds = 0;
            log("Envoi du commentaire : bouton orange touché (" + blobX + ", " + blobY + ", "
                    + (ok ? "ok" : "échec") + ")");
            sendStage = 2;
            return 1100;
        }
        if (!pasteTried && in != null) {
            pasteTried = true;
            log("Pas de bouton orange : le texte n'a pas été pris en compte, on le recolle");
            pasteComment(in, curComment);
            sendStage = 0;
            return 800;
        }
        log("Toujours pas de bouton orange : envoi classique");
        sendStage = 3;
        return 50;
    }

    private long afterBlobVerify(int count) {
        if (count == 0) {          // plus d'orange : le champ est vide, le commentaire est parti
            if (!sawOrange) return finishSendLegacy();    // jamais vu d'orange : l'absence ne prouve rien
            settleUntil = SystemClock.uptimeMillis() + 1700;   // AFree peut afficher « Unable to post comment » apres coup
            sendStage = 5;
            return 400;
        }
        verifyRounds++;
        if (verifyRounds < 3) {    // l'envoi peut prendre un instant : on revérifie avant de rappuyer
            sendStage = 2;
            return 1100;
        }
        if (sendTaps < 2) {
            log("Le bouton orange est toujours là : nouvel appui");
            sendStage = 0;
            return 200;
        }
        log("Commentaire non envoyé (le bouton orange reste actif) : on ferme");
        sendChecked = true;
        closeTries = 0;
        phase = PH_C_CLOSE;
        return 500;
    }

    /** Envoi sans capture : bouton reconnu (texte / position), sinon coordonnees. */
    private long classicSend(AccessibilityNodeInfo root, Screen scr, Rect ib) {
        boolean ok;
        String how;
        Found f = find(root, sendMatcher(scr.w, scr.h, ib));
        if (f != null) {
            ok = click(f);
            how = "bouton " + f.info;
            release(f);
        } else {
            float y = ib != null ? ib.centerY() : scr.h * 0.91f;
            float x = scr.w * ((sendTaps % 2 == 0) ? 0.85f : 0.93f);
            ok = tap(x, y);
            how = "coordonnées";
        }
        sendAttempts++;
        sendTaps++;
        sendTapAt = SystemClock.uptimeMillis();
        commentWaitTicks = 0;
        sendChecked = false;
        closeTries = 0;
        log("Envoi du commentaire (" + how + ", " + (ok ? "ok" : "échec") + ")");
        if (canProbe() && sawOrange) {
            verifyRounds = 0;
            sendStage = 2;       // verification par capture ; sinon l'ancienne verification (texte reste dans le champ ?)
            return 800;
        }
        phase = PH_C_CLOSE;
        return 800;
    }

    private void commentSent() {
        sessionComments++;
        prefs.addComments(1);
        if (videoKey != 0L) prefs.markCommented(videoKey);
        lastComment = curComment;
        outcome = 1;
        log("Commentaire envoyé #" + sessionComments + " : « " + TextRules.clip(curComment, 40) + " »");
    }

    private long stepCommentClose(AccessibilityNodeInfo root, Screen scr) {
        boolean sheet = sheetOpen(scr);
        if (!sendChecked) {
            if (sendAttempts > 0) {
                // v1.10.12 : on ne quitte la feuille que lorsque le commentaire est VRAIMENT parti (champ vide + visible dans la liste),
                // comme « Following » pour suivre : s'il est encore en cours d'envoi, on attend (jamais de sortie anticipee, jamais de doublon)
                boolean fieldHas = false;
                boolean listed = !sheet;                      // feuille fermee par AFree apres l'envoi = c'est parti
                String head = TextRules.norm(TextRules.clip(curComment, 14));
                if (sheet) {
                    AccessibilityNodeInfo in = findInputNode(root);
                    if (in != null) {
                        String tx = TextRules.norm(in.getText());
                        fieldHas = !tx.isEmpty() && (tx.equals(TextRules.norm(curComment))
                                || (head.length() >= 6 && tx.contains(head)));
                        safeRecycle(in);
                    }
                    if (!fieldHas) listed = commentVisible(root, head);
                }
                long since = sendTapAt == 0L ? Long.MAX_VALUE / 2 : SystemClock.uptimeMillis() - sendTapAt;
                int d = TextRules.commentDecision(fieldHas, listed, since, sendAttempts);
                if (d == TextRules.C_WAIT) {
                    if (commentWaitTicks++ == 0) log("Commentaire en cours d'envoi : j'attends qu'il soit vraiment parti");
                    setStatus(Lang.t("Commentaire en cours d'envoi…", "Comment being sent…"));
                    return 350;
                }
                if (d == TextRules.C_RETAP) {
                    log("Le texte est resté dans le champ : nouvel essai d'envoi");
                    sendStage = 3;
                    phase = PH_C_SEND;
                    return 300;
                }
                sendChecked = true;
                if (d == TextRules.C_GIVEUP) log("Commentaire non envoyé (le texte est resté dans le champ)");
                else commentSent();
            } else {
                sendChecked = true;
            }
        }
        if (!sheet) {
            phase = PH_LIKE;
            return 500;
        }
        closeTries++;
        if (closeTries > 8) {
            return recover(Lang.t("feuille de commentaires impossible à fermer", "cannot close the comments sheet"));
        }
        boolean ok = (closeTries % 2 == 1) ? clickCloseSheet(scr) : performGlobalAction(GLOBAL_ACTION_BACK);
        log("Fermeture des commentaires (" + ((closeTries % 2 == 1) ? "bouton ✕" : "retour système")
                + ", " + (ok ? "ok" : "échec") + ")");
        return 900;
    }

    /** Le texte du commentaire est-il visible quelque part hors du champ de saisie (donc dans la liste = publie) ? */
    private boolean commentVisible(AccessibilityNodeInfo root, String head) {
        if (head == null || head.length() < 6) return false;
        return walkHasText(root, head, 0, new int[]{0});
    }

    private boolean walkHasText(AccessibilityNodeInfo n, String head, int depth, int[] counter) {
        if (n == null || depth > MAX_DEPTH || counter[0] >= MAX_NODES) return false;
        counter[0]++;
        boolean editable = n.isEditable()
                || String.valueOf(n.getClassName()).toLowerCase(Locale.ROOT).contains("edittext");
        if (!editable) {
            String t = TextRules.norm(n.getText());
            String d = TextRules.norm(n.getContentDescription());
            if ((!t.isEmpty() && t.contains(head)) || (!d.isEmpty() && d.contains(head))) return true;
        }
        int cc = n.getChildCount();
        for (int i = 0; i < cc; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            try {
                if (walkHasText(c, head, depth + 1, counter)) return true;
            } finally {
                safeRecycle(c);
            }
        }
        return false;
    }

    private boolean clickCloseSheet(Screen sc) {
        boolean ok = false;
        if (sc.closeNode != null) {
            try {
                ok = sc.closeNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            } catch (Throwable ignored) { }
        }
        if (!ok) {
            float x = sc.closeBounds != null ? sc.closeBounds.centerX() : sc.w * 0.90f;
            float y = sc.closeBounds != null ? sc.closeBounds.centerY()
                    : (sc.titleBounds != null ? sc.titleBounds.centerY() : sc.h * 0.153f);
            ok = tap(x, y);
        }
        return ok;
    }

    // =====================================================================
    //  Tache "suivre" : profil de l'auteur -> Suivre -> defilement du profil -> retour
    // =====================================================================

    private Matcher handleMatcher(final int screenW, final int screenH) {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String t = TextRules.norm(n.getText());
                String d = TextRules.norm(n.getContentDescription());
                String x = t.startsWith("@") ? t : (d.startsWith("@") ? d : "");
                if (x.length() < 3) return NO_MATCH;
                if (b.centerX() >= screenW * 0.72 || b.centerY() <= screenH * 0.50
                        || b.centerY() >= screenH * 0.90) return NO_MATCH;
                return 1000 - b.centerY() / 10;
            }
        };
    }

    private Matcher followMatcher(final int screenH) {
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String t = TextRules.norm(n.getText());
                String d = TextRules.norm(n.getContentDescription());
                if (!TextRules.isFollowLabel(t) && !TextRules.isFollowLabel(d)) return NO_MATCH;
                if (b.centerY() < screenH * 0.15 || b.centerY() > screenH * 0.85) return NO_MATCH;
                return n.isClickable() ? 200 : 100;
            }
        };
    }

    private long startFollow(AccessibilityNodeInfo root) {
        if (handleKey != 0L && prefs.hasFollowed(handleKey)) {
            if (outcome != 1) outcome = 2;
            log("Compte déjà suivi " + videoHandle + " : on passe");
            phase = PH_LIKE;
            return 150;
        }
        flowTicks = 0;
        flowTries = 0;
        followStartedAt = SystemClock.uptimeMillis();
        followOpenTries = 0;
        followAbandoned = false;
        unknownBackReset();
        followClicked = false;
        followStage = 0;
        followNoProbe = false;
        followTaps = 0;
        followPressAt = 0L;
        followGrayAt = 0L;
        blobToken++;
        blobState = 0;
        backTries = 0;
        int[] sc = screen();
        boolean ok = false;
        String how = "";
        Found f = find(root, handleMatcher(sc[0], sc[1]));
        if (f != null) {
            ok = click(f);
            how = f.info;
            release(f);
        } else if (prefs.coordFallback()) {
            ok = tap(sc[0] * 0.32f, sc[1] * 0.767f);
            how = "coordonnées du pseudo";
        }
        log("Suivre : ouverture du profil " + videoHandle + " (" + how + ", " + (ok ? "ok" : "échec") + ")");
        if (!ok) {
            phase = PH_LIKE;
            return 300;
        }
        phase = PH_F_CLICK;
        return 500;
    }

    private void unknownBackReset() {
        backTries = 0;
    }

    /**
     * Profil ouvert. Le bouton Suivre ORANGE = pas encore suivi (on le touche) ; GRIS / BLANC = deja suivi
     * (on ne touche rien). Le libelle reste « Follow » dans les deux cas : seule la couleur compte, lue par
     * capture d'ecran. Le bouton peut arriver tard : on l'attend (une dizaine de secondes). Apres l'appui on
     * verifie qu'il n'est plus orange, puis retour immediat a la video.
     */
    private long stepFollowClick(AccessibilityNodeInfo root, Screen scr) {
        flowTicks++;
        long since = SystemClock.uptimeMillis() - followStartedAt;
        if (!TextRules.isProfileScreen(scr.texts)) {
            boolean stillVideo = classifyScreen(scr, false) == TextRules.KIND_VIDEO;
            if (stillVideo) {
                // le profil ne s'est pas ouvert : on retouche le pseudo (2 fois), puis on abandonne sans bruit
                if (followOpenTries < 2 && since > 2500L + followOpenTries * 2500L) {
                    followOpenTries++;
                    int[] sc = screen();
                    boolean ok = false;
                    Found f = find(root, handleMatcher(sc[0], sc[1]));
                    if (f != null) {
                        ok = click(f);
                        release(f);
                    } else if (prefs.coordFallback()) {
                        ok = tap(sc[0] * 0.32f, sc[1] * 0.767f);
                    }
                    log("Le profil ne s'ouvre pas : nouvel appui sur le pseudo (" + followOpenTries + "/2, "
                            + (ok ? "ok" : "échec") + ")");
                    return 600;
                }
                if (followOpenTries >= 2 && since > 9000L) {
                    log("Le profil ne s'est pas ouvert : suivi abandonné");
                    phase = PH_LIKE;
                    return 300;
                }
                return 250;
            }
            // ecran de chargement / profil pas encore reconnu : on attend (le profil peut etre tres lent)
            setStatus(Lang.t("Ouverture du profil… ", "Opening the profile… ") + (since / 1000) + " s");
            if (since > 45000L) {
                log("Profil jamais reconnu après 45 s : retour vers la vidéo");
                followAbandoned = true;
                backTries = 0;
                phase = PH_F_BACK;
                return 300;
            }
            return 250;
        }
        if (since > 75000L) {
            log("Suivi trop long : abandon, retour à la vidéo");
            return followFinish(false, false);
        }
        if (followStage == 1) return followRead(root);
        return followLookup(root, scr);
    }

    /** Etape 0 : trouver le bouton Suivre (il peut apparaitre tard), puis lancer la lecture de sa couleur. */
    private long followLookup(AccessibilityNodeInfo root, Screen scr) {
        Found fb = find(root, followMatcher(scr.h));
        if (fb == null) {
            if (followClicked) {            // le bouton a change de libelle apres l'appui : on attend ~1,2 s avant de conclure
                long nowF = SystemClock.uptimeMillis();
                if (followGrayAt == 0L) followGrayAt = nowF;
                if (nowF - followGrayAt < TextRules.FOLLOW_HOLD_MS) return 300;
                log("Le bouton Suivre a changé après l'appui : suivi confirmé");
                return followFinish(true, true);
            }
            long waited = SystemClock.uptimeMillis() - followStartedAt;
            if (waited < 45000L) {          // le bouton arrive parfois apres ~20 s : on attend jusqu'a ~45 s
                setStatus(Lang.t("Attente du bouton Suivre… ", "Waiting for the Follow button… ") + (waited / 1000) + " s");
                return 250;
            }
            log("Pas de bouton Suivre sur ce profil après 45 s : on revient à la vidéo");
            return followFinish(false, false);
        }
        if (followNoProbe || !canProbe()) {
            // Sans capture d'ecran : un seul appui, sans verification de couleur
            if (!followClicked) {
                boolean ok = click(fb);
                release(fb);
                followClicked = true;
                followPressAt = SystemClock.uptimeMillis();
                log("Bouton Suivre touché sans vérification de couleur (" + (ok ? "ok" : "échec") + ")");
                return 500;
            }
            release(fb);
            if (SystemClock.uptimeMillis() - followPressAt < 3000L) return 300;   // on laisse le suivi se valider avant de quitter
            return followFinish(true, true);
        }
        long wait = shotWait();
        if (wait > 0) {
            release(fb);
            return wait + 20;
        }
        Rect b = fb.bounds;
        int dx = Math.round(b.width() * 0.2f);
        int dy = Math.round(b.height() * 0.22f);
        int[] r = {b.left + dx, b.top + dy, b.right - dx, b.bottom - dy};
        release(fb);
        followArea = Math.max(1, (r[2] - r[0]) * (r[3] - r[1]));
        if (!launchBlob(r, 1)) {
            followNoProbe = true;
            return 100;
        }
        followStage = 1;
        return 150;
    }

    /** Etape 1 : lire la couleur du bouton Suivre et decider. */
    private long followRead(AccessibilityNodeInfo root) {
        if (blobState == 1) {
            if (SystemClock.uptimeMillis() - blobStartedAt < 2000) return 100;
            blobToken++;
            blobState = 0;
            registerShotFailure("sans réponse (suivre)");
            followNoProbe = true;
            followStage = 0;
            return 100;
        }
        if (blobState != 2) {
            followStage = 0;
            return 100;
        }
        blobState = 0;
        int count = blobCount;
        if (count < 0) {
            registerShotFailure("illisible (suivre)");
            followNoProbe = true;
            followStage = 0;
            return 100;
        }
        shotFails = 0;
        boolean orange = TextRules.isFollowButtonOrange(count, followArea);
        followStage = 0;
        if (!followClicked) {
            if (!orange) {
                log("Bouton Suivre pas orange : compte déjà suivi, on ne touche pas");
                return followFinish(false, true);
            }
            return followPress(root, "orange : appui");
        }
        if (!orange) {
            long nowF = SystemClock.uptimeMillis();
            if (followGrayAt == 0L) followGrayAt = nowF;
            if (nowF - followGrayAt < TextRules.FOLLOW_HOLD_MS) return 300;       // on reste sur le profil : validation en cours
            log("Bouton Suivre devenu gris : suivi confirmé");
            return followFinish(true, true);
        }
        followGrayAt = 0L;
        int dec = TextRules.followDecision(1, SystemClock.uptimeMillis() - followPressAt, followTaps, 0L);
        if (dec == TextRules.F_WAIT) {
            setStatus(Lang.t("Suivi en cours de chargement… ", "Follow loading… ") + ((SystemClock.uptimeMillis() - followPressAt) / 1000) + " s");
            return 400;                                                           // jamais de 2e appui pendant le chargement
        }
        if (dec == TextRules.F_RETAP) return followPress(root, "toujours orange après 7 s : nouvel appui");
        log("Le bouton Suivre reste orange : suivi non confirmé");
        return followFinish(false, false);
    }

    private long followPress(AccessibilityNodeInfo root, String why) {
        int[] sc = screen();
        Found fb = find(root, followMatcher(sc[1]));
        if (fb == null) return 300;          // il a disparu entre-temps : on relit l'ecran
        boolean ok = click(fb);
        release(fb);
        followClicked = true;
        followTaps++;
        followPressAt = SystemClock.uptimeMillis();
        followGrayAt = 0L;
        log("Bouton Suivre " + why + " (" + (ok ? "ok" : "échec") + ")");
        return 500;
    }

    /** Fin de la tache suivre : confirmed = compter un suivi ; known = le compte est bien suivi (a memoriser). */
    private long followFinish(boolean confirmed, boolean known) {
        if (confirmed) {
            sessionFollows++;
            prefs.addFollows(1);
            outcome = 1;
            log("Suivi confirmé #" + sessionFollows + " " + videoHandle);
        } else if (known && outcome != 1) {
            outcome = 2;
        }
        if (known && handleKey != 0L) prefs.markFollowed(handleKey);
        scrollLeft = 0;           // retour immediat (fleche en haut) vers la video
        phase = PH_F_SCROLL;
        return 150;
    }

    private long stepFollowScroll() {
        if (scrollLeft > 0) {
            scrollLeft--;
            int[] sc = screen();
            Path p = new Path();
            float x = sc[0] * (0.48f + rnd.nextFloat() * 0.06f);
            p.moveTo(x, sc[1] * 0.74f);
            p.lineTo(x, sc[1] * 0.36f);
            gesture(p, 350);
            return 600;
        }
        backTries = 0;
        phase = PH_F_BACK;
        return 200;
    }

    private long stepFollowBack(Screen scr) {
        boolean profile = TextRules.isProfileScreen(scr.texts);
        if (!profile && followAbandoned && classifyScreen(scr, false) != TextRules.KIND_VIDEO && backTries < 4) {
            // le profil n'a jamais ete reconnu mais l'ecran n'est pas la video : on recule (fleche d'abord)
            if (backTries > 0 && SystemClock.uptimeMillis() - lastBackAt < 1600) return 250;
            backTries++;
            boolean ok = (backTries % 2 == 1) ? clickBackArrow(scr) : systemBack();
            log("Retour depuis un écran inconnu (" + ((backTries % 2 == 1) ? "flèche en haut" : "retour système")
                    + ", " + (ok ? "ok" : "échec") + ")");
            return 700;
        }
        if (!profile) {
            phase = PH_LIKE;
            backTries = 0;
            followAbandoned = false;
            log("Retour au fil des vidéos");
            return 250;
        }
        if (backTries > 0 && SystemClock.uptimeMillis() - lastBackAt < 1200) return 250;   // le profil est peut-etre deja en train de se fermer
        backTries++;
        if (backTries > 8) {
            return recover(Lang.t("bloqué sur un profil (retour impossible)", "stuck on a profile (cannot go back)"));
        }
        // la fleche de retour en haut d'abord, puis le retour systeme en secours
        boolean ok = (backTries % 2 == 1) ? clickBackArrow(scr) : systemBack();
        log("Retour depuis le profil (" + ((backTries % 2 == 1) ? "flèche en haut" : "retour système")
                + ", " + (ok ? "ok" : "échec") + ")");
        return 600;
    }

    // =====================================================================
    //  Modes Video et Chaine : listes des onglets Videos / Channels
    //  Video : ouvre une video -> j'aime (coeur blanc = pas encore, orange = deja) -> retour -> petit defilement.
    //  Chaine : ouvre une chaine -> Follow (« Follow » = pas encore, « Following » = deja) -> retour -> defilement.
    //  Ce qui est deja fait (avant ou pendant) n'est jamais retouche.
    // =====================================================================

    private static final class Cand {
        long key;
        String name = "";
        String base = "";        // chaine / titre
        String likesTok = "";    // "2" ou "1.2k" (ligne d'info de la carte)
        String commTok = "";
        int x, y, ax, ay, infoY;
    }

    private Cand curPick;        // carte ouverte en ce moment (modes Video / Chaine)

    private static final java.util.regex.Pattern LIKES_TOK =
            java.util.regex.Pattern.compile("(\\d[\\d.,]*\\s?[km]?)\\s*(?:mentions?\\s+)?(?:likes?|j'aime)\\b");
    private static final java.util.regex.Pattern COMM_TOK =
            java.util.regex.Pattern.compile("(\\d[\\d.,]*\\s?[km]?)\\s*(?:comments?|commentaires?)\\b");

    private static String firstGroup(java.util.regex.Pattern p, String t) {
        java.util.regex.Matcher m = p.matcher(t);
        return m.find() ? m.group(1).replace(" ", "") : "";
    }

    /**
     * Cle d'une video : chaine + titre + nombres de j'aime / commentaires de la carte. Plusieurs videos d'une meme chaine
     * portent souvent le meme titre (« Vidéo sans titre ») : sans les nombres elles se masqueraient toutes les unes les autres.
     */
    private static long videoKey(String base, String likesTok, String commTok) {
        return TextRules.keyOf("v2|" + base + "|" + likesTok + "|" + commTok);
    }

    /** Retient la video comme faite : etat actuel de la carte (deja aimee) ou etat apres notre j'aime (+1). */
    private void markVideoDone(boolean liked) {
        if (curKey == 0L) return;
        skipKeys.add(curKey);                      // cette session : jamais reprise meme si la liste n'est pas rafraichie
        Cand c = curPick;
        if (c == null) {
            prefs.markSeen(curKey);
            return;
        }
        String lt = c.likesTok;
        if (liked && lt.matches("\\d+")) {
            try {
                lt = String.valueOf(Long.parseLong(lt) + 1L);
            } catch (NumberFormatException ignored) { }
        }
        prefs.markSeen(videoKey(c.base, lt, c.commTok));
    }

    private void resetList() {
        skipKeys.clear();
        listUpNeeded = 0;
        listEndCycles = 0;
        listWait = 0;
        listTabTries = 0;
        listEnd = 0;
        lastListSig = 0L;
        scrollFirst = false;
        backTries = 0;
        itemTicks = 0;
        blobToken++;
        blobState = 0;
    }

    /** Appele depuis le menu du bouton flottant : change de mode en cours de route. */
    static void applyMode(int m) {
        AfreeBotService s = instance;
        if (s != null) s.applyModeInternal(m);
    }

    private void applyModeInternal(int m) {
        if (prefs != null) prefs.setMode(m);
        mode = m;
        vPending = false;
        vStage = 0;
        probeState = 0;
        probeToken++;
        planned = false;
        tasksMask = 0;
        resetList();
        if (m == Prefs.MODE_SHORTS) {
            phase = PH_ENTRY;
            entryLeft = prefs.entryTaps();
            entryWait = 0;
            entryClicked = 0;
        } else {
            phase = PH_L_LIST;
        }
        log("Mode : " + modeName(m));
        setStatus(Lang.t("Mode : ", "Mode: ") + modeName(m));
    }

    static String modeName(int m) {
        return m == Prefs.MODE_VIDEO ? Lang.t("Vidéo", "Videos")
                : m == Prefs.MODE_CHANNEL ? Lang.t("Chaîne", "Channels") : Lang.t("Courte (Shorts)", "Shorts");
    }

    private Item itemAbove(Screen s, Item ref, float maxDyFrac) {
        Item best = null;
        for (Item o : s.items) {
            if (o == ref) continue;
            int dy = ref.b.centerY() - o.b.centerY();
            if (dy <= 0 || dy > s.h * maxDyFrac) continue;
            if (Math.abs(o.b.left - ref.b.left) > s.w * 0.04f) continue;
            if (best == null || dy < ref.b.centerY() - best.b.centerY()) best = o;
        }
        return best;
    }

    /** Cartes (Videos) ou lignes (Channels) visibles sur la liste, de haut en bas. */
    private ArrayList<Cand> collectCands(Screen s) {
        ArrayList<Cand> out = new ArrayList<>();
        boolean anyStrict = false;
        for (Item it : s.items) {
            if (mode == Prefs.MODE_VIDEO ? TextRules.isVideoInfoLine(it.t) : TextRules.isFollowersLine(it.t)) {
                anyStrict = true;
                break;
            }
        }
        final boolean loose = !anyStrict;      // application dans une autre langue : lecture tolerante
        for (Item it : s.items) {
            int cy = it.b.centerY();
            if (mode == Prefs.MODE_VIDEO && (loose ? TextRules.isVideoInfoLineLoose(it.t) : TextRules.isVideoInfoLine(it.t))) {
                if (cy < s.h * 0.18 || cy > s.h * 0.90) continue;
                Item title = itemAbove(s, it, 0.05f);
                if (title == null || title.t.length() < 2) continue;
                Cand c = new Cand();
                c.name = TextRules.infoChannel(it.t) + " / " + title.t;
                c.base = c.name;
                c.likesTok = firstGroup(LIKES_TOK, it.t);
                c.commTok = firstGroup(COMM_TOK, it.t);
                if (c.likesTok.isEmpty() || c.commTok.isEmpty()) {
                    // autre libelle : on prend le 1er nombre apres chaque separateur (le nom de la chaine peut contenir des chiffres)
                    String[] parts = it.t.split("[\\u2022\\u00b7|]");
                    java.util.regex.Pattern num = java.util.regex.Pattern.compile("\\d[\\d.,]*[km]?");
                    if (parts.length >= 3) {
                        java.util.regex.Matcher m1 = num.matcher(parts[1]);
                        java.util.regex.Matcher m2 = num.matcher(parts[2]);
                        if (c.likesTok.isEmpty() && m1.find()) c.likesTok = m1.group();
                        if (c.commTok.isEmpty() && m2.find()) c.commTok = m2.group();
                    }
                }
                c.key = videoKey(c.base, c.likesTok, c.commTok);
                c.x = title.b.centerX();
                c.y = title.b.centerY();
                c.ax = s.w / 2;                                  // miniature (essai de secours)
                c.ay = cy - Math.round(s.h * 0.165f);
                c.infoY = cy;
                out.add(c);
            } else if (mode == Prefs.MODE_CHANNEL && (loose ? TextRules.isFollowersLineLoose(it.t) : TextRules.isFollowersLine(it.t))) {
                if (cy < s.h * 0.10 || cy > s.h * 0.83) continue;
                Item name = itemAbove(s, it, 0.045f);
                if (name == null || name.t.isEmpty()) continue;
                Cand c = new Cand();
                c.name = name.t;
                c.key = TextRules.keyOf("c|" + name.t);
                c.x = name.b.centerX();
                c.y = name.b.centerY();
                c.ax = s.w / 2;
                c.ay = cy;
                out.add(c);
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<Cand>() {
            @Override public int compare(Cand a, Cand b) { return a.y - b.y; }
        });
        if (mode == Prefs.MODE_VIDEO && !out.isEmpty()) {
            // carte bien cadree (34 % - 78 %) de preference ; sinon, plutot une carte moins bien placee que « liste introuvable »
            ArrayList<Cand> good = new ArrayList<>();
            for (Cand c : out) {
                if (c.infoY >= s.h * 0.34 && c.infoY <= s.h * 0.78) good.add(c);
            }
            if (!good.isEmpty()) return good;
        }
        return out;
    }

    private boolean candDone(Cand c) {
        if (skipKeys.contains(c.key)) return true;
        return mode == Prefs.MODE_VIDEO ? prefs.hasSeen(c.key) : prefs.hasFollowed(c.key);
    }

    private boolean tapTab(Screen s) {
        for (Item it : s.items) {
            int cy = it.b.centerY();
            if (cy < s.h * 0.74 || cy > s.h * 0.99) continue;
            String lt = it.t.trim();
            boolean hit = mode == Prefs.MODE_VIDEO
                    ? (lt.equals("video") || lt.equals("videos") || lt.equals("vidéo") || lt.equals("vidéos")
                        || lt.equals("vídeos") || lt.equals("видео"))
                    : (lt.equals("channel") || lt.equals("channels") || lt.equals("chaîne") || lt.equals("chaînes")
                        || lt.equals("chaine") || lt.equals("chaines") || lt.equals("canal") || lt.equals("canales")
                        || lt.equals("canais") || lt.equals("canaux") || lt.equals("канал") || lt.equals("каналы"));
            if (hit) return tap(it.b.centerX(), cy);
        }
        return false;
    }

    /** Petits elements cliquables (avatar rond, bouton, icone...) : un balayage ne doit jamais commencer dessus. */
    private ArrayList<Rect> smallClickables() {
        ArrayList<Rect> out = new ArrayList<>();
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root != null) {
                int[] sc = screen();
                collectSmall(root, out, sc[0], sc[1], 0);
            }
        } catch (Throwable ignored) {
        } finally {
            safeRecycle(root);
        }
        return out;
    }

    private void collectSmall(AccessibilityNodeInfo n, ArrayList<Rect> out, int w, int h, int depth) {
        if (n == null || depth > 40 || out.size() > 200) return;
        try {
            if (n.isClickable() && n.isVisibleToUser()) {
                Rect b = new Rect();
                n.getBoundsInScreen(b);
                if (b.width() > 0 && b.height() > 0 && b.width() < w * 0.34f && b.height() < h * 0.18f) out.add(b);
            }
            int cnt = n.getChildCount();
            for (int i = 0; i < cnt; i++) {
                AccessibilityNodeInfo c = n.getChild(i);
                if (c != null) {
                    collectSmall(c, out, w, h, depth + 1);
                    safeRecycle(c);
                }
            }
        } catch (Throwable ignored) { }
    }

    /** Premier point de depart libre parmi les candidats (fractions de l'ecran) ; le 1er candidat est tire au hasard. */
    private float[] safeStart(float[] xs, float[] ys) {
        int[] sc = screen();
        ArrayList<Rect> bad = smallClickables();
        int m = Math.round(sc[0] * 0.025f);
        for (float fy : ys) {
            for (float fx : xs) {
                int x = Math.round(sc[0] * fx);
                int y = Math.round(sc[1] * fy);
                boolean hit = false;
                for (Rect r : bad) {
                    if (x >= r.left - m && x <= r.right + m && y >= r.top - m && y <= r.bottom + m) { hit = true; break; }
                }
                if (!hit) return new float[]{x, y};
            }
        }
        return new float[]{sc[0] * xs[0], sc[1] * ys[0]};
    }

    private void scrollList() {
        int[] sc = screen();
        float r = rnd.nextFloat() * 0.10f;
        float[] st = safeStart(new float[]{0.50f + r, 0.60f, 0.45f, 0.66f, 0.40f, 0.72f, 0.35f, 0.78f, 0.30f, 0.84f},
                new float[]{0.70f, 0.64f, 0.76f, 0.58f});
        float frac = 0.30f + rnd.nextFloat() * 0.05f;           // « scroll kely » : un peu moins d'une carte
        Path p = new Path();
        p.moveTo(st[0], st[1]);
        p.lineTo(st[0], st[1] - sc[1] * frac);
        gesture(p, 450);
    }

    private boolean channelPageLike(Screen scr) {
        return channelButton(scr) != null || TextRules.isProfileScreen(scr.texts);
    }

    /** Page inattendue (profil / chaine ouverts par erreur, ou video au lieu d'une chaine) : on en sort. */
    private long leaveUnexpected(Screen scr, String what, boolean useX) {
        if (unexpTries > 0 && SystemClock.uptimeMillis() - lastBackAt < 1600) return 250;   // laisser l'ecran se mettre a jour
        unexpTries++;
        if (unexpTries > 10) {
            return recover(Lang.t("page inattendue impossible à quitter (" + what + ")", "cannot leave an unexpected page (" + what + ")"));
        }
        boolean ok;
        String how;
        if (unexpTries % 2 == 1) {
            if (useX) {
                ok = false;
                if (scr.closeNode != null) {
                    try {
                        ok = scr.closeNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    } catch (Throwable ignored) { }
                }
                if (!ok) ok = tap(scr.w * 0.935f, scr.h * 0.072f);
                lastBackAt = SystemClock.uptimeMillis();
                how = "X en haut à droite";
            } else {
                ok = clickBackArrow(scr);
                how = "flèche en haut à gauche";
            }
        } else {
            ok = systemBack();
            how = "retour système";
        }
        log("Page inattendue (" + what + ") : retour (" + how + ", " + (ok ? "ok" : "échec") + ")");
        setStatus(Lang.t("Retour depuis une page inattendue…", "Leaving an unexpected page…"));
        return 600;
    }

    /** Resume des textes visibles (haut en bas) pour le Journal : permet de comprendre une liste non reconnue. */
    private String dumpScreen(Screen s) {
        ArrayList<Item> its = new ArrayList<>(s.items);
        java.util.Collections.sort(its, new java.util.Comparator<Item>() {
            @Override public int compare(Item a, Item b) { return a.b.centerY() - b.b.centerY(); }
        });
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Item it : its) {
            if (n >= 28 || sb.length() > 900) break;
            String t = it.t.length() > 40 ? it.t.substring(0, 40) : it.t;
            sb.append(Math.round(100f * it.b.centerY() / Math.max(1, s.h))).append("%:").append(t).append(" | ");
            n++;
        }
        return sb.toString();
    }

    private long stepList(Screen scr) {
        if (mode == Prefs.MODE_VIDEO && TextRules.isVideoDetail(scr.texts)) {   // une video est deja ouverte
            itemInit(0L, "", 0, 0, 0, 0);
            phase = PH_L_ITEM;
            return 200;
        }
        if (mode == Prefs.MODE_CHANNEL && channelButton(scr) != null) {         // une page de chaine est deja ouverte
            itemInit(0L, "", 0, 0, 0, 0);
            phase = PH_L_ITEM;
            return 200;
        }
        boolean detailNow = TextRules.isVideoDetail(scr.texts);
        if (mode == Prefs.MODE_CHANNEL && detailNow && channelButton(scr) == null) {
            return leaveUnexpected(scr, "vidéo", true);
        }
        if (mode == Prefs.MODE_VIDEO && !detailNow && channelPageLike(scr) && collectCands(scr).isEmpty()) {
            return leaveUnexpected(scr, "profil / chaîne", false);
        }
        int max = prefs.maxLikes();
        if (mode == Prefs.MODE_VIDEO && max > 0 && sessionLikes >= max) {
            stopInternal(Lang.en ? "limit of " + max + " likes reached" : "limite de " + max + " j'aime atteinte");
            return 1000;
        }
        ArrayList<Cand> cs = collectCands(scr);
        if (cs.isEmpty()) {
            // la liste n'est pas affichee : onglet Videos / Channels (en bas), sinon retour
            listWait++;
            setStatus(Lang.t("Recherche de la liste…", "Looking for the list…"));
            if (listWait <= 2) return 400;
            listWait = 0;
            listTabTries++;
            boolean ok = tapTab(scr);
            log("Onglet " + (mode == Prefs.MODE_VIDEO ? "Videos" : "Channels") + " : " + (ok ? "touché" : "introuvable"));
            if (listTabTries == 1 || listTabTries == 5 || listTabTries == 10) log("Liste introuvable, textes vus : " + dumpScreen(scr));
            if (!ok && listTabTries % 3 == 0 && (TextRules.isVideoDetail(scr.texts) || channelPageLike(scr))) {
                clickBackArrow(scr);                 // jamais de retour systeme a l'aveugle : il ferait sortir d'AFree
            }
            if (listTabTries > 12) {
                return recover(Lang.t("liste introuvable : ouvrez l'onglet Videos (ou Channels) dans AFree",
                        "list not found: open the Videos (or Channels) tab in AFree"));
            }
            return 1500;
        }
        listWait = 0;
        listTabTries = 0;
        unexpTries = 0;
        if (listUpNeeded > 0) {
            listUpNeeded--;
            int[] sc0 = screen();
            Path pu = new Path();
            pu.moveTo(sc0[0] * 0.5f, sc0[1] * 0.30f);
            pu.lineTo(sc0[0] * 0.5f, sc0[1] * 0.80f);
            gesture(pu, 300);
            return 700;
        }
        if (scrollFirst) {
            scrollFirst = false;
            scrollList();
            return 350 + rnd.nextInt(150);
        }
        Cand pick = null;
        long sig = 17L;
        for (Cand c : cs) {
            sig = sig * 31L + c.key;
            if (pick == null && !candDone(c)) pick = c;
        }
        if (pick == null) {
            if (sig == lastListSig) listEnd++; else { listEnd = 0; lastListSig = sig; }
            if (listEnd >= 3) {
                // Fin de la liste : on ne s'arrete PAS. On recharge l'onglet, on remonte en haut et on attend de nouvelles
                // videos (attente croissante, 20 s a 2 min) ; seule la memoire des videos deja traitees est conservee.
                listEnd = 0;
                lastListSig = 0L;
                listEndCycles++;
                skipKeys.clear();
                long wait = Math.min(120000L, 20000L * listEndCycles);
                listUpNeeded = 4;                  // au retour : on remonte en haut (le dernier balayage actualise la liste)
                log("Fin de la liste (" + listEndCycles + ") : tout est déjà traité, nouvelle recherche dans " + (wait / 1000) + " s");
                setStatus(Lang.t("Fin de la liste : attente de nouvelles vidéos (", "End of the list: waiting for new videos (") + (wait / 1000) + " s)");
                idleOkUntil = SystemClock.uptimeMillis() + wait + 8000L;
                return wait;
            }
            setStatus(Lang.t("Défilement de la liste…", "Scrolling the list…"));
            scrollList();
            return 350 + rnd.nextInt(150);
        }
        listEnd = 0;
        lastListSig = 0L;
        itemInit(pick.key, pick.name, pick.x, pick.y, pick.ax, pick.ay);
        curPick = pick;
        boolean ok = tap(pick.x, pick.y);
        log("Ouverture : " + pick.name + " (" + (ok ? "ok" : "échec") + ")");
        setStatus((mode == Prefs.MODE_VIDEO ? Lang.t("Vidéo : ", "Video: ") : Lang.t("Chaîne : ", "Channel: ")) + pick.name);
        phase = PH_L_ITEM;
        return 500;
    }

    private void itemInit(long key, String name, int x, int y, int ax, int ay) {
        curKey = key;
        curPick = null;
        curName = name;
        curX = x;
        curY = y;
        curAx = ax;
        curAy = ay;
        itemTicks = 0;
        itemStartedAt = SystemClock.uptimeMillis();
        itemClickAt = itemStartedAt;
        itemInfoBefore = -1L;
        itemLikeErrors = 0;
        itemRestoring = false;
        itemStage = 0;
        itemTaps = 0;
        itemClickTick = 0;
        itemOpenTries = 0;
        itemClicked = false;
        itemSeenAt = 0L;
        itemNoProbe = false;
        itemRatioBefore = -1f;
        itemReads = 0;
        blobToken++;
        blobState = 0;
    }

    private long itemMs() {
        return SystemClock.uptimeMillis() - itemStartedAt;
    }

    /** Nombre de « N likes » affiche sous le titre de la video (-1 si absent) : preuve supplementaire apres l'appui. */
    private static final java.util.regex.Pattern LIKES_INFO =
            java.util.regex.Pattern.compile("^(\\d[\\d.,]*)\\s*([km]?)\\s*(?:mentions?\\s+)?(?:likes?|j'aime)\\b.*");

    private long likesInfo(Screen scr) {
        for (String t : scr.texts) {
            java.util.regex.Matcher m = LIKES_INFO.matcher(t.trim());
            if (!m.matches()) continue;
            try {
                double v = Double.parseDouble(m.group(1).replace(',', '.'));
                if (m.group(2).length() > 0) return -1L;       // compteur abrege (1.2k) : un +1 serait invisible
                return Math.round(v);
            } catch (NumberFormatException ignored) { }
        }
        return -1L;
    }

    private long stepItem(AccessibilityNodeInfo root, Screen scr) {
        itemTicks++;
        return mode == Prefs.MODE_VIDEO ? stepVideoItem(root, scr) : stepChannelItem(scr);
    }

    private long finishItem() {
        hudNoteVideo();
        phase = PH_L_BACK;
        backTries = 0;
        return 120;
    }

    private long giveUpItem() {
        if (curKey != 0L) skipKeys.add(curKey);
        return finishItem();
    }

    /**
     * Compteur du coeur sur la page d'une video : parmi les nombres seuls de la zone des boutons, on prend la rangee
     * qui en contient le plus (j'aime, commentaires, partage...), puis le plus a gauche de cette rangee.
     */
    private Item likeCount(Screen s) {
        ArrayList<Item> cs = new ArrayList<>();
        for (Item it : s.items) {
            if (!TextRules.isCountOnly(it.t)) continue;
            int cy = it.b.centerY();
            if (cy < s.h * 0.28 || cy > s.h * 0.80) continue;
            cs.add(it);
        }
        Item best = null;
        int bestRow = 0;
        for (Item it : cs) {
            int row = 0;
            for (Item o : cs) if (Math.abs(o.b.centerY() - it.b.centerY()) < s.h * 0.02) row++;
            if (best == null || row > bestRow
                    || (row == bestRow && Math.abs(it.b.centerY() - best.b.centerY()) < s.h * 0.02
                        && it.b.centerX() < best.b.centerX())) {
                best = it;
                bestRow = row;
            }
        }
        return best;
    }

    /** Bouton j'aime trouve par description / identifiant sur la page d'une video (secours, haut de page uniquement). */
    private Matcher detailLikeMatcher(final int screenW, final int screenH) {
        final String idPart = prefs.likeIdPart();
        return new Matcher() {
            @Override public int score(AccessibilityNodeInfo n, Rect b) {
                String id = n.getViewIdResourceName();
                boolean idHit = idPart.length() > 0 && id != null && id.toLowerCase(Locale.ROOT).contains(idPart);
                String d = TextRules.norm(n.getContentDescription());
                String t = TextRules.norm(n.getText());
                if (!idHit && !TextRules.looksLikeLikeButton(d, t)) return NO_MATCH;
                int cy = b.centerY();
                if (cy < screenH * 0.25 || cy > screenH * 0.62) return NO_MATCH;   // pas les j'aime des commentaires
                return 10000 - cy + (n.isClickable() ? 300 : 0) + (idHit ? 5000 : 0);
            }
        };
    }

    private int[] likeSpot(AccessibilityNodeInfo root, Screen scr) {
        // {px, py, nx, r0, r1, r2, r3}
        Item num = likeCount(scr);
        if (num != null) {
            int py = num.b.centerY();
            int nx = num.b.centerX();
            return new int[]{nx - Math.round(scr.w * 0.02f), py, nx,
                    nx - Math.round(scr.w * 0.085f), py - Math.round(scr.h * 0.017f),
                    nx + Math.round(scr.w * 0.03f), py + Math.round(scr.h * 0.017f)};
        }
        if (!TextRules.isVideoDetail(scr.texts)) return null;
        Found f = find(root, detailLikeMatcher(scr.w, scr.h));
        if (f == null) return null;
        Rect b = new Rect(f.bounds);
        release(f);
        int dx = Math.round(b.width() * 0.15f);
        int dy = Math.round(b.height() * 0.15f);
        return new int[]{b.centerX(), b.centerY(), b.centerX(), b.left + dx, b.top + dy, b.right - dx, b.bottom - dy};
    }

    private long stepVideoItem(AccessibilityNodeInfo root, Screen scr) {
        int[] spot = likeSpot(root, scr);
        boolean detail = TextRules.isVideoDetail(scr.texts) || (spot != null && collectCands(scr).isEmpty());
        if (!detail && channelPageLike(scr) && collectCands(scr).isEmpty()) {
            log("Un profil / une chaîne s'est ouvert au lieu de la vidéo : on revient");
            return giveUpItem();
        }
        if (!detail || spot == null) {
            if (!detail) {
                // la carte ne s'est pas ouverte : miniature, puis titre
                if (itemOpenTries == 0 && itemMs() > 3000 && curAx > 0) {
                    itemOpenTries++;
                    tap(curAx, curAy);
                    log("La vidéo ne s'ouvre pas : on touche la miniature");
                    return 900;
                }
                if (itemOpenTries == 1 && itemMs() > 5500 && curX > 0) {
                    itemOpenTries++;
                    tap(curX, curY);
                    log("La vidéo ne s'ouvre pas : on touche le titre");
                    return 900;
                }
                if (itemMs() > 12000) {
                    log("La vidéo ne s'est pas ouverte : on passe");
                    return giveUpItem();
                }
                return 200;
            }
            if (itemMs() > 12000) {
                log("Bouton j'aime introuvable sur la page : on passe");
                return giveUpItem();
            }
            return 200;
        }
        if (itemNoProbe || !canProbe()) {
            // Sans capture d'ecran (Android < 11, ou capture refusee) : verification par le compteur « N likes »
            if (!noShotNoted) {
                noShotNoted = true;
                log("Pas de capture d'écran : j'aime vérifié par le compteur « N likes » de la vidéo");
            }
            return stepVideoItemNoShot(scr, spot);
        }
        if (itemStage == 1) return itemReadLike(spot[0], spot[1], spot[2]);
        long wait = shotWait();
        if (wait > 0) return wait + 20;
        int[] r = {spot[3], spot[4], spot[5], spot[6]};
        itemArea = Math.max(1, (r[2] - r[0]) * (r[3] - r[1]));
        if (!launchBlob(r, 1)) {
            itemNoProbe = true;
            return 100;
        }
        itemStage = 1;
        if (itemInfoBefore < 0) itemInfoBefore = likesInfo(scr);
        return 80;
    }

    private boolean noShotNoted;

    /**
     * Mode Video sans capture d'ecran : on lit « N likes » avant l'appui puis apres.
     * N+1 : j'aime donne. N-1 : la video etait deja aimee, on vient de retirer le j'aime, on le remet aussitot
     * (jamais compte). Rien de lisible : on ne touche pas par securite.
     */
    private long stepVideoItemNoShot(Screen scr, int[] spot) {
        long now = likesInfo(scr);
        if (!itemClicked) {
            if (now < 0) {
                log("Compteur de j'aime illisible et pas de capture d'écran : on passe sans toucher (sécurité)");
                return giveUpItem();
            }
            itemInfoBefore = now;
            boolean ok = pressVideoLike(0, spot[0], spot[1], spot[2]);
            itemClicked = true;
            itemTaps = 1;
            itemReads = 0;
            log("Vidéo : j'aime touché (compteur " + now + ", " + (ok ? "ok" : "échec") + ")");
            return 600;
        }
        if (now >= 0) {
            if (itemRestoring) {
                if (now >= itemInfoBefore) {
                    log("J'aime remis (compteur " + now + ") : la vidéo était déjà aimée, non compté");
                    markVideoDone(false);
                    return finishItem();
                }
            } else if (now == itemInfoBefore + 1) {
                sessionLikes++; hudNoteLike();
                prefs.addLikes(1);
                markVideoDone(true);
                log("J'aime confirmé #" + sessionLikes + " : " + curName + " (compteur " + itemInfoBefore + " → " + now + ")");
                return finishItem();
            } else if (now == itemInfoBefore - 1) {
                boolean ok = pressVideoLike(0, spot[0], spot[1], spot[2]);
                itemRestoring = true;
                itemTaps++;
                itemReads = 0;
                log("La vidéo était déjà aimée : on remet le j'aime (" + (ok ? "ok" : "échec") + ")");
                return 700;
            }
        }
        if (itemReads < 3) {              // le compteur met un instant a se mettre a jour : on relit avant de retoucher
            itemReads++;
            return 400;
        }
        itemReads = 0;
        if (itemTaps < (itemRestoring ? 5 : 3)) {
            boolean ok = pressVideoLike(itemTaps, spot[0], spot[1], spot[2]);
            log("Compteur inchangé : nouvel appui " + (itemTaps + 1) + " (" + (ok ? "ok" : "échec") + ")");
            itemTaps++;
            return 600;
        }
        log(itemRestoring ? "Le j'aime n'a pas pu être remis (à vérifier à la main) : on passe"
                : "J'aime non confirmé par le compteur : on passe (non compté)");
        return giveUpItem();
    }

    /** Appui j'aime : 3 methodes differentes selon l'essai (appui court, appui long, appui sur le compteur). */
    private boolean pressVideoLike(int n, int px, int py, int nx) {
        switch (n % 3) {
            case 0:  return tap(px, py);
            case 1:  return tapLong(px, py);
            default: return tap(nx, py);
        }
    }

    private long itemReadLike(int px, int py, int nx) {
        if (blobState == 1) {
            if (SystemClock.uptimeMillis() - blobStartedAt < 2000) return 100;
            blobToken++;
            blobState = 0;
            registerShotFailure("sans réponse (j'aime vidéo)");
            itemStage = 0;
            return 200;
        }
        if (blobState != 2) {
            itemStage = 0;
            return 100;
        }
        blobState = 0;
        int count = blobCount;
        itemStage = 0;
        if (count < 0) {
            registerShotFailure("illisible (j'aime vidéo)");
            return 300;
        }
        shotFails = 0;
        float ratio = (float) count / (float) Math.max(1, itemArea);
        boolean orange = TextRules.isFollowButtonOrange(count, itemArea);   // cœur plein orange = déjà aimé
        if (!itemClicked) {
            if (orange) {
                log("Vidéo déjà aimée (orange) : on ne touche pas");
                markVideoDone(false);
                return finishItem();
            }
            itemRatioBefore = ratio;
            boolean ok = pressVideoLike(0, px, py, nx);
            itemClicked = true;
            itemTaps = 1;
            itemReads = 0;
            log("Vidéo : j'aime touché (" + (ok ? "ok" : "échec") + ", avant " + pct(ratio) + ")");
            return 380;
        }
        // lecture apres appui : orange net, ou hausse nette par rapport a avant l'appui
        long infoNow = curScreen != null ? likesInfo(curScreen) : -1L;
        boolean infoUp = infoNow >= 0 && itemInfoBefore >= 0 && infoNow > itemInfoBefore;
        if (orange || ratio - itemRatioBefore >= 0.10f || (infoUp && ratio - itemRatioBefore >= 0.03f)) {
            sessionLikes++; hudNoteLike();
            prefs.addLikes(1);
            markVideoDone(true);
            log("J'aime confirmé #" + sessionLikes + " : " + curName + " (" + pct(itemRatioBefore) + " → " + pct(ratio) + ")");
            return finishItem();
        }
        if (itemReads < 1) {            // on relit avant de retoucher (animation du cœur) : jamais d'appui a l'aveugle
            itemReads++;
            return 250;
        }
        if (itemLikeErrors > 0) {
            log("AFree a refusé le j'aime (message d'erreur) : on passe à la vidéo suivante (non compté)");
            return giveUpItem();
        }
        itemReads = 0;
        if (itemTaps < 4) {
            boolean ok = pressVideoLike(itemTaps, px, py, nx);
            log("Le cœur n'est pas orange (" + pct(ratio) + ") : nouvel appui " + (itemTaps + 1) + "/4, autre méthode ("
                    + (ok ? "ok" : "échec") + ")");
            itemTaps++;
            return 380;
        }
        log("J'aime non confirmé après 4 essais : on passe (non compté)");
        return giveUpItem();
    }

    /** Bouton Follow / Following de la page d'une chaine (en haut de l'ecran), ou null. */
    private Item channelButton(Screen s) {
        for (Item it : s.items) {
            if (it.b.centerY() > s.h * 0.30) continue;
            if (TextRules.channelFollowState(it.t) != 0) return it;
        }
        return null;
    }

    private long stepChannelItem(Screen scr) {
        Item btn = channelButton(scr);
        if (btn == null && TextRules.isVideoDetail(scr.texts)) {
            log("Une vidéo s'est ouverte au lieu d'une chaîne : on revient");
            return giveUpItem();
        }
        if (btn == null) {
            if (!itemClicked && itemOpenTries == 0 && itemMs() > 4000 && !collectCands(scr).isEmpty()) {
                itemOpenTries++;                 // la ligne ne s'est pas ouverte : on retouche
                tap(curAx, curAy);
                log("La chaîne ne s'ouvre pas : nouvel essai");
                return 900;
            }
            if (itemMs() > 36000) {              // le bouton peut arriver apres ~20 s : on attend jusqu'a ~36 s
                log("Bouton Follow introuvable (36 s) : on passe");
                return giveUpItem();
            }
            setStatus(Lang.t("Attente du bouton Follow… ", "Waiting for the Follow button… ") + (itemMs() / 1000) + " s");
            return 250;
        }
        int st = TextRules.channelFollowState(btn.t);
        int bx = btn.b.centerX();
        int by = btn.b.centerY();
        if (!itemClicked) {
            if (st == 2) {
                log("Chaîne déjà suivie (Following) : on ne touche pas");
                if (curKey != 0L) prefs.markFollowed(curKey);
                return finishItem();
            }
            boolean ok = tap(bx, by);
            itemClicked = true;
            itemTaps++;
            itemClickAt = SystemClock.uptimeMillis();
            log("Chaîne : Follow touché (" + (ok ? "ok" : "échec") + ")");
            return 450;
        }
        // On RESTE sur la chaine jusqu'a ce que le suivi soit valide : « Following » doit s'afficher et y rester ~1,2 s.
        // Pas de 2e appui avant 7 s (un appui pendant le chargement annulerait le suivi).
        long nowC = SystemClock.uptimeMillis();
        if (st == 2) {
            if (itemSeenAt == 0L) itemSeenAt = nowC;
        } else {
            itemSeenAt = 0L;
        }
        int dec = TextRules.followDecision(st, nowC - itemClickAt, itemTaps, itemSeenAt == 0L ? 0L : nowC - itemSeenAt);
        if (dec == TextRules.F_CONFIRM) {
            sessionFollows++;
            prefs.addFollows(1);
            if (curKey != 0L) prefs.markFollowed(curKey);
            log("Suivi confirmé #" + sessionFollows + " : " + curName);
            return finishItem();
        }
        if (dec == TextRules.F_WAIT) {
            setStatus(st == 2 ? Lang.t("Suivi : validation en cours…", "Follow: validating…")
                    : Lang.t("Suivi en cours de chargement… ", "Follow loading… ") + ((nowC - itemClickAt) / 1000) + " s");
            return 250;
        }
        if (dec == TextRules.F_RETAP) {
            boolean ok = tap(bx, by);
            itemTaps++;
            itemClickAt = SystemClock.uptimeMillis();
            log("Toujours « Follow » après 7 s : nouvel appui (" + (ok ? "ok" : "échec") + ")");
            return 600;
        }
        log("Suivi non confirmé : on passe");
        return giveUpItem();
    }

    /** Retour vers la liste : X en haut a droite (video) ou fleche en haut a gauche (chaine), retour systeme en secours. */
    private long stepListBack(Screen scr) {
        boolean detail = TextRules.isVideoDetail(scr.texts);
        boolean page = !detail && channelPageLike(scr);
        if (!detail && !page && !collectCands(scr).isEmpty()) {
            phase = PH_L_LIST;
            scrollFirst = true;                    // petit defilement vers l'element suivant
            backTries = 0;
            log("Retour à la liste");
            return Math.min(randomDelayMs(), 8000L);
        }
        long since = SystemClock.uptimeMillis() - lastBackAt;
        // Un retour vient d'etre envoye : on laisse l'ecran se mettre a jour avant de rien refaire. Un 2e retour
        // trop tot, sur la liste deja revenue, ferait sortir d'AFree (retour au bot).
        if (backTries > 0 && since < 1600) return 250;
        if (backTries > 0 && !detail && !page && since < 5000) return 300;   // ecran inconnu / en transition
        backTries++;
        if (backTries > 10) {
            return recover(Lang.t("retour à la liste impossible", "cannot go back to the list"));
        }
        boolean ok;
        String how;
        boolean stillPage = detail || page;
        if (backTries % 2 == 1 || !stillPage) {
            if (detail || (mode == Prefs.MODE_VIDEO && !page)) {
                ok = false;
                if (scr.closeNode != null) {
                    try {
                        ok = scr.closeNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    } catch (Throwable ignored) { }
                }
                if (!ok) ok = tap(scr.w * 0.935f, scr.h * 0.072f);
                lastBackAt = SystemClock.uptimeMillis();
                how = "X en haut à droite";
            } else {
                ok = clickBackArrow(scr);
                how = "flèche en haut à gauche";
            }
        } else {
            ok = systemBack();                       // la page est toujours la apres la fleche / le X
            how = "retour système";
        }
        log("Retour vers la liste (" + how + ", " + (ok ? "ok" : "échec") + ")");
        return 450;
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
        boolean enabled = true;            // v1.10.15 : bouton disponible (AFree le desactive tant que la video ne joue pas encore)
        boolean selected;                  // v1.10.13 : etat « selectionne » du bouton (autre facon d'exposer un coeur actif)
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
                if (!idHit && TextRules.looksLikedLabel(d, t) && b.centerX() > screenW * 0.55
                        && b.centerY() > screenH * 0.20 && b.centerY() < screenH * 0.85) {
                    likedLabelHit = true;                       // v1.10.13 : coeur deja actif d'apres son libelle
                }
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
                    f.selected = n.isSelected() || (clickTarget != null && clickTarget.isSelected());
                    f.enabled = n.isEnabled() && (clickTarget == null || clickTarget.isEnabled());
                    if (clickTarget != null) {
                        // Un grand conteneur cliquable (la video entiere) : cliquer dessus
                        // mettrait la video en pause au lieu d'aimer. On tapera au centre du bouton.
                        Rect cb = new Rect();
                        clickTarget.getBoundsInScreen(cb);
                        boolean tooBig = cb.width() > f.maxClickW && cb.height() > f.maxClickH;
                        if (!tooBig) f.clickable = copyNode(clickTarget);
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

    /** Copie independante d'un noeud (a recycler avec safeRecycle). */
    @SuppressWarnings("deprecation")
    private static AccessibilityNodeInfo copyNode(AccessibilityNodeInfo n) {
        if (n == null) return null;
        try {
            if (Build.VERSION.SDK_INT >= 30) return new AccessibilityNodeInfo(n);
            return AccessibilityNodeInfo.obtain(n);
        } catch (Throwable t) {
            return null;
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
        final ArrayList<Rect> colIcons = new ArrayList<>();   // icones cliquables de la colonne de droite
        Rect titleBounds;                 // titre "Commentaires" de la feuille de commentaires
        AccessibilityNodeInfo closeNode;  // bouton fermer (X) de la feuille
        Rect closeBounds;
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
                if (!d.isEmpty()) {
                    s.texts.add(d);
                    // un compteur donne en description (ex. "30") compte aussi comme texte positionne
                    if (t.isEmpty() && TextRules.parseCount(d) >= 0) s.items.add(new Item(d, b));
                }
                if (Build.VERSION.SDK_INT >= 26) {
                    String hint = TextRules.norm(n.getHintText());
                    if (!hint.isEmpty()) s.texts.add(hint);
                }
                if (n.isClickable() && b.centerX() > s.w * 0.80 && b.centerY() > s.h * 0.22
                        && b.centerY() < s.h * 0.78) {
                    int minSide = Math.round(s.w * 0.05f);
                    int maxSide = Math.round(s.w * 0.25f);
                    if (b.width() >= minSide && b.height() >= minSide
                            && b.width() <= maxSide && b.height() <= maxSide) {
                        s.colIcons.add(new Rect(b));
                    }
                }
                if (s.titleBounds == null && (TextRules.isCommentTitle(t) || TextRules.isCommentTitle(d))
                        && b.centerX() < s.w * 0.6 && b.centerY() > s.h * 0.05 && b.centerY() < s.h * 0.45) {
                    s.titleBounds = new Rect(b);
                }
                if (s.closeBounds == null && (TextRules.isCloseLabel(t) || TextRules.isCloseLabel(d))
                        && b.centerX() > s.w * 0.70 && b.centerY() < s.h * 0.45) {
                    s.closeBounds = new Rect(b);
                    if (clickTarget != null) s.closeNode = copyNode(clickTarget);
                }
                if (s.okBounds == null && ("ok".equals(t) || "ok".equals(d))) {
                    s.okBounds = b;
                    if (clickTarget != null) s.okNode = copyNode(clickTarget);
                }
                if (s.backBounds == null && TextRules.isBackDesc(d)
                        && b.top < s.h * 0.15 && b.left < s.w * 0.3) {
                    s.backBounds = b;
                    if (clickTarget != null) s.backNode = copyNode(clickTarget);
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
        safeRecycle(s.closeNode);
        s.okNode = null;
        s.backNode = null;
        s.closeNode = null;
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
            if (vPending) {
                // Le j'aime en attente de verification est refuse : il n'a jamais ete compte
                vPending = false;
                vRestoring = false;
                vStage = 0;
                if (lastLikeSig != 0L) prefs.forgetSeen(lastLikeSig);
                if (phase == PH_VERIFY) phase = PH_LIKE;
                log("J'aime refusé par AFree : non compté");
            }
            if (phase == PH_L_ITEM) {
                // mode Video : la lecture de couleur en cours a ete faite sous le message : on la jette
                itemLikeErrors++;
                blobToken++;
                blobState = 0;
                itemStage = 0;
            }
            log("Message d'erreur fermé (" + (ok ? "ok" : "échec") + ")");
            return 500;
        }
        // 1a) "Unable to post comment" : OK, puis un 2e essai d'envoi ; au 2e echec le commentaire est abandonne (non compte)
        if (TextRules.isPostErrorDialog(sc.texts)) {
            boolean ok = false;
            if (sc.okNode != null) {
                try {
                    ok = sc.okNode.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                } catch (Throwable ignored) { }
            }
            if (!ok && sc.okBounds != null) ok = tap(sc.okBounds.centerX(), sc.okBounds.centerY());
            if (!ok) ok = performGlobalAction(GLOBAL_ACTION_BACK);
            postErrors++;
            log("AFree : commentaire refusé (« Unable to post comment »), OK touché (" + (ok ? "ok" : "échec") + ")");
            if (phase == PH_C_SEND) {          // pas apres le comptage (phase de fermeture) : jamais de doublon
                if (postErrors <= 1) {
                    sendStage = 0;          // nouvel essai d'envoi un peu plus tard
                    sendTaps = 0;
                    verifyRounds = 0;
                    phase = PH_C_SEND;
                    return 2000;
                }
                log("Commentaire abandonné (refusé deux fois) : non compté");
                sendChecked = true;
                closeTries = 0;
                phase = PH_C_CLOSE;
            }
            return 1000;
        }
        // 1b) Feuille de commentaires ouverte alors qu'on ne commente pas : on la ferme
        if (!inCommentFlow() && !inListFlow() && sheetOpen(sc)) {
            closeTries++;
            if (closeTries > 8) {
                return recover(Lang.t("feuille de commentaires impossible à fermer", "cannot close the comments sheet"));
            }
            boolean ok = (closeTries % 2 == 1) ? clickCloseSheet(sc) : performGlobalAction(GLOBAL_ACTION_BACK);
            log("Feuille de commentaires ouverte par erreur : fermeture (" + (ok ? "ok" : "échec") + ")");
            return 900;
        }
        if (!inCommentFlow()) closeTries = 0;
        // 2) Profil d'utilisateur ouvert par erreur : retour (sauf pendant la tache "suivre")
        if (!inFollowFlow() && !inListFlow() && TextRules.isProfileScreen(sc.texts)) {
            profileTries++;
            if (profileTries > 8) {
                return recover(Lang.t("bloqué sur un profil (retour impossible)", "stuck on a profile (cannot go back)"));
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
            setStatus(Lang.t("Retour depuis un profil…", "Coming back from a profile…"));
            log("Profil utilisateur détecté : " + how + " (" + (ok ? "ok" : "échec") + ")");
            return 1200;
        }
        profileTries = 0;
        return 0;
    }

    /** Retour systeme : a n'utiliser que si une page est encore affichee ; memorise l'heure (anti double retour). */
    private boolean systemBack() {
        lastBackAt = SystemClock.uptimeMillis();
        return performGlobalAction(GLOBAL_ACTION_BACK);
    }

    private boolean clickBackArrow(Screen sc) {
        lastBackAt = SystemClock.uptimeMillis();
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
        lastTapAt = SystemClock.uptimeMillis();
        boolean ok = false;
        if (f.clickable != null) {
            try {
                ok = f.clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            } catch (Throwable ignored) { }
        }
        if (!ok) ok = tap(f.bounds.centerX(), f.bounds.centerY());
        return ok;
    }

    /** Repli : fait defiler la liste verticale (ViewPager des Shorts) par l'action d'accessibilite, sans geste. */
    private boolean scrollByAction() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        try {
            return scrollNode(root, 0, screen());
        } catch (Throwable t) {
            return false;
        } finally {
            safeRecycle(root);
        }
    }

    private boolean scrollNode(AccessibilityNodeInfo n, int depth, int[] sc) {
        if (n == null || depth > 16) return false;
        if (n.isScrollable()) {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            AccessibilityNodeInfo.CollectionInfo ci = n.getCollectionInfo();
            boolean vertical = ci != null && ci.getColumnCount() <= 1 && ci.getRowCount() != 1;   // jamais le pager horizontal des onglets
            if (vertical && (long) b.width() * b.height() >= (long) sc[0] * sc[1] / 4
                    && n.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                return true;
            }
        }
        int cnt = n.getChildCount();
        for (int i = 0; i < cnt; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            try {
                if (scrollNode(c, depth + 1, sc)) return true;
            } finally {
                safeRecycle(c);
            }
        }
        return false;
    }

    /** Clic d'accessibilite sur le bouton, sans aucun geste. */
    private boolean clickNoGesture(Found f) {
        if (f == null || f.clickable == null) return false;
        lastTapAt = SystemClock.uptimeMillis();
        try {
            boolean ok = f.clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if (ok) gestureFails = 0;
            return ok;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean tap(float x, float y) {
        lastTapAt = SystemClock.uptimeMillis();
        Path p = new Path();
        p.moveTo(x, y);
        return gesture(p, 60);
    }

    /** Appui un peu plus long (certains telephones ignorent les appuis tres courts). */
    private boolean tapLong(float x, float y) {
        lastTapAt = SystemClock.uptimeMillis();
        Path p = new Path();
        p.moveTo(x, y);
        p.lineTo(x, y + 0.5f);
        return gesture(p, 110);
    }

    private boolean swipeUp() {
        final int lvl = curSwipeLevel();                 // v1.10.10 : 0 = geste habituel (inchange)
        if (lvl >= 3 && (++stuckAlt & 1) == 1 && scrollByAction()) {      // 1 fois sur 2 : action d'accessibilite sans geste
            gestureFails = 0;
            log("Défilement renforcé niveau 3 : action d'accessibilité");
            return true;
        }
        if (gestureRefuseStreak >= 2 && (++fallbackSwipes % 15) != 0) {      // gestes inutilisables : defilement par action d'accessibilite
            if (scrollByAction()) {
                gestureFails = 0;
                log("Défilement par action d'accessibilité (les gestes sont refusés sur ce téléphone)");
                return true;
            }
        }
        int[] sc = screen();
        float w = sc[0];
        float h = sc[1];
        float r = rnd.nextFloat() * 0.10f;
        float yr = rnd.nextFloat() * 0.06f;
        // depart du balayage : jamais sur un avatar / bouton (sinon le profil s'ouvre au lieu de defiler)
        // Max eclair : depart fixe au milieu de la video (pas de lecture de l'arbre) ; sinon on evite avatars / boutons
        float altX = TextRules.swipeAltX(lvl);            // v1.10.11 : defilement renforce = on change de zone de depart a chaque niveau
        float[] st = fastSwipe
                ? new float[]{w * (0.50f + r), h * TextRules.swipeStartY(yr / 0.06f)}
                : altX > 0f
                ? safeStart(new float[]{altX + r * 0.3f, 0.50f, 0.62f, 0.42f, 0.32f, 0.72f},
                        new float[]{TextRules.swipeStartY(yr / 0.06f), 0.80f, 0.76f, 0.72f})
                : safeStart(new float[]{0.72f + r, 0.62f, 0.52f, 0.42f, 0.32f, 0.82f},
                        new float[]{TextRules.swipeStartY(yr / 0.06f), 0.80f, 0.76f, 0.72f});
        float x0 = st[0];
        float x1 = x0 + w * (rnd.nextFloat() * 0.06f - 0.03f);
        float y0 = st[1];
        float y1 = h * TextRules.swipeEndY(lvl, rnd.nextFloat());
        Path p = new Path();
        p.moveTo(x0, y0);
        p.lineTo(x1, y1);
        int normalMs = TextRules.swipeBaseMs(ultraOn(), prefs.fastMode(), rnd.nextInt(1000));      // v1.10.11 : un peu plus long avec la distance
        int ms = TextRules.swipeMs(lvl, normalMs, rnd.nextInt(100));
        if (lvl > 0) log("Défilement renforcé niveau " + lvl + " (" + ms + " ms)");
        return gesture(p, ms);
    }

    private boolean gesture(Path p, long durationMs) {
        GestureDescription.Builder b = new GestureDescription.Builder();
        b.addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(1L, durationMs)));
        return dispatch(b.build());
    }

    private boolean dispatch(GestureDescription desc) {
        gestureBusy = true;
        gestureStartedAt = SystemClock.uptimeMillis();
        lastActAt = gestureStartedAt;
        stallResets = 0;
        boolean accepted;
        try {
            accepted = dispatchGesture(desc, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) {
                    gestureBusy = false;
                    gestureFails = 0;
                    gestureRefuseStreak = 0;
                }
                @Override public void onCancelled(GestureDescription d) {
                    gestureBusy = false;
                    gestureFails++;
                    gestureRefuseStreak++;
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
            gestureRefuseStreak++;
            if (gestureRefuseStreak <= 3) {
                log("Geste refusé par le système (" + gestureRefuseStreak + ") : " + Build.MANUFACTURER + " " + Build.MODEL
                        + " Android " + Build.VERSION.RELEASE + ". Les actions d'accessibilité prennent le relais si ça continue.");
            }
        }
        return accepted;
    }

    @SuppressWarnings("deprecation")
    private int[] screen() {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Rect b = wm.getMaximumWindowMetrics().getBounds();
                if (b.width() > 0 && b.height() > 0) return new int[]{b.width(), b.height()};
            } catch (Throwable ignored) { }
        }
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    // =====================================================================
    //  Bouton flottant "stop" (garde aussi l'ecran allume pendant la tache)
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------
    //  HUD : UNE seule carte compacte (titre, statistiques, mini-graphique, action, 3 boutons vectoriels)
    // ------------------------------------------------------------------

    /**
     * v1.10.11 : texte « argile 3D » : ombre portee + contour sombre epais (le volume gonfle) + remplissage en degrade clair -> couleur
     * + reflet brillant sur le haut des lettres. Meme taille de texte et meme mesure qu'un TextView ordinaire (le HUD ne grandit pas).
     */
    private static final class ClayText extends TextView {
        private final int light, base, dark;
        private final float stroke, dy;
        private LinearGradient grad;
        private int gradH = -1;

        ClayText(Context c, int light, int base, int dark, float strokePx, float dyPx) {
            super(c);
            this.light = light;
            this.base = base;
            this.dark = dark;
            this.stroke = strokePx;
            this.dy = dyPx;
        }

        @Override protected void onDraw(Canvas c) {
            android.text.Layout lay = getLayout();
            if (lay == null || getText().length() == 0) {
                super.onDraw(c);
                return;
            }
            Paint p = getPaint();
            Shader keepShader = p.getShader();                     // ex. reflet dore anime du titre
            Paint.Style keepStyle = p.getStyle();
            float keepW = p.getStrokeWidth();
            int keepColor = p.getColor();
            c.save();
            c.translate(getCompoundPaddingLeft() + getScrollX(), getExtendedPaddingTop());
            try {
                p.setShader(null);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setStyle(Paint.Style.FILL_AND_STROKE);
                p.setStrokeWidth(stroke);
                p.setColor(0xFF000000);                               // 1) ombre portee NETTE (noir plein, pas floue)
                c.translate(0f, dy);
                lay.draw(c);
                c.translate(0f, -dy);
                p.setColor(dark);                                       // 2) contour sombre : le volume
                lay.draw(c);
                p.setStyle(Paint.Style.FILL);                           // 3) remplissage
                p.setStrokeWidth(keepW);
                int h = Math.max(1, lay.getHeight());
                if (keepShader != null) {
                    p.setShader(keepShader);
                } else {
                    if (grad == null || gradH != h) {
                        grad = new LinearGradient(0f, 0f, 0f, h, new int[]{light, base}, null, Shader.TileMode.CLAMP);
                        gradH = h;
                    }
                    p.setShader(grad);
                }
                p.setColor(base);
                lay.draw(c);
                p.setShader(null);                                      // 4) reflet brillant sur le haut des lettres
                p.setColor(0x4DFFFFFF);
                c.save();
                c.clipRect(0f, 0f, lay.getWidth(), h * 0.38f);
                lay.draw(c);
                c.restore();
            } finally {
                p.setShader(keepShader);
                p.setStyle(keepStyle);
                p.setStrokeWidth(keepW);
                p.setColor(keepColor);
                c.restore();
            }
        }
    }

    /** Mini-graphique : videos traitees (vert) et j'aime (rose) par tranche de 5 s sur la derniere minute (barres arrondies, en relief). */
    private static final class HudBars extends View {
        private final Paint pv = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pl = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] vids = new int[12];
        private final int[] likes = new int[12];

        HudBars(Context c) {
            super(c);
            pv.setColor(0xCC34D77A);
            pl.setColor(0xFFFF5C9C);
            pg.setColor(0x66FFFFFF);
        }

        void set(int[] v, int[] l) {
            System.arraycopy(v, 0, vids, 0, 12);
            System.arraycopy(l, 0, likes, 0, 12);
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;
            int max = 1;
            for (int i = 0; i < 12; i++) max = Math.max(max, vids[i]);
            float slot = w / 12f;
            float bw = slot * 0.62f;
            float rad = bw / 2f;
            for (int i = 0; i < 12; i++) {
                float x = i * slot + (slot - bw) / 2f;
                float hv = h * (vids[i] / (float) max);
                float hl = h * (Math.min(likes[i], vids[i]) / (float) max);
                if (vids[i] > 0) {
                    float top = h - Math.max(hv, 3f);
                    c.drawRoundRect(x, top, x + bw, h, rad, rad, pv);
                    c.drawRoundRect(x + bw * 0.18f, top + 0.5f, x + bw * 0.5f, top + Math.min(3f, h - top), 1f, 1f, pg);
                }
                if (likes[i] > 0) {
                    float top = h - Math.max(hl, 3f);
                    c.drawRoundRect(x, top, x + bw, h, rad, rad, pl);
                    c.drawRoundRect(x + bw * 0.18f, top + 0.5f, x + bw * 0.5f, top + Math.min(3f, h - top), 1f, 1f, pg);
                }
            }
        }
    }

    /** Fond de la carte : argile 3D (ombre portee, corps en degrade, cadre dore qui pulse, reflet en haut, ombre interieure en bas). */
    private Drawable clayCardBg() {
        int r = dp(16);
        GradientDrawable shadow = new GradientDrawable();
        shadow.setCornerRadius(r);
        shadow.setColor(0x99000000);
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF202020, 0xFF0B0B0B, 0xFF000000});             // fond NOIR
        body.setCornerRadius(r);
        body.setStroke(dp(2), 0xFFFFD34D);
        hudCardBg = body;                                    // le cadre dore pulse (startHudShimmer)
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x48FFFFFF, 0x00FFFFFF, 0x00000000, 0x55000000});
        gloss.setCornerRadius(r - dp(2));
        LayerDrawable ld = new LayerDrawable(new Drawable[]{shadow, body, gloss});
        ld.setLayerInset(0, 0, dp(3), 0, 0);               // ombre : decalee vers le bas
        ld.setLayerInset(1, 0, 0, 0, dp(3));               // corps : remonte, la taille de la carte ne change pas
        ld.setLayerInset(2, dp(2), dp(2), dp(2), dp(5));
        return ld;
    }

    /** Bille d'argile : ombre portee, degrade radial clair -> couleur -> fonce, liseré et reflet. */
    private Drawable clayBall(int color, int sizePx) {
        GradientDrawable sh = new GradientDrawable();
        sh.setShape(GradientDrawable.OVAL);
        sh.setColor(0x99000000);
        GradientDrawable ball = new GradientDrawable();
        ball.setShape(GradientDrawable.OVAL);
        ball.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        ball.setGradientRadius(sizePx * 0.80f);
        ball.setGradientCenter(0.35f, 0.30f);
        ball.setColors(new int[]{blendColor(color, 0xFFFFFFFF, 0.55f), color, blendColor(color, 0xFF000000, 0.55f)});
        ball.setStroke(dp(1), blendColor(color, 0xFFFFFFFF, 0.25f));
        GradientDrawable gl = new GradientDrawable();
        gl.setShape(GradientDrawable.OVAL);
        gl.setColor(0x66FFFFFF);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{sh, ball, gl});
        ld.setLayerInset(0, dp(1), dp(2), dp(1), 0);
        ld.setLayerInset(1, dp(1), 0, dp(1), dp(2));
        int gx = Math.round(sizePx * 0.24f);
        ld.setLayerInset(2, gx, Math.round(sizePx * 0.10f), Math.round(sizePx * 0.46f), Math.round(sizePx * 0.62f));
        return ld;
    }

    private static int blendColor(int a, int b, float k) {
        int r = Math.round(((a >> 16) & 255) * (1f - k) + ((b >> 16) & 255) * k);
        int g = Math.round(((a >> 8) & 255) * (1f - k) + ((b >> 8) & 255) * k);
        int bl = Math.round((a & 255) * (1f - k) + (b & 255) * k);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Or qui brille : le titre est balaye par un reflet dore et le cadre pulse (≈ 11 images/s, tres leger). */
    private void startHudShimmer(final int cardW) {
        try {
            if (hudTitle == null) return;
            hudShader = new LinearGradient(0, 0, Math.max(1, cardW) * 0.7f, 0,
                    new int[]{0xFFE6A800, 0xFFFFD21F, 0xFFFFFFB0, 0xFFFFD21F, 0xFFE6A800}, null, Shader.TileMode.MIRROR);
            hudMat = new Matrix();
            hudTitle.getPaint().setShader(hudShader);
            hudShimmerRun = new Runnable() {
                @Override public void run() {
                    if (hudTitle == null || hudShader == null) return;
                    hudPhase = (hudPhase + 0.04f) % 1f;
                    hudMat.setTranslate(hudPhase * Math.max(1, cardW) * 1.4f, 0);
                    hudShader.setLocalMatrix(hudMat);
                    hudTitle.invalidate();
                    float k = (float) (0.5 + 0.5 * Math.sin(hudPhase * 2 * Math.PI));
                    if (hudCardBg != null) hudCardBg.setStroke(dp(2), blendColor(0xFFB8860B, 0xFFFFE066, k));
                    handler.postDelayed(this, 90);
                }
            };
            handler.post(hudShimmerRun);
        } catch (Throwable ignored) { }
    }

    private void hudNoteVideo() { hudVid[hudVidN++ & 255] = SystemClock.uptimeMillis(); }

    private void hudNoteLike() { hudLike[hudLikeN++ & 255] = SystemClock.uptimeMillis(); }

    private static int hudCount(long[] ring, int n, long now, long windowMs) {
        int c = 0;
        int m = Math.min(n, 256);
        for (int i = 1; i <= m; i++) {
            if (now - ring[(n - i) & 255] > windowMs) break;
            c++;
        }
        return c;
    }

    private static void hudBuckets(long[] ring, int n, long now, int[] out) {
        java.util.Arrays.fill(out, 0);
        int m = Math.min(n, 256);
        for (int i = 1; i <= m; i++) {
            long age = now - ring[(n - i) & 255];
            if (age >= 60000L) break;
            int bk = 11 - (int) (age / 5000L);
            if (bk >= 0 && bk < 12) out[bk]++;
        }
    }

    private ImageView hudIcon(int res, int tint, int stroke, int sizePx) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setPadding(dp(6), dp(6), dp(6), dp(6));
        iv.setBackground(clayBall(stroke, sizePx));              // v1.10.11 : bille d'argile 3D (la taille ne change pas)
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizePx, sizePx);
        lp.leftMargin = dp(1);
        lp.rightMargin = dp(1);
        iv.setLayoutParams(lp);
        return iv;
    }

    /** Ligne du HUD en lettres d'argile 3D (clair = haut des lettres, base = couleur, sombre = contour). */
    private TextView hudLine(int sp, int light, int base, int dark, boolean bold) {
        ClayText tv = new ClayText(this, light, base, dark, dp(1) * (bold ? 2.0f : 1.8f), dp(1));   // bordure noire epaisse
        tv.setTextSize(sp);
        tv.setTextColor(base);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        if (bold) tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(dp(1), 0, dp(1), 0);                      // la bordure noire ne doit jamais etre coupee ni sortir de la carte
        return tv;
    }

    private void showOverlay() {
        if (overlay != null) return;
        try {
            final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            final boolean hud = prefs != null && prefs.hud();
            final int[] sc = screen();
            final View target;
            final WindowManager.LayoutParams lp;
            View dragHandle;
            if (hud) {
                // Carte a gauche : largeur <= 29 % de l'ecran, donc hors de la zone de defilement (>= 32 %) et du coeur (a droite).
                final int cardW = Math.min(dp(108), Math.round(sc[0] * 0.29f));
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(dp(5), dp(4), dp(5), dp(7));         // +3 dp en bas (ombre de l'argile) compenses plus bas : meme taille
                card.setBackground(clayCardBg());

                hudTitle = hudLine(11, 0xFFFFE680, 0xFFFFC800, 0xFF000000, true);          // doré
                hudStats = hudLine(10, 0xFFFF9CC8, 0xFFFF2E93, 0xFF000000, false);         // rose vif
                hudRate = hudLine(10, 0xFF9BE3FF, 0xFF2EC4FF, 0xFF000000, false);          // bleu vif
                hudBars = new HudBars(this);
                GradientDrawable well = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0x88000000, 0x33000000});         // creux : les barres sont « enfoncees » dans l'argile
                well.setCornerRadius(dp(6));
                well.setStroke(1, 0x33FFFFFF);
                hudBars.setBackground(well);
                ClayText act = new ClayText(this, 0xFFFFFFFF, 0xFFDCE6FF, 0xFF000000, dp(1) * 1.5f, dp(1));
                act.setTextSize(9);
                act.setTextColor(0xFFDCE6FF);
                act.setPadding(dp(1), 0, dp(1), 0);
                hudAction = act;
                hudAction.setMaxLines(2);
                hudAction.setEllipsize(android.text.TextUtils.TruncateAt.END);
                card.addView(hudTitle);
                card.addView(hudStats);
                card.addView(hudRate);
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20));
                bl.topMargin = dp(3);
                bl.bottomMargin = dp(1);
                card.addView(hudBars, bl);
                card.addView(hudAction);

                int btn = Math.max(dp(24), (cardW - dp(10) - dp(6)) / 3);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER);
                hudPauseBtn = hudIcon(R.drawable.ic_hud_pause, 0xFFFFFFFF, 0xFF22C55E, btn);     // bille verte
                hudPauseBtn.setContentDescription(Lang.t("Pause / reprise", "Pause / resume"));
                hudPauseBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { togglePause(); }
                });
                hudSpeedBtn = new TextView(this);
                hudSpeedBtn.setTextSize(8);
                hudSpeedBtn.setTypeface(null, android.graphics.Typeface.BOLD);
                hudSpeedBtn.setTextColor(0xFFFFFFFF);
                hudSpeedBtn.setShadowLayer(dp(1), 0f, dp(1), 0xCC000000);      // lettres en relief
                hudSpeedBtn.setGravity(Gravity.CENTER);
                hudSpeedBtn.setPadding(0, dp(2), 0, 0);
                hudSpeedBtn.setContentDescription(Lang.t("Vitesse Ultra (Max / Rapide / Sûr / désactivé)", "Ultra speed (Max / Fast / Safe / off)"));
                hudSpeedBtn.setBackground(clayBall(0xFF3B82F6, btn));            // bille bleue
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(btn, btn);
                slp.leftMargin = dp(1);
                slp.rightMargin = dp(1);
                hudSpeedBtn.setLayoutParams(slp);
                hudSpeedBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { cycleUltraSpeed(); }
                });
                ImageView menuBtn = hudIcon(R.drawable.ic_hud_stop, 0xFFFFFFFF, 0xFFEC4899, btn);   // bille rose
                menuBtn.setContentDescription(Lang.t("Menu AfreeBot (modes, arrêt)", "AfreeBot menu (modes, stop)"));
                menuBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { toggleMenu(); }
                });
                row.addView(hudPauseBtn);
                row.addView(menuBtn);
                card.addView(row);

                target = card;
                dragHandle = card;
                lp = new WindowManager.LayoutParams(
                        cardW, WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                        PixelFormat.TRANSLUCENT);
                lp.x = dp(3);
                lp.y = Math.round(sc[1] * 0.30f);
            } else {
                TextView tv = new TextView(this);
                tv.setText("■");
                tv.setTextColor(0xFFFF4D8D);
                tv.setShadowLayer(dp(6), 0, 0, 0xFFFF2BD6);
                tv.setTextSize(18);
                tv.setGravity(Gravity.CENTER);
                tv.setContentDescription(Lang.t("Arrêter AfreeBot", "Stop AfreeBot"));
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(0xE60B1220);
                bg.setStroke(dp(2), 0xFFFF2BD6);
                tv.setBackground(bg);
                target = tv;
                dragHandle = tv;
                lp = new WindowManager.LayoutParams(
                        dp(48), dp(48),
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                        PixelFormat.TRANSLUCENT);
                lp.x = dp(6);
                lp.y = Math.round(sc[1] * 0.62f);
            }
            lp.gravity = Gravity.TOP | Gravity.START;

            final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
            final boolean tapOpensMenu = !hud;
            dragHandle.setOnTouchListener(new View.OnTouchListener() {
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
                                try { wm.updateViewLayout(target, lp); } catch (Throwable ignored) { }
                            }
                            return true;
                        }
                        case MotionEvent.ACTION_UP:
                            if (!moved && tapOpensMenu) {
                                handler.post(new Runnable() {
                                    @Override public void run() { toggleMenu(); }
                                });
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
            wm.addView(target, lp);
            if (hud) startHudShimmer(lp.width);
            overlay = target;
            overlayLp = lp;
            overlayHidden = false;
            if (hud) hudRefresh(true);
        } catch (Throwable t) {
            overlay = null;
            hudTitle = null;
            log("Bouton flottant indisponible : " + t.getMessage());
        }
    }

    private String hudSpeedLabel() {
        if (!prefs.ultra()) return "OFF";
        int sp = prefs.ultraSpeed();
        return sp == 0 ? "MAX" : sp == 1 ? "RAP" : "SÛR";
    }

    private static String oneDecimal(double v) {
        String r = String.format(Locale.US, "%.1f", v);
        return Lang.en ? r : r.replace('.', ',');
    }

    /** Met a jour le HUD (au plus ~6 fois par seconde). */
    private void hudRefresh(boolean force) {
        if (hudTitle == null || prefs == null) return;
        long now = SystemClock.uptimeMillis();
        if (!force && now - hudAt < 160) return;
        hudAt = now;
        try {
            String m;
            if (paused) m = Lang.t("PAUSE", "PAUSED");
            else if (mode != Prefs.MODE_SHORTS) m = modeName(mode);
            else m = "PRO";
            hudTitle.setText(m);
            long sessionMs = Math.max(5000L, Math.min(60000L, SystemClock.elapsedRealtime() - sessionStartMs));
            int perMin = Math.round(hudCount(hudLike, hudLikeN, now, 60000L) * 60000f / sessionMs);
            hudStats.setText("❤ " + sessionLikes + " · " + perMin + "/min");
            String spv = "–";
            int cnt = Math.min(hudVidN, 11);
            if (cnt >= 3) {
                long newest = hudVid[(hudVidN - 1) & 255];
                long oldest = hudVid[(hudVidN - cnt) & 255];
                if (now - newest < 20000L) spv = oneDecimal((newest - oldest) / 1000.0 / (cnt - 1));
            }
            hudRate.setText(spv + " s/vid" + (sessionUltraLiked > 0 ? " · " + Lang.t("déjà ", "had ") + sessionUltraLiked : ""));
            String st = status == null ? "" : status;
            if (st.length() > 44) st = st.substring(0, 43) + "…";
            hudAction.setText(st);
            int[] v = new int[12];
            int[] l = new int[12];
            hudBuckets(hudVid, hudVidN, now, v);
            hudBuckets(hudLike, hudLikeN, now, l);
            hudBars.set(v, l);
            if (hudPauseBtn != null) hudPauseBtn.setImageResource(paused ? R.drawable.ic_hud_play : R.drawable.ic_hud_pause);
            if (hudSpeedBtn != null) {
                hudSpeedBtn.setText(hudSpeedLabel());
                android.graphics.drawable.Drawable d = getDrawable(R.drawable.ic_hud_bolt);
                if (d != null) {
                    d = d.mutate();
                    d.setBounds(0, 0, dp(11), dp(11));
                    d.setTint(prefs.ultra() ? 0xFFFFE066 : 0xFFC7D2E8);
                    hudSpeedBtn.setCompoundDrawables(null, d, null, null);
                }
            }
        } catch (Throwable ignored) { }
    }

    private void togglePause() {
        paused = !paused;
        long t = SystemClock.uptimeMillis();
        lastActAt = t;
        idleOkUntil = t + 5000L;
        log(paused ? "Pause (HUD)" : "Reprise (HUD)");
        if (!paused) {
            planned = false;                 // on relit l'ecran avant d'agir
            tasksMask = 0;
            ultraKey = 0L;
            ultraSame = 0;
            probeState = 0;
            probeToken++;
            blindWasActive = false;
            ultraVerify = 0;
            ultraConfirm = 0;
            setStatus(Lang.t("Reprise…", "Resuming…"));
        }
        hudRefresh(true);
    }

    /** Max -> Rapide -> Sur -> desactive (ancien mode) -> Max. Le choix est enregistre tout de suite. */
    private void cycleUltraSpeed() {
        if (!prefs.ultra()) {
            prefs.setUltra(true);
            prefs.setUltraSpeed(0);
        } else if (prefs.ultraSpeed() < 2) {
            prefs.setUltraSpeed(prefs.ultraSpeed() + 1);
        } else {
            prefs.setUltra(false);
        }
        ultraKey = 0L;
        ultraSame = 0;
        ultraVerify = 0;
        ultraConfirm = 0;
        probeState = 0;
        probeToken++;
        log("Vitesse (HUD) : " + hudSpeedLabel());
        hudRefresh(true);
    }

    private void toggleMenu() {
        if (menuView != null) hideMenu(); else showMenu();
    }

    private TextView menuItem(String label, boolean current, int color, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText((current ? "\u2713  " : "     ") + label);
        tv.setTextColor(color);
        tv.setTextSize(16);
        tv.setPadding(dp(16), dp(11), dp(20), dp(11));
        tv.setOnClickListener(l);
        return tv;
    }

    /** Menu du bouton flottant : Cacher, Courte (Shorts), Video, Chaine, Arret. */
    private void showMenu() {
        if (overlay == null || menuView != null) return;
        try {
            final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(0xF20B1220);
            bg.setStroke(dp(2), 0xFFFF2BD6);
            box.setBackground(bg);
            box.setPadding(0, dp(6), 0, dp(6));
            final int white = 0xFFFFFFFF;
            box.addView(menuItem(Lang.t("Cacher ce bouton", "Hide this button"), false, 0xFFB8C4E0, new View.OnClickListener() {
                @Override public void onClick(View v) { hideMenu(); hideButtonOnly(); }
            }));
            box.addView(menuItem(modeName(Prefs.MODE_SHORTS), mode == Prefs.MODE_SHORTS, white, modeClick(Prefs.MODE_SHORTS)));
            box.addView(menuItem(modeName(Prefs.MODE_VIDEO), mode == Prefs.MODE_VIDEO, white, modeClick(Prefs.MODE_VIDEO)));
            box.addView(menuItem(modeName(Prefs.MODE_CHANNEL), mode == Prefs.MODE_CHANNEL, white, modeClick(Prefs.MODE_CHANNEL)));
            box.addView(menuItem(Lang.t("Arrêt", "Stop"), false, 0xFFFF4D8D, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    hideMenu();
                    stopInternal(Lang.t("arrêt manuel (bouton flottant)", "manual stop (floating button)"));
                }
            }));
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            int[] sc = screen();
            lp.x = (overlayLp != null ? overlayLp.x : 0) + (overlay != null && overlay.getWidth() > 0 ? overlay.getWidth() + dp(6) : dp(56));
            lp.y = Math.max(dp(40), Math.min(sc[1] - dp(300), (overlayLp != null ? overlayLp.y : 0) - dp(60)));
            wm.addView(box, lp);
            menuView = box;
            handler.removeCallbacks(menuTimeout);
            handler.postDelayed(menuTimeout, 9000);
        } catch (Throwable t) {
            menuView = null;
            log("Menu indisponible : " + t.getMessage());
        }
    }

    private View.OnClickListener modeClick(final int m) {
        return new View.OnClickListener() {
            @Override public void onClick(View v) {
                hideMenu();
                if (m != mode) applyModeInternal(m);
            }
        };
    }

    private void hideMenu() {
        if (handler != null) handler.removeCallbacks(menuTimeout);
        View m = menuView;
        menuView = null;
        if (m == null) return;
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            wm.removeViewImmediate(m);
        } catch (Throwable ignored) { }
    }

    /** « Cacher » : le bouton devient invisible et laisse passer les touches (l'ecran reste allume) ; il reparait au prochain demarrage. */
    private void hideButtonOnly() {
        View o = overlay;
        if (o == null || overlayLp == null) return;
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            o.setAlpha(0f);
            overlayLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            wm.updateViewLayout(o, overlayLp);
            overlayHidden = true;
            log("Bouton flottant caché (il reparaît au prochain démarrage)");
        } catch (Throwable ignored) { }
    }

    private void hideOverlay() {
        if (hudShimmerRun != null) handler.removeCallbacks(hudShimmerRun);
        hudShimmerRun = null;
        hudShader = null;
        hudCardBg = null;
        View o = overlay;
        overlay = null;
        overlayLp = null;
        hudTitle = null;
        hudStats = null;
        hudRate = null;
        hudAction = null;
        hudBars = null;
        hudPauseBtn = null;
        hudSpeedBtn = null;
        paused = false;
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
                        Toast.makeText(getApplicationContext(), Lang.t("Position enregistrée : ", "Position saved: ")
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
        sb.append("taches: j'aime=").append(prefs.taskLike()).append(" suivre=").append(prefs.taskFollow())
                .append(" commentaires=").append(prefs.taskComment()).append(" aleatoire=").append(prefs.taskRandom())
                .append(" ; seuil coeur=").append(pct(likedThreshold())).append('\n');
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
                Lang.en ? "Dump copied (" + text.length() + " chars). Paste or share it."
                        : "Dump copié (" + text.length() + " car.). Collez-le ou partagez-le.",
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
