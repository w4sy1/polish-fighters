package io.github.openlf2.openlf2;

import android.content.Context;
import android.os.Process;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** App-owned logcat only. Android may refuse access on some devices: engine reports still work. */
final class AppLogcat {
    private static final int MAX_CHARS = 14000; // worst-case UTF-8 <= private report's 64 KiB cap
    private static final ArrayDeque<String> lines = new ArrayDeque<>();
    private static int chars;
    private static boolean dirty, started;
    private AppLogcat() {}

    static synchronized void append(String line) {
        if (line.length() > 2000) line = line.substring(0, 2000);
        line = GameDiagnostics.redact(line);
        lines.addLast(line);
        chars += line.length() + 1;
        while (chars > MAX_CHARS && !lines.isEmpty()) chars -= lines.removeFirst().length() + 1;
        dirty = true;
    }

    static synchronized void flush(Context context) {
        if (!dirty) return;
        StringBuilder report = new StringBuilder();
        for (String line : lines) report.append(line).append('\n');
        GameDiagnostics.write(context, "logcat-last.txt", report.toString());
        dirty = false;
    }

    static boolean isGameError(String line) {
        return line.matches("^.* E +(?:OpenLF2|SDL|SDL/APP) *: .+")
            && !line.contains("Game preparation failed")
            && !line.matches("^.*: +(?:at |Caused by:|\\.\\.\\. ).*");
    }

    static String reportKind(String reason) {
        if (reason.startsWith("Invalid sprite (skipped, game continued):")) return CrashReporter.SPRITE_WARNING_KIND;
        return reason.startsWith("Missing sound (skipped, game continued):")
            ? CrashReporter.AUDIO_WARNING_KIND : "Game logcat error";
    }

    static synchronized void start(Context context) {
        if (started) return;
        started = true;
        Context app = context.getApplicationContext();
        ScheduledExecutorService saver = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "PF-logcat-save"); thread.setDaemon(true); return thread;
        });
        saver.scheduleWithFixedDelay(() -> flush(app), 2, 2, TimeUnit.SECONDS);
        Thread reader = new Thread(() -> {
            java.lang.Process process = null;
            try {
                // -T 1 starts at the end of the current buffer, never replays other processes.
                process = new ProcessBuilder("logcat", "--pid=" + Process.myPid(),
                    "-v", "threadtime", "-T", "1", "*:W").redirectErrorStream(true).start();
                try (BufferedReader input = new BufferedReader(new InputStreamReader(
                        process.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = input.readLine()) != null) {
                        // Verify threadtime PID even if the device's logcat implementation ignores a filter.
                        if (!line.matches("^\\d{2}-\\d{2} +\\d{2}:\\d{2}:\\d{2}\\.\\d+ +"
                                + Process.myPid() + " +[0-9]+ +[VDIWEF] +.*")) continue;
                        append(line);
                        // Only primary errors from our game tags, not AndroidRuntime stack lines,
                        // OS warnings or preparation failures already explicitly reported.
                        if (isGameError(line)) {
                            String reason = line.substring(line.indexOf(": ", line.indexOf(" E ")) + 2);
                            CrashReporter.record(app, reportKind(reason), "", reason, reason, false);
                        }
                    }
                }
            } catch (Exception ignored) { /* Some OS builds restrict logcat; do not broaden access. */ }
            finally {
                if (process != null) process.destroy();
                flush(app);
                saver.shutdown();
            }
        }, "PF-own-logcat");
        reader.setDaemon(true);
        reader.start();
    }
}
