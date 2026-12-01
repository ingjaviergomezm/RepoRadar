package co.radar.ia;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RadarActivity extends Activity {
    private enum Screen { HOME, HISTORY, LIBRARY, SETTINGS }
    private static final int BG = 0xff10191c;
    private static final int PANEL = 0xff233337;
    private static final int INK = 0xfff3f1df;
    private static final int MUTED = 0xffb4c7c4;
    private static final int DARK = 0xffa4e4c4;
    private static final int ACCENT = 0xffa4e4c4;
    private static final int ON_DARK = 0xff102622;
    private static final int STROKE = 0xff3b5052;
    private static final Typeface DISPLAY = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private static final Typeface BODY = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface LABEL = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int LIMIT = 30 * 1024 * 1024;
    private static final Pattern LINK = Pattern.compile("https?://[^\\s<>]+");
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ArrayList<JSONObject> records = new ArrayList<>();
    private final HashMap<String, String> repoRefresh = new HashMap<>();
    private static final String CONSULTING_REPO = "Consultando el repositorio en GitHub…";
    private RepositoryLibrary library;
    private LinearLayout content;
    private String opened;
    private String attaching;
    private String openedRepo;
    private Screen screen = Screen.HOME;
    private boolean archiveOpen;
    private boolean historyTrash;
    private TextView settingStatus;
    private boolean apiRequestRunning;
    private String apiStatus = "Comprobando el servidor…";
    private int categoryFilter = -1;
    private String libraryQuery = "";
    private int colorFilter = -1;
    private boolean detailBackRegistered;
    private final android.window.OnBackInvokedCallback detailBack = () -> {
        if (openedRepo != null) openedRepo = null;
        else if (opened != null) opened = null;
        else if (archiveOpen) archiveOpen = false;
        else if (historyTrash) historyTrash = false;
        else screen = Screen.HOME;
        render();
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        android.view.WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) {
            int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            bars.setSystemBarsAppearance(0, light);
        }
        load();
        library = new RepositoryLibrary(getPreferences(MODE_PRIVATE));
        if (library.needsMigration()) {
            for (int index = records.size() - 1; index >= 0; index--) indexRepositories(records.get(index));
            library.save();
        }
        if (state != null) {
            opened = state.getString("opened");
            attaching = state.getString("attaching");
            openedRepo = state.getString("openedRepo");
            screen = Screen.valueOf(state.getString("screen", "HOME"));
            archiveOpen = state.getBoolean("archiveOpen");
            historyTrash = state.getBoolean("historyTrash");
            categoryFilter = state.getInt("categoryFilter", -1);
            libraryQuery = state.getString("libraryQuery", "");
            colorFilter = state.getInt("colorFilter", -1);
        }
        render();
        if (screen == Screen.SETTINGS) checkSettings();
        if (state == null) consumeShare(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        consumeShare(intent);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("opened", opened);
        state.putString("attaching", attaching);
        state.putString("openedRepo", openedRepo);
        state.putString("screen", screen.name());
        state.putBoolean("archiveOpen", archiveOpen);
        state.putBoolean("historyTrash", historyTrash);
        state.putInt("categoryFilter", categoryFilter);
        state.putString("libraryQuery", libraryQuery);
        state.putInt("colorFilter", colorFilter);
    }

    private void consumeShare(Intent intent) {
        if (!Intent.ACTION_SEND.equals(intent.getAction())) return;
        CharSequence shared = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        Uri uri = intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        if (uri == null && intent.getClipData() != null) {
            uri = intent.getClipData().getItemAt(0).getUri();
        }
        saveCapture(shared == null ? "" : shared.toString().trim(), uri, intent.getType());
    }

    private void saveCapture(String text, Uri uri, String type) {
        if (text.isEmpty() && uri == null) return;
        screen = Screen.HISTORY;
        archiveOpen = false;
        historyTrash = false;
        openedRepo = null;
        String link = findLink(text);
        if (!link.isEmpty()) {
            for (JSONObject item : records) {
                if (link.equals(findLink(item.optString("text")))) {
                    opened = item.optString("id");
                    if (item.optBoolean("captureArchived")) {
                        put(item, "captureArchived", false);
                        save();
                    }
                    if (uri != null) attach(item, uri, type);
                    else render();
                    return;
                }
            }
        }
        JSONObject item = new JSONObject();
        put(item, "id", UUID.randomUUID().toString());
        put(item, "text", text);
        put(item, "status", "Guardado. Pulsa Analizar ahora cuando quieras enviarlo.");
        records.add(0, item);
        opened = item.optString("id");
        save();
        if (uri != null) attach(item, uri, type);
        else render();
    }

    private void attach(JSONObject item, Uri uri, String type) {
        String mime = getContentResolver().getType(uri);
        if (mime == null || mime.equals("application/octet-stream")) mime = type;
        if (mime == null || !mime.matches("video/(mp4|quicktime|webm|3gpp)|image/(jpeg|png|webp)")) {
            message("Usa un archivo MP4, MOV, WebM, 3GP, JPEG, PNG o WebP.");
            return;
        }
        final String acceptedMime = mime;
        String attachment = UUID.randomUUID() + ".media";
        File file = new File(getFilesDir(), attachment);
        put(item, "status", "Copiando adjunto…");
        render();
        worker.execute(() -> {
            try (InputStream input = getContentResolver().openInputStream(uri);
                 OutputStream output = new FileOutputStream(file)) {
                if (input == null) throw new IllegalArgumentException();
                byte[] bytes = new byte[16384];
                int total = 0;
                for (int count; (count = input.read(bytes)) != -1;) {
                    total += count;
                    if (total > LIMIT) throw new IllegalArgumentException();
                    output.write(bytes, 0, count);
                }
                if (total == 0) throw new IllegalArgumentException();
            } catch (Exception error) {
                file.delete();
                runOnUiThread(() -> finish(item, "No se pudo importar el archivo. El límite es de 30 MB."));
                return;
            }
            runOnUiThread(() -> {
                File old = mediaFile(item);
                put(item, "attachment", attachment);
                put(item, "mime", acceptedMime);
                put(item, "status", acceptedMime.startsWith("video/")
                    ? "Video listo para analizar" : "Captura lista para analizar");
                item.remove("card");
                item.remove("analysisState");
                save();
                if (old != null) old.delete();
                render();
            });
        });
    }

    private void analyze(JSONObject item) {
        analyze(item, true);
    }

    private void analyze(JSONObject item, boolean useAttachment) {
        String status = item.optString("status");
        if (status.equals("Analizando…") || status.equals("Copiando adjunto…")) return;
        put(item, "status", "Analizando…");
        save();
        render();
        File media = useAttachment ? mediaFile(item) : null;
        String mime = item.optString("mime", "application/octet-stream");
        String text = item.optString("text");
        worker.execute(() -> {
            try {
                JSONObject result = postRadar("/analyze", text, mime, media, 300000);
                runOnUiThread(() -> {
                    put(item, "analysisState", result.optString("estado", "error"));
                    put(item, "linkTried", result.optBoolean("intento_enlace"));
                    if ("listo".equals(result.optString("estado"))) {
                        put(item, "card", result);
                        indexRepositories(item);
                        library.save();
                        finish(item, "Ficha lista");
                    } else finish(item, result.optString("mensaje", "No se pudo analizar."));
                });
            } catch (Exception error) {
                runOnUiThread(() -> finish(item, "Guardado. El servidor de Radar no está disponible. Puedes reintentar."));
            }
        });
    }

    private JSONObject postRadar(String path, String text, String mime, File media, int timeout) throws Exception {
        return requestRadar(path, "POST", text, mime, media, null, timeout);
    }

    private JSONObject requestRadar(String path, String method, String text, String mime, File media,
                                    byte[] payload, int timeout) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL("http://127.0.0.1:8765" + path).openConnection();
        try {
            connection.setConnectTimeout(3500);
            connection.setReadTimeout(timeout);
            connection.setRequestMethod(method);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Authorization", "Bearer " + BuildSecrets.TOKEN);
            if ("POST".equals(method)) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", mime);
                if (!text.isEmpty()) {
                    byte[] source = text.substring(0, Math.min(2500, text.length())).getBytes(StandardCharsets.UTF_8);
                    connection.setRequestProperty("X-Radar-Text", Base64.encodeToString(source, Base64.NO_WRAP));
                }
                connection.setFixedLengthStreamingMode(payload != null ? payload.length : media == null ? 0 : media.length());
                try (OutputStream output = connection.getOutputStream()) {
                    if (payload != null) output.write(payload);
                    else if (media != null) {
                        try (InputStream input = new FileInputStream(media)) {
                            input.transferTo(output);
                        }
                    }
                }
            }
            int code = connection.getResponseCode();
            try (InputStream input = code < 400 ? connection.getInputStream() : connection.getErrorStream()) {
                if (input == null) throw new IllegalStateException();
                return new JSONObject(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    private File mediaFile(JSONObject item) {
        String name = item.optString("attachment");
        return name.isEmpty() ? null : new File(getFilesDir(), name);
    }

    private void finish(JSONObject item, String message) {
        put(item, "status", message);
        save();
        render();
    }

    private static void put(JSONObject item, String key, Object value) {
        try { item.put(key, value); } catch (org.json.JSONException error) { throw new IllegalArgumentException(error); }
    }

    private void save() {
        JSONArray array = new JSONArray(records);
        getPreferences(MODE_PRIVATE).edit().putString("records", array.toString()).apply();
    }

    private void indexRepositories(JSONObject item) {
        JSONObject card = item.optJSONObject("card");
        if (card != null) {
            library.ingest(card, item.optString("id"), title(item),
                findLink(item.optString("text")), sourceName(item));
        }
    }

    private void load() {
        try {
            JSONArray array = new JSONArray(getPreferences(MODE_PRIVATE).getString("records", "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.getJSONObject(i);
                if ("Analizando…".equals(item.optString("status"))) put(item, "status", "Guardado. Análisis pendiente.");
                records.add(item);
            }
        } catch (org.json.JSONException error) {
            message("No se pudo abrir la bandeja.");
        }
    }

    private static String findLink(String text) {
        Matcher matcher = LINK.matcher(text);
        return matcher.find() ? matcher.group().replaceFirst("[.,);\\]]+$", "") : "";
    }

    private int dp(int pixels) {
        return Math.round(pixels * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView label(String value, int size, int color, Typeface face) {
        TextView view = new TextView(this);
        view.setText(SpanishText.readable(value));
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(face);
        view.setIncludeFontPadding(true);
        view.setLineSpacing(dp(3), 1);
        return view;
    }

    private void line(LinearLayout parent, String value, int size, int color, Typeface face, int gap) {
        if (value.isBlank()) return;
        TextView view = label(value, size, color, face);
        view.setPadding(0, 0, 0, dp(gap));
        parent.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private GradientDrawable shape(int fill, int radius, int border) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radius));
        if (border != 0) drawable.setStroke(dp(1), border);
        return drawable;
    }

    private void touch(View view, int fill, int radius, int border) {
        view.setBackground(new android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(0x4384ac9d), shape(fill, radius, border), null));
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return row;
    }

    private void space(LinearLayout parent, int height) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private Button action(String value, int fill, int foreground, Runnable run) {
        Button button = new Button(this);
        button.setText(SpanishText.readable(value));
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTypeface(LABEL);
        button.setTextColor(foreground);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(14), dp(10), dp(14), dp(10));
        button.setStateListAnimator(null);
        touch(button, fill, 7, fill == BG ? STROKE : 0);
        button.setOnClickListener(view -> run.run());
        return button;
    }

    private void button(LinearLayout parent, String value, boolean primary, Runnable run) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(9);
        parent.addView(action(value, primary ? DARK : PANEL, primary ? ON_DARK : INK, run), params);
    }

    private LinearLayout block(LinearLayout parent, int fill, int border) {
        LinearLayout block = column();
        block.setPadding(dp(16), dp(16), dp(16), dp(16));
        block.setBackground(shape(fill, 8, border));
        parent.addView(block, new LinearLayout.LayoutParams(-1, -2));
        return block;
    }

    private void render() {
        settingStatus = null;
        if (screen == Screen.SETTINGS) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        content = column();
        content.setPadding(dp(20), dp(12), dp(20), dp(30));
        scroll.addView(content);
        setContentView(scroll);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        JSONObject entry = find(opened);
        JSONObject repo = library.get(openedRepo);
        boolean hasBack = entry != null || repo != null || screen != Screen.HOME;
        if (hasBack && !detailBackRegistered) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, detailBack);
            detailBackRegistered = true;
        } else if (!hasBack && detailBackRegistered) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(detailBack);
            detailBackRegistered = false;
        }
        if (repo != null) renderRepository(repo);
        else if (entry != null) renderRecord(entry);
        else switch (screen) {
            case HISTORY -> renderHistory();
            case LIBRARY -> renderLibrary();
            case SETTINGS -> renderSettings();
            default -> renderHome();
        }
    }

    private void renderHome() {
        LinearLayout hero = column();
        content.addView(hero);
        line(hero, "Repo Radar", 44, INK, DISPLAY, 4);
        line(hero, "Guarda un video o un repositorio de GitHub.", 16, MUTED, BODY, 14);
        Button paste = action("Pegar enlace", ACCENT, ON_DARK, this::manualEntry);
        paste.setTextSize(17);
        hero.addView(paste, new LinearLayout.LayoutParams(-1, -2));
        space(content, 19);
        int repos = library.list(false).size();
        navCard("Biblioteca", repos + (repos == 1 ? " repositorio guardado" : " repositorios guardados"),
            "◇", 0xff26483c, () -> {
                screen = Screen.LIBRARY;
                render();
            });
        int captures = 0;
        int analyses = 0;
        for (JSONObject item : records) {
            if (item.optBoolean("captureArchived")) continue;
            captures++;
            if (item.has("card")) analyses++;
        }
        navCard("Histórico", captures + " capturas  ·  " + analyses + " analizadas",
            "◷", PANEL, () -> {
                screen = Screen.HISTORY;
                render();
            });
        navCard("Configuración", "Conectar Gemini", "⚙", PANEL, () -> {
            screen = Screen.SETTINGS;
            apiStatus = "Comprobando el servidor…";
            render();
            checkSettings();
        });
        RadarScope scope = new RadarScope(this);
        content.addView(scope, new LinearLayout.LayoutParams(-1, dp(178), 1f));
    }

    private void navCard(String destination, String detail, String symbol, int tint, Runnable openScreen) {
        LinearLayout card = row();
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        touch(card, 0xff182528, 8, STROKE);
        card.setFocusable(true);
        TextView icon = label(symbol, 21, INK, LABEL);
        icon.setGravity(android.view.Gravity.CENTER);
        icon.setBackground(shape(tint, 5, STROKE));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(icon, new LinearLayout.LayoutParams(dp(43), dp(43)));
        LinearLayout info = column();
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(0, -2, 1);
        infoParams.leftMargin = dp(12);
        card.addView(info, infoParams);
        line(info, destination, 21, INK, LABEL, 5);
        line(info, detail, 15, MUTED, BODY, 0);
        TextView arrow = label("›", 23, MUTED, BODY);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(arrow);
        card.setOnClickListener(view -> openScreen.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(9);
        content.addView(card, params);
    }

    private void renderHistory() {
        LinearLayout header = row();
        content.addView(header, new LinearLayout.LayoutParams(-1, -2));
        header.addView(action(historyTrash ? "‹  Histórico" : "‹  Inicio", BG, INK, detailBack::onBackInvoked));
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (!historyTrash) {
            header.addView(action("Papelera", BG, INK, () -> {
                historyTrash = true;
                render();
            }));
            header.addView(action("＋  Enlace", BG, INK, this::manualEntry));
        }
        space(content, 21);
        line(content, historyTrash ? "Papelera de capturas" : "Histórico", 35, INK, DISPLAY, 13);
        boolean visible = records.stream().anyMatch(item -> item.optBoolean("captureArchived") == historyTrash);
        if (!visible) {
            LinearLayout empty = block(content, PANEL, 0);
            line(empty, historyTrash ? "La papelera está vacía." : "Aquí aparecerán tus capturas.",
                20, INK, DISPLAY, 7);
            if (!historyTrash) line(empty, "En TikTok, X o el navegador, toca Compartir y elige Repo Radar.",
                15, MUTED, BODY, 0);
        }
        for (JSONObject item : records) {
            if (item.optBoolean("captureArchived") != historyTrash) continue;
            LinearLayout capture = row();
            capture.setPadding(dp(13), dp(12), dp(13), dp(12));
            touch(capture, 0xff182528, 8, STROKE);
            capture.setFocusable(true);
            String source = sourceName(item);
            TextView tile = label(source.equals("TikTok") ? "TT" : source.equals("GitHub") ? "GH"
                : source.equals("YouTube") ? "YT" : source.equals("Instagram") ? "IG" : source.equals("X") ? "X" : "↗",
                13, INK, LABEL);
            tile.setGravity(android.view.Gravity.CENTER);
            tile.setBackground(shape(source.equals("GitHub") ? 0xff26483c : PANEL, 12, 0));
            tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            capture.addView(tile, new LinearLayout.LayoutParams(dp(43), dp(43)));
            LinearLayout info = column();
            LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(0, -2, 1);
            infoParams.leftMargin = dp(12);
            capture.addView(info, infoParams);
            TextView name = label(title(item), 16, INK, LABEL);
            name.setMaxLines(2);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(name);
            space(info, 5);
            line(info, source + "  ·  " + shortStatus(item), 13, MUTED, BODY, 0);
            TextView arrow = label("›", 22, MUTED, BODY);
            arrow.setPadding(dp(8), 0, 0, 0);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            capture.addView(arrow);
            capture.setOnClickListener(view -> { opened = item.optString("id"); render(); });
            capture.setOnLongClickListener(view -> {
                showCaptureActions(item);
                return true;
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(9);
            content.addView(capture, params);
        }
    }

    private void showCaptureActions(JSONObject capture) {
        boolean archived = capture.optBoolean("captureArchived");
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        labels.add("Abrir captura");
        actions.add(() -> {
            opened = capture.optString("id");
            render();
        });
        labels.add(archived ? "Restaurar captura" : "Mover captura a papelera");
        actions.add(() -> setCaptureArchived(capture, !archived));
        if (!archived) {
            List<JSONObject> repos = unarchivedCaptureRepos(capture);
            if (!repos.isEmpty()) {
                labels.add("Retirar un repositorio…");
                actions.add(() -> chooseHistoryRepository(repos));
            }
        }
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(SpanishText.readable(title(capture)))
            .setItems(labels.toArray(new String[0]), (dialog, choice) -> actions.get(choice).run())
            .setNegativeButton("Cancelar", null).show();
    }

    private void setCaptureArchived(JSONObject capture, boolean archived) {
        put(capture, "captureArchived", archived);
        save();
        if (capture.optString("id").equals(opened)) opened = null;
        render();
        message(archived ? "Captura movida a papelera." : "Captura restaurada.");
    }

    private List<JSONObject> unarchivedCaptureRepos(JSONObject capture) {
        JSONObject card = capture.optJSONObject("card");
        JSONArray repos = card == null ? null : card.optJSONArray("repositorios");
        ArrayList<JSONObject> visible = new ArrayList<>();
        if (repos != null) for (int index = 0; index < repos.length(); index++) {
            JSONObject repo = repos.optJSONObject(index);
            if (repo == null) continue;
            JSONObject entry = library.get(RepositoryLibrary.key(repo, capture.optString("id")));
            if (entry != null && !entry.optBoolean("archived") && !visible.contains(entry)) visible.add(entry);
        }
        return visible;
    }

    private void chooseHistoryRepository(List<JSONObject> visible) {
        if (visible.size() == 1) {
            confirmTrash(visible.get(0));
        } else {
            String[] names = visible.stream().map(RepositoryLibrary::name).toArray(String[]::new);
            new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("¿Qué repositorio quieres retirar?")
                .setItems(names, (dialog, index) -> confirmTrash(visible.get(index)))
                .setNegativeButton("Cancelar", null).show();
        }
    }

    private void confirmTrash(JSONObject entry) {
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Mover a papelera")
            .setMessage(RepositoryLibrary.name(entry) + " saldrá de la biblioteca. Puedes restaurarlo desde la papelera.")
            .setPositiveButton("Mover", (dialog, which) -> setArchived(entry, true))
            .setNegativeButton("Cancelar", null).show();
    }

    private void setArchived(JSONObject entry, boolean archived) {
        RepositoryLibrary.put(entry, "archived", archived);
        library.save();
        openedRepo = null;
        render();
        message(archived ? "Repositorio movido a la papelera." : "Repositorio restaurado.");
    }

    private void renderSettings() {
        Button back = action("‹  Inicio", BG, INK, detailBack::onBackInvoked);
        content.addView(back, new LinearLayout.LayoutParams(-2, -2));
        space(content, 21);
        line(content, "Configuración", 35, INK, DISPLAY, 14);
        button(content, "Añadir Repo Radar a la pantalla de inicio", false, this::pinHomeShortcut);
        space(content, 12);
        LinearLayout panel = block(content, 0xff182528, STROKE);
        line(panel, "API de Gemini", 23, INK, DISPLAY, 9);
        settingStatus = label(apiStatus, 15, MUTED, BODY);
        settingStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(settingStatus);
        space(panel, 11);
        line(panel, "Radar valida la clave con Google y la guarda cifrada en la computadora vinculada.",
            14, MUTED, BODY, 12);
        EditText field = new EditText(this);
        field.setTextColor(INK);
        field.setHintTextColor(MUTED);
        field.setHint("Clave de API");
        field.setContentDescription("Clave de API de Gemini");
        field.setSingleLine(true);
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT
            | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        field.setSaveEnabled(false);
        field.setPadding(dp(12), dp(12), dp(12), dp(12));
        field.setBackground(shape(BG, 12, STROKE));
        panel.addView(field, new LinearLayout.LayoutParams(-1, -2));
        Button saveKey = action("Validar y guardar", DARK, ON_DARK, () -> saveApiKey(field));
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-1, -2);
        saveParams.topMargin = dp(11);
        panel.addView(saveKey, saveParams);
        button(panel, "Abrir Google AI Studio ↗", false, () -> open("https://aistudio.google.com/app/apikey"));
        space(content, 12);
        button(content, "Comprobar conexión", false, this::checkSettings);
        space(content, 20);
        line(content, "Repo Radar · Creado por Javier Gómez", 15, INK, LABEL, 2);
        button(content, "Ver autor y licencia en GitHub ↗", false,
            () -> open("https://github.com/ingjaviergomezm/RepoRadar#autor-y-condiciones-de-uso"));
    }

    private void showApiStatus(String status) {
        apiStatus = status;
        if (settingStatus != null) settingStatus.setText(SpanishText.readable(status));
    }

    private void pinHomeShortcut() {
        android.content.pm.ShortcutManager manager = getSystemService(android.content.pm.ShortcutManager.class);
        Intent launch = new Intent(Intent.ACTION_MAIN, null, this, RadarActivity.class)
            .addCategory(Intent.CATEGORY_LAUNCHER);
        android.content.pm.ShortcutInfo shortcut = new android.content.pm.ShortcutInfo.Builder(this, "repo-radar-home")
            .setShortLabel("Repo Radar")
            .setIcon(android.graphics.drawable.Icon.createWithResource(this, getApplicationInfo().icon))
            .setIntent(launch).build();
        if (!manager.isRequestPinShortcutSupported() || !manager.requestPinShortcut(shortcut, null))
            message("Busca Repo Radar en la lista de apps y arrastra el icono al inicio.");
    }

    private void checkSettings() {
        if (apiRequestRunning) return;
        showApiStatus("Comprobando el servidor…");
        worker.execute(() -> {
            try {
                JSONObject result = requestRadar("/settings", "GET", "", "", null, null, 8000);
                runOnUiThread(() -> {
                    if (apiRequestRunning) return;
                    showApiStatus("listo".equals(result.optString("estado"))
                        ? result.optBoolean("configurada") ? "Gemini tiene una clave guardada." : "Gemini todavía necesita una clave."
                        : result.optString("mensaje", "No se pudo consultar la configuración."));
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (!apiRequestRunning) {
                        showApiStatus("Conecta el Pixel por USB y revisa que el servidor de Radar esté activo.");
                    }
                });
            }
        });
    }

    private void saveApiKey(EditText field) {
        if (apiRequestRunning) return;
        String key = field.getText().toString().trim();
        if (!key.matches("[A-Za-z0-9_-]{20,180}")) {
            showApiStatus("Pega una clave de API de Gemini válida.");
            return;
        }
        byte[] payload = key.getBytes(StandardCharsets.UTF_8);
        field.setText("");
        apiRequestRunning = true;
        showApiStatus("Validando la clave con Google…");
        worker.execute(() -> {
            String resultMessage;
            try {
                JSONObject result = requestRadar("/settings", "POST", "", "text/plain; charset=utf-8",
                    null, payload, 20000);
                resultMessage = result.optString("mensaje", "No se pudo guardar la clave.");
            } catch (Exception error) {
                resultMessage = "No se pudo conectar con el servidor de Radar.";
            } finally {
                java.util.Arrays.fill(payload, (byte) 0);
            }
            String status = resultMessage;
            runOnUiThread(() -> {
                apiRequestRunning = false;
                showApiStatus(status);
            });
        });
    }

    private void renderLibrary() {
        LinearLayout header = row();
        content.addView(header, new LinearLayout.LayoutParams(-1, -2));
        header.addView(action("‹  " + (archiveOpen ? "Biblioteca" : "Inicio"), BG, INK,
            detailBack::onBackInvoked));
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (!archiveOpen) header.addView(action("Papelera", BG, INK, () -> {
            archiveOpen = true;
            render();
        }));
        space(content, 21);
        line(content, archiveOpen ? "Papelera" : "Biblioteca", 35, INK, DISPLAY, 12);
        if (!archiveOpen) {
            button(content, "Categoría · " + (categoryFilter < 0 ? "Todas"
                : RepositoryLibrary.CATEGORIES[categoryFilter]), false, () -> chooseFilter(false));
            button(content, "Color · " + (colorFilter < 0 ? "Todos"
                : RepositoryLibrary.COLORS[colorFilter]), false, () -> chooseFilter(true));
            space(content, 17);
        }
        List<JSONObject> entries = library.list(archiveOpen);
        LinearLayout results = column();
        if (!archiveOpen) {
            EditText search = new EditText(this);
            search.setSingleLine(true);
            search.setHint("Buscar por nombre o uso");
            search.setTextColor(INK);
            search.setHintTextColor(MUTED);
            search.setBackground(shape(0xff182528, 14, STROKE));
            search.setPadding(dp(14), dp(10), dp(14), dp(10));
            search.setText(libraryQuery);
            content.setFocusableInTouchMode(true);
            content.addView(search, new LinearLayout.LayoutParams(-1, -2));
            space(content, 14);
            search.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                public void afterTextChanged(android.text.Editable value) {}
                public void onTextChanged(CharSequence text, int start, int before, int count) {
                    libraryQuery = text.toString();
                    renderMatches(results, entries);
                }
            });
        }
        content.addView(results);
        renderMatches(results, entries);
    }

    private void renderMatches(LinearLayout results, List<JSONObject> entries) {
        results.removeAllViews();
        String[] terms = RepositoryLibrary.normalize(archiveOpen ? "" : libraryQuery).strip().split("\\s+");
        int visible = 0;
        for (int category = 0; category < RepositoryLibrary.CATEGORIES.length; category++) {
            if (!archiveOpen && categoryFilter >= 0 && categoryFilter != category) continue;
            boolean heading = false;
            for (JSONObject entry : entries) {
                if (RepositoryLibrary.category(entry) != category) continue;
                if (!archiveOpen && colorFilter >= 0 && RepositoryLibrary.color(entry) != colorFilter) continue;
                if (!archiveOpen && !RepositoryLibrary.matches(entry, terms)) continue;
                if (!heading) {
                    line(results, RepositoryLibrary.CATEGORIES[category], 21, INK, DISPLAY, 9);
                    heading = true;
                }
                renderRepositoryRow(results, entry);
                visible++;
            }
            if (heading) space(results, 10);
        }
        if (visible == 0) {
            LinearLayout empty = block(results, PANEL, 0);
            String message = archiveOpen ? "La papelera está vacía."
                : entries.isEmpty() ? "Los repositorios aparecerán aquí cuando analices una captura."
                : "Ningún repositorio coincide con los filtros.";
            line(empty, message, 15, MUTED, BODY, 0);
        }
    }

    private void chooseFilter(boolean byColor) {
        String[] values = byColor ? RepositoryLibrary.COLORS : RepositoryLibrary.CATEGORIES;
        String[] choices = new String[values.length + 1];
        choices[0] = byColor ? "Todos los colores" : "Todas las categorías";
        System.arraycopy(values, 0, choices, 1, values.length);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(byColor ? "Filtrar por color" : "Filtrar por categoría")
            .setSingleChoiceItems(choices, (byColor ? colorFilter : categoryFilter) + 1, (dialog, choice) -> {
                if (byColor) colorFilter = choice - 1;
                else categoryFilter = choice - 1;
                dialog.dismiss();
                render();
            }).setNegativeButton("Cerrar", null).show();
    }

    private void renderRepositoryRow(LinearLayout results, JSONObject entry) {
        LinearLayout card = row();
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        touch(card, 0xff182528, 8, STROKE);
        card.setFocusable(true);
        int color = RepositoryLibrary.color(entry);
        TextView mark = label("↗", 18, INK, LABEL);
        mark.setGravity(android.view.Gravity.CENTER);
        mark.setBackground(shape(RepositoryLibrary.tint(color), 12, 0));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        card.addView(mark, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout text = column();
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, -2, 1);
        textParams.leftMargin = dp(10);
        card.addView(text, textParams);
        line(text, RepositoryLibrary.name(entry), 16, INK, LABEL, 5);
        JSONObject repo = entry.optJSONObject("repo");
        if (RepositoryLibrary.hasOfficialSummary(repo)) {
            TextView preview = label(repo.optString("resumen_es"), 14, INK, BODY);
            preview.setMaxLines(2);
            preview.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.addView(preview);
            space(text, 5);
        }
        int count = entry.optJSONObject("sources").length();
        line(text, count + (count == 1 ? " fuente" : " fuentes") + "  ·  "
            + RepositoryLibrary.COLORS[color], 13, MUTED, BODY, 0);
        card.setOnClickListener(view -> {
            openedRepo = entry.optString("key");
            render();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        results.addView(card, params);
    }

    private void renderRepository(JSONObject entry) {
        JSONObject repo = entry.optJSONObject("repo");
        boolean archived = entry.optBoolean("archived");
        String key = entry.optString("key");
        String url = repo.optString("url");
        boolean official = RepositoryLibrary.hasOfficialSummary(repo);
        boolean canRefresh = key.startsWith("github:") && !url.isEmpty();
        if (!archived && !official && canRefresh && !repoRefresh.containsKey(key)) {
            refreshRepository(entry);
        }
        String back = archiveOpen ? "Papelera" : screen == Screen.LIBRARY ? "Biblioteca" : "Análisis";
        Button backButton = action("‹  " + back, BG, INK, detailBack::onBackInvoked);
        LinearLayout navigation = row();
        content.addView(navigation);
        navigation.addView(backButton);
        navigation.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        navigation.addView(action("Compartir", ACCENT, ON_DARK, () -> shareRepository(repo)));
        space(content, 22);
        line(content, RepositoryLibrary.name(entry), 32, INK, DISPLAY, 9);
        line(content, archived ? "En papelera" : repo.optString("verificacion"), 14, MUTED, LABEL, 12);

        if (!archived) {
            button(content, "Categoría · " + RepositoryLibrary.CATEGORIES[RepositoryLibrary.category(entry)],
                false, () -> editRepository(entry, false));
            int color = RepositoryLibrary.color(entry);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(9);
            content.addView(action("Marca · " + RepositoryLibrary.COLORS[color], RepositoryLibrary.tint(color),
                INK, () -> editRepository(entry, true)), params);
            space(content, 17);
        }
        line(content, "Resumen del repositorio", 23, INK, DISPLAY, 9);
        String refresh = repoRefresh.getOrDefault(key, "");
        if (official) {
            line(content, "Basado en la documentación de GitHub", 13, MUTED, LABEL, 8);
            renderRepositoryNotes(content, repo);
        } else if (refresh.isEmpty()) {
            line(content, canRefresh ? "Resumen en español pendiente."
                : "Radar necesita identificar el repositorio en GitHub para generar su resumen individual.",
                15, MUTED, BODY, 8);
        }
        if (!refresh.isEmpty()) line(content, refresh, 15, MUTED, BODY, 8);
        if (canRefresh && !archived && !CONSULTING_REPO.equals(refresh)) {
            button(content, official ? "Actualizar resumen de GitHub" : "Reintentar resumen de GitHub",
                false, () -> {
                    refreshRepository(entry);
                    render();
                });
        }
        if (!url.isEmpty()) button(content, "Abrir en GitHub ↗", false, () -> open(url));

        space(content, 23);
        line(content, "Fuentes", 23, INK, DISPLAY, 10);
        JSONObject sources = entry.optJSONObject("sources");
        Iterator<String> ids = sources.keys();
        while (ids.hasNext()) {
            JSONObject citation = sources.optJSONObject(ids.next());
            if (citation == null) continue;
            LinearLayout source = block(content, 0xff182528, STROKE);
            line(source, citation.optString("title"), 16, INK, LABEL, 6);
            String detail = citation.optString("platform");
            String moment = citation.optString("moment");
            String material = citation.optString("material");
            if (!moment.isBlank()) detail += "  ·  " + moment;
            if (material.equals("Imagen adjunta")) detail += "  ·  Captura";
            line(source, detail, 13, MUTED, BODY, 1);
            String original = citation.optString("url");
            if (!original.isEmpty()) button(source, "Abrir fuente original ↗", false, () -> open(original));
            else if (find(citation.optString("capture")) != null) button(source, "Ver análisis guardado", false, () -> {
                screen = Screen.HISTORY;
                archiveOpen = false;
                historyTrash = find(citation.optString("capture")).optBoolean("captureArchived");
                openedRepo = null;
                opened = citation.optString("capture");
                render();
            });
            space(content, 8);
        }
        button(content, archived ? "Restaurar repositorio" : "Mover a papelera", false, () -> {
            if (archived) setArchived(entry, false);
            else confirmTrash(entry);
        });
    }

    private void shareRepository(JSONObject repo) {
        String title = SpanishText.readable(repo.optString("nombre").strip());
        String summary = RepositoryLibrary.hasOfficialSummary(repo)
            ? SpanishText.readable(repo.optString("resumen_es").strip()) : "Resumen individual pendiente.";
        String url = repo.optString("url").strip();
        String body = title + "\n\n" + summary + "\n\n"
            + (url.isEmpty() ? "Enlace de GitHub pendiente de confirmar." : url)
            + "\n\nCompartido desde Repo Radar. Una App de https://github.com/ingjaviergomezm";
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .putExtra(Intent.EXTRA_TEXT, body);
        startActivity(Intent.createChooser(send, "Compartir repositorio"));
    }

    private void refreshRepository(JSONObject entry) {
        String key = entry.optString("key");
        if (CONSULTING_REPO.equals(repoRefresh.get(key))) return;
        String name = RepositoryLibrary.name(entry);
        repoRefresh.put(key, CONSULTING_REPO);
        worker.execute(() -> {
            try {
                JSONObject result = postRadar("/repository", name, "application/octet-stream", null, 65000);
                runOnUiThread(() -> {
                    JSONObject refreshed = result.optJSONObject("repo");
                    if ("listo".equals(result.optString("estado")) && refreshed != null
                        && RepositoryLibrary.hasOfficialSummary(refreshed)) {
                        library.updateOfficialSummary(entry, refreshed);
                        repoRefresh.remove(key);
                    } else {
                        repoRefresh.put(key, result.optString("mensaje", "No se pudo actualizar el resumen."));
                    }
                    if (key.equals(openedRepo)) render();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    repoRefresh.put(key, "No se pudo consultar el servidor de Radar.");
                    if (key.equals(openedRepo)) render();
                });
            }
        });
    }

    private void editRepository(JSONObject entry, boolean editColor) {
        String[] choices = editColor ? RepositoryLibrary.COLORS : RepositoryLibrary.CATEGORIES;
        int current = editColor ? RepositoryLibrary.color(entry) : RepositoryLibrary.category(entry);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(editColor ? "Marca de color" : "Categoría del repositorio")
            .setSingleChoiceItems(choices, current, (window, choice) -> {
                RepositoryLibrary.put(entry, editColor ? "color" : "category", choice);
                library.save();
                window.dismiss();
                render();
            }).setNegativeButton("Cancelar", null);
        if (!editColor && entry.has("category")) dialog.setNeutralButton("Usar automática", (window, which) -> {
            entry.remove("category");
            library.save();
            render();
        });
        dialog.show();
    }

    private static String sourceName(JSONObject item) {
        String domain = Uri.parse(findLink(item.optString("text"))).getHost();
        if (domain == null) return item.has("attachment") ? "Adjunto" : "Nota";
        domain = domain.toLowerCase(java.util.Locale.ROOT);
        if (domain.equals("tiktok.com") || domain.endsWith(".tiktok.com")) return "TikTok";
        if (domain.equals("instagram.com") || domain.endsWith(".instagram.com")) return "Instagram";
        if (domain.equals("github.com") || domain.endsWith(".github.com")) return "GitHub";
        if (domain.equals("youtu.be") || domain.equals("youtube.com") || domain.endsWith(".youtube.com")) return "YouTube";
        if (domain.equals("x.com") || domain.endsWith(".x.com") || domain.equals("twitter.com")) return "X";
        return domain.replaceFirst("^www\\.", "");
    }

    private static boolean supportsLinkAnalysis(JSONObject item) {
        String source = sourceName(item);
        if (source.equals("TikTok") || source.equals("YouTube") || source.equals("X")) return true;
        return source.equals("Instagram") && findLink(item.optString("text")).contains("/reel");
    }

    private static boolean needsAttachment(JSONObject item) {
        return "adjuntar".equals(item.optString("analysisState"))
            || item.optString("status").startsWith("Enlace guardado. Adjunta el video");
    }

    private static String shortStatus(JSONObject item) {
        String status = item.optString("status");
        if (status.startsWith("Analizando") || status.startsWith("Copiando")) return status;
        if (needsAttachment(item)) return item.optBoolean("linkTried") ? "Video pendiente" : "Enlace guardado";
        if ("configurar".equals(item.optString("analysisState"))) return "Falta configurar Gemini";
        if (!"Ficha lista".equals(status) && item.has("analysisState")) return "Revisar";
        if (item.has("card")) return "Ficha lista";
        return "Guardado";
    }

    private JSONObject find(String id) {
        for (JSONObject item : records) if (item.optString("id").equals(id)) return item;
        return null;
    }

    private static String directRepo(JSONObject item) {
        String text = item.optString("text").strip();
        String link = findLink(text);
        if (!text.equals(link) || item.has("attachment")) return "";
        Uri uri = Uri.parse(link);
        if (!"github.com".equalsIgnoreCase(uri.getHost()) && !"www.github.com".equalsIgnoreCase(uri.getHost())) return "";
        List<String> parts = uri.getPathSegments();
        if (parts.size() < 2) return "";
        String name = parts.get(0) + "/" + parts.get(1).replaceFirst("\\.git$", "");
        return name.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+") ? name : "";
    }

    private static String title(JSONObject item) {
        JSONObject card = item.optJSONObject("card");
        if (card != null && !card.optString("titulo").isBlank()) return card.optString("titulo");
        String directName = directRepo(item);
        if (!directName.isEmpty()) return directName;
        String shared = item.optString("text");
        String link = findLink(shared);
        String excerpt = (link.isEmpty() ? shared : shared.replace(link, "")).strip();
        if (!excerpt.isBlank()) return excerpt.substring(0, Math.min(86, excerpt.length()));
        if (!link.isEmpty()) {
            Uri uri = Uri.parse(link);
            String last = uri.getLastPathSegment();
            String source = sourceName(item);
            if (last != null && !last.isBlank()) {
                String shortId = last.length() > 18 ? "…" + last.substring(last.length() - 9) : last;
                return (source.equals("TikTok") ? "Video" : "Publicación") + " · " + shortId;
            }
            return source;
        }
        return "Archivo compartido";
    }

    private void renderRecord(JSONObject item) {
        LinearLayout header = row();
        content.addView(header, new LinearLayout.LayoutParams(-1, -2));
        header.addView(action(historyTrash ? "‹  Papelera" : "‹  Histórico", BG, INK, detailBack::onBackInvoked));
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (!item.optBoolean("captureArchived")) header.addView(action("＋  Nuevo enlace", BG, INK, this::manualEntry));
        space(content, 23);
        line(content, sourceName(item).toUpperCase(java.util.Locale.ROOT), 12, MUTED, LABEL, 9);
        line(content, title(item), 32, INK, DISPLAY, 17);
        String status = item.optString("status");
        String original = findLink(item.optString("text"));
        JSONObject card = item.optJSONObject("card");
        if (item.optBoolean("captureArchived")) {
            line(content, "Captura en papelera", 15, MUTED, LABEL, 9);
            button(content, "Restaurar captura", true, () -> setCaptureArchived(item, false));
            if (!original.isEmpty()) button(content, "Abrir publicación original ↗", false, () -> open(original));
            if (card != null) {
                space(content, 17);
                renderAnalysis(card, item.optString("id"));
            }
            return;
        }
        boolean busy = status.equals("Analizando…") || status.equals("Copiando adjunto…");
        if (!directRepo(item).isEmpty() && !busy) {
            if (card != null) renderAnalysis(card, item.optString("id"));
            else line(content, status.startsWith("Guardado") ? "Lee el resumen en español y descubre usos documentados de este proyecto." : status,
                15, MUTED, BODY, 10);
            button(content, card == null ? "Analizar repositorio" : "Actualizar análisis", card == null, () -> analyze(item));
            button(content, "Abrir en GitHub ↗", false, () -> open(original));
            return;
        }
        if (!busy && !needsAttachment(item) && card != null && supportsLinkAnalysis(item)
            && "Imagen adjunta".equals(card.optString("fuente"))) {
            LinearLayout fromImage = block(content, PANEL, 0);
            line(fromImage, "Esta ficha proviene de una captura", 15, INK, LABEL, 3);
            button(fromImage, "Analizar enlace original", true, () -> analyze(item, false));
            space(content, 17);
        }
        if (needsAttachment(item) && !busy) {
            LinearLayout pending = block(content, 0xff203d36, 0);
            boolean tried = item.optBoolean("linkTried");
            line(pending, tried ? "Video pendiente" : "Enlace guardado", 23, INK, DISPLAY, 8);
            line(pending, tried ? status
                : "Radar puede intentar abrir el video desde su enlace. También puedes añadir el archivo completo.",
                15, MUTED, BODY, 6);
            if (supportsLinkAnalysis(item) && !tried) button(pending, "Analizar enlace", true, () -> analyze(item, false));
            button(pending, "Seleccionar video", tried, () -> pick(item, "video/*"));
            if (supportsLinkAnalysis(item) && tried) button(pending, "Reintentar enlace", false, () -> analyze(item, false));
            button(pending, "Añadir solo una captura", false, () -> pick(item, "image/*"));
        } else if (busy || card == null || !"Ficha lista".equals(status)) {
            LinearLayout progress = block(content, PANEL, 0);
            line(progress, status, 15, INK, LABEL, 0);
            if (busy) {
                space(progress, 10);
                android.widget.ProgressBar indicator = new android.widget.ProgressBar(
                    this, null, android.R.attr.progressBarStyleHorizontal);
                indicator.setIndeterminate(true);
                indicator.setIndeterminateTintList(ColorStateList.valueOf(DARK));
                progress.addView(indicator, new LinearLayout.LayoutParams(-1, dp(4)));
            }
        }
        if (card != null) renderAnalysis(card, item.optString("id"));
        if (!busy && !needsAttachment(item)) {
            String mime = item.optString("mime");
            String analysisLabel = mime.startsWith("video/") ? "Analizar video"
                : mime.startsWith("image/") ? "Analizar captura" : supportsLinkAnalysis(item) ? "Analizar enlace" : "Analizar ahora";
            button(content, card == null ? analysisLabel : "Actualizar análisis", card == null, () -> analyze(item));
            if (mime.startsWith("image/") && supportsLinkAnalysis(item) && card == null) {
                button(content, "Analizar enlace original", false, () -> analyze(item, false));
            }
            button(content, mime.startsWith("video/") ? "Cambiar video" : "Seleccionar video", false, () -> pick(item, "video/*"));
            if (!mime.startsWith("video/")) button(content, "Añadir solo una captura", false, () -> pick(item, "image/*"));
        }
        if (!original.isEmpty()) button(content, "Abrir publicación original ↗", false, () -> open(original));
    }

    private void renderAnalysis(JSONObject card, String captureId) {
        line(content, card.optString("fuente"), 13, MUTED, LABEL, 8);
        line(content, card.optString("alcance"), 14, MUTED, BODY, 10);
        line(content, card.optString("resumen"), 17, INK, BODY, 18);
        String step = card.optString("siguiente_paso");
        if (!step.isBlank()) {
            LinearLayout next = block(content, 0xff203d36, 0);
            line(next, "Para probar", 20, INK, DISPLAY, 7);
            line(next, step, 15, INK, BODY, 0);
            space(content, 20);
        }
        JSONArray evidence = card.optJSONArray("evidencia");
        if (evidence != null && evidence.length() > 0) {
            line(content, "Momentos del contenido", 23, INK, DISPLAY, 9);
            for (int index = 0; index < evidence.length(); index++) {
                JSONObject item = evidence.optJSONObject(index);
                if (item == null) continue;
                LinearLayout entry = block(content, 0xff182528, STROKE);
                String meta = (item.optString("momento") + "  " + item.optString("tipo")).trim();
                line(entry, meta, 13, MUTED, LABEL, 6);
                line(entry, item.optString("detalle"), 15, INK, BODY, 0);
                space(content, 7);
            }
        }
        line(content, "Repositorios", 23, INK, DISPLAY, 9);
        JSONArray repos = card.optJSONArray("repositorios");
        if (repos == null || repos.length() == 0) {
            line(content, "No se identificaron repositorios en el material analizado.", 15, MUTED, BODY, 10);
        } else {
            int visible = 0;
            for (int index = 0; index < repos.length(); index++) {
                JSONObject repo = repos.optJSONObject(index);
                if (repo == null) continue;
                String key = RepositoryLibrary.key(repo, captureId);
                JSONObject indexed = library.get(key);
                if (indexed != null && indexed.optBoolean("archived")) continue;
                visible++;
                LinearLayout entry = block(content, 0xff182528, STROKE);
                line(entry, repo.optString("nombre"), 17, INK, LABEL, 6);
                String metadata = repo.optString("verificacion", "Verificado en GitHub");
                String version = repo.optString("version");
                String moment = repo.optString("momento");
                if (!version.isBlank()) metadata += "  ·  " + version;
                if (!moment.isBlank()) metadata += "  ·  " + moment;
                line(entry, metadata, 13, MUTED, LABEL, 7);
                renderRepositoryNotes(entry, repo);
                if (indexed != null) {
                    entry.setOnLongClickListener(view -> {
                        confirmTrash(indexed);
                        return true;
                    });
                    int color = RepositoryLibrary.color(indexed);
                    String caption = color == 0 ? "Ver ficha del repositorio"
                        : "Ver ficha · " + RepositoryLibrary.COLORS[color];
                    entry.addView(action(caption, RepositoryLibrary.tint(color), INK, () -> {
                        openedRepo = key;
                        render();
                    }), new LinearLayout.LayoutParams(-1, -2));
                }
                space(content, 9);
            }
            if (visible == 0) line(content, "Estos repositorios están en la papelera de la biblioteca.", 15, MUTED, BODY, 10);
        }
    }

    private void renderRepositoryNotes(LinearLayout parent, JSONObject repo) {
        String summary = repo.optString("resumen_es");
        String context = repo.optString("contexto_video");
        if (!summary.isBlank()) line(parent, summary, 15, INK, BODY, 8);
        else if (!context.isBlank()) line(parent, "Según la fuente: " + context, 15, INK, BODY, 8);
        else line(parent, "Resumen en español pendiente.", 15, MUTED, BODY, 8);
        JSONArray examples = repo.optJSONArray("ejemplos");
        if (examples != null && examples.length() > 0) {
            line(parent, "Ejemplos de uso", 14, INK, LABEL, 6);
            for (int example = 0; example < examples.length(); example++) {
                line(parent, "• " + examples.optString(example), 15, INK, BODY, 8);
            }
        } else {
            line(parent, "Sin ejemplos respaldados por la documentación.", 13, MUTED, BODY, 7);
        }
    }

    private void open(String value) {
        Uri uri = Uri.parse(value);
        if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
        catch (android.content.ActivityNotFoundException error) { message("No hay una app para abrir el enlace."); }
    }

    private void manualEntry() {
        EditText field = new EditText(this);
        field.setHint("https://…");
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Pegar nuevo enlace").setView(field)
            .setPositiveButton("Guardar", (currentDialog, which) -> saveCapture(field.getText().toString().trim(), null, null))
            .setNegativeButton("Cancelar", null).setNeutralButton("Pegar", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
            android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
            android.content.ClipData clip = clipboard.getPrimaryClip();
            CharSequence value = clip != null && clip.getItemCount() > 0
                ? clip.getItemAt(0).coerceToText(this) : null;
            if (value == null || value.toString().isBlank()) {
                message("Copia un enlace y vuelve a tocar Pegar.");
                return;
            }
            field.setText(value);
            field.setSelection(field.length());
        });
    }

    private void pick(JSONObject item, String mediaType) {
        attaching = item.optString("id");
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(mediaType)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
        startActivityForResult(intent, 1);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 1) return;
        JSONObject item = find(attaching);
        attaching = null;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (item != null) attach(item, data.getData(), null);
    }

    private void message(String value) {
        Toast.makeText(this, value, Toast.LENGTH_SHORT).show();
    }
}
