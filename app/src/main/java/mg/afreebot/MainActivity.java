package mg.afreebot;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    // Police "gamer" : condensee, grasse, lettres espacees (polices systeme : rien a embarquer)
    private static final Typeface GX = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private static final Typeface GX_BOLD = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    private Prefs prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextView tvAccess;
    private TextView tvApp;
    private TextView tvStatus;
    private TextView tvCounters;
    private TextView tvLog;
    private TextView tvStatLikes;
    private TextView tvStatSwipes;
    private TextView tvStatTime;
    private TextView capLikes;
    private TextView capSwipes;
    private TextView capTime;
    private LinearLayout logCard;
    private GxViews.PowerButton power;
    private TextView tvPowerHint;
    private TextView tvAccessHome;
    private View licenseCardView;
    private View settingsPanel;
    private GxViews.GearButton fab;
    private CheckBox cbCoord;
    private CheckBox cbFast;
    private CheckBox cbDedupe;
    private CheckBox cbTurbo;
    private CheckBox cbUltra;
    private CheckBox cbUltraCheck;
    private CheckBox cbUltraLook;
    private CheckBox cbUltraBlind;
    private CheckBox cbHud;
    private TextView tvReliab;
    private TextView tvRules;
    private boolean syncingUi;
    private RadioGroup rgUltraSpeed;
    private final RadioButton[] rbUltra = new RadioButton[3];
    private CheckBox cbTaskLike;
    private CheckBox cbTaskFollow;
    private CheckBox cbTaskComment;
    private CheckBox cbTaskRandom;
    private CheckBox cbTaskShuffle;
    private EditText etComments;
    private ImageView logo;
    private LicenseManager license;
    private TextView tvLicStatus;
    private TextView tvLicInfo;
    private TextView tvDevice;
    private EditText etToken;
    private ScrollView scroll;
    // Contact de l'administrateur : WhatsApp par numero (sans le "+"), Telegram par nom d'utilisateur
    private static final String CONTACT_NUMBER = "261322064574";
    // Telegram : le nom d'utilisateur est plus fiable que le numero (qui depend de la confidentialite du compte)
    private static final String TELEGRAM_USER = "afreebotelegram";
    /** Rouvrir le panneau Parametres apres le rechargement de l'ecran (changement de langue). */
    private static boolean reopenSettings = false;
    private int toggleState = -1;     // -1 = pas encore stylise, 0 = inactif, 1 = en cours
    private int pillColor = 0;
    private final Map<String, EditText> fields = new LinkedHashMap<>();

    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            refresh();
            ui.postDelayed(this, 1000);
        }
    };

    // =====================================================================
    //  Cycle de vie
    // =====================================================================

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        prefs = new Prefs(this);
        light = prefs.lightTheme();                              // v1.10.12 : theme clair par defaut
        setTheme(light ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        Lang.load(this);
        license = new LicenseManager(this);
        setContentView(buildUi());
        autoDetectApp();
        if (reopenSettings) {
            reopenSettings = false;
            openSettings();
        }
        refresh();
    }

    private static String t(String fr, String en) {
        return Lang.t(fr, en);
    }

    /** Vitesse et verification de video : actives seulement quand « Mode ULTRA » est coche (sinon grises = ancien mode). */
    private void applyUltraEnabled() {
        boolean on = cbUltra != null && cbUltra.isChecked();
        float a = on ? 1f : 0.45f;
        if (rgUltraSpeed != null) {
            rgUltraSpeed.setAlpha(a);
            for (int i = 0; i < 3; i++) if (rbUltra[i] != null) rbUltra[i].setEnabled(on);
        }
        if (cbUltraCheck != null) {
            cbUltraCheck.setEnabled(on);
            cbUltraCheck.setAlpha(a);
        }
        if (cbUltraBlind != null) {
            cbUltraBlind.setEnabled(on);
            cbUltraBlind.setAlpha(a);
        }
        if (cbUltraLook != null) {
            cbUltraLook.setEnabled(on);
            cbUltraLook.setAlpha(a);
        }
    }

    /** Le HUD du bot peut changer la vitesse / desactiver Ultra : on relit les reglages en revenant dans l'application. */
    private void syncUltraUi() {
        if (cbUltra == null) return;
        syncingUi = true;
        try {
            cbUltra.setChecked(prefs.ultra());
            cbUltraCheck.setChecked(prefs.ultraCheck());
            cbUltraLook.setChecked(prefs.ultraLook());
            cbUltraBlind.setChecked(prefs.ultraBlind());
            cbHud.setChecked(prefs.hud());
            rbUltra[prefs.ultraSpeed()].setChecked(true);
        } finally {
            syncingUi = false;
        }
        applyUltraEnabled();
    }

    @Override
    protected void onResume() {
        super.onResume();
        syncUltraUi();
        refresh();
        maybeShowRestrictedHelp();
        if (AfreeBotService.selfTestPending) {
            AfreeBotService.selfTestPending = false;
            showSelfTestDialog();
        }
        ui.removeCallbacks(refresher);
        ui.postDelayed(refresher, 1000);
        try { UpdateManager.check(this, false, updChanged); } catch (Throwable ignored) { }
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
    }

    // =====================================================================
    //  Construction de l'interface (sans XML : moins d'erreurs possibles)
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private boolean light = true;

    private int c(int colorRes) {
        return getColor(light ? lightRes(colorRes) : colorRes);
    }

    /** Palette du theme clair : fond creme, panneaux (card) ORANGE, accents fonces lisibles sur l'orange. */
    private static int lightRes(int r) {
        if (r == R.color.bg) return R.color.l_bg;
        if (r == R.color.card) return R.color.l_card;
        if (r == R.color.field) return R.color.l_field;
        if (r == R.color.border) return R.color.l_border;
        if (r == R.color.text) return R.color.l_text;
        if (r == R.color.muted) return R.color.l_muted;
        if (r == R.color.ink) return R.color.l_ink;
        if (r == R.color.green) return R.color.l_green;
        if (r == R.color.red) return R.color.l_red;
        if (r == R.color.blue) return R.color.l_blue;
        if (r == R.color.amber) return R.color.l_amber;
        if (r == R.color.cyan) return R.color.l_cyan;
        if (r == R.color.pink) return R.color.l_pink;
        if (r == R.color.violet) return R.color.l_violet;
        return r;
    }

    private View buildUi() {
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(c(R.color.bg));
        frame.addView(buildHome(), new FrameLayout.LayoutParams(MATCH, MATCH));
        settingsPanel = buildSettingsPanel();
        settingsPanel.setVisibility(View.GONE);
        frame.addView(settingsPanel, new FrameLayout.LayoutParams(MATCH, MATCH));
        fab = new GxViews.GearButton(this);
        fab.setFlat(light);
        fab.setContentDescription(t("Paramètres", "Settings"));
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSettings(); }
        });
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.START);
        fp.leftMargin = dp(18);
        fp.bottomMargin = dp(22);
        frame.addView(fab, fp);
        return frame;
    }

    private void openSettings() {
        settingsPanel.setVisibility(View.VISIBLE);
        fab.setVisibility(View.GONE);
        refresh();
    }

    private void closeSettings() {
        if (!saveSettings()) toast(t("Valeurs invalides : réglages non enregistrés", "Invalid values: settings not saved"));
        settingsPanel.setVisibility(View.GONE);
        fab.setVisibility(View.VISIBLE);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (settingsPanel != null && settingsPanel.getVisibility() == View.VISIBLE) {
            closeSettings();
            return;
        }
        super.onBackPressed();
    }

    /** Ecran d'accueil : robot, gros bouton power, statistiques et licence (jeton). */
    private View buildHome() {
        ScrollView sv = new ScrollView(this);
        scroll = sv;
        sv.setBackgroundColor(c(R.color.bg));
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(110));
        root.setClipChildren(false);
        sv.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));

        root.addView(buildHeader());

        // ---- Gros bouton power ----
        power = new GxViews.PowerButton(this);
        power.setFlat(light);
        power.setContentDescription(t("Activer ou désactiver la tâche", "Turn the task on or off"));
        power.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onToggle(); }
        });
        LinearLayout.LayoutParams pw = new LinearLayout.LayoutParams(dp(light ? 170 : 220), dp(light ? 170 : 220));
        pw.gravity = Gravity.CENTER_HORIZONTAL;
        pw.topMargin = dp(4);
        root.addView(power, pw);

        tvPowerHint = text("", 13, R.color.muted, true);
        tvPowerHint.setGravity(Gravity.CENTER);
        tvPowerHint.setLetterSpacing(0.12f);
        tvPowerHint.setPadding(0, dp(4), 0, dp(10));
        root.addView(tvPowerHint, new LinearLayout.LayoutParams(MATCH, WRAP));

        tvStatus = text("", 14, R.color.amber, true);
        tvStatus.setGravity(Gravity.CENTER);
        tvStatus.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(MATCH, WRAP);
        stp.bottomMargin = dp(10);
        root.addView(tvStatus, stp);

        tvAccessHome = text("", 12, R.color.muted, true);
        tvAccessHome.setGravity(Gravity.CENTER);
        tvAccessHome.setPadding(0, dp(2), 0, dp(12));
        tvAccessHome.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showAccessibilityDialog(); }
        });
        root.addView(tvAccessHome, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] refs = new TextView[2];
        LinearLayout t1 = statTile(R.color.pink, t("j'aime", "likes"), refs);
        tvStatLikes = refs[0];
        capLikes = refs[1];
        LinearLayout t2 = statTile(R.color.cyan, t("vidéos", "videos"), refs);
        tvStatSwipes = refs[0];
        capSwipes = refs[1];
        LinearLayout t3 = statTile(R.color.violet, t("durée", "time"), refs);
        tvStatTime = refs[0];
        capTime = refs[1];
        LinearLayout.LayoutParams tl1 = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tl1.rightMargin = dp(8);
        LinearLayout.LayoutParams tl2 = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tl2.rightMargin = dp(8);
        LinearLayout.LayoutParams tl3 = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tiles.addView(t1, tl1);
        tiles.addView(t2, tl2);
        tiles.addView(t3, tl3);
        root.addView(tiles, new LinearLayout.LayoutParams(MATCH, WRAP));

        tvCounters = text("", 12, R.color.muted, false);
        tvCounters.setGravity(Gravity.CENTER);
        tvCounters.setPadding(0, dp(10), 0, dp(14));
        root.addView(tvCounters);
        root.addView(ghostButton(t("Remettre les compteurs à zéro", "Reset the counters to zero"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this)
                        .setMessage(t("Remettre à zéro les compteurs cumulés (j'aime, vidéos, commentaires, suivis) ? "
                                + "La mémoire des vidéos déjà traitées n'est pas touchée.",
                                "Reset the cumulative counters (likes, videos, comments, follows) to zero? "
                                + "The memory of already processed videos is not touched."))
                        .setPositiveButton(t("Remettre à zéro", "Reset"), new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                prefs.resetTotals();
                                refresh();
                            }
                        })
                        .setNegativeButton(t("Annuler", "Cancel"), null)
                        .show();
            }
        }));

        licenseCardView = buildLicenseCard();
        root.addView(licenseCardView);
        return sv;
    }

    /** Panneau des parametres (ouvert par le bouton flottant en bas a gauche). */
    private View buildSettingsPanel() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(c(R.color.bg));
        col.setClickable(true);   // le panneau couvre l'accueil : aucun appui ne doit passer au travers

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(10), dp(16), dp(10));
        bar.setBackground(light ? (Drawable) rounded(c(R.color.card), 0, c(R.color.border), 1)
                : new GxViews.CutDrawable(c(R.color.card), c(R.color.card), c(R.color.border), dp(1), 0f));
        TextView back = text("‹", 34, R.color.cyan, true);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription(t("Retour", "Back"));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSettings(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(52), dp(44)));
        TextView ttl = text(t("PARAMÈTRES", "SETTINGS"), 20, R.color.text, true);
        ttl.setLetterSpacing(0.16f);
        if (!light) ttl.setShadowLayer(dp(8), 0, 0, c(R.color.cyan));
        bar.addView(ttl, new LinearLayout.LayoutParams(0, WRAP, 1f));
        col.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        sv.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));
        col.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        root.addView(buildLanguageCard());
        root.addView(buildThemeCard());
        root.addView(buildUpdateCard());
        root.addView(buildModeCard());

        // ---- Carte : accessibilite + application ----
        LinearLayout stateCard = card();
        stateCard.addView(sectionTitle(t("Système", "System"), R.color.cyan));
        tvAccess = text("", 14, R.color.text, true);
        tvApp = text("", 13, R.color.muted, false);
        tvApp.setPadding(0, dp(6), 0, 0);
        stateCard.addView(tvAccess);
        stateCard.addView(tvApp);
        stateCard.addView(outlineButton(t("Choisir l'application AFree", "Choose the AFree app"), R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { pickApp(false); }
        }));
        root.addView(stateCard);

        root.addView(buildTasksCard());
        root.addView(buildReliabilityCard());
        // ---- Carte : outils ----
        LinearLayout actions = card();
        actions.addView(sectionTitle(t("Outils", "Tools"), R.color.cyan));
        actions.addView(outlineButton(t("Activer l'accessibilité", "Enable accessibility"), R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { showAccessibilityDialog(); }
        }));
        actions.addView(outlineButton(t("Autoriser l'arrière-plan (batterie)", "Allow background use (battery)"), R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { openBatterySettings(); }
        }));
        actions.addView(outlineButton(t("Calibrer le bouton ❤ (1 appui)", "Calibrate the ❤ button (1 tap)"), R.color.pink, new View.OnClickListener() {
            @Override public void onClick(View v) { onCalibrate(AfreeBotService.CAL_LIKE); }
        }));
        actions.addView(outlineButton(t("Calibrer le bouton actualiser ↻", "Calibrate the refresh button ↻"), R.color.pink, new View.OnClickListener() {
            @Override public void onClick(View v) { onCalibrate(AfreeBotService.CAL_REFRESH); }
        }));
        actions.addView(ghostButton(t("Effacer le calibrage du ❤ et la méthode apprise", "Clear the ❤ calibration and learned method"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.clearLikeCalibration();
                toast(t("Calibrage effacé : le bot réapprend sur ce téléphone", "Calibration cleared: the bot will relearn on this phone"));
            }
        }));
        actions.addView(outlineButton(t("Dump de l'écran (dans 6 s)", "Screen dump (in 6 s)"), R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { onDump(); }
        }));
        actions.addView(outlineButton(t("Partager le dernier dump", "Share the last dump"), R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { shareDump(); }
        }));
        actions.addView(outlineButton(t("Afficher / masquer le journal", "Show / hide the log"), R.color.violet, new View.OnClickListener() {
            @Override public void onClick(View v) {
                logCard.setVisibility(logCard.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                refresh();
            }
        }));
        root.addView(actions);

        // ---- Carte : reglages ----
        LinearLayout settings = card();
        settings.addView(sectionTitle(t("Réglages", "Settings"), R.color.violet));
        addField(settings, "min_delay", t("Attente minimale avant défilement (s)", "Minimum wait before scrolling (s)"), fmt(prefs.minDelayMs() / 1000.0), true);
        addField(settings, "max_delay", t("Attente maximale avant défilement (s)", "Maximum wait before scrolling (s)"), fmt(prefs.maxDelayMs() / 1000.0), true);
        addField(settings, "like_percent", t("Probabilité de j'aime (%)", "Like probability (%)"), String.valueOf(prefs.likePercent()), false);
        addField(settings, "max_likes", t("Limite de j'aime par session (0 = illimité)", "Likes limit per session (0 = unlimited)"), String.valueOf(prefs.maxLikes()), false);
        addField(settings, "pause_every", t("Pause longue toutes les N vidéos (0 = jamais)", "Long pause every N videos (0 = never)"), String.valueOf(prefs.pauseEvery()), false);
        addField(settings, "pause_min", t("Durée de pause minimale (s)", "Minimum pause length (s)"), String.valueOf(prefs.pauseMinS()), false);
        addField(settings, "pause_max", t("Durée de pause maximale (s)", "Maximum pause length (s)"), String.valueOf(prefs.pauseMaxS()), false);
        addField(settings, "entry_taps", t("Appuis sur l'onglet Shorts au départ (0 à 3)", "Taps on the Shorts tab at start (0 to 3)"), String.valueOf(prefs.entryTaps()), false);
        addField(settings, "like_x", t("Bouton j'aime : position X (% de la largeur)", "Like button: X position (% of width)"), fmt(prefs.likeXPermille() / 10.0), true);
        addField(settings, "like_y", t("Bouton j'aime : position Y (% de la hauteur)", "Like button: Y position (% of height)"), fmt(prefs.likeYPermille() / 10.0), true);
        addField(settings, "like_id", t("Identifiant du bouton j'aime (facultatif)", "Like button identifier (optional)"), prefs.likeIdPart(), false);
        fields.get("like_id").setInputType(InputType.TYPE_CLASS_TEXT);
        fields.get("like_id").setHint(t("ex. like_button", "e.g. like_button"));
        addField(settings, "refresh_after", t("Actualiser le fil après N vidéos déjà traitées d'affilée (0 = jamais)", "Refresh the feed after N already-handled videos in a row (0 = never)"), String.valueOf(prefs.refreshAfter()), false);
        addField(settings, "refresh_x", t("Bouton actualiser : position X (% de la largeur)", "Refresh button: X position (% of width)"), fmt(prefs.refreshXPermille() / 10.0), true);
        addField(settings, "refresh_y", t("Bouton actualiser : position Y (% de la hauteur)", "Refresh button: Y position (% of height)"), fmt(prefs.refreshYPermille() / 10.0), true);
        cbCoord = new CheckBox(this);
        cbCoord.setText(t("Utiliser les coordonnées si le bouton est introuvable", "Use coordinates if the button cannot be found"));
        cbCoord.setTextColor(c(R.color.text));
        cbCoord.setTextSize(13);
        cbCoord.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.cyan), c(R.color.muted)}));
        cbCoord.setChecked(prefs.coordFallback());
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(MATCH, WRAP);
        cbp.topMargin = dp(12);
        settings.addView(cbCoord, cbp);
        final int modesFrom = settings.getChildCount();      // v1.10.15 : ces reglages de « modes » sont masques (mode unique)
        cbFast = new CheckBox(this);
        cbFast.setText(t("Mode rapide (défilement et attente réduits)", "Fast mode (shorter scroll and wait)"));
        cbFast.setTextColor(c(R.color.text));
        cbFast.setTextSize(13);
        cbFast.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.pink), c(R.color.muted)}));
        cbFast.setChecked(prefs.fastMode());
        settings.addView(cbFast, new LinearLayout.LayoutParams(MATCH, WRAP));
        cbDedupe = new CheckBox(this);
        cbDedupe.setText(t("Ne pas re-aimer une vidéo déjà vue (anti-doublons)", "Do not re-like a video already seen (anti-duplicates)"));
        cbDedupe.setTextColor(c(R.color.text));
        cbDedupe.setTextSize(13);
        cbDedupe.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.green), c(R.color.muted)}));
        cbDedupe.setChecked(prefs.dedupe());
        settings.addView(cbDedupe, new LinearLayout.LayoutParams(MATCH, WRAP));
        cbUltra = new CheckBox(this);
        cbUltra.setText(t("Mode ULTRA (Shorts) : touche TOUJOURS le cœur, 1 appui par vidéo, sans lire sa couleur ni vérifier (activé par défaut)",
                "ULTRA mode (Shorts): ALWAYS taps the heart, 1 tap per video, no colour reading, no verification (on by default)"));
        cbUltra.setTextColor(c(R.color.text));
        cbUltra.setTextSize(13);
        cbUltra.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.pink), c(R.color.muted)}));
        cbUltra.setChecked(prefs.ultra());
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(MATCH, WRAP);
        ulp.topMargin = dp(12);
        settings.addView(cbUltra, ulp);
        TextView ultraNote = new TextView(this);
        ultraNote.setText(t("Un seul appui sur le ❤ par vidéo, sans regarder si la vidéo est déjà aimée (AFree compte le j'aime une fois, même retiré ensuite). "
                        + "Le compteur compte les appuis (non vérifiés). Ignore : % de j'aime, anti-doublons, attente min/max.",
                "One single tap on the ❤ per video, without checking whether the video is already liked (AFree counts a like once, even if removed later). "
                        + "The counter counts taps (unverified). Ignores: like %, anti-duplicates, min/max wait."));
        ultraNote.setTextColor(c(R.color.muted));
        ultraNote.setTextSize(11);
        settings.addView(ultraNote, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView speedLabel = new TextView(this);
        speedLabel.setText(t("Vitesse Ultra", "Ultra speed"));
        speedLabel.setTextColor(c(R.color.muted));
        speedLabel.setTextSize(12);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(8);
        settings.addView(speedLabel, slp);
        rgUltraSpeed = new RadioGroup(this);
        rgUltraSpeed.setOrientation(RadioGroup.HORIZONTAL);
        String[] spNames = {t("Max (~0,7 s)", "Max (~0.7 s)"), t("Rapide (~0,9 s)", "Fast (~0.9 s)"), t("Sûr (~1,2 s)", "Safe (~1.2 s)")};
        for (int i = 0; i < 3; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(spNames[i]);
            rb.setTextColor(c(R.color.text));
            rb.setTextSize(12);
            rb.setButtonTintList(new ColorStateList(
                    new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                    new int[]{c(R.color.pink), c(R.color.muted)}));
            rbUltra[i] = rb;
            rgUltraSpeed.addView(rb);
        }
        rbUltra[prefs.ultraSpeed()].setChecked(true);
        settings.addView(rgUltraSpeed, new LinearLayout.LayoutParams(MATCH, WRAP));
        cbUltraCheck = new CheckBox(this);
        cbUltraCheck.setText(t("Ultra : attendre que la vidéo ait changé avant d'appuyer (jamais 2 appuis sur la même vidéo si le défilement est en retard)",
                "Ultra: wait until the video has changed before tapping (never 2 taps on the same video if scrolling is late)"));
        cbUltraCheck.setTextColor(c(R.color.text));
        cbUltraCheck.setTextSize(13);
        cbUltraCheck.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.pink), c(R.color.muted)}));
        cbUltraCheck.setChecked(prefs.ultraCheck());
        settings.addView(cbUltraCheck, new LinearLayout.LayoutParams(MATCH, WRAP));
        cbUltraBlind = new CheckBox(this);
        cbUltraBlind.setText(t("Max « éclair » : ❤ → défilement → ❤ sans relire l'écran à chaque vidéo (≈ 0,6 s par vidéo). Contrôle de l'écran toutes les 8 vidéos. Décoché = Max classique, plus lent",
                "Max \"flash\": ❤ → scroll → ❤ without rereading the screen each video (≈ 0.6 s per video). The screen is checked every 8 videos. Unchecked = classic Max, slower"));
        cbUltraBlind.setTextColor(c(R.color.text));
        cbUltraBlind.setTextSize(13);
        cbUltraBlind.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.pink), c(R.color.muted)}));
        cbUltraBlind.setChecked(prefs.ultraBlind());
        settings.addView(cbUltraBlind, new LinearLayout.LayoutParams(MATCH, WRAP));
        cbUltraLook = new CheckBox(this);
        cbUltraLook.setText(t("Rapide / Sûr : contrôler le cœur — pas de nouvel appui si la vidéo est déjà aimée, et vérifier que le j'aime est bien pris (sinon on réappuie, 2 fois au plus). Max reste aveugle",
                "Fast / Safe: check the heart — no new tap if the video is already liked, and make sure the like was taken (otherwise tap again, at most twice). Max stays blind"));
        cbUltraLook.setTextColor(c(R.color.text));
        cbUltraLook.setTextSize(13);
        cbUltraLook.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.pink), c(R.color.muted)}));
        cbUltraLook.setChecked(prefs.ultraLook());
        settings.addView(cbUltraLook, new LinearLayout.LayoutParams(MATCH, WRAP));
        for (int mi = modesFrom; mi < settings.getChildCount(); mi++) settings.getChildAt(mi).setVisibility(View.GONE);
        TextView proNote = new TextView(this);
        proNote.setText(t("MODE UNIQUE : pour chaque vidéo, le bot attend que le ❤ soit disponible, vérifie s'il est déjà orange (alors il ne touche à rien), "
                + "appuie, contrôle que le ❤ devient ORANGE, et ne défile qu'après cette confirmation. Si le ❤ n'est pas orange, il rappuie ; "
                + "au bout de 14 s sans confirmation il passe à la vidéo suivante sans la compter.",
                "SINGLE MODE: for each video the bot waits until the ❤ is available, checks whether it is already orange (then it touches nothing), "
                + "taps, checks that the ❤ turns ORANGE, and only scrolls after that confirmation. If the ❤ is not orange it taps again; "
                + "after 14 s without confirmation it moves on to the next video without counting it."));
        proNote.setTextColor(c(R.color.muted));
        proNote.setTextSize(12);
        LinearLayout.LayoutParams pnp = new LinearLayout.LayoutParams(MATCH, WRAP);
        pnp.topMargin = dp(10);
        settings.addView(proNote, pnp);
        cbHud = new CheckBox(this);
        cbHud.setText(t("Afficher le HUD à l'écran (pause, vitesse, action) : petit, à gauche, ne gêne jamais les appuis du bot",
                "Show the on-screen HUD (pause, speed, action): small, on the left, never in the bot's way"));
        cbHud.setTextColor(c(R.color.text));
        cbHud.setTextSize(13);
        cbHud.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.cyan), c(R.color.muted)}));
        cbHud.setChecked(prefs.hud());
        settings.addView(cbHud, new LinearLayout.LayoutParams(MATCH, WRAP));
        // Chaque case est enregistree tout de suite : decochee = l'ancien comportement (AfreeBot 1.9.x), cochee = le nouveau.
        cbUltra.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (syncingUi) return;
                prefs.setUltra(on);
                applyUltraEnabled();
            }
        });
        cbUltraCheck.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!syncingUi) prefs.setUltraCheck(on);
            }
        });
        cbUltraBlind.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!syncingUi) prefs.setUltraBlind(on);
            }
        });
        cbUltraLook.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!syncingUi) prefs.setUltraLook(on);
            }
        });
        cbHud.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!syncingUi) prefs.setHud(on);
            }
        });
        rgUltraSpeed.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(RadioGroup g, int id) {
                if (syncingUi) return;
                for (int i = 0; i < 3; i++) if (rbUltra[i].getId() == id) prefs.setUltraSpeed(i);
            }
        });
        applyUltraEnabled();
        cbTurbo = new CheckBox(this);
        cbTurbo.setText(t("Mode Turbo (Shorts) : ~1 j'aime par seconde, vérification d'un j'aime sur 4 seulement (désactivé par défaut ; sans effet si Ultra est actif)",
                "Turbo mode (Shorts): ~1 like per second, only 1 like in 4 is verified (off by default; no effect while Ultra is on)"));
        cbTurbo.setTextColor(c(R.color.text));
        cbTurbo.setTextSize(13);
        cbTurbo.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.pink), c(R.color.muted)}));
        cbTurbo.setChecked(prefs.turbo());
        settings.addView(cbTurbo, new LinearLayout.LayoutParams(MATCH, WRAP));
        cbTurbo.setVisibility(View.GONE);
        settings.addView(primaryButton(t("Enregistrer les réglages", "Save settings"), R.color.cyan, R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (saveSettings()) toast(t("Réglages enregistrés", "Settings saved"));
            }
        }));
        settings.addView(ghostButton(t("Oublier les vidéos / comptes mémorisés", "Forget remembered videos / accounts"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = prefs.clearSeen();
                toast(n + t(" entrée(s) oubliée(s) (j'aime, commentaires, suivis)", " entrie(s) forgotten (likes, comments, follows)"));
            }
        }));
        settings.addView(ghostButton(t("Valeurs par défaut", "Default values"), new View.OnClickListener() {
            @Override public void onClick(View v) { resetSettings(); }
        }));
        root.addView(settings);

        // ---- Carte : journal ----
        logCard = card();
        logCard.addView(sectionTitle(t("Journal (récent en haut)", "Log (newest first)"), R.color.pink));
        tvLog = text("", 11, R.color.muted, false);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextIsSelectable(true);
        logCard.addView(tvLog);
        logCard.setVisibility(View.GONE);
        root.addView(logCard);

        TextView foot = text("AfreeBot " + versionName() + t(" · Aucune donnée n'est envoyée : tout reste sur ce téléphone.", " · No data is sent: everything stays on this phone."),
                11, R.color.muted, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(10), 0, 0);
        root.addView(foot);

        return col;
    }

    // =====================================================================
    //  Taches : j'aime / suivre / commentaires / aleatoire
    // =====================================================================

    private CheckBox taskBox(String label, int tintRes, boolean checked) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setTextColor(c(R.color.text));
        cb.setTextSize(13);
        cb.setTypeface(GX);
        cb.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(tintRes), c(R.color.muted)}));
        cb.setChecked(checked);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(6);
        cb.setLayoutParams(lp);
        return cb;
    }

    private View buildTasksCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(t("Tâches du bot", "Bot tasks"), R.color.pink));
        TextView help = text(t("Par défaut le bot fait les 3 sur CHAQUE vidéo, dans un ordre différent à chaque fois "
                + "(j'aime, commentaire → ✕, profil → suivre → défilement → retour). "
                + "Cochez une seule tâche pour ne faire que celle-là. "
                + "Avec « Aléatoire », chaque vidéo reçoit un mélange au hasard des tâches cochées.",
                "By default the bot does all 3 on EVERY video, in a different order each time "
                + "(like, comment → ✕, profile → follow → scroll → back). "
                + "Tick a single task to do only that one. "
                + "With “Random”, each video gets a random mix of the ticked tasks."),
                12, R.color.muted, false);
        card.addView(help);
        cbTaskLike = taskBox(t("J'aime", "Like"), R.color.pink, prefs.taskLike());
        cbTaskFollow = taskBox(t("Suivre (ouvre le profil de l'auteur, touche Suivre, fait défiler, revient)", "Follow (opens the author's profile, taps Follow, scrolls, comes back)"),
                R.color.cyan, prefs.taskFollow());
        cbTaskComment = taskBox(t("Commentaires (écrit un exemple au hasard, envoie, ferme)", "Comments (writes a random example, sends, closes)"),
                R.color.violet, prefs.taskComment());
        cbTaskRandom = taskBox(t("Aléatoire (mélange au hasard des tâches cochées, vidéo par vidéo)", "Random (random mix of the ticked tasks, video by video)"),
                R.color.green, prefs.taskRandom());
        card.addView(cbTaskLike);
        card.addView(cbTaskFollow);
        card.addView(cbTaskComment);
        card.addView(cbTaskRandom);
        cbTaskShuffle = taskBox(t("Ordre mélangé (j'aime, commentaire et suivre dans un ordre différent à chaque vidéo)", "Shuffled order (like, comment and follow in a different order on each video)"),
                R.color.amber, prefs.taskShuffle());
        card.addView(cbTaskShuffle);

        TextView l = text(t("Commentaires (un par ligne, choisis au hasard)", "Comments (one per line, picked at random)"), 12, R.color.muted, false);
        l.setPadding(0, dp(12), 0, dp(3));
        card.addView(l);
        etComments = new EditText(this);
        etComments.setText(prefs.commentsText());
        etComments.setTextColor(c(R.color.text));
        etComments.setHintTextColor(c(R.color.muted));
        etComments.setTextSize(13);
        etComments.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        etComments.setMinLines(6);
        etComments.setGravity(Gravity.TOP | Gravity.START);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, cut(c(R.color.field), c(R.color.violet), 2, 8));
        bg.addState(new int[]{}, cut(c(R.color.field), c(R.color.border), 1, 8));
        etComments.setBackground(bg);
        etComments.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.addView(etComments, new LinearLayout.LayoutParams(MATCH, WRAP));

        card.addView(outlineButton(t("Coller des commentaires (presse-papiers)", "Paste comments (clipboard)"), R.color.violet, new View.OnClickListener() {
            @Override public void onClick(View v) { pasteComments(); }
        }));
        card.addView(ghostButton(t("Remettre les 10 exemples standard", "Restore the 10 standard examples"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                etComments.setText(TextRules.defaultCommentsText());
                toast(t("10 exemples remis (touchez Enregistrer les réglages)", "10 examples restored (tap Save settings)"));
            }
        }));
        return card;
    }

    /** Ajoute le contenu du presse-papiers (une ligne = un commentaire) a la liste. */
    private void pasteComments() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData clip = cm == null ? null : cm.getPrimaryClip();
            CharSequence t = (clip == null || clip.getItemCount() == 0) ? null : clip.getItemAt(0).coerceToText(this);
            if (t == null || t.toString().trim().isEmpty()) {
                toast(t("Le presse-papiers est vide", "The clipboard is empty"));
                return;
            }
            String cur = etComments.getText().toString();
            etComments.setText((cur.trim().isEmpty() ? "" : cur.replaceAll("\\s+$", "") + "\n") + t.toString().trim());
            toast(t("Collé : touchez Enregistrer les réglages", "Pasted: tap Save settings"));
        } catch (Throwable e) {
            toast(t("Impossible de lire le presse-papiers", "Cannot read the clipboard"));
        }
    }

    // =====================================================================
    //  Licence : jeton, code appareil, contact WhatsApp / Telegram
    // =====================================================================

    private View buildLicenseCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(t("Licence", "License"), R.color.green));

        tvLicStatus = text("", 14, R.color.amber, true);
        tvLicInfo = text("", 12, R.color.muted, false);
        tvLicInfo.setPadding(0, dp(4), 0, 0);
        card.addView(tvLicStatus);
        card.addView(tvLicInfo);

        tvDevice = text("", 12, R.color.muted, false);
        tvDevice.setPadding(0, dp(8), 0, 0);
        tvDevice.setTextIsSelectable(true);
        card.addView(tvDevice);

        etToken = new EditText(this);
        etToken.setHint(t("Collez votre jeton ici", "Paste your token here"));
        etToken.setHintTextColor(c(R.color.muted));
        etToken.setTextColor(c(R.color.text));
        etToken.setTextSize(12);
        etToken.setTypeface(Typeface.MONOSPACE);
        etToken.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etToken.setMinLines(3);
        etToken.setGravity(Gravity.TOP | Gravity.START);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, cut(c(R.color.field), c(R.color.green), 2, 8));
        bg.addState(new int[]{}, cut(c(R.color.field), c(R.color.border), 1, 8));
        etToken.setBackground(bg);
        etToken.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(MATCH, WRAP);
        ep.topMargin = dp(10);
        card.addView(etToken, ep);

        card.addView(primaryButton(t("Activer le jeton", "Activate token"), R.color.green, R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { onActivateToken(); }
        }));
        TextView ask = text(t("Demander un jeton :", "Request a token:"), 12, R.color.muted, false);
        ask.setPadding(0, dp(10), 0, 0);
        card.addView(ask);
        // WhatsApp, puis Telegram juste en dessous (meme numero)
        card.addView(contactButton("WhatsApp", R.drawable.ic_contact_chat, R.color.green, new View.OnClickListener() {
            @Override public void onClick(View v) { openWhatsApp(); }
        }));
        card.addView(contactButton("Telegram", R.drawable.ic_contact_send, R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { openTelegram(); }
        }));
        TextView num = text("WhatsApp +" + CONTACT_NUMBER + "  ·  Telegram @" + TELEGRAM_USER, 12, R.color.muted, false);
        num.setGravity(Gravity.CENTER);
        num.setPadding(0, dp(2), 0, 0);
        card.addView(num);
        card.addView(ghostButton(t("Copier mon code appareil", "Copy my device code"), new View.OnClickListener() {
            @Override public void onClick(View v) {
                copyText("AfreeBot", license.deviceCode());
                toast(t("Code appareil copié", "Device code copied"));
            }
        }));
        return card;
    }

    private void updateLicenseCard() {
        int st = license.status();
        int color;
        String title;
        String info;
        switch (st) {
            case LicenseManager.ACTIVE:
                color = R.color.green;
                title = t("● Licence active", "● License active");
                info = t("Expire le ", "Expires on ") + LicenseManager.formatDate(license.expiresAt())
                        + t(" · reste ", " · ") + LicenseManager.formatRemaining(license.remainingMs())
                        + t("", " left");
                break;
            case LicenseManager.EXPIRED:
                color = R.color.red;
                title = t("● Licence expirée", "● License expired");
                info = t("Demandez un nouveau jeton sur WhatsApp ou Telegram, puis collez-le ci-dessous.",
                        "Ask for a new token on WhatsApp or Telegram, then paste it below.");
                break;
            case LicenseManager.CLOCK:
                color = R.color.red;
                title = t("● Heure du téléphone incorrecte", "● Phone clock is wrong");
                info = t("Remettez l'heure exacte (réglage automatique) pour continuer.",
                        "Set the correct time (automatic setting) to continue.");
                break;
            case LicenseManager.TAMPERED:
                color = R.color.red;
                title = t("● Données de licence invalides", "● Invalid license data");
                info = t("Collez un nouveau jeton pour réactiver la licence.", "Paste a new token to reactivate the license.");
                break;
            case LicenseManager.NO_KEY:
                color = R.color.red;
                title = t("● Licence non configurée", "● License not configured");
                info = t("Cette version ne contient pas de clé de licence.", "This version does not contain a license key.");
                break;
            default:
                color = R.color.amber;
                title = t("● Licence requise", "● License required");
                info = t("Collez le jeton reçu de l'administrateur pour utiliser AfreeBot.",
                        "Paste the token you received from the administrator to use AfreeBot.");
                break;
        }
        tvLicStatus.setText(title);
        tvLicStatus.setTextColor(c(color));
        tvLicInfo.setText(info);
        tvDevice.setText(t("Code appareil : ", "Device code: ") + license.deviceCode());
    }

    private void onActivateToken() {
        String token = etToken.getText().toString().trim();
        if (token.isEmpty()) {
            toast(t("Collez d'abord le jeton", "Paste the token first"));
            return;
        }
        final AlertDialog wait = new AlertDialog.Builder(this)
                .setTitle(t("Activation…", "Activating…"))
                .setMessage(t("Vérification du jeton et de la date en ligne.", "Checking the token and the date online."))
                .setCancelable(false)
                .show();
        final String tk = token;
        new Thread(new Runnable() {
            @Override public void run() {
                int res;
                try {
                    res = license.activate(tk);
                } catch (Throwable e) {
                    res = LicenseManager.A_NO_NET;
                }
                final int r = res;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        try { wait.dismiss(); } catch (Throwable ignored) { }
                        if (isFinishing()) return;
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(r == LicenseManager.A_OK ? t("Licence activée", "License activated") : t("Jeton refusé", "Token refused"))
                                .setMessage(LicenseManager.describeActivation(r)
                                        + (r == LicenseManager.A_OK
                                        ? "\n\n" + t("Valable jusqu'au ", "Valid until ") + LicenseManager.formatDate(license.expiresAt()) + "." : ""))
                                .setPositiveButton("OK", null)
                                .show();
                        if (r == LicenseManager.A_OK) etToken.setText("");
                        refresh();
                    }
                });
            }
        }, "afreebot-activate").start();
    }

    private String tokenRequestMessage() {
        return t("Bonjour, je souhaite obtenir un jeton AfreeBot.\nCode appareil : ",
                "Hello, I would like to get an AfreeBot token.\nDevice code: ") + license.deviceCode();
    }

    /** WhatsApp : le message (avec le code appareil) est deja ecrit dans la discussion. */
    private void openWhatsApp() {
        try {
            Uri u = Uri.parse("https://wa.me/" + CONTACT_NUMBER + "?text=" + Uri.encode(tokenRequestMessage()));
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Throwable e) {
            toast(t("Impossible d'ouvrir WhatsApp", "Cannot open WhatsApp"));
        }
    }

    /**
     * Telegram : un lien ne peut pas pre-ecrire le message ; il est donc copie dans le presse-papiers
     * (a coller dans la discussion). Application Telegram d'abord (nom d'utilisateur), sinon lien web t.me.
     */
    private void openTelegram() {
        copyText("AfreeBot", tokenRequestMessage());
        toast(t("Message copié : collez-le dans Telegram", "Message copied: paste it in Telegram"));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=" + TELEGRAM_USER)));
        } catch (Throwable e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + TELEGRAM_USER)));
            } catch (Throwable e2) {
                toast(t("Impossible d'ouvrir Telegram", "Cannot open Telegram"));
            }
        }
    }

    private void copyText(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
        } catch (Throwable ignored) { }
    }

    /** Calibrage en un appui : AFree s'ouvre, puis une couche invite a toucher le bouton. */
    private void onCalibrate(int kind) {
        if (!AfreeBotService.isConnected()) {
            toast(t("Activez d'abord le service d'accessibilité", "Enable the accessibility service first"));
            return;
        }
        String pkg = prefs.targetPackage();
        Intent launch = pkg.isEmpty() ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            toast(t("Choisissez d'abord l'application AFree", "Choose the AFree app first"));
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Throwable t) {
            toast(t("Ouverture d'AFree impossible", "Cannot open AFree"));
            return;
        }
        AfreeBotService.startCalibration(kind, 2500);
        toast(t("Ouvrez une vidéo Shorts : touchez le bouton quand la consigne apparaît", "Open a Shorts video: tap the button when the instruction appears"));
    }

    private View buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        row.setPadding(0, 0, 0, dp(10));

        logo = new ImageView(this);
        logo.setImageResource(R.drawable.robot_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription(t("Robot AfreeBot", "AfreeBot robot"));
        row.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("AFREEBOT", light ? 22 : 30, R.color.text, true);
        title.setLetterSpacing(0.16f);
        if (!light) title.setShadowLayer(dp(12), 0, 0, c(R.color.cyan));
        TextView sub = text(t("J'AIME · SUIVRE · COMMENTAIRES · AUTO ", "LIKE · FOLLOW · COMMENTS · AUTO ") + versionName().toUpperCase(Locale.ROOT),
                11, R.color.cyan, true);
        sub.setLetterSpacing(0.12f);
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(title);
        col.addView(sub);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(12);
        row.addView(col, clp);
        return row;
    }

    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : "v" + v;
        } catch (Throwable t) {
            return "";
        }
    }

    // ---------- Langue (parametres) ----------

    private View buildLanguageCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(t("Langue", "Language"), R.color.blue));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(languageButton("FRANÇAIS", false), languageLp(true));
        row.addView(languageButton("ENGLISH", true), languageLp(false));
        card.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        return card;
    }

    // ---------- Theme (parametres) ----------

    private View buildThemeCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(t("Thème", "Theme"), R.color.violet));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(themeButton(t("CLAIR (ORANGE)", "LIGHT (ORANGE)"), true), languageLp(true));
        row.addView(themeButton(t("SOMBRE", "DARK"), false), languageLp(false));
        card.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        return card;
    }

    private Button themeButton(String label, final boolean toLight) {
        View.OnClickListener l = new View.OnClickListener() {
            @Override public void onClick(View v) { setThemeLight(toLight); }
        };
        Button b = (toLight == light)
                ? primaryButton(label, R.color.violet, R.color.blue, l)
                : outlineButton(label, R.color.violet, l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = dp(8);
        return b;
    }

    /** Change le theme : enregistre les reglages en cours, puis recharge l'ecran en rouvrant les Parametres. */
    private void setThemeLight(boolean toLight) {
        if (toLight == light) return;
        if (!saveSettings()) return;
        prefs.setLightTheme(toLight);
        reopenSettings = true;
        recreate();
    }


    // ---------- Mise a jour en ligne (v1.12.0) ----------

    private TextView tvUpd;
    private Button btnUpdCheck, btnUpdInstall;
    private AlertDialog updDialog;

    private final Runnable updChanged = new Runnable() {
        @Override public void run() {
            try {
                updateUpdateCard();
                maybePromptUpdate();
            } catch (Throwable ignored) { }
        }
    };

    private View buildUpdateCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(t("Mise à jour", "Update"), R.color.cyan));
        tvUpd = text("", 13, R.color.text, false);
        tvUpd.setPadding(0, 0, 0, dp(4));
        card.addView(tvUpd, new LinearLayout.LayoutParams(MATCH, WRAP));
        btnUpdInstall = primaryButton(t("Télécharger et installer", "Download and install"), R.color.violet, R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { UpdateManager.downloadAndInstall(MainActivity.this, updChanged); }
        });
        card.addView(btnUpdInstall);
        btnUpdCheck = outlineButton(t("Vérifier les mises à jour", "Check for updates"), R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { UpdateManager.check(MainActivity.this, true, updChanged); }
        });
        card.addView(btnUpdCheck);
        updateUpdateCard();
        return card;
    }

    private String updateText() {
        UpdateLogic.Manifest m = UpdateManager.manifest;
        String cur = versionName();
        switch (UpdateManager.phase) {
            case UpdateManager.CHECKING:
                return t("Vérification en cours…", "Checking…");
            case UpdateManager.UPTODATE:
                return t("Vous avez la dernière version (", "You have the latest version (") + cur + ").";
            case UpdateManager.AVAILABLE:
                return m == null ? cur : t("Nouvelle version disponible : ", "New version available: ") + m.versionName
                        + (m.notes.isEmpty() ? "" : "\n" + m.notes);
            case UpdateManager.DOWNLOADING:
                return t("Téléchargement… ", "Downloading… ") + UpdateManager.percent + " %";
            case UpdateManager.INSTALLING:
                return t("Installation : confirmez si Android vous le demande. L'application va se relancer.",
                        "Installing: confirm if Android asks. The app will restart.");
            case UpdateManager.ERROR:
                switch (UpdateManager.error) {
                    case UpdateManager.E_NET: return t("Pas de connexion ou serveur injoignable. Réessayez plus tard.", "No connection or server unreachable. Try again later.");
                    case UpdateManager.E_BAD: return t("Mise à jour refusée : fichier non signé ou invalide.", "Update refused: unsigned or invalid file.");
                    case UpdateManager.E_NOKEY: return t("Clé de vérification absente dans cette application.", "No verification key in this app.");
                    case UpdateManager.E_HASH: return t("Fichier téléchargé incorrect : installation annulée.", "Downloaded file is incorrect: install cancelled.");
                    case UpdateManager.E_PERM: return t("Autorisez « Installer des applis inconnues » pour AfreeBot, puis revenez et touchez à nouveau le bouton.",
                            "Allow “Install unknown apps” for AfreeBot, then come back and tap the button again.");
                    case UpdateManager.E_INSTALL: return t("Installation impossible : ", "Install failed: ") + UpdateManager.detail;
                    default: return t("Téléchargement impossible. Réessayez.", "Download failed. Try again.");
                }
            default:
                return t("Version installée : ", "Installed version: ") + cur;
        }
    }

    private void updateUpdateCard() {
        if (tvUpd == null) return;
        tvUpd.setText(updateText());
        int ph = UpdateManager.phase;
        boolean canInstall = UpdateManager.manifest != null
                && (ph == UpdateManager.AVAILABLE || ph == UpdateManager.INSTALLING
                || (ph == UpdateManager.ERROR && UpdateManager.error != UpdateManager.E_NOKEY && UpdateManager.error != UpdateManager.E_BAD));
        btnUpdInstall.setVisibility(canInstall ? View.VISIBLE : View.GONE);
        boolean busy = ph == UpdateManager.CHECKING || ph == UpdateManager.DOWNLOADING;
        btnUpdCheck.setEnabled(!busy);
        btnUpdInstall.setEnabled(ph != UpdateManager.DOWNLOADING);
    }

    /** Propose la mise a jour une fois par version (le bouton reste dans les Parametres). */
    private void maybePromptUpdate() {
        UpdateLogic.Manifest m = UpdateManager.manifest;
        if (m == null || UpdateManager.phase != UpdateManager.AVAILABLE) return;
        if (isFinishing() || (updDialog != null && updDialog.isShowing())) return;
        if (UpdateManager.dismissedCode(this) == m.versionCode) return;
        final int code = m.versionCode;
        updDialog = new AlertDialog.Builder(this)
                .setTitle(t("Mise à jour disponible", "Update available"))
                .setMessage("AfreeBot " + m.versionName + (m.notes.isEmpty() ? "" : "\n\n" + m.notes))
                .setPositiveButton(t("Installer", "Install"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { UpdateManager.downloadAndInstall(MainActivity.this, updChanged); }
                })
                .setNegativeButton(t("Plus tard", "Later"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { UpdateManager.dismiss(MainActivity.this, code); }
                })
                .show();
    }

    // ---------- Mode de travail (parametres) ----------

    private View buildModeCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(t("Mode de travail", "Work mode"), R.color.pink));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(modeButton(t("COURTE", "SHORTS"), Prefs.MODE_SHORTS), modeLp(true, false));
        row.addView(modeButton(t("VIDÉO", "VIDEOS"), Prefs.MODE_VIDEO), modeLp(false, false));
        row.addView(modeButton(t("CHAÎNE", "CHANNELS"), Prefs.MODE_CHANNEL), modeLp(false, true));
        card.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        TextView help = text(t("Courte : fil des Shorts (j'aime, suivre, commentaires). Vidéo : onglet Videos, ouvre chaque vidéo "
                + "et donne le j'aime (cœur blanc = pas encore, orange = déjà fait). Chaîne : onglet Channels, ouvre chaque chaîne "
                + "et touche Follow (« Following » = déjà suivie). Ce qui est déjà fait n'est jamais retouché. "
                + "Le mode se change aussi avec le bouton rose flottant pendant la tâche.",
                "Shorts: the Shorts feed (like, follow, comments). Videos: the Videos tab, opens each video "
                + "and likes it (white heart = not yet, orange = already done). Channels: the Channels tab, opens each channel "
                + "and taps Follow (“Following” = already followed). Anything already done is never touched again. "
                + "You can also change the mode with the pink floating button while the task runs."),
                12, R.color.muted, false);
        help.setPadding(0, dp(8), 0, 0);
        card.addView(help);
        return card;
    }

    private LinearLayout.LayoutParams modeLp(boolean first, boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        if (!first) lp.leftMargin = dp(6);
        if (!last) lp.rightMargin = dp(6);
        return lp;
    }

    private Button modeButton(String label, final int m) {
        View.OnClickListener l = new View.OnClickListener() {
            @Override public void onClick(View v) { setWorkMode(m); }
        };
        Button b = (prefs.mode() == m)
                ? primaryButton(label, R.color.pink, R.color.violet, l)
                : outlineButton(label, R.color.pink, l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = dp(8);
        b.setTextSize(12);
        return b;
    }

    private void setWorkMode(int m) {
        if (m == prefs.mode()) return;
        if (!saveSettings()) return;
        prefs.setMode(m);
        AfreeBotService.applyMode(m);
        reopenSettings = true;
        recreate();
    }

    private LinearLayout.LayoutParams languageLp(boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        if (first) lp.rightMargin = dp(8);
        return lp;
    }

    /** Bouton de langue : plein pour la langue active, a contour pour l'autre. */
    private Button languageButton(String label, final boolean english) {
        View.OnClickListener l = new View.OnClickListener() {
            @Override public void onClick(View v) { setLanguage(english); }
        };
        Button b = (english == Lang.en)
                ? primaryButton(label, R.color.cyan, R.color.blue, l)
                : outlineButton(label, R.color.cyan, l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, WRAP, 1f));
        ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = dp(8);
        return b;
    }

    /** Change la langue : enregistre les reglages en cours, puis recharge l'ecran en rouvrant les Parametres. */
    private void setLanguage(boolean english) {
        if (english == Lang.en) return;
        if (!saveSettings()) return;     // valeurs invalides : on garde l'ecran pour les corriger
        prefs.setLang(english ? Lang.EN : Lang.FR);
        Lang.en = english;
        if (!AfreeBotService.isRunning()) AfreeBotService.status = "";
        reopenSettings = true;
        recreate();
    }

    /** Bouton de contact (WhatsApp / Telegram) avec son icone a gauche, teinte a la couleur du bouton. */
    private Button contactButton(String label, int iconRes, int accentRes, View.OnClickListener l) {
        Button b = outlineButton(label, accentRes, l);
        Drawable ic = getDrawable(iconRes).mutate();
        // Icone generique (vecteur) : teintee. Une image PNG (logo officiel) garde ses propres couleurs.
        if (!(ic instanceof android.graphics.drawable.BitmapDrawable)) ic.setTint(c(accentRes));
        ic.setBounds(0, 0, dp(26), dp(26));
        b.setCompoundDrawablesRelative(ic, null, null, null);
        b.setCompoundDrawablePadding(dp(12));
        b.setContentDescription(label);
        return b;
    }

    // ---------- Briques graphiques ----------

    private TextView text(String s, int sp, int colorRes, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(c(colorRes));
        t.setTypeface(bold ? GX_BOLD : GX);
        t.setLetterSpacing(bold ? 0.05f : 0.03f);
        return t;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    /** Forme gamer a coins coupes (haut-gauche / bas-droit). */
    private Drawable cut(int fill, int strokeColor, int strokeDp, int cutDp) {
        if (light) return rounded(fill, flatRadius(cutDp), strokeColor, strokeDp);
        return new GxViews.CutDrawable(fill, fill, strokeColor, dp(strokeDp), dp(cutDp));
    }

    private Drawable cutGradient(int from, int to, int cutDp) {
        if (light) return rounded(from, flatRadius(cutDp), 0, 0);
        return new GxViews.CutDrawable(from, to, 0, 0f, dp(cutDp));
    }

    private GradientDrawable gradient(int from, int to, int radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{from, to});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** Theme clair : coins arrondis (style AFree) a la place des coins coupes. */
    private static int flatRadius(int cutDp) {
        return cutDp >= 16 ? 18 : 12;
    }

    private Drawable ripple(Drawable content, int radiusDp) {
        Drawable mask = light ? rounded(0xFFFFFFFF, flatRadius(radiusDp), 0, 0)
                : new GxViews.CutDrawable(0xFFFFFFFF, 0xFFFFFFFF, 0, 0f, dp(10));
        return new RippleDrawable(ColorStateList.valueOf(light ? 0x33000000 : 0x33FFFFFF), content, mask);
    }

    /** Lueur coloree sous une vue (Android 9+ pour la couleur, ombre simple avant). */
    private void glow(View v, int color) {
        if (light) return; // theme clair : plat, aucune lueur
        v.setElevation(dp(6));
        if (Build.VERSION.SDK_INT >= 28) {
            v.setOutlineSpotShadowColor(color);
            v.setOutlineAmbientShadowColor(color);
        }
    }

    private int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private View sectionTitle(String s, int accentRes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, 0, dp(6));
        View bar = new View(this);
        bar.setBackground(rounded(c(accentRes), 2, 0, 0));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(4), dp(18));
        blp.rightMargin = dp(10);
        row.addView(bar, blp);
        TextView st = text(s, 15, R.color.text, true);
        st.setAllCaps(true);
        st.setLetterSpacing(0.14f);
        row.addView(st);
        return row;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cut(c(R.color.card), c(R.color.border), 1, 16));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout statTile(int accentRes, String caption, TextView[] refs) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackground(cut(c(R.color.field), c(R.color.border), 1, 8));
        t.setPadding(dp(6), dp(12), dp(6), dp(10));
        TextView v = text("0", 22, accentRes, true);
        v.setGravity(Gravity.CENTER);
        if (!light) v.setShadowLayer(dp(6), 0, 0, c(accentRes));
        TextView cap = text(caption, 11, R.color.muted, false);
        cap.setGravity(Gravity.CENTER);
        t.addView(v, new LinearLayout.LayoutParams(MATCH, WRAP));
        t.addView(cap, new LinearLayout.LayoutParams(MATCH, WRAP));
        refs[0] = v;
        refs[1] = cap;
        return t;
    }

    private Button baseButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(true);
        b.setTypeface(GX_BOLD);
        b.setLetterSpacing(0.08f);
        b.setTextSize(14);
        b.setStateListAnimator(null);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    /** Bouton plein, degrade neon, texte sombre. */
    private Button primaryButton(String label, int fromRes, int toRes, View.OnClickListener l) {
        Button b = baseButton(label, l);
        b.setTextColor(c(R.color.ink));
        // Theme clair : bouton plein ORANGE uni (comme AFree), sans degrade ni lueur.
        b.setBackground(ripple(light ? cutGradient(0xFFF97316, 0xFFF97316, 10) : cutGradient(c(fromRes), c(toRes), 10), 10));
        glow(b, c(fromRes));
        return b;
    }

    /** Bouton a contour neon, fond translucide. */
    private Button outlineButton(String label, int accentRes, View.OnClickListener l) {
        Button b = baseButton(label, l);
        int a = c(accentRes);
        b.setTextColor(a);
        b.setBackground(ripple(cut(alpha(a, 0x14), alpha(a, 0x99), 1, 10), 10));
        return b;
    }

    /** Bouton discret (action secondaire). */
    private Button ghostButton(String label, View.OnClickListener l) {
        Button b = baseButton(label, l);
        b.setTextColor(c(R.color.muted));
        b.setBackground(ripple(cut(0x00000000, c(R.color.border), 1, 10), 10));
        return b;
    }

    private void addField(LinearLayout parent, String key, String label, String value, boolean decimal) {
        TextView l = text(label, 12, R.color.muted, false);
        l.setPadding(0, dp(10), 0, dp(3));
        parent.addView(l);
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(c(R.color.text));
        e.setHintTextColor(c(R.color.muted));
        e.setSingleLine(true);
        e.setInputType(decimal
                ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL)
                : InputType.TYPE_CLASS_NUMBER);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, cut(c(R.color.field), c(R.color.cyan), 2, 8));
        bg.addState(new int[]{}, cut(c(R.color.field), c(R.color.border), 1, 8));
        e.setBackground(bg);
        e.setPadding(dp(14), dp(11), dp(14), dp(11));
        parent.addView(e, new LinearLayout.LayoutParams(MATCH, WRAP));
        fields.put(key, e);
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.0001) return String.valueOf((long) Math.rint(v));
        String t = String.format(Locale.US, "%.2f", v);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        return t;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    // =====================================================================
    //  Rafraichissement de l'etat
    // =====================================================================

    private void refresh() {
        updateReliability();
        boolean enabled = isServiceEnabled();
        boolean connected = AfreeBotService.isConnected();
        boolean running = AfreeBotService.isRunning();

        if (!enabled) {
            tvAccess.setText(t("● Accessibilité : désactivée", "● Accessibility: off"));
            tvAccess.setTextColor(c(R.color.red));
        } else if (!connected) {
            tvAccess.setText(t("● Accessibilité : activée, démarrage du service…", "● Accessibility: on, starting the service…"));
            tvAccess.setTextColor(c(R.color.amber));
        } else {
            tvAccess.setText(t("● Accessibilité : active", "● Accessibility: active"));
            tvAccess.setTextColor(c(R.color.green));
        }

        tvAccessHome.setText(tvAccess.getText().toString().toUpperCase(Lang.en ? Locale.ENGLISH : Locale.FRENCH));
        tvAccessHome.setTextColor(tvAccess.getCurrentTextColor());

        String pkg = prefs.targetPackage();
        tvApp.setText(t("Application cible : ", "Target app: ") + (pkg.isEmpty() ? t("non choisie", "not chosen") : appLabel(pkg) + "\n" + pkg));

        String shownStatus = AfreeBotService.status;
        if (shownStatus == null || shownStatus.isEmpty() || !(running || enabled)) shownStatus = t("Inactif", "Inactive");
        tvStatus.setText(shownStatus);
        int pc = c(running ? R.color.green : R.color.amber);
        if (pc != pillColor) {
            pillColor = pc;
            tvStatus.setTextColor(pc);
            tvStatus.setBackground(cut(alpha(pc, 0x22), alpha(pc, 0x66), 1, 10));
        }

        if (running) {
            long s = (SystemClock.elapsedRealtime() - AfreeBotService.sessionStartMs) / 1000;
            tvStatLikes.setText(String.valueOf(AfreeBotService.sessionLikes));
            tvStatSwipes.setText(String.valueOf(AfreeBotService.sessionSwipes));
            tvStatTime.setText(String.format(Locale.US, "%02d:%02d", s / 60, s % 60));
            capLikes.setText(t("j'aime · session", "likes · session"));
            capSwipes.setText(t("vidéos · session", "videos · session"));
            capTime.setText(t("durée", "time"));
        } else {
            tvStatLikes.setText(String.valueOf(prefs.totalLikes()));
            tvStatSwipes.setText(String.valueOf(prefs.totalSwipes()));
            tvStatTime.setText("--:--");
            capLikes.setText(t("j'aime · total", "likes · total"));
            capSwipes.setText(t("vidéos · total", "videos · total"));
            capTime.setText(t("durée", "time"));
        }
        if (Lang.en) {
            tvCounters.setText("Total: " + prefs.totalLikes() + " likes · "
                    + prefs.totalSwipes() + " videos · " + prefs.totalComments() + " comments · "
                    + prefs.totalFollows() + " follows"
                    + (running ? "\nSession: " + AfreeBotService.sessionLikes + " like(s)"
                    + (AfreeBotService.sessionUnverified > 0 ? " (incl. " + AfreeBotService.sessionUnverified + " unverified)" : "")
                    + (AfreeBotService.sessionUltra > 0 ? " [Ultra: " + AfreeBotService.sessionUltra + " taps" + (AfreeBotService.sessionUltraNoVideo > 0 ? ", " + AfreeBotService.sessionUltraNoVideo + " screen(s) without video" : "") + "]" : "")
                    + " · " + AfreeBotService.sessionComments + " comment(s) · "
                    + AfreeBotService.sessionFollows + " follow(s) · "
                    + AfreeBotService.sessionRefreshes + " refresh(es)" : ""));
        } else {
            tvCounters.setText("Total cumulé : " + prefs.totalLikes() + " j'aime · "
                    + prefs.totalSwipes() + " vidéos · " + prefs.totalComments() + " commentaires · "
                    + prefs.totalFollows() + " suivis"
                    + (running ? "\nSession : " + AfreeBotService.sessionLikes + " j'aime"
                    + (AfreeBotService.sessionUnverified > 0 ? " (dont " + AfreeBotService.sessionUnverified + " non vérifié(s))" : "")
                    + (AfreeBotService.sessionUltra > 0 ? " [Ultra : " + AfreeBotService.sessionUltra + " appuis]" : "")
                    + " · " + AfreeBotService.sessionComments + " commentaire(s) · "
                    + AfreeBotService.sessionFollows + " suivi(s) · "
                    + AfreeBotService.sessionRefreshes + " actualisation(s)" : ""));
        }
        updateLicenseCard();

        int st = running ? 1 : 0;
        if (st != toggleState) {
            toggleState = st;
            styleToggle(running);
        }

        if (logCard.getVisibility() == View.VISIBLE) tvLog.setText(AfreeBotService.logText());
    }

    /** Gros bouton power : bleu au repos, vert avec ondes quand la tache tourne. */
    private void styleToggle(boolean running) {
        power.setOn(running);
        tvPowerHint.setText(running ? t("TÂCHE ACTIVE · TOUCHEZ POUR ARRÊTER", "TASK ACTIVE · TAP TO STOP")
                : t("TOUCHEZ POUR ACTIVER LA TÂCHE", "TAP TO START THE TASK"));
        tvPowerHint.setTextColor(c(running ? R.color.green : R.color.muted));
    }

    // =====================================================================
    //  Activation / desactivation
    // =====================================================================

    private void onToggle() {
        if (AfreeBotService.isRunning()) {
            AfreeBotService.stopBot(t("arrêt manuel", "manual stop"));
            refresh();
            return;
        }
        if (!license.isActive()) {
            toast(t("Licence requise : entrez un jeton (ou demandez-en un sur WhatsApp ou Telegram)", "License required: enter a token (or request one on WhatsApp or Telegram)"));
            scroll.smoothScrollTo(0, licenseCardView != null ? licenseCardView.getTop() : 0);
            return;
        }
        if (!isServiceEnabled()) {
            showAccessibilityDialog();
            return;
        }
        if (!AfreeBotService.isConnected()) {
            toast(t("Le service démarre, réessayez dans un instant", "The service is starting, try again in a moment"));
            return;
        }
        String pkg = prefs.targetPackage();
        if (pkg.isEmpty()) {
            pickApp(true);
            return;
        }
        if (!saveSettings()) return;
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            toast(t("Impossible d'ouvrir cette application : choisissez-la à nouveau", "Cannot open this app: choose it again"));
            return;
        }
        if (!AfreeBotService.startBot()) {
            toast(t("Impossible de démarrer la tâche", "Cannot start the task"));
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Throwable t) {
            AfreeBotService.stopBot(t("ouverture d'AFree impossible", "cannot open AFree"));
            toast(t("Ouverture d'AFree impossible", "Cannot open AFree"));
        }
        refresh();
    }

    private boolean isServiceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null || enabled.isEmpty()) return false;
        ComponentName mine = new ComponentName(this, AfreeBotService.class);
        for (String s : enabled.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(s);
            if (cn != null && cn.equals(mine)) return true;
        }
        return false;
    }

    /** Vrai apres l'ouverture des reglages d'accessibilite depuis notre assistant (pour aider si Android bloque). */
    private boolean accessOpened;
    private AlertDialog restrictedDialog;

    private void showAccessibilityDialog() {
        final boolean modern = Build.VERSION.SDK_INT >= 33;      // Android 13+ : « Paramètre restreint »
        String fr = "1. Touchez « 1 · Accessibilité » ci-dessous, puis « AfreeBot » dans les applications téléchargées.\n"
                + "2. Touchez « Utiliser AfreeBot » et acceptez.\n";
        String en = "1. Tap “1 · Accessibility” below, then “AfreeBot” among the downloaded apps.\n"
                + "2. Tap “Use AfreeBot” and accept.\n";
        if (modern) {
            fr += "\nSi Android affiche « Paramètre restreint » (option grisée) :\n"
                    + "a) Touchez OK.\n"
                    + "b) Touchez « 2 · Infos de l'app » ci-dessous.\n"
                    + "c) Touchez ⋮ (3 points, en haut à droite) → « Autoriser les paramètres restreints » et confirmez.\n"
                    + "d) Revenez à « Accessibilité » et activez AfreeBot.\n"
                    + "(Si ⋮ n'apparaît pas : essayez d'abord l'étape 1 une fois, fermez les Réglages, puis rouvrez « Infos de l'app ».)";
            en += "\nIf Android shows “Restricted setting” (greyed out):\n"
                    + "a) Tap OK.\n"
                    + "b) Tap “2 · App info” below.\n"
                    + "c) Tap ⋮ (3 dots, top right) → “Allow restricted settings” and confirm.\n"
                    + "d) Go back to “Accessibility” and turn AfreeBot on.\n"
                    + "(If ⋮ is missing: try step 1 once, close Settings, then reopen “App info”.)";
        }
        new AlertDialog.Builder(this)
                .setTitle(t("Activer l'accessibilité", "Enable accessibility"))
                .setMessage(t(fr, en))
                .setPositiveButton(t("1 · Accessibilité", "1 · Accessibility"), (d, w) -> openAccessibilitySettings())
                .setNeutralButton(t("2 · Infos de l'app", "2 · App info"), (d, w) -> openAppInfo())
                .setNegativeButton(t("Fermer", "Close"), null)
                .show();
    }

    private void openAccessibilitySettings() {
        accessOpened = true;
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Throwable t) {
            toast(t("Ouvrez Réglages → Accessibilité", "Open Settings → Accessibility"));
        }
    }

    /**
     * Android 13+ : si l'utilisateur revient des reglages d'accessibilite et que le service n'est toujours pas actif,
     * c'est presque toujours le blocage « Paramètre restreint » : on lui montre directement la solution.
     */
    private void maybeShowRestrictedHelp() {
        if (!accessOpened) return;
        accessOpened = false;
        if (Build.VERSION.SDK_INT < 33 || isServiceEnabled() || isFinishing()) return;
        if (restrictedDialog != null && restrictedDialog.isShowing()) return;
        restrictedDialog = new AlertDialog.Builder(this)
                .setTitle(t("L'accessibilité n'est pas activée", "Accessibility is not enabled"))
                .setMessage(t("Android a peut-être affiché « Paramètre restreint ». C'est une protection normale pour les "
                                + "applications installées hors Play Store.\n\n"
                                + "1. Touchez « Autoriser » ci-dessous (Infos de l'app).\n"
                                + "2. Touchez ⋮ en haut à droite → « Autoriser les paramètres restreints », confirmez.\n"
                                + "3. Revenez ici et touchez « Réessayer ».",
                        "Android may have shown “Restricted setting”. This is a normal protection for apps installed "
                                + "outside the Play Store.\n\n"
                                + "1. Tap “Allow” below (App info).\n"
                                + "2. Tap ⋮ at the top right → “Allow restricted settings”, confirm.\n"
                                + "3. Come back here and tap “Try again”."))
                .setPositiveButton(t("Autoriser (Infos de l'app)", "Allow (App info)"), (d, w) -> openAppInfo())
                .setNeutralButton(t("Réessayer", "Try again"), (d, w) -> openAccessibilitySettings())
                .setNegativeButton(t("Fermer", "Close"), null)
                .show();
    }

    private void openAppInfo() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            toast(t("Impossible d'ouvrir les infos de l'app", "Cannot open the app info"));
        }
    }


    // =====================================================================
    //  v1.11.0 : fiabilite (Rapport, test, taux de reussite, regles en ligne, longue duree)
    // =====================================================================

    private CheckBox optionBox(String label, boolean checked, int accentRes, android.widget.CompoundButton.OnCheckedChangeListener l) {
        CheckBox cb = new CheckBox(this);
        cb.setText(label);
        cb.setTextColor(c(R.color.text));
        cb.setTextSize(13);
        cb.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(accentRes), c(R.color.muted)}));
        cb.setChecked(checked);
        cb.setOnCheckedChangeListener(l);
        return cb;
    }

    private LinearLayout buildReliabilityCard() {
        LinearLayout card = card();
        card.addView(sectionTitle(t("Fiabilité et longue durée", "Reliability and long runs"), R.color.green));
        tvReliab = text("", 13, R.color.text, false);
        tvReliab.setPadding(0, dp(4), 0, dp(6));
        card.addView(tvReliab);
        card.addView(primaryButton(t("Test 1 vidéo (vérifier que tout marche)", "1-video test (check that everything works)"), R.color.green, R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { onSelfTest(); }
        }));
        card.addView(outlineButton(t("Partager le Rapport (à envoyer en cas de problème)", "Share the Report (send it if something is wrong)"), R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { shareReport(); }
        }));
        card.addView(ghostButton(t("Copier le Rapport", "Copy the Report"), new View.OnClickListener() {
            @Override public void onClick(View v) { copyReport(); }
        }));
        card.addView(optionBox(t("Arrêt automatique si le taux de réussite du j'aime est trop bas (moins de 60 % sur 15 vidéos)",
                "Stop automatically when the like success rate is too low (under 60 % over 15 videos)"),
                prefs.autoStopLowRate(), R.color.green, new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { prefs.setAutoStopLowRate(on); }
                }), new LinearLayout.LayoutParams(MATCH, WRAP));
        card.addView(optionBox(t("Garder l'écran allumé pendant que le bot travaille", "Keep the screen on while the bot works"),
                prefs.keepScreen(), R.color.green, new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { prefs.setKeepScreen(on); }
                }), new LinearLayout.LayoutParams(MATCH, WRAP));
        card.addView(optionBox(t("Règles de reconnaissance mises à jour en ligne (ajoute seulement des mots, sans nouvel APK)",
                "Recognition rules updated online (only adds words, no new APK)"),
                prefs.rulesOnline(), R.color.green, new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { prefs.setRulesOnline(on); }
                }), new LinearLayout.LayoutParams(MATCH, WRAP));
        tvRules = text("", 12, R.color.muted, false);
        tvRules.setPadding(0, dp(2), 0, dp(4));
        card.addView(tvRules);
        card.addView(outlineButton(t("Mettre à jour les règles maintenant", "Update the rules now"), R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) {
                RulesSync.refreshAsync(MainActivity.this, true);
                toast(t("Mise à jour demandée…", "Update requested…"));
            }
        }));
        card.addView(sectionTitle(t("Préparer le téléphone (longues heures)", "Prepare the phone (long runs)"), R.color.amber));
        card.addView(outlineButton(t("Batterie : autoriser sans restriction", "Battery: allow without restriction"), R.color.amber, new View.OnClickListener() {
            @Override public void onClick(View v) { requestBatteryExemption(); }
        }));
        card.addView(outlineButton(t("Démarrage automatique (Xiaomi / Redmi / Poco)", "Autostart (Xiaomi / Redmi / Poco)"), R.color.amber, new View.OnClickListener() {
            @Override public void onClick(View v) { openAutostart(); }
        }));
        card.addView(ghostButton(t("Guide : éviter que le téléphone arrête le bot", "Guide: stop the phone from killing the bot"), new View.OnClickListener() {
            @Override public void onClick(View v) { showLongRunGuide(); }
        }));
        return card;
    }

    private boolean batteryUnrestricted() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void updateReliability() {
        if (tvReliab == null) return;
        boolean acc = AfreeBotService.isConnected();
        boolean bat = batteryUnrestricted();
        boolean app = !prefs.targetPackage().isEmpty();
        tvReliab.setText((acc ? "✓ " : "✗ ") + t("Accessibilité", "Accessibility") + "   "
                + (app ? "✓ " : "✗ ") + t("Application AFree choisie", "AFree app chosen") + "\n"
                + (bat ? "✓ " : "✗ ") + t("Batterie sans restriction", "Battery unrestricted") + "   "
                + (prefs.keepScreen() ? "✓ " : "✗ ") + t("Écran allumé pendant le bot", "Screen on while running"));
        tvRules.setText(t("Règles en ligne : ", "Online rules: ") + RulesSync.statusText(prefs));
    }

    private void onSelfTest() {
        String err = AfreeBotService.startSelfTest();
        if (err != null) {
            toast(err);
            return;
        }
        toast(t("Test lancé : AFree s'ouvre, patientez environ 15 secondes", "Test started: AFree opens, wait about 15 seconds"));
        String pkg = prefs.targetPackage();
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(launch); } catch (Throwable ignored) { }
        }
    }

    private void showSelfTestDialog() {
        String msg = AfreeBotService.lastSelfTest;
        if (msg == null || msg.isEmpty()) return;
        new AlertDialog.Builder(this)
                .setTitle(t("Résultat du test 1 vidéo", "1-video test result"))
                .setMessage(msg)
                .setPositiveButton(t("Partager le Rapport", "Share the Report"), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { shareReport(); }
                })
                .setNegativeButton(t("Fermer", "Close"), null)
                .show();
    }

    private void shareReport() {
        try {
            String text = ReportCollector.build(this, prefs);
            copyToClipboard("AfreeBot Rapport", text);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "AfreeBot Rapport");
            send.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, t("Envoyer le Rapport", "Send the Report")));
        } catch (Throwable e) {
            toast(t("Rapport impossible : ", "Report failed: ") + e.getClass().getSimpleName());
        }
    }

    private void copyReport() {
        try {
            copyToClipboard("AfreeBot Rapport", ReportCollector.build(this, prefs));
            toast(t("Rapport copié : collez-le dans WhatsApp", "Report copied: paste it into WhatsApp"));
        } catch (Throwable e) {
            toast(t("Rapport impossible : ", "Report failed: ") + e.getClass().getSimpleName());
        }
    }

    private void copyToClipboard(String label, String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
    }

    private void requestBatteryExemption() {
        if (batteryUnrestricted()) {
            toast(t("Déjà sans restriction ✓", "Already unrestricted ✓"));
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            openBatterySettings();
        }
    }

    private void openAutostart() {
        String[][] targets = {
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.miui.securitycenter", "com.miui.powercenter.PowerSettings"},
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
        };
        for (String[] tg : targets) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(tg[0], tg[1]));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Throwable ignored) { }
        }
        toast(t("Écran introuvable sur ce téléphone : ouverture des infos de l'app (cherchez « Démarrage automatique »)",
                "Screen not found on this phone: opening the app info (look for « Autostart »)"));
        openAppInfo();
    }

    private void showLongRunGuide() {
        new AlertDialog.Builder(this)
                .setTitle(t("Pour que le bot tourne longtemps", "To keep the bot running for hours"))
                .setMessage(t(
                        "1. Batterie : « autoriser sans restriction » (bouton ci-dessus), puis dans Réglages > Batterie > AfreeBot : « Aucune restriction ».\n\n"
                                + "2. Xiaomi / Redmi / Poco : Sécurité > Applications > Autorisations > Démarrage automatique : activer AfreeBot (bouton ci-dessus).\n\n"
                                + "3. Ouvrez les applications récentes, appuyez longuement sur la carte d'AfreeBot et touchez « Verrouiller » (cadenas) : le téléphone ne la fermera plus.\n\n"
                                + "4. Samsung : Batterie > Limites d'utilisation en arrière-plan > Applications jamais en veille : ajoutez AfreeBot.\n\n"
                                + "5. Gardez « Garder l'écran allumé » coché et le téléphone branché pour les longues séances.\n\n"
                                + "6. Désactivez l'économiseur de batterie pendant que le bot travaille.",
                        "1. Battery: « allow without restriction » (button above), then Settings > Battery > AfreeBot: « No restrictions ».\n\n"
                                + "2. Xiaomi / Redmi / Poco: Security > Apps > Permissions > Autostart: enable AfreeBot (button above).\n\n"
                                + "3. Open recent apps, long-press the AfreeBot card and tap « Lock » (padlock): the phone will no longer close it.\n\n"
                                + "4. Samsung: Battery > Background usage limits > Never sleeping apps: add AfreeBot.\n\n"
                                + "5. Keep « Keep the screen on » ticked and the phone plugged in for long sessions.\n\n"
                                + "6. Turn the battery saver off while the bot is working."))
                .setPositiveButton("OK", null)
                .show();
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Throwable t) {
            openAppInfo();
        }
    }

    // =====================================================================
    //  Choix de l'application AFree
    // =====================================================================

    private static final class AppItem {
        final String label;
        final String pkg;
        AppItem(String label, String pkg) { this.label = label; this.pkg = pkg; }
    }

    private List<AppItem> launcherApps() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        Map<String, AppItem> byPkg = new LinkedHashMap<>();
        for (ResolveInfo ri : list) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || pkg.equals(getPackageName()) || byPkg.containsKey(pkg)) continue;
            CharSequence lab = ri.loadLabel(pm);
            byPkg.put(pkg, new AppItem(lab == null ? pkg : lab.toString(), pkg));
        }
        List<AppItem> out = new ArrayList<>(byPkg.values());
        Collections.sort(out, new Comparator<AppItem>() {
            @Override public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }

    private void autoDetectApp() {
        if (!prefs.targetPackage().isEmpty()) return;
        try {
            AppItem hit = null;
            int n = 0;
            for (AppItem a : launcherApps()) {
                if (a.label.toLowerCase(Locale.ROOT).contains("afree")) {
                    hit = a;
                    n++;
                }
            }
            if (n == 1) {
                prefs.setTargetPackage(hit.pkg);
                toast(t("AFree détecté : ", "AFree detected: ") + hit.pkg);
            }
        } catch (Throwable ignored) { }
    }

    private void pickApp(final boolean thenStart) {
        final List<AppItem> apps = launcherApps();
        if (apps.isEmpty()) {
            toast(t("Aucune application trouvée", "No app found"));
            return;
        }
        CharSequence[] labels = new CharSequence[apps.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = apps.get(i).label + "\n" + apps.get(i).pkg;
        }
        new AlertDialog.Builder(this)
                .setTitle(t("Choisir l'application AFree", "Choose the AFree app"))
                .setItems(labels, (d, which) -> {
                    prefs.setTargetPackage(apps.get(which).pkg);
                    refresh();
                    if (thenStart) onToggle();
                })
                .setNegativeButton(t("Annuler", "Cancel"), null)
                .show();
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Throwable t) {
            return pkg + t(" (introuvable)", " (not found)");
        }
    }

    // =====================================================================
    //  Dump de l'ecran
    // =====================================================================

    private void onDump() {
        if (!AfreeBotService.scheduleDump(6)) {
            toast(t("Activez d'abord le service d'accessibilité", "Enable the accessibility service first"));
            return;
        }
        toast(t("Ouvrez l'écran d'AFree à analyser : dump dans 6 s", "Open the AFree screen to analyse: dump in 6 s"));
        String pkg = prefs.targetPackage();
        if (!pkg.isEmpty()) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivity(launch); } catch (Throwable ignored) { }
            }
        }
    }

    private void shareDump() {
        File f = AfreeBotService.dumpFile(this);
        if (!f.exists() || f.length() == 0) {
            toast(t("Aucun dump pour l'instant", "No dump yet"));
            return;
        }
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String text = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "AfreeBot dump");
            send.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, t("Partager le dump", "Share the dump")));
        } catch (Throwable t) {
            toast(t("Lecture du dump impossible", "Cannot read the dump"));
        }
    }

    // =====================================================================
    //  Reglages : lecture, validation, enregistrement
    // =====================================================================

    private double num(String key) {
        EditText e = fields.get(key);
        if (e == null) return Double.NaN;
        String s = e.getText().toString().trim().replace(',', '.');
        if (s.isEmpty()) return Double.NaN;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private boolean bad(String name, double v, double lo, double hi) {
        if (Double.isNaN(v) || v < lo || v > hi) {
            toast(name + t(" : valeur entre ", ": value between ") + fmt(lo) + t(" et ", " and ") + fmt(hi));
            return true;
        }
        return false;
    }

    private boolean saveSettings() {
        double minS = num("min_delay");
        double maxS = num("max_delay");
        double pct = num("like_percent");
        double maxLikes = num("max_likes");
        double pauseEvery = num("pause_every");
        double pauseMin = num("pause_min");
        double pauseMax = num("pause_max");
        double entry = num("entry_taps");
        double x = num("like_x");
        double y = num("like_y");
        double refAfter = num("refresh_after");
        double refX = num("refresh_x");
        double refY = num("refresh_y");

        if (bad(t("Attente minimale", "Minimum wait"), minS, 0.05, 300)) return false;
        if (bad(t("Attente maximale", "Maximum wait"), maxS, 0.05, 600)) return false;
        if (maxS < minS) {
            toast(t("L'attente maximale doit être supérieure ou égale à la minimale", "The maximum wait must be greater than or equal to the minimum"));
            return false;
        }
        if (bad(t("Probabilité de j'aime", "Like probability"), pct, 0, 100)) return false;
        if (bad(t("Limite de j'aime", "Likes limit"), maxLikes, 0, 1000000)) return false;
        if (bad(t("Pause toutes les N vidéos", "Pause every N videos"), pauseEvery, 0, 10000)) return false;
        if (bad(t("Pause minimale", "Minimum pause"), pauseMin, 1, 3600)) return false;
        if (bad(t("Pause maximale", "Maximum pause"), pauseMax, 1, 7200)) return false;
        if (pauseMax < pauseMin) {
            toast(t("La pause maximale doit être supérieure ou égale à la minimale", "The maximum pause must be greater than or equal to the minimum"));
            return false;
        }
        if (bad(t("Appuis sur Shorts", "Taps on Shorts"), entry, 0, 3)) return false;
        if (bad(t("Position X", "X position"), x, 0, 100)) return false;
        if (bad(t("Position Y", "Y position"), y, 0, 100)) return false;
        if (bad(t("Actualiser après N vidéos", "Refresh after N videos"), refAfter, 0, 1000)) return false;
        if (bad(t("Actualiser : position X", "Refresh: X position"), refX, 0, 100)) return false;
        if (bad(t("Actualiser : position Y", "Refresh: Y position"), refY, 0, 100)) return false;
        if (!cbTaskLike.isChecked() && !cbTaskFollow.isChecked() && !cbTaskComment.isChecked()) {
            toast(t("Cochez au moins une tâche (j'aime, suivre ou commentaires)", "Tick at least one task (like, follow or comments)"));
            return false;
        }
        if (cbTaskComment.isChecked() && !etComments.getText().toString().trim().isEmpty()
                && TextRules.parseComments(etComments.getText().toString()).isEmpty()) {
            toast(t("Ajoutez au moins un commentaire (une ligne = un commentaire)", "Add at least one comment (one line = one comment)"));
            return false;
        }

        prefs.saveAll(
                (int) Math.round(minS * 1000), (int) Math.round(maxS * 1000),
                (int) Math.round(pct), (int) Math.round(maxLikes),
                (int) Math.round(pauseEvery), (int) Math.round(pauseMin), (int) Math.round(pauseMax),
                (int) Math.round(entry),
                (int) Math.round(x * 10), (int) Math.round(y * 10),
                cbCoord.isChecked(), fields.get("like_id").getText().toString());
        prefs.saveRefresh((int) Math.round(refAfter), (int) Math.round(refX * 10), (int) Math.round(refY * 10));
        prefs.setFastMode(cbFast.isChecked());
        prefs.setDedupe(cbDedupe.isChecked());
        prefs.setTurbo(cbTurbo.isChecked());
        prefs.setUltra(cbUltra.isChecked());
        prefs.setUltraCheck(cbUltraCheck.isChecked());
        prefs.setUltraLook(cbUltraLook.isChecked());
        prefs.setUltraBlind(cbUltraBlind.isChecked());
        prefs.setHud(cbHud.isChecked());
        for (int i = 0; i < 3; i++) if (rbUltra[i].isChecked()) prefs.setUltraSpeed(i);
        prefs.saveTasks(cbTaskLike.isChecked(), cbTaskFollow.isChecked(), cbTaskComment.isChecked(),
                cbTaskRandom.isChecked());
        prefs.setTaskShuffle(cbTaskShuffle.isChecked());
        prefs.setCommentsText(etComments.getText().toString());
        return true;
    }

    private void resetSettings() {
        prefs.resetDefaults();
        fields.get("min_delay").setText(fmt(Prefs.DEF_MIN_DELAY_MS / 1000.0));
        fields.get("max_delay").setText(fmt(Prefs.DEF_MAX_DELAY_MS / 1000.0));
        fields.get("like_percent").setText(String.valueOf(Prefs.DEF_LIKE_PERCENT));
        fields.get("max_likes").setText(String.valueOf(Prefs.DEF_MAX_LIKES));
        fields.get("pause_every").setText(String.valueOf(Prefs.DEF_PAUSE_EVERY));
        fields.get("pause_min").setText(String.valueOf(Prefs.DEF_PAUSE_MIN_S));
        fields.get("pause_max").setText(String.valueOf(Prefs.DEF_PAUSE_MAX_S));
        fields.get("entry_taps").setText(String.valueOf(Prefs.DEF_ENTRY_TAPS));
        fields.get("like_x").setText(fmt(Prefs.DEF_LIKE_X_PERMILLE / 10.0));
        fields.get("like_y").setText(fmt(Prefs.DEF_LIKE_Y_PERMILLE / 10.0));
        fields.get("like_id").setText("");
        cbCoord.setChecked(Prefs.DEF_COORD_FALLBACK);
        fields.get("refresh_after").setText(String.valueOf(Prefs.DEF_REFRESH_AFTER));
        fields.get("refresh_x").setText(fmt(Prefs.DEF_REFRESH_X_PERMILLE / 10.0));
        fields.get("refresh_y").setText(fmt(Prefs.DEF_REFRESH_Y_PERMILLE / 10.0));
        cbFast.setChecked(Prefs.DEF_FAST_MODE);
        cbDedupe.setChecked(true);
        cbTurbo.setChecked(false);
        cbUltra.setChecked(Prefs.DEF_ULTRA);
        cbUltraCheck.setChecked(Prefs.DEF_ULTRA_CHECK);
        cbUltraLook.setChecked(Prefs.DEF_ULTRA_LOOK);
        cbUltraBlind.setChecked(Prefs.DEF_ULTRA_BLIND);
        cbHud.setChecked(Prefs.DEF_HUD);
        rbUltra[Prefs.DEF_ULTRA_SPEED].setChecked(true);
        cbTaskLike.setChecked(true);
        cbTaskFollow.setChecked(false);
        cbTaskComment.setChecked(false);
        cbTaskRandom.setChecked(false);
        cbTaskShuffle.setChecked(true);
        etComments.setText(TextRules.defaultCommentsText());
        toast(t("Valeurs par défaut rétablies", "Default values restored"));
    }
}
