package mg.afreebot;

import java.util.regex.Pattern;

/**
 * v1.11.0 : mise en forme du « Rapport » (a envoyer au support) + masquage du jeton de licence.
 * Classe pure (sans Android) : la collecte des informations est dans ReportCollector.
 */
final class ReportBuilder {
    /** Un jeton de licence : groupes Base32 separes par des tirets (au moins 7 groupes). */
    private static final Pattern TOKEN = Pattern.compile("\\b[A-Z2-7]{8}(?:-[A-Z2-7]{1,8}){6,}\\b");

    private final StringBuilder sb = new StringBuilder();

    ReportBuilder title(String s) {
        sb.append("=== ").append(s).append(" ===\n");
        return this;
    }

    ReportBuilder section(String s) {
        sb.append('\n').append("--- ").append(s).append(" ---\n");
        return this;
    }

    ReportBuilder kv(String k, Object v) {
        sb.append(k).append(" : ").append(v == null ? "-" : v).append('\n');
        return this;
    }

    ReportBuilder block(String text) {
        if (text != null && !text.isEmpty()) {
            sb.append(text);
            if (!text.endsWith("\n")) sb.append('\n');
        }
        return this;
    }

    /** Les n dernieres lignes (le journal est range « recent en haut » : on garde le debut). */
    static String firstLines(String text, int n) {
        if (text == null) return "";
        int pos = 0;
        for (int k = 0; k < n; k++) {
            int e = text.indexOf('\n', pos);
            if (e < 0) return text;
            pos = e + 1;
        }
        return text.substring(0, pos);
    }

    static String redact(String text) {
        return text == null ? "" : TOKEN.matcher(text).replaceAll("[jeton masqué]");
    }

    String build() { return redact(sb.toString()); }
}
