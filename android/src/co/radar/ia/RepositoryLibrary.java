package co.radar.ia;

import android.content.SharedPreferences;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class RepositoryLibrary {
    static final String[] CATEGORIES = {
        "Agentes y automatización", "Modelos e inferencia", "Imagen, video y 3D",
        "Audio y voz", "Datos y búsqueda", "Desarrollo y evaluación", "Sin categoría"
    };
    static final String[] COLORS = {"Sin color", "Amarillo", "Naranja", "Rojo"};
    private static final int[] COLOR_TINTS = {0xff354749, 0xff665116, 0xff794421, 0xff833c41};
    private static final String PREF = "repositoryLibrary";
    private static final Pattern REPO = Pattern.compile("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+");
    private static final Pattern[] TOPICS = {
        Pattern.compile("\\b(browser automation|automatiz\\w*|agentes?|agents?|web automation|tool calling)\\b"),
        Pattern.compile("\\b(inferencia|inference|gguf|llms?|modelos? de lenguaje|language models?|entrenamiento|fine.tun\\w*)\\b"),
        Pattern.compile("\\b(video|imagen(?:es)?|images?|3d|three\\.js|render\\w*|animaci\\w*|animation|fotograma\\w*)\\b"),
        Pattern.compile("\\b(audio|voz|voice|speech|tts|asr|transcripci\\w*|avatares? parlantes)\\b"),
        Pattern.compile("\\b(rag|busqueda semantica|semantic search|vector\\w*|datasets?|bases? de datos|database|indexaci\\w*)\\b"),
        Pattern.compile("\\b(benchmark\\w*|evaluaci\\w*|testing|pruebas|sdk|depuraci\\w*|debugging|framework|desarrollo)\\b")
    };
    private final SharedPreferences preferences;
    private final JSONObject entries;

    RepositoryLibrary(SharedPreferences preferences) {
        this.preferences = preferences;
        JSONObject loaded;
        try {
            loaded = new JSONObject(preferences.getString(PREF, "{}"));
        } catch (JSONException error) {
            loaded = new JSONObject();
        }
        entries = loaded;
    }

    boolean needsMigration() {
        return !preferences.contains(PREF);
    }

    void save() {
        preferences.edit().putString(PREF, entries.toString()).apply();
    }

    static void put(JSONObject object, String field, Object value) {
        try {
            object.put(field, value);
        } catch (JSONException error) {
            throw new IllegalArgumentException(error);
        }
    }

    static String key(JSONObject repo, String captureId) {
        String name = repo.optString("nombre").strip().toLowerCase(Locale.ROOT);
        return !repo.optString("url").isBlank() && REPO.matcher(name).matches()
            ? "github:" + name
            : "mention:" + captureId + ":" + name;
    }

    void ingest(JSONObject card, String captureId, String title, String originalUrl, String platform) {
        JSONArray repos = card.optJSONArray("repositorios");
        if (repos == null) return;
        for (int index = 0; index < repos.length(); index++) {
            JSONObject repo = repos.optJSONObject(index);
            if (repo == null || repo.optString("nombre").isBlank()) continue;
            String key = key(repo, captureId);
            JSONObject entry = entries.optJSONObject(key);
            if (entry == null) {
                entry = new JSONObject();
                put(entry, "key", key);
                put(entry, "sources", new JSONObject());
                put(entries, key, entry);
            }

            JSONObject details = entry.optJSONObject("repo");
            if (details == null) {
                details = new JSONObject();
                put(entry, "repo", details);
            }
            mergeDetails(details, repo);
            JSONObject citation = new JSONObject();
            put(citation, "capture", captureId);
            put(citation, "title", title);
            put(citation, "url", originalUrl);
            put(citation, "platform", platform);
            put(citation, "moment", repo.optString("momento"));
            put(citation, "material", card.optString("fuente"));
            JSONObject sources = entry.optJSONObject("sources");
            JSONObject previous = sources.optJSONObject(captureId);
            if (previous == null || previous.optString("moment").isBlank() || !repo.optString("momento").isBlank()) {
                put(sources, captureId, citation);
            }
        }
    }

    private static void mergeDetails(JSONObject current, JSONObject incoming) {
        boolean incomingOfficial = hasOfficialSummary(incoming);
        boolean currentOfficial = hasOfficialSummary(current);
        Iterator<String> fields = incoming.keys();
        while (fields.hasNext()) {
            String field = fields.next();
            Object value = incoming.opt(field);
            if (value == null || value == JSONObject.NULL || field.equals("momento")) continue;
            if (field.equals("resumen_es") || field.equals("ejemplos") || field.equals("ficha_github_version")
                || field.equals("documentacion_url")) {
                if (currentOfficial && !incomingOfficial) continue;
                if (incomingOfficial) {
                    put(current, field, value);
                    continue;
                }
            }
            if (value instanceof String && ((String) value).isBlank() && current.has(field)) continue;
            if (value instanceof JSONArray && ((JSONArray) value).length() == 0 && current.has(field)) continue;
            if (field.equals("verificacion") && current.optString(field).startsWith("Verificado")
                && !incoming.optString(field).startsWith("Verificado")) continue;
            put(current, field, value);
        }
    }

    JSONObject get(String key) {
        return key == null ? null : entries.optJSONObject(key);
    }

    static boolean hasOfficialSummary(JSONObject repo) {
        return repo.optInt("ficha_github_version") >= 2 && !repo.optString("resumen_es").isBlank();
    }

    void updateOfficialSummary(JSONObject entry, JSONObject refreshed) {
        JSONObject repo = entry.optJSONObject("repo");
        for (String field : new String[]{"resumen_es", "ejemplos", "ficha_github_version", "documentacion_url"}) {
            Object value = refreshed.opt(field);
            if (value != null && value != JSONObject.NULL) put(repo, field, value);
            else repo.remove(field);
        }
        save();
    }

    List<JSONObject> list(boolean archived) {
        List<JSONObject> matches = new ArrayList<>();
        Iterator<String> keys = entries.keys();
        while (keys.hasNext()) {
            JSONObject entry = entries.optJSONObject(keys.next());
            if (entry != null && entry.optBoolean("archived") == archived && entry.optJSONObject("repo") != null) {
                matches.add(entry);
            }
        }
        matches.sort((first, second) -> name(first).compareToIgnoreCase(name(second)));
        return matches;
    }

    static String name(JSONObject entry) {
        return entry.optJSONObject("repo").optString("nombre");
    }

    static int color(JSONObject entry) {
        int color = entry.optInt("color");
        return color >= 0 && color < COLORS.length ? color : 0;
    }

    static int tint(int color) {
        return COLOR_TINTS[color];
    }

    static String normalize(String text) {
        return Normalizer.normalize(SpanishText.readable(text), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    static boolean matches(JSONObject entry, String[] terms) {
        if (terms.length == 0 || terms[0].isEmpty()) return true;
        JSONObject repo = entry.optJSONObject("repo");
        StringBuilder text = new StringBuilder(name(entry));
        if (hasOfficialSummary(repo)) {
            text.append(' ').append(repo.optString("resumen_es"));
            JSONArray examples = repo.optJSONArray("ejemplos");
            if (examples != null) for (int i = 0; i < examples.length(); i++) text.append(' ').append(examples.optString(i));
        }
        String searchable = normalize(text.toString());
        for (String term : terms) if (!searchable.contains(term)) return false;
        return true;
    }

    static int category(JSONObject entry) {
        int selected = entry.optInt("category", -1);
        if (selected >= 0 && selected < CATEGORIES.length) return selected;
        JSONObject repo = entry.optJSONObject("repo");
        String evidence = repo.optString("nombre") + " " + repo.optString("resumen_es") + " "
            + repo.optString("descripcion") + " " + repo.optString("contexto_video");
        String normalized = Normalizer.normalize(evidence, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        int best = CATEGORIES.length - 1;
        int max = 0;
        for (int index = 0; index < TOPICS.length; index++) {
            int score = (int) TOPICS[index].matcher(normalized).results().count();
            if (score > max) {
                best = index;
                max = score;
            }
        }
        return best;
    }
}
