package mg.afreebot;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

/**
 * Etat local de la licence.
 *
 * - Un jeton signe par l'application Admin est verifie avec la cle publique (assets/license_pubkey.txt).
 * - La duree COMMENCE a l'activation : un jeton jamais utilise n'expire jamais.
 * - Un jeton active est memorise : il ne peut plus etre reutilise sur cet appareil.
 * - Un jeton lie a un appareil (code appareil) est refuse sur un autre appareil.
 * - Si l'horloge du telephone est reculee, la licence est suspendue jusqu'au retour a l'heure.
 * - Les donnees sont scellees (empreinte) pour detecter une modification directe du fichier.
 */
final class LicenseManager {

    // Etats de la licence
    static final int NONE = LicenseLogic.NONE;        // aucun jeton active
    static final int ACTIVE = LicenseLogic.ACTIVE;
    static final int EXPIRED = LicenseLogic.EXPIRED;
    static final int CLOCK = LicenseLogic.CLOCK;      // horloge reculee
    static final int NO_KEY = 4;      // cle publique absente : verrouille par securite
    static final int TAMPERED = 5;    // donnees de licence alterees

    // Resultats d'une activation
    static final int A_OK = 0;
    static final int A_BAD_FORMAT = 1;
    static final int A_BAD_SIGNATURE = 2;
    static final int A_WRONG_DEVICE = LicenseLogic.A_WRONG_DEVICE;
    static final int A_ALREADY_USED = LicenseLogic.A_ALREADY_USED;
    static final int A_CLOCK = LicenseLogic.A_CLOCK;
    static final int A_DATE_PASSED = LicenseLogic.A_DATE_PASSED;
    static final int A_NO_KEY = 6;
    static final int A_OLD_TOKEN = LicenseLogic.A_OLD_TOKEN;

    static final long DAY_MS = LicenseLogic.DAY_MS;
    private static final String FILE = "afreebot_license";
    private static final String SALT = "afreebot-license-seal-v1";
    private static final Object LOCK = new Object();

    private static PublicKey cachedKey;
    private static boolean keyLoaded;

    private final Context ctx;
    private final SharedPreferences sp;

    LicenseManager(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // =====================================================================
    //  Cle publique
    // =====================================================================

    private PublicKey publicKey() {
        synchronized (LOCK) {
            if (keyLoaded) return cachedKey;
            keyLoaded = true;
            try (InputStream in = ctx.getAssets().open("license_pubkey.txt")) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                String b64 = new String(bo.toByteArray(), StandardCharsets.UTF_8).replaceAll("\\s+", "");
                if (b64.isEmpty() || b64.startsWith("NON_CONFIGUREE")) return null;
                byte[] der = Base64.decode(b64, Base64.DEFAULT);
                cachedKey = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
            } catch (Throwable t) {
                cachedKey = null;
            }
            return cachedKey;
        }
    }

    // =====================================================================
    //  Code appareil
    // =====================================================================

    private byte[] deviceTag() {
        String seed = null;
        try {
            seed = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable ignored) { }
        if (seed == null || seed.isEmpty()) {
            seed = sp.getString("fallback_id", null);
            if (seed == null) {
                seed = UUID.randomUUID().toString();
                sp.edit().putString("fallback_id", seed).apply();
            }
        }
        return LicenseCodec.deviceTag(seed);
    }

    /** Code a communiquer a l'administrateur, ex. "A1B2-C3D4". */
    String deviceCode() {
        return LicenseCodec.deviceCode(deviceTag());
    }

    // =====================================================================
    //  Etat persistant (scelle)
    // =====================================================================

    /** Etat persistant : les regles sont dans LicenseLogic ; ici on ajoute le drapeau d'alteration. */
    private static final class State {
        final LicenseLogic.State v = new LicenseLogic.State();
        boolean tampered;
    }

    private String seal(State s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String data = s.v.exp + "|" + s.v.act + "|" + s.v.last + "|" + s.v.used + "|" + deviceCode() + "|" + SALT;
            byte[] h = md.digest(data.getBytes(StandardCharsets.UTF_8));
            return LicenseCodec.hex(Arrays.copyOf(h, 16));
        } catch (Throwable t) {
            return "";
        }
    }

    /** null = aucune donnee ; sinon l'etat (tampered = vrai si l'empreinte ne correspond pas). */
    private State load() {
        if (!sp.contains("exp") && !sp.contains("used")) return null;
        State s = new State();
        s.v.exp = sp.getLong("exp", 0L);
        s.v.act = sp.getLong("act", 0L);
        s.v.last = sp.getLong("last", 0L);
        s.v.used = sp.getString("used", "");
        String mac = sp.getString("mac", "");
        s.tampered = !mac.equals(seal(s));
        return s;
    }

    private void save(State s) {
        sp.edit()
                .putLong("exp", s.v.exp)
                .putLong("act", s.v.act)
                .putLong("last", s.v.last)
                .putString("used", s.v.used)
                .putString("mac", seal(s))
                .apply();
    }

    // =====================================================================
    //  Etat de la licence
    // =====================================================================

    int status() {
        synchronized (LOCK) {
            if (publicKey() == null) return NO_KEY;
            State s = load();
            if (s == null) return NONE;
            if (s.tampered) return TAMPERED;
            long before = s.v.last;
            int st = LicenseLogic.status(s.v, System.currentTimeMillis());
            if (s.v.last > before + 60000L) save(s);     // on retient le dernier instant vu
            return st;
        }
    }

    boolean isActive() {
        return status() == ACTIVE;
    }

    long expiresAt() {
        synchronized (LOCK) {
            State s = load();
            return s == null ? 0L : s.v.exp;
        }
    }

    long remainingMs() {
        long left = expiresAt() - System.currentTimeMillis();
        return Math.max(0L, left);
    }

    // =====================================================================
    //  Activation d'un jeton
    // =====================================================================

    int activate(String tokenText) {
        synchronized (LOCK) {
            PublicKey pk = publicKey();
            if (pk == null) return A_NO_KEY;
            LicenseCodec.Result r = LicenseCodec.verify(pk, tokenText);
            if (r.code == LicenseCodec.BAD_FORMAT) return A_BAD_FORMAT;
            if (r.code != LicenseCodec.OK) return A_BAD_SIGNATURE;
            State s = load();
            if (s == null || s.tampered) s = new State();
            long nowMs = System.currentTimeMillis();
            long tz = java.util.TimeZone.getDefault().getOffset(nowMs);
            int res = LicenseLogic.activate(s.v, r.token, deviceTag(), nowMs, tz);
            if (res == LicenseLogic.A_OK) save(s);
            return res;
        }
    }

    // =====================================================================
    //  Textes
    // =====================================================================

    static String describeActivation(int code) {
        switch (code) {
            case A_OK: return Lang.t("Jeton accepté : licence activée.", "Token accepted: license activated.");
            case A_BAD_FORMAT: return Lang.t("Jeton illisible. Copiez-le en entier, sans rien ajouter.",
                    "Unreadable token. Copy it in full, without adding anything.");
            case A_BAD_SIGNATURE: return Lang.t("Jeton invalide (il n'a pas été créé par l'administrateur).",
                    "Invalid token (it was not created by the administrator).");
            case A_WRONG_DEVICE: return Lang.t("Ce jeton est réservé à un autre appareil.",
                    "This token is reserved for another device.");
            case A_ALREADY_USED: return Lang.t("Ce jeton a déjà été utilisé. Demandez-en un nouveau.",
                    "This token has already been used. Ask for a new one.");
            case A_OLD_TOKEN: return Lang.t("Ce jeton est d'une ancienne génération : cette version d'AfreeBot ne l'accepte plus. Demandez un nouveau jeton à l'administrateur.",
                    "This token is from an older generation: this version of AfreeBot no longer accepts it. Ask the administrator for a new token.");
            case A_DATE_PASSED: return Lang.t("Ce jeton n'est plus valable : sa date limite est dépassée. Demandez-en un nouveau.",
                    "This token is no longer valid: its deadline has passed. Ask for a new one.");
            case A_CLOCK: return Lang.t("L'heure du téléphone a été reculée. Remettez l'heure exacte puis réessayez.",
                    "The phone clock was set back. Set the correct time, then try again.");
            default: return Lang.t("Licence non configurée dans cette version de l'application.",
                    "License not configured in this version of the app.");
        }
    }

    /** "12 j 5 h", "5 h 30 min", "12 min" (anglais : "12 d 5 h"). */
    static String formatRemaining(long ms) {
        long min = ms / 60000L;
        long d = min / (24 * 60);
        long h = (min % (24 * 60)) / 60;
        long m = min % 60;
        if (d > 0) return d + (Lang.en ? " d " : " j ") + h + " h";
        if (h > 0) return h + " h " + m + " min";
        return Math.max(1, m) + " min";
    }

    static String formatDate(long ms) {
        return new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(new java.util.Date(ms));
    }
}
