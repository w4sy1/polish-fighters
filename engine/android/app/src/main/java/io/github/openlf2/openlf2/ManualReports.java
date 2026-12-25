package io.github.openlf2.openlf2;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;

/** Explicit manual submissions, independent of automatic crash-report consent. */
final class ManualReports {
    private static final int MAX_PENDING = 24;
    private static final long WAIT_MS = 20_000, RECEIPT_MS = 86_400_000;
    private static final String[] CATEGORIES = {"Awaria gry / crash", "Błąd graficzny", "Sterowanie",
        "Postacie i umiejętności", "Kombosy", "Rozgrywka", "Kampania", "Multiplayer i połączenia sieciowe",
        "Moduły gry", "Dźwięk i muzyka", "Interfejs użytkownika", "Wydajność", "Profile i zapisy gry", "Inne"};
    private static final ScheduledExecutorService WORKER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "PF-manual-report-upload");
        thread.setDaemon(true);
        return thread;
    });
    private static boolean started;
    private ManualReports() {}

    interface Transport { JSONObject post(JSONObject body) throws Exception; }
    private static File directory(Context context) {
        return new File(context.getFilesDir(), "diagnostics/manual-outbox");
    }
    private static String reference(String ref) {
        if (ref == null || !ref.matches("[A-Za-z0-9_-]{8,64}")) throw new IllegalArgumentException("Invalid report reference");
        return ref;
    }
    private static JSONObject read(File file) throws Exception {
        try (InputStream input = new AtomicFile(file).openRead()) {
            return new JSONObject(new String(GameDiagnostics.readLimited(input), StandardCharsets.UTF_8));
        }
    }
    private static void write(File file, JSONObject data) throws Exception {
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream output = atomic.startWrite();
        try { output.write(data.toString().getBytes(StandardCharsets.UTF_8)); atomic.finishWrite(output); }
        catch (Exception error) { atomic.failWrite(output); throw error; }
    }
    static synchronized void start(Context context) {
        if (started) return;
        started = true;
        Context app = context.getApplicationContext();
        WORKER.scheduleWithFixedDelay(() -> drain(app, CrashReporter::post), 0, 30, TimeUnit.SECONDS);
    }
    static String enqueue(Context context, String json) throws Exception {
        String ref = store(context, json);
        Context app = context.getApplicationContext();
        start(app);
        WORKER.execute(() -> drain(app, CrashReporter::post));
        return ref;
    }
    // Separate storage from scheduling so persistence and replay can be tested without network.
    static synchronized String store(Context context, String json) throws Exception {
        if (json == null || json.getBytes(StandardCharsets.UTF_8).length > 8192) throw new IllegalArgumentException("Report too large");
        JSONObject source = new JSONObject(json);
        String ref = reference(source.getString("client_ref"));
        JSONObject data = new JSONObject();
        data.put("client_ref", ref);
        data.put("platform", "android");
        for (String field : new String[]{"category", "title", "description", "steps", "player", "version", "module", "logs"}) {
            int limit = field.equals("description") ? 1800 : field.equals("logs") ? 3000
                : field.equals("steps") ? 1200 : field.equals("title") ? 120
                : field.equals("player") ? 24 : field.equals("version") ? 32 : field.equals("module") ? 40 : 80;
            data.put(field, CrashReporter.capped(source.optString(field, ""), limit));
        }
        if (data.getString("title").trim().isEmpty() || data.getString("description").trim().isEmpty()
            || !Arrays.asList(CATEGORIES).contains(data.getString("category"))) throw new IllegalArgumentException("Incomplete report");
        while (data.toString().getBytes(StandardCharsets.UTF_8).length > 7900) {
            String logs = data.getString("logs");
            if (logs.length() <= 100) throw new IllegalArgumentException("Report too large");
            data.put("logs", CrashReporter.capped(logs, logs.length() / 2));
        }
        File dir = directory(context);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Cannot create outbox");
        File pending = new File(dir, ref + ".json");
        if (pending.isFile() || new File(dir, ref + ".sent").isFile()) return ref;
        File[] files = dir.listFiles((d, n) -> n.endsWith(".json"));
        if (files == null || files.length >= MAX_PENDING) throw new IllegalStateException("Manual outbox full");
        write(pending, data);
        return ref;
    }
    static synchronized String status(Context context, String ref) throws Exception {
        reference(ref);
        File dir = directory(context);
        File sent = new File(dir, ref + ".sent");
        if (sent.isFile()) return read(sent).toString();
        File pending = new File(dir, ref + ".json");
        if (!pending.isFile()) throw new IllegalStateException("Missing report");
        if (System.currentTimeMillis() - pending.lastModified() < WAIT_MS) return "pending";
        return new JSONObject().put("ok", true).put("queued", true).toString();
    }
    static void drain(Context context, Transport transport) {
        try {
            File[] files = directory(context).listFiles();
            if (files == null) return;
            Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File file : files) {
                String name = file.getName();
                if (name.endsWith(".sent")) {
                    if (System.currentTimeMillis() - file.lastModified() >= RECEIPT_MS) new AtomicFile(file).delete();
                    continue;
                }
                if (!name.endsWith(".json")) continue;
                String ref = reference(name.substring(0, name.length() - 5));
                File receipt = new File(file.getParentFile(), ref + ".sent");
                if (receipt.isFile()) { new AtomicFile(file).delete(); continue; }
                JSONObject response = transport.post(read(file));
                if (response == null || !response.optBoolean("ok", false)
                    || !response.optString("report", "").matches("PF-BUG-[0-9]+")) return;
                JSONObject ack = new JSONObject().put("ok", true).put("report", response.getString("report"))
                    .put("duplicate", response.optBoolean("duplicate", false));
                synchronized (ManualReports.class) {
                    write(receipt, ack); // server acknowledgement before removing the durable request
                    new AtomicFile(file).delete();
                }
                GameDiagnostics.write(context, "manual-upload-status.txt", "Raport ręczny dostarczony: " + ack.getString("report"));
                return; // one report per drain, respects the existing server throttle
            }
        } catch (Exception ignored) { /* Connectivity failure: retry after 30s or next launch. */ }
    }
}
