package io.github.openlf2.openlf2;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.json.JSONArray;

/** Bounded, private, offline reports. Upload is handled separately after consent. */
final class GameDiagnostics {
    private static boolean installed;
    private static final int LIMIT = 65536;
    static String redact(String text) {
        return text.replaceAll("https?://\\S+", "[URL]")
            .replaceAll("(?i)Bearer\\s+\\S+", "Bearer [REDACTED]")
            .replaceAll("(?i)(token|password|secret|authorization)([\\x22\\x27]?\\s*[:=]\\s*[\\x22\\x27]?)\\S+", "$1$2[REDACTED]")
            .replaceAll("(?i)\\b[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}\\b", "[EMAIL]")
            .replaceAll("(?<![\\d.])(?:[0-9]{1,3}\\.){3}[0-9]{1,3}(?![\\d.])", "[IP]")
            .replaceAll("(?i)(/storage/emulated/\\d+/|/sdcard/)[^\\s]+", "[USER_PATH]");
    }
    static void write(Context context, String name, String text) {
        File directory = new File(context.getFilesDir(), "diagnostics");
        if (!directory.isDirectory() && !directory.mkdirs()) return;
        AtomicFile file = new AtomicFile(new File(directory, name));
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            String safe = redact(text);
            output.write(utf8Bounded(safe));
            file.finishWrite(output);
        } catch (Exception error) { if (output != null) file.failWrite(output); }
    }
    private static byte[] utf8Bounded(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= LIMIT) return bytes;
        int end = LIMIT;
        while ((bytes[end] & 0xC0) == 0x80) --end;
        return java.util.Arrays.copyOf(bytes, end);
    }
    static synchronized void install(Context context) {
        if (installed) return;
        installed = true;
        Context app = context.getApplicationContext();
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter stack = new StringWriter(); error.printStackTrace(new PrintWriter(stack));
                write(app, "java-last.txt", header(app) + "\n" + stack);
                AppLogcat.flush(app);
                CrashReporter.record(app, "Java / uncaught exception", "", error.toString(),
                    stack.toString(), false);
            } finally {
                if (previous != null) previous.uncaughtException(thread, error);
                else { android.os.Process.killProcess(android.os.Process.myPid()); System.exit(10); }
            }
        });
        CrashReporter.start(app);
        ManualReports.start(app);
        if (Build.VERSION.SDK_INT >= 30) collectExit(app);
        AppLogcat.start(app);
    }
    static String version(Context context) {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; }
        catch (Exception ignored) { return "unknown"; }
    }
    private static String header(Context context) {
        return "Polish Fighters " + version(context) + "\nAndroid " + Build.VERSION.RELEASE
            + " / SDK " + Build.VERSION.SDK_INT + "\nDevice: " + Build.MANUFACTURER + " " + Build.MODEL;
    }
    @android.annotation.TargetApi(30)
    private static void collectExit(Context context) {
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(null, 0, 4)) {
                int reason = exit.getReason();
                if (reason != ApplicationExitInfo.REASON_CRASH && reason != ApplicationExitInfo.REASON_CRASH_NATIVE
                    && reason != ApplicationExitInfo.REASON_ANR && reason != ApplicationExitInfo.REASON_LOW_MEMORY) continue;
                // Java crashes were already recorded by the uncaught exception handler.
                if (reason == ApplicationExitInfo.REASON_CRASH) continue;
                android.content.SharedPreferences seen = context.getSharedPreferences("diagnostic-exits", Context.MODE_PRIVATE);
                if (exit.getTimestamp() <= seen.getLong("last", 0)) break;
                String trace = "";
                try (InputStream input = exit.getTraceInputStream()) {
                    if (input != null) trace = new String(readLimited(input), StandardCharsets.UTF_8);
                }
                write(context, "native-last.txt", header(context) + "\nTime: " + exit.getTimestamp()
                    + "\nReason: " + reason + "\nStatus: " + exit.getStatus()
                    + "\nPSS KiB: " + exit.getPss() + "\nRSS KiB: " + exit.getRss() + "\n" + trace);
                if (CrashReporter.record(context, "Android process exit", "",
                    "Reason: " + reason + " / status: " + exit.getStatus(), trace, false)) {
                    seen.edit().putLong("last", exit.getTimestamp()).commit();
                }
                break;
            }
        } catch (Exception ignored) { /* System traces are optional and may be unavailable. */ }
    }
    static byte[] readLimited(InputStream input) throws java.io.IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        while (output.size() < LIMIT) {
            int count = input.read(buffer, 0, Math.min(buffer.length, LIMIT - output.size()));
            if (count < 0) break;
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }
    static JSONObject gameContext(Context context, boolean preferCrash, String module) {
        File config = new File(context.getFilesDir(), "settings/config.json");
        if (config.isFile() && config.length() <= 1024 * 1024) try (InputStream input = new FileInputStream(config)) {
            java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096]; int n;
            while ((n = input.read(buffer)) != -1) {
                if (data.size() + n > 1024 * 1024) return new JSONObject();
                data.write(buffer, 0, n);
            }
            JSONObject doc = new JSONObject(new String(data.toByteArray(), StandardCharsets.UTF_8));
            JSONObject crash = doc.optJSONObject("polish_fighters_last_crash");
            if (preferCrash && crash != null && (module == null || module.isEmpty()
                    || module.equals(crash.optString("profile")))) return crash;
            JSONObject session = doc.optJSONObject("polish_fighters_last_session");
            if (session != null && (module == null || module.isEmpty()
                    || module.equals(session.optString("profile")))) return session;
        } catch (Exception ignored) { /* Technical context is optional. */ }
        return new JSONObject();
    }
    static String technicalContext(Context context, JSONObject state) {
        StringBuilder text = new StringBuilder(header(context));
        for (String key : new String[]{"profile","screen","mode","stage","phase","frame","object_count",
                "native_version","architecture","lua_memory_kib"}) {
            if (state.has(key)) text.append("\n").append(key).append(": ").append(state.optString(key));
        }
        JSONArray fighters = state.optJSONArray("fighters");
        if (fighters != null) for (int i = 0; i < Math.min(8, fighters.length()); ++i) {
            JSONObject fighter = fighters.optJSONObject(i);
            if (fighter != null) text.append("\nFighter ").append(fighter.optInt("slot"))
                .append(": ").append(fighter.optString("id")).append(" ").append(fighter.optString("name"));
        }
        try {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(memory);
            text.append("\nAvailable RAM MiB: ").append(memory.availMem / (1024 * 1024));
        } catch (Exception ignored) { /* Optional metadata. */ }
        if (state.has("stage_details")) text.append("\n").append(state.optString("stage_details"));
        return redact(text.toString());
    }
    private static void appendTail(StringBuilder text, File file, String name) {
        if (!file.isFile()) return;
        try (java.io.RandomAccessFile input = new java.io.RandomAccessFile(file, "r")) {
            int length = (int) Math.min(input.length(), LIMIT);
            input.seek(input.length() - length);
            byte[] bytes = new byte[length]; input.readFully(bytes);
            text.append("\n\n").append(name).append("\n").append(new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception ignored) { text.append("\nRaport niedostepny"); }
    }
    static String report(Context context) {
        StringBuilder text = new StringBuilder(header(context));
        for (String name : new String[]{"java-last.txt", "native-last.txt", "native-return.txt", "launch-last.txt", "engine-last.txt", "logcat-last.txt", "upload-status.txt", "manual-upload-status.txt"}) {
            File file = new File(context.getFilesDir(), "diagnostics/" + name);
            if (file.isFile()) try (InputStream input = new FileInputStream(file)) {
                text.append("\n\n").append(name).append("\n").append(new String(readLimited(input), StandardCharsets.UTF_8));
            } catch (Exception ignored) { text.append("\nRaport niedostepny"); }
        }
        for (String name : new String[]{"runtime.log", "session.log"}) {
            File log = new File(context.getFilesDir(), "game/" + name);
            appendTail(text, log.isFile() ? log : new File(context.getFilesDir(), name), name);
        }
        File config = new File(context.getFilesDir(), "settings/config.json");
        if (config.isFile() && config.length() <= 1024 * 1024) try {
            byte[] bytes = new byte[(int) config.length()];
            try (InputStream input = new FileInputStream(config)) {
                int offset = 0;
                while (offset < bytes.length) {
                    int count = input.read(bytes, offset, bytes.length - offset);
                    if (count < 0) break;
                    offset += count;
                }
            }
            String source = new String(bytes, StandardCharsets.UTF_8);
            JSONObject document = new JSONObject(source);
            for (String key : new String[]{"polish_fighters_last_crash", "polish_fighters_last_session", "polish_fighters_last_stage"}) {
                JSONObject value = document.optJSONObject(key);
                if (value != null) text.append("\n\n").append(key).append("\n").append(value.toString(2));
            }
        } catch (Exception ignored) { text.append("\nNie mozna odczytac kontekstu gry"); }
        return redact(text.toString());
    }
    static void show(Activity activity) {
        AppLogcat.flush(activity);
        String text = report(activity);
        android.widget.TextView view = new android.widget.TextView(activity);
        view.setText(text); view.setTextIsSelectable(true); view.setPadding(20, 16, 20, 16);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity); scroll.addView(view);
        new AlertDialog.Builder(activity).setTitle("Diagnostyka / Diagnostics").setView(scroll)
            .setNegativeButton("Zamknij / Close", null)
            .setNeutralButton(CrashReporter.enabled(activity) ? "Wyłącz auto-raporty" : "Włącz auto-raporty",
                (dialog, which) -> {
                    if (CrashReporter.enabled(activity)) CrashReporter.setEnabled(activity, false);
                    else new AlertDialog.Builder(activity).setTitle("Automatyczne raporty")
                        .setMessage("Wysyłać techniczne raporty błędów na Discord przez serwer Polish Fighters?")
                        .setPositiveButton("Włącz", (d, w) -> CrashReporter.setEnabled(activity, true))
                        .setNegativeButton("Anuluj", null).show();
                })
            .setPositiveButton("Udostepnij / Share", (dialog, which) -> {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                try { activity.startActivity(Intent.createChooser(send, "Udostepnij raport")); }
                catch (android.content.ActivityNotFoundException ignored) { /* Report remains selectable locally. */ }
            }).show();
    }
}
