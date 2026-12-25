package mg.afreebot;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.PowerManager;
import android.util.DisplayMetrics;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** v1.11.0 : rassemble les informations du « Rapport » (aucun jeton de licence : ReportBuilder le masque de toute facon). */
final class ReportCollector {
    private ReportCollector() {}

    static String build(Context c, Prefs prefs) {
        ReportBuilder r = new ReportBuilder();
        r.title("Rapport AfreeBot");
        r.kv("Date", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(new Date()));
        String own = "?";
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            own = pi.versionName + " (" + pi.versionCode + ")";
        } catch (Throwable ignored) { }
        r.kv("AfreeBot", own);

        r.section("Téléphone");
        r.kv("Modèle", Build.MANUFACTURER + " " + Build.MODEL);
        r.kv("Android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        r.kv("Version système", Build.DISPLAY);
        try {
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            r.kv("Écran", dm.widthPixels + "x" + dm.heightPixels + " @" + dm.densityDpi + " dpi");
        } catch (Throwable ignored) { }
        r.kv("Langue / fuseau", Locale.getDefault() + " / " + TimeZone.getDefault().getID());
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            r.kv("Batterie sans restriction", pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        } catch (Throwable ignored) { }

        r.section("AFree");
        String target = prefs.targetPackage();
        r.kv("Paquet choisi", target.isEmpty() ? "(aucun)" : target);
        if (!target.isEmpty()) {
            try {
                PackageInfo pi = c.getPackageManager().getPackageInfo(target, 0);
                r.kv("Version AFree", pi.versionName + " (" + pi.versionCode + ")");
            } catch (Throwable t) {
                r.kv("Version AFree", "introuvable");
            }
        }

        r.section("Bot");
        r.kv("Service d'accessibilité", AfreeBotService.instance != null ? "connecté" : "NON connecté");
        r.kv("État affiché", AfreeBotService.status);
        r.kv("Statistiques", AfreeBotService.statsText());
        r.kv("Total de j'aime (compteur)", prefs.totalLikes());
        r.kv("Vidéos mémorisées", prefs.seenCount());
        try {
            r.kv("Licence active", new LicenseManager(c).isActive());
            r.kv("Code appareil", new LicenseManager(c).deviceCode());
        } catch (Throwable ignored) { }

        r.section("Réglages");
        r.kv("Mode", prefs.mode());
        r.kv("Attente min/max (ms)", prefs.minDelayMs() + " / " + prefs.maxDelayMs());
        r.kv("Probabilité de j'aime", prefs.likePercent() + " %");
        r.kv("Limite de j'aime", prefs.maxLikes());
        r.kv("Tâches", "j'aime=" + prefs.taskLike() + " suivre=" + prefs.taskFollow() + " commenter=" + prefs.taskComment());
        r.kv("Méthode d'appui apprise", prefs.likeStrategy());
        r.kv("Calibrage ❤", prefs.hasLikeCalibration() ? prefs.likeCalXPermille() + "/" + prefs.likeCalYPermille() : "aucun");
        r.kv("HUD", prefs.hud());
        r.kv("Arrêt auto si taux bas", prefs.autoStopLowRate());
        r.kv("Écran toujours allumé", prefs.keepScreen());
        r.kv("Règles en ligne", RulesSync.statusText(prefs));

        String st = AfreeBotService.lastSelfTest;
        if (st != null && !st.isEmpty()) r.section("Dernier test 1 vidéo").block(st);

        File d = AfreeBotService.dumpFile(c);
        if (d.exists() && d.length() > 0) {
            String dump = readHead(d, 3000);
            if (!dump.isEmpty()) r.section("Dernier dump de l'écran (début)").block(dump);
        }

        r.section("Journal (récent en haut)");
        r.block(ReportBuilder.firstLines(AfreeBotService.logText(), 220));
        return r.build();
    }

    private static String readHead(File f, int max) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[max];
            int n = in.read(buf);
            return n <= 0 ? "" : new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }
}
