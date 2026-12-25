package io.github.openlf2.openlf2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** Private, bounded outbox; only sends after the player's one-time opt-in. No webhook in the APK. */
final class CrashReporter {
    private static final String ENDPOINT =
        "https://www.projektocalenie.pl/projekty/polish-fighters/api/v1/bug-report";
    private static final String PREFS = "diagnostic-reporting";
    static final String AUDIO_WARNING_KIND = "Missing sound (game continued)";
    static final String SPRITE_WARNING_KIND = "Invalid sprite (game continued)";
    private static final int MAX_PENDING = 48;
    private static final long DEDUP_MS = 10 * 60 * 1000;
    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "PF-diagnostic-upload");
        thread.setDaemon(true);
        return thread;
    });
    private static boolean started;
    private static boolean asking;
    private CrashReporter() {}

    static String capped(String value, int limit) {
        String clean = GameDiagnostics.redact(value == null ? "" : value)
            .replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", " ");
        if (clean.length() <= limit) return clean;
        int end = limit - 3;
        if (Character.isHighSurrogate(clean.charAt(end - 1))) --end;
        return clean.substring(0, end) + "...";
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static File outbox(Context context) {
        return new File(context.getFilesDir(), "diagnostics/outbox");
    }

    static boolean enabled(Context context) { return prefs(context).getBoolean("enabled", false); }

    /** Existing diagnostics dialog offers this again so the player can revoke or grant consent. */
    static synchronized void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean("decided", true).putBoolean("enabled", enabled).apply();
        if (enabled) kick(context);
        else {
            File[] pending = outbox(context).listFiles((dir, name) -> name.endsWith(".json"));
            if (pending != null) for (File file : pending) new AtomicFile(file).delete();
        }
    }

    static void askConsent(Activity activity) {
        if (prefs(activity).getBoolean("decided", false) || asking || activity.isFinishing()) return;
        File legacy = new File(activity.getFilesDir(), "diagnostics/report-state.json");
        if (legacy.isFile()) try (InputStream input = new java.io.FileInputStream(legacy)) {
            JSONObject old = new JSONObject(new String(GameDiagnostics.readLimited(input), StandardCharsets.UTF_8));
            if (old.optBoolean("opt_out", false)) { setEnabled(activity, false); return; }
        } catch (Exception ignored) { /* undecided: ask, never implicitly enable */ }
        asking = true;
        new AlertDialog.Builder(activity)
            .setTitle("Diagnostyka / Diagnostics")
            .setMessage("Automatycznie wysyłać raporty błędów gry na Discord przez serwer Polish Fighters? "
                + "Tylko informacje techniczne: wersja, moduł, etap, przyczyna i ograniczony stos błędu. "
                + "Pełny log pozostaje na telefonie. Zgodę można zmienić w Diagnostyce.")
            .setPositiveButton("Włącz", (dialog, which) -> setEnabled(activity, true))
            .setNegativeButton("Nie", (dialog, which) -> setEnabled(activity, false))
            .setOnDismissListener(dialog -> asking = false)
            .show();
    }

    static synchronized void start(Context context) {
        if (started) return;
        started = true;
        Context app = context.getApplicationContext();
        WORKER.scheduleWithFixedDelay(() -> drain(app), 0, 30, TimeUnit.SECONDS);
    }

    private static void kick(Context context) {
        Context app = context.getApplicationContext();
        WORKER.execute(() -> drain(app));
    }

    private static String hash(String value) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder text = new StringBuilder();
        for (byte b : bytes) text.append(String.format(Locale.ROOT, "%02x", b & 255));
        return text.toString();
    }

    static JSONObject payload(String kind, String module, String reason, String context, String trace,
                              String version, String reference) throws Exception {
        JSONObject data = new JSONObject();
        data.put("category", AUDIO_WARNING_KIND.equals(kind) ? "Dźwięk i muzyka"
            : SPRITE_WARNING_KIND.equals(kind) ? "Błąd graficzny" : "Awaria gry / crash");
        data.put("title", capped("Automatyczny raport: " + kind, 120));
        data.put("description", capped(capped(reason, 400) + "\n" + capped(context, 850), 1251));
        data.put("logs", capped(trace, 2600));
        data.put("platform", "android");
        data.put("version", capped(version, 32));
        data.put("module", capped(module, 40));
        data.put("client_ref", reference);
        // API body limit is 8192 UTF-8 bytes, not Java characters.
        while (data.toString().getBytes(StandardCharsets.UTF_8).length > 7900) {
            String logs = data.getString("logs");
            if (logs.length() > 100) data.put("logs", capped(logs, logs.length() / 2));
            else data.put("description", capped(data.getString("description"), data.getString("description").length() / 2));
        }
        return data;
    }

    /** Called at the error boundary before a profile fallback can overwrite Lua session context. */
    static synchronized boolean record(Context context, String kind, String module, String reason,
                                       String details, boolean preferCrashContext) {
        try {
            Context app = context.getApplicationContext();
            JSONObject state = GameDiagnostics.gameContext(app, preferCrashContext, module);
            if (module == null || module.isEmpty()) module = state.optString("profile", "");
            String info = GameDiagnostics.technicalContext(app, state);
            String trace = state.optString("traceback", "");
            // Stale Lua traceback must not replace the real native/Java failure.
            if (trace.isEmpty() || !preferCrashContext) trace = details;
            else if (!reason.contains(trace.split("\n", 2)[0]) && !trace.contains(reason)) {
                state = GameDiagnostics.gameContext(app, false, module);
                info = GameDiagnostics.technicalContext(app, state);
                trace = details;
            }
            String report = kind + "\n" + module + "\n" + reason + "\n" + info + "\n" + trace;
            GameDiagnostics.write(app, "engine-last.txt", report);
            // Do not store uploads for players who explicitly declined. Offline logs still work.
            if (prefs(app).getBoolean("decided", false) && !enabled(app)) return true;
            String key = hash(kind + "\n" + module + "\n" + state.optString("stage")
                + "\n" + capped(reason, 1200).replaceAll("0[xX][0-9a-fA-F]+", "0xADDR"));
            long now = System.currentTimeMillis();
            File directory = outbox(app);
            if (!directory.isDirectory() && !directory.mkdirs()) return false;
            File file = new File(directory, key + ".json");
            if (file.isFile()) return true; // pending retry has the original idempotency key
            File sent = new File(directory, key + ".sent");
            if (sent.isFile() && now - sent.lastModified() < DEDUP_MS) return true;
            File[] pending = directory.listFiles((dir, name) -> name.endsWith(".json"));
            if (pending == null || pending.length >= MAX_PENDING) {
                GameDiagnostics.write(app, "upload-status.txt", "Kolejka raportów pełna; ostatni błąd zapisano lokalnie.");
                return false;
            }
            JSONObject data = payload(kind, module, reason, info, trace, GameDiagnostics.version(app),
                "auto-" + UUID.randomUUID().toString());
            AtomicFile atomic = new AtomicFile(file);
            FileOutputStream output = atomic.startWrite();
            try {
                output.write(data.toString().getBytes(StandardCharsets.UTF_8));
                atomic.finishWrite(output);
            } catch (Exception error) { atomic.failWrite(output); throw error; }
            if (enabled(app)) kick(app);
            return true;
        } catch (Exception ignored) { return false; }
    }

    static JSONObject post(JSONObject data) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(12000);
            connection.setDoOutput(true);
            byte[] body = data.toString().getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(body.length);
            try (java.io.OutputStream out = connection.getOutputStream()) { out.write(body); }
            if (connection.getResponseCode() != 200) return null;
            try (InputStream input = connection.getInputStream()) {
                return new JSONObject(new String(GameDiagnostics.readLimited(input), StandardCharsets.UTF_8));
            }
        } finally { connection.disconnect(); }
    }

    private static void drain(Context context) {
        try {
            if (!enabled(context)) return;
            File directory = outbox(context);
            File[] files = directory.listFiles();
            if (files == null) return;
            Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File file : files) {
                if (file.getName().endsWith(".sent")) {
                    if (System.currentTimeMillis() - file.lastModified() >= DEDUP_MS) file.delete();
                    continue;
                }
                if (!file.getName().endsWith(".json") || !enabled(context)) continue;
                JSONObject data;
                try (InputStream input = new AtomicFile(file).openRead()) {
                    data = new JSONObject(new String(GameDiagnostics.readLimited(input), StandardCharsets.UTF_8));
                }
                if (!enabled(context)) return;
                JSONObject response = post(data);
                if (response == null || !response.optBoolean("ok", false)) return; // retry later
                File sent = new File(directory, file.getName().replace(".json", ".sent"));
                try (FileOutputStream out = new FileOutputStream(sent)) { out.write(1); }
                file.delete(); // acknowledge only after positive response from the server
                GameDiagnostics.write(context, "upload-status.txt", "Raport dostarczony do serwera Discord.");
                // Let the server's existing per-IP throttle protect the channel; no burst loop on failure.
            }
        } catch (Exception ignored) { /* Network failures never stop gameplay; retry later. */ }
    }
}
