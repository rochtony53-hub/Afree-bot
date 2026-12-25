package mg.afreebot;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * v1.11.0 : regles de reconnaissance mises a jour sans nouvel APK.
 * Telecharge rules.json (depot GitHub public) au plus toutes les 6 h, garde la derniere version valide en memoire
 * et AJOUTE ses mots aux listes integrees (jamais de remplacement). HTTPS seulement, 20 Ko maximum.
 */
final class RulesSync {
    static final String URL_RULES = "https://raw.githubusercontent.com/rochtony53-hub/Afree-bot/main/rules.json";
    static final long EVERY_MS = 6L * 3600L * 1000L;

    private static volatile int version;
    private static volatile String lastResult = "";
    private static volatile boolean busy;

    private RulesSync() {}

    /** Applique la derniere version enregistree (au demarrage du service). */
    static void applyCached(Prefs p) {
        RulesJson r = RulesJson.parse(p.rulesJson());
        if (r == null) {
            TextRules.setExtras(null, null, null, null);
            version = 0;
            return;
        }
        apply(r);
    }

    private static void apply(RulesJson r) {
        TextRules.setExtras(r.list("like_words"), r.list("not_like_words"), r.list("liked_labels"), r.list("ad_words"));
        version = r.version;
    }

    /** Telecharge si c'est le moment (ou si force). Ne bloque jamais l'appelant. */
    static void refreshAsync(final Context c, final boolean force) {
        final Prefs p = new Prefs(c);
        if (!force && !p.rulesOnline()) return;
        if (!force && System.currentTimeMillis() - p.rulesFetchedAt() < EVERY_MS) return;
        if (busy) return;
        busy = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String body = download();
                    RulesJson r = RulesJson.parse(body);
                    if (r == null) {
                        lastResult = Lang.t("rules.json invalide : ignoré", "invalid rules.json: ignored");
                    } else {
                        p.saveRules(body, System.currentTimeMillis());
                        apply(r);
                        lastResult = Lang.t("règles v", "rules v") + r.version + " (" + TextRules.extrasCount() + Lang.t(" mots ajoutés)", " words added)");
                    }
                } catch (Throwable t) {
                    lastResult = Lang.t("mise à jour impossible (", "update failed (") + t.getClass().getSimpleName() + ")";
                } finally {
                    busy = false;
                }
                AfreeBotService.note("Règles en ligne : " + lastResult);
            }
        }, "afreebot-rules").start();
    }

    private static String download() throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(URL_RULES).openConnection();
        try {
            h.setConnectTimeout(8000);
            h.setReadTimeout(8000);
            h.setUseCaches(false);
            h.setRequestProperty("Cache-Control", "no-cache");
            if (h.getResponseCode() != 200) throw new IllegalStateException("HTTP " + h.getResponseCode());
            try (InputStream in = h.getInputStream()) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bo.write(buf, 0, n);
                    if (bo.size() > RulesJson.MAX_BYTES) throw new IllegalStateException("trop gros");
                }
                return new String(bo.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            h.disconnect();
        }
    }

    static String statusText(Prefs p) {
        String when = p.rulesFetchedAt() == 0L ? Lang.t("jamais", "never")
                : new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date(p.rulesFetchedAt()));
        return (p.rulesOnline() ? Lang.t("activées", "on") : Lang.t("désactivées", "off")) + " · v" + version
                + " · " + TextRules.extrasCount() + Lang.t(" mots ajoutés", " added words") + " · " + Lang.t("dernière mise à jour ", "last update ") + when
                + (lastResult.isEmpty() ? "" : " · " + lastResult);
    }
}
