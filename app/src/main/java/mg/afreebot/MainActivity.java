package mg.afreebot;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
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
import android.widget.ImageView;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.widget.LinearLayout;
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
    private Button btnToggle;
    private CheckBox cbCoord;
    private CheckBox cbFast;
    private CheckBox cbDedupe;
    private ImageView logo;
    private LicenseManager license;
    private TextView tvLicStatus;
    private TextView tvLicInfo;
    private TextView tvDevice;
    private EditText etToken;
    private ScrollView scroll;
    private static final String WHATSAPP_NUMBER = "261322064574";
    private ObjectAnimator floatAnim;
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
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        license = new LicenseManager(this);
        setContentView(buildUi());
        autoDetectApp();
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        ui.removeCallbacks(refresher);
        ui.postDelayed(refresher, 1000);
        startFloat();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
        stopFloat();
    }

    /** Petit mouvement de flottement du robot (s'arrete quand l'ecran n'est plus visible). */
    private void startFloat() {
        if (logo == null) return;
        if (floatAnim == null) {
            floatAnim = ObjectAnimator.ofFloat(logo, View.TRANSLATION_Y, 0f, -dp(4));
            floatAnim.setDuration(1400);
            floatAnim.setRepeatCount(ValueAnimator.INFINITE);
            floatAnim.setRepeatMode(ValueAnimator.REVERSE);
            floatAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        }
        if (!floatAnim.isStarted()) floatAnim.start();
    }

    private void stopFloat() {
        if (floatAnim != null) floatAnim.cancel();
        if (logo != null) logo.setTranslationY(0f);
    }

    // =====================================================================
    //  Construction de l'interface (sans XML : moins d'erreurs possibles)
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int c(int colorRes) {
        return getColor(colorRes);
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        scroll = sv;
        sv.setBackgroundColor(c(R.color.bg));
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(32));
        root.setClipChildren(false);
        sv.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));

        // ---- En-tete : robot + titre ----
        root.addView(buildHeader());
        root.addView(buildLicenseCard());

        // ---- Carte : etat ----
        LinearLayout stateCard = card();
        tvAccess = text("", 14, R.color.text, true);
        tvApp = text("", 13, R.color.muted, false);
        tvApp.setPadding(0, dp(6), 0, 0);
        stateCard.addView(tvAccess);
        stateCard.addView(tvApp);
        stateCard.addView(outlineButton("Choisir l'application AFree", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { pickApp(false); }
        }));

        tvStatus = text("", 14, R.color.amber, true);
        tvStatus.setGravity(Gravity.CENTER);
        tvStatus.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(MATCH, WRAP);
        stp.topMargin = dp(12);
        stateCard.addView(tvStatus, stp);

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] refs = new TextView[2];
        LinearLayout t1 = statTile(R.color.pink, "j'aime", refs);
        tvStatLikes = refs[0];
        capLikes = refs[1];
        LinearLayout t2 = statTile(R.color.cyan, "vidéos", refs);
        tvStatSwipes = refs[0];
        capSwipes = refs[1];
        LinearLayout t3 = statTile(R.color.violet, "durée", refs);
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
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tlp.topMargin = dp(12);
        stateCard.addView(tiles, tlp);

        tvCounters = text("", 12, R.color.muted, false);
        tvCounters.setGravity(Gravity.CENTER);
        tvCounters.setPadding(0, dp(10), 0, 0);
        stateCard.addView(tvCounters);
        root.addView(stateCard);

        // ---- Bouton principal ----
        btnToggle = primaryButton("ACTIVER LA TÂCHE", R.color.green, R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { onToggle(); }
        });
        btnToggle.setTextSize(17);
        btnToggle.setMinimumHeight(dp(62));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(MATCH, WRAP);
        bp.topMargin = dp(2);
        bp.bottomMargin = dp(16);
        btnToggle.setLayoutParams(bp);
        root.addView(btnToggle);

        // ---- Carte : outils ----
        LinearLayout actions = card();
        actions.addView(sectionTitle("Outils", R.color.cyan));
        actions.addView(outlineButton("Activer l'accessibilité", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { showAccessibilityDialog(); }
        }));
        actions.addView(outlineButton("Autoriser l'arrière-plan (batterie)", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { openBatterySettings(); }
        }));
        actions.addView(outlineButton("Calibrer le bouton ❤ (1 appui)", R.color.pink, new View.OnClickListener() {
            @Override public void onClick(View v) { onCalibrate(AfreeBotService.CAL_LIKE); }
        }));
        actions.addView(outlineButton("Calibrer le bouton actualiser ↻", R.color.pink, new View.OnClickListener() {
            @Override public void onClick(View v) { onCalibrate(AfreeBotService.CAL_REFRESH); }
        }));
        actions.addView(ghostButton("Effacer le calibrage du ❤ et la méthode apprise", new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.clearLikeCalibration();
                toast("Calibrage effacé : le bot réapprend sur ce téléphone");
            }
        }));
        actions.addView(outlineButton("Dump de l'écran (dans 6 s)", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { onDump(); }
        }));
        actions.addView(outlineButton("Partager le dernier dump", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { shareDump(); }
        }));
        actions.addView(outlineButton("Afficher / masquer le journal", R.color.violet, new View.OnClickListener() {
            @Override public void onClick(View v) {
                logCard.setVisibility(logCard.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                refresh();
            }
        }));
        root.addView(actions);

        // ---- Carte : reglages ----
        LinearLayout settings = card();
        settings.addView(sectionTitle("Réglages", R.color.violet));
        addField(settings, "min_delay", "Attente minimale avant défilement (s)", fmt(prefs.minDelayMs() / 1000.0), true);
        addField(settings, "max_delay", "Attente maximale avant défilement (s)", fmt(prefs.maxDelayMs() / 1000.0), true);
        addField(settings, "like_percent", "Probabilité de j'aime (%)", String.valueOf(prefs.likePercent()), false);
        addField(settings, "max_likes", "Limite de j'aime par session (0 = illimité)", String.valueOf(prefs.maxLikes()), false);
        addField(settings, "pause_every", "Pause longue toutes les N vidéos (0 = jamais)", String.valueOf(prefs.pauseEvery()), false);
        addField(settings, "pause_min", "Durée de pause minimale (s)", String.valueOf(prefs.pauseMinS()), false);
        addField(settings, "pause_max", "Durée de pause maximale (s)", String.valueOf(prefs.pauseMaxS()), false);
        addField(settings, "entry_taps", "Appuis sur l'onglet Shorts au départ (0 à 3)", String.valueOf(prefs.entryTaps()), false);
        addField(settings, "like_x", "Bouton j'aime : position X (% de la largeur)", fmt(prefs.likeXPermille() / 10.0), true);
        addField(settings, "like_y", "Bouton j'aime : position Y (% de la hauteur)", fmt(prefs.likeYPermille() / 10.0), true);
        addField(settings, "like_id", "Identifiant du bouton j'aime (facultatif)", prefs.likeIdPart(), false);
        fields.get("like_id").setInputType(InputType.TYPE_CLASS_TEXT);
        fields.get("like_id").setHint("ex. like_button");
        addField(settings, "refresh_after", "Actualiser le fil après N vidéos déjà aimées d'affilée (0 = jamais)", String.valueOf(prefs.refreshAfter()), false);
        addField(settings, "refresh_x", "Bouton actualiser : position X (% de la largeur)", fmt(prefs.refreshXPermille() / 10.0), true);
        addField(settings, "refresh_y", "Bouton actualiser : position Y (% de la hauteur)", fmt(prefs.refreshYPermille() / 10.0), true);
        cbCoord = new CheckBox(this);
        cbCoord.setText("Utiliser les coordonnées si le bouton est introuvable");
        cbCoord.setTextColor(c(R.color.text));
        cbCoord.setTextSize(13);
        cbCoord.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.cyan), c(R.color.muted)}));
        cbCoord.setChecked(prefs.coordFallback());
        LinearLayout.LayoutParams cbp = new LinearLayout.LayoutParams(MATCH, WRAP);
        cbp.topMargin = dp(12);
        settings.addView(cbCoord, cbp);
        cbFast = new CheckBox(this);
        cbFast.setText("Mode rapide (défilement et attente réduits)");
        cbFast.setTextColor(c(R.color.text));
        cbFast.setTextSize(13);
        cbFast.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.pink), c(R.color.muted)}));
        cbFast.setChecked(prefs.fastMode());
        settings.addView(cbFast, new LinearLayout.LayoutParams(MATCH, WRAP));
        cbDedupe = new CheckBox(this);
        cbDedupe.setText("Ne pas re-aimer une vidéo déjà vue (anti-doublons)");
        cbDedupe.setTextColor(c(R.color.text));
        cbDedupe.setTextSize(13);
        cbDedupe.setButtonTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{c(R.color.green), c(R.color.muted)}));
        cbDedupe.setChecked(prefs.dedupe());
        settings.addView(cbDedupe, new LinearLayout.LayoutParams(MATCH, WRAP));
        settings.addView(primaryButton("Enregistrer les réglages", R.color.cyan, R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (saveSettings()) toast("Réglages enregistrés");
            }
        }));
        settings.addView(ghostButton("Oublier les vidéos mémorisées", new View.OnClickListener() {
            @Override public void onClick(View v) {
                int n = prefs.seenCount();
                prefs.clearSeen();
                toast(n + " vidéo(s) oubliée(s)");
            }
        }));
        settings.addView(ghostButton("Valeurs par défaut", new View.OnClickListener() {
            @Override public void onClick(View v) { resetSettings(); }
        }));
        root.addView(settings);

        // ---- Carte : journal ----
        logCard = card();
        logCard.addView(sectionTitle("Journal (récent en haut)", R.color.pink));
        tvLog = text("", 11, R.color.muted, false);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextIsSelectable(true);
        logCard.addView(tvLog);
        logCard.setVisibility(View.GONE);
        root.addView(logCard);

        TextView foot = text("AfreeBot " + versionName() + " · Aucune donnée n'est envoyée : tout reste sur ce téléphone.",
                11, R.color.muted, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(10), 0, 0);
        root.addView(foot);

        return sv;
    }

    // =====================================================================
    //  Licence : jeton, code appareil, WhatsApp
    // =====================================================================

    private View buildLicenseCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Licence", R.color.green));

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
        etToken.setHint("Collez votre jeton ici");
        etToken.setHintTextColor(c(R.color.muted));
        etToken.setTextColor(c(R.color.text));
        etToken.setTextSize(12);
        etToken.setTypeface(Typeface.MONOSPACE);
        etToken.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etToken.setMinLines(3);
        etToken.setGravity(Gravity.TOP | Gravity.START);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, rounded(c(R.color.field), 12, c(R.color.green), 2));
        bg.addState(new int[]{}, rounded(c(R.color.field), 12, c(R.color.border), 1));
        etToken.setBackground(bg);
        etToken.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(MATCH, WRAP);
        ep.topMargin = dp(10);
        card.addView(etToken, ep);

        card.addView(primaryButton("Activer le jeton", R.color.green, R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { onActivateToken(); }
        }));
        card.addView(outlineButton("Demander un jeton sur WhatsApp", R.color.green, new View.OnClickListener() {
            @Override public void onClick(View v) { openWhatsApp(); }
        }));
        card.addView(ghostButton("Copier mon code appareil", new View.OnClickListener() {
            @Override public void onClick(View v) {
                copyText("Code appareil AfreeBot", license.deviceCode());
                toast("Code appareil copié");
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
                title = "● Licence active";
                info = "Expire le " + LicenseManager.formatDate(license.expiresAt())
                        + " · reste " + LicenseManager.formatRemaining(license.remainingMs());
                break;
            case LicenseManager.EXPIRED:
                color = R.color.red;
                title = "● Licence expirée";
                info = "Demandez un nouveau jeton sur WhatsApp, puis collez-le ci-dessous.";
                break;
            case LicenseManager.CLOCK:
                color = R.color.red;
                title = "● Heure du téléphone incorrecte";
                info = "Remettez l'heure exacte (réglage automatique) pour continuer.";
                break;
            case LicenseManager.TAMPERED:
                color = R.color.red;
                title = "● Données de licence invalides";
                info = "Collez un nouveau jeton pour réactiver la licence.";
                break;
            case LicenseManager.NO_KEY:
                color = R.color.red;
                title = "● Licence non configurée";
                info = "Cette version ne contient pas de clé de licence.";
                break;
            default:
                color = R.color.amber;
                title = "● Licence requise";
                info = "Collez le jeton reçu de l'administrateur pour utiliser AfreeBot.";
                break;
        }
        tvLicStatus.setText(title);
        tvLicStatus.setTextColor(c(color));
        tvLicInfo.setText(info);
        tvDevice.setText("Code appareil : " + license.deviceCode());
    }

    private void onActivateToken() {
        String token = etToken.getText().toString().trim();
        if (token.isEmpty()) {
            toast("Collez d'abord le jeton");
            return;
        }
        int r = license.activate(token);
        new AlertDialog.Builder(this)
                .setTitle(r == LicenseManager.A_OK ? "Licence activée" : "Jeton refusé")
                .setMessage(LicenseManager.describeActivation(r)
                        + (r == LicenseManager.A_OK
                        ? "\n\nValable jusqu'au " + LicenseManager.formatDate(license.expiresAt()) + "." : ""))
                .setPositiveButton("OK", null)
                .show();
        if (r == LicenseManager.A_OK) etToken.setText("");
        refresh();
    }

    private void openWhatsApp() {
        String msg = "Bonjour, je souhaite obtenir un jeton AfreeBot.\nCode appareil : " + license.deviceCode();
        try {
            Uri u = Uri.parse("https://wa.me/" + WHATSAPP_NUMBER + "?text=" + Uri.encode(msg));
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Throwable t) {
            toast("Impossible d'ouvrir WhatsApp");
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
            toast("Activez d'abord le service d'accessibilité");
            return;
        }
        String pkg = prefs.targetPackage();
        Intent launch = pkg.isEmpty() ? null : getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch == null) {
            toast("Choisissez d'abord l'application AFree");
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Throwable t) {
            toast("Ouverture d'AFree impossible");
            return;
        }
        AfreeBotService.startCalibration(kind, 2500);
        toast("Ouvrez une vidéo Shorts : touchez le bouton quand la consigne apparaît");
    }

    private View buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        row.setPadding(0, 0, 0, dp(16));

        logo = new ImageView(this);
        logo.setImageResource(R.drawable.robot_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("Robot AfreeBot");
        row.addView(logo, new LinearLayout.LayoutParams(dp(78), dp(78)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("AfreeBot", 30, R.color.text, true);
        title.setShadowLayer(dp(10), 0, 0, c(R.color.cyan));
        TextView sub = text("J'aime et défilement automatiques pour AFree", 13, R.color.muted, false);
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

    // ---------- Briques graphiques ----------

    private TextView text(String s, int sp, int colorRes, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(c(colorRes));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private GradientDrawable gradient(int from, int to, int radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{from, to});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private Drawable ripple(Drawable content, int radiusDp) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask);
    }

    /** Lueur coloree sous une vue (Android 9+ pour la couleur, ombre simple avant). */
    private void glow(View v, int color) {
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
        row.addView(text(s, 16, R.color.text, true));
        return row;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(c(R.color.card), 18, c(R.color.border), 1));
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
        t.setBackground(rounded(c(R.color.field), 14, c(R.color.border), 1));
        t.setPadding(dp(6), dp(12), dp(6), dp(10));
        TextView v = text("0", 22, accentRes, true);
        v.setGravity(Gravity.CENTER);
        v.setShadowLayer(dp(6), 0, 0, c(accentRes));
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
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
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
        b.setBackground(ripple(gradient(c(fromRes), c(toRes), 14), 14));
        glow(b, c(fromRes));
        return b;
    }

    /** Bouton a contour neon, fond translucide. */
    private Button outlineButton(String label, int accentRes, View.OnClickListener l) {
        Button b = baseButton(label, l);
        int a = c(accentRes);
        b.setTextColor(a);
        b.setBackground(ripple(rounded(alpha(a, 0x14), 14, alpha(a, 0x99), 1), 14));
        return b;
    }

    /** Bouton discret (action secondaire). */
    private Button ghostButton(String label, View.OnClickListener l) {
        Button b = baseButton(label, l);
        b.setTextColor(c(R.color.muted));
        b.setBackground(ripple(rounded(0x00000000, 14, c(R.color.border), 1), 14));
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
        bg.addState(new int[]{android.R.attr.state_focused}, rounded(c(R.color.field), 12, c(R.color.cyan), 2));
        bg.addState(new int[]{}, rounded(c(R.color.field), 12, c(R.color.border), 1));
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
        boolean enabled = isServiceEnabled();
        boolean connected = AfreeBotService.isConnected();
        boolean running = AfreeBotService.isRunning();

        if (!enabled) {
            tvAccess.setText("● Accessibilité : désactivée");
            tvAccess.setTextColor(c(R.color.red));
        } else if (!connected) {
            tvAccess.setText("● Accessibilité : activée, démarrage du service…");
            tvAccess.setTextColor(c(R.color.amber));
        } else {
            tvAccess.setText("● Accessibilité : active");
            tvAccess.setTextColor(c(R.color.green));
        }

        String pkg = prefs.targetPackage();
        tvApp.setText("Application cible : " + (pkg.isEmpty() ? "non choisie" : appLabel(pkg) + "\n" + pkg));

        tvStatus.setText(running ? AfreeBotService.status : (enabled ? AfreeBotService.status : "Inactif"));
        int pc = c(running ? R.color.green : R.color.amber);
        if (pc != pillColor) {
            pillColor = pc;
            tvStatus.setTextColor(pc);
            tvStatus.setBackground(rounded(alpha(pc, 0x22), 12, alpha(pc, 0x66), 1));
        }

        if (running) {
            long s = (SystemClock.elapsedRealtime() - AfreeBotService.sessionStartMs) / 1000;
            tvStatLikes.setText(String.valueOf(AfreeBotService.sessionLikes));
            tvStatSwipes.setText(String.valueOf(AfreeBotService.sessionSwipes));
            tvStatTime.setText(String.format(Locale.US, "%02d:%02d", s / 60, s % 60));
            capLikes.setText("j'aime · session");
            capSwipes.setText("vidéos · session");
            capTime.setText("durée");
        } else {
            tvStatLikes.setText(String.valueOf(prefs.totalLikes()));
            tvStatSwipes.setText(String.valueOf(prefs.totalSwipes()));
            tvStatTime.setText("--:--");
            capLikes.setText("j'aime · total");
            capSwipes.setText("vidéos · total");
            capTime.setText("durée");
        }
        tvCounters.setText("Total cumulé : " + prefs.totalLikes() + " j'aime · "
                + prefs.totalSwipes() + " vidéos"
                + (running && AfreeBotService.sessionRefreshes > 0
                ? " · " + AfreeBotService.sessionRefreshes + " actualisation(s)" : ""));
        updateLicenseCard();

        int st = running ? 1 : 0;
        if (st != toggleState) {
            toggleState = st;
            styleToggle(running);
        }

        if (logCard.getVisibility() == View.VISIBLE) tvLog.setText(AfreeBotService.logText());
    }

    /** Style du gros bouton : vert/cyan au repos, rouge/rose quand la tache tourne. */
    private void styleToggle(boolean running) {
        int from = c(running ? R.color.red : R.color.green);
        int to = c(running ? R.color.pink : R.color.cyan);
        btnToggle.setText(running ? "DÉSACTIVER LA TÂCHE" : "ACTIVER LA TÂCHE");
        btnToggle.setTextColor(c(running ? R.color.text : R.color.ink));
        btnToggle.setBackground(ripple(gradient(from, to, 16), 16));
        glow(btnToggle, from);
    }

    // =====================================================================
    //  Activation / desactivation
    // =====================================================================

    private void onToggle() {
        if (AfreeBotService.isRunning()) {
            AfreeBotService.stopBot("arrêt manuel");
            refresh();
            return;
        }
        if (!license.isActive()) {
            toast("Licence requise : entrez un jeton (ou demandez-en un sur WhatsApp)");
            scroll.smoothScrollTo(0, 0);
            return;
        }
        if (!isServiceEnabled()) {
            showAccessibilityDialog();
            return;
        }
        if (!AfreeBotService.isConnected()) {
            toast("Le service démarre, réessayez dans un instant");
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
            toast("Impossible d'ouvrir cette application : choisissez-la à nouveau");
            return;
        }
        if (!AfreeBotService.startBot()) {
            toast("Impossible de démarrer la tâche");
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (Throwable t) {
            AfreeBotService.stopBot("ouverture d'AFree impossible");
            toast("Ouverture d'AFree impossible");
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

    private void showAccessibilityDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Activer l'accessibilité")
                .setMessage("1. Ouvrez les réglages d'accessibilité.\n"
                        + "2. Choisissez « AfreeBot » dans les applications installées.\n"
                        + "3. Activez-le et acceptez.\n\n"
                        + "Android 13 et plus : si l'option est grisée, ouvrez « Infos de l'app », "
                        + "puis ⋮ en haut à droite → « Autoriser les paramètres restreints », "
                        + "et recommencez.")
                .setPositiveButton("Réglages d'accessibilité", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Throwable t) {
                        toast("Ouvrez Réglages → Accessibilité");
                    }
                })
                .setNeutralButton("Infos de l'app", (d, w) -> openAppInfo())
                .setNegativeButton("Fermer", null)
                .show();
    }

    private void openAppInfo() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            toast("Impossible d'ouvrir les infos de l'app");
        }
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
                toast("AFree détecté : " + hit.pkg);
            }
        } catch (Throwable ignored) { }
    }

    private void pickApp(final boolean thenStart) {
        final List<AppItem> apps = launcherApps();
        if (apps.isEmpty()) {
            toast("Aucune application trouvée");
            return;
        }
        CharSequence[] labels = new CharSequence[apps.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = apps.get(i).label + "\n" + apps.get(i).pkg;
        }
        new AlertDialog.Builder(this)
                .setTitle("Choisir l'application AFree")
                .setItems(labels, (d, which) -> {
                    prefs.setTargetPackage(apps.get(which).pkg);
                    refresh();
                    if (thenStart) onToggle();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Throwable t) {
            return pkg + " (introuvable)";
        }
    }

    // =====================================================================
    //  Dump de l'ecran
    // =====================================================================

    private void onDump() {
        if (!AfreeBotService.scheduleDump(6)) {
            toast("Activez d'abord le service d'accessibilité");
            return;
        }
        toast("Ouvrez l'écran d'AFree à analyser : dump dans 6 s");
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
            toast("Aucun dump pour l'instant");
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
            startActivity(Intent.createChooser(send, "Partager le dump"));
        } catch (Throwable t) {
            toast("Lecture du dump impossible");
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
            toast(name + " : valeur entre " + fmt(lo) + " et " + fmt(hi));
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

        if (bad("Attente minimale", minS, 0.2, 300)) return false;
        if (bad("Attente maximale", maxS, 0.2, 600)) return false;
        if (maxS < minS) {
            toast("L'attente maximale doit être supérieure ou égale à la minimale");
            return false;
        }
        if (bad("Probabilité de j'aime", pct, 0, 100)) return false;
        if (bad("Limite de j'aime", maxLikes, 0, 1000000)) return false;
        if (bad("Pause toutes les N vidéos", pauseEvery, 0, 10000)) return false;
        if (bad("Pause minimale", pauseMin, 1, 3600)) return false;
        if (bad("Pause maximale", pauseMax, 1, 7200)) return false;
        if (pauseMax < pauseMin) {
            toast("La pause maximale doit être supérieure ou égale à la minimale");
            return false;
        }
        if (bad("Appuis sur Shorts", entry, 0, 3)) return false;
        if (bad("Position X", x, 0, 100)) return false;
        if (bad("Position Y", y, 0, 100)) return false;
        if (bad("Actualiser après N vidéos", refAfter, 0, 1000)) return false;
        if (bad("Actualiser : position X", refX, 0, 100)) return false;
        if (bad("Actualiser : position Y", refY, 0, 100)) return false;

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
        toast("Valeurs par défaut rétablies");
    }
}
