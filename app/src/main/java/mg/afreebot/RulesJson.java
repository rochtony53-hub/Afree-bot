package mg.afreebot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v1.11.0 : lecture de rules.json (regles de reconnaissance ajoutees en ligne, sans nouvel APK).
 * Format : {"version":1,"like_words":["..."],"not_like_words":[...],"liked_labels":[...],"ad_words":[...]}
 * Les listes sont AJOUTEES aux listes integrees (jamais de remplacement) ; chaque mot est borne et nettoye.
 * Classe pure (sans Android) : mini lecteur JSON limite a ce format.
 */
final class RulesJson {
    static final int MAX_BYTES = 20000;
    static final int MAX_WORDS = 60;
    static final int MIN_LEN = 3;
    static final int MAX_LEN = 40;
    static final String[] KEYS = {"like_words", "not_like_words", "liked_labels", "ad_words"};

    int version;
    final Map<String, String[]> lists = new LinkedHashMap<>();

    String[] list(String key) {
        String[] a = lists.get(key);
        return a == null ? new String[0] : a;
    }

    /** null si le texte n'est pas un rules.json valide. */
    static RulesJson parse(String text) {
        if (text == null || text.length() > MAX_BYTES) return null;
        try {
            Reader r = new Reader(text);
            Object o = r.value();
            r.ws();
            if (r.i != text.length() || !(o instanceof Map)) return null;
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
            RulesJson out = new RulesJson();
            Object v = m.get("version");
            out.version = v instanceof Double ? (int) Math.max(0, Math.min(1000000, (Double) v)) : 0;
            if (out.version <= 0) return null;
            for (String k : KEYS) {
                Object l = m.get(k);
                List<String> clean = new ArrayList<>();
                if (l instanceof List) {
                    for (Object w : (List<?>) l) {
                        if (!(w instanceof String)) continue;
                        String s = clean((String) w);
                        if (s != null && !clean.contains(s)) clean.add(s);
                        if (clean.size() >= MAX_WORDS) break;
                    }
                }
                out.lists.put(k, clean.toArray(new String[0]));
            }
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Minuscules, apostrophes normalisees, 3 a 40 caracteres, sans caractere de controle ; null sinon. */
    static String clean(String w) {
        if (w == null) return null;
        String s = w.replace('\u2019', '\'').replace('\u2018', '\'').replace('\u00A0', ' ').trim().toLowerCase(Locale.ROOT);
        if (s.length() < MIN_LEN || s.length() > MAX_LEN) return null;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) < 32) return null;
        return s;
    }

    // ---- mini lecteur JSON ----
    private static final class Reader {
        final String s;
        int i;
        int depth;
        Reader(String s) { this.s = s; }

        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

        Object value() {
            ws();
            if (i >= s.length()) throw new IllegalStateException();
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            return number();
        }

        Map<String, Object> object() {
            if (++depth > 6) throw new IllegalStateException();
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (peek() == '}') { i++; depth--; return m; }
            while (true) {
                ws();
                String k = string();
                ws();
                expect(':');
                m.put(k, value());
                ws();
                char c = next();
                if (c == '}') break;
                if (c != ',') throw new IllegalStateException();
            }
            depth--;
            return m;
        }

        List<Object> array() {
            if (++depth > 6) throw new IllegalStateException();
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (peek() == ']') { i++; depth--; return l; }
            while (true) {
                l.add(value());
                ws();
                char c = next();
                if (c == ']') break;
                if (c != ',') throw new IllegalStateException();
            }
            depth--;
            return l;
        }

        String string() {
            expect('"');
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = next();
                if (c == '"') break;
                if (c == '\\') {
                    char e = next();
                    switch (e) {
                        case 'n': b.append('\n'); break;
                        case 't': b.append('\t'); break;
                        case 'r': b.append('\r'); break;
                        case 'b': b.append('\b'); break;
                        case 'f': b.append('\f'); break;
                        case '/': case '\\': case '"': b.append(e); break;
                        case 'u':
                            if (i + 4 > s.length()) throw new IllegalStateException();
                            b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                            break;
                        default: throw new IllegalStateException();
                    }
                } else {
                    b.append(c);
                }
            }
            return b.toString();
        }

        Double number() {
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (st == i) throw new IllegalStateException();
            return Double.valueOf(s.substring(st, i));
        }

        char peek() { if (i >= s.length()) throw new IllegalStateException(); return s.charAt(i); }
        char next() { if (i >= s.length()) throw new IllegalStateException(); return s.charAt(i++); }
        void expect(char c) { if (next() != c) throw new IllegalStateException(); }
    }
}
