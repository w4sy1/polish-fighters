package io.github.openlf2.openlf2;

import static org.junit.Assert.*;
import android.content.Context;
import java.io.File;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class CrashReporterTest {
    @Test public void payloadIncludesStageAndRedactsSecretsWithinServerLimits() throws Exception {
        String huge = new String(new char[3000]).replace("\0", "漢");
        JSONObject data = CrashReporter.payload("Engine failure", "dragon-ball-super",
            "assertion token=private", "stage: 1\nFighter: Goku Ultra Instinct",
            "Bearer hidden\n" + huge, "0.18.32", "auto-test-123");
        assertEquals("dragon-ball-super", data.getString("module"));
        assertTrue(data.getString("description").contains("stage: 1"));
        assertTrue(data.getString("description").contains("Goku Ultra Instinct"));
        assertFalse(data.toString().contains("private"));
        assertFalse(data.toString().contains("hidden"));
        assertTrue(data.toString().getBytes(StandardCharsets.UTF_8).length <= 7900);
        assertEquals("auto-test-123", data.getString("client_ref"));
    }

    @Test public void missingSoundIsReportedAsAudioNotCrash() throws Exception {
        String reason = "Missing sound (skipped, game continued): sprite/kanba/resultofmytraining!.wav";
        JSONObject data = CrashReporter.payload(CrashReporter.AUDIO_WARNING_KIND, "dragon-ball-super",
            reason, "stage: 0", reason, "0.18.32", "auto-test-sound");
        assertEquals("Dźwięk i muzyka", data.getString("category"));
        assertEquals(CrashReporter.AUDIO_WARNING_KIND, AppLogcat.reportKind(reason));
        assertEquals("Game logcat error", AppLogcat.reportKind("other SDL error"));
        assertTrue(data.getString("description").contains("resultofmytraining!.wav"));
        assertTrue(data.getString("description").contains("game continued"));
    }

    @Test public void invalidSpriteIsReportedAsGraphicsNotCrash() throws Exception {
        String reason = "Invalid sprite (skipped, game continued): mods/dragon-ball-super/a/000307.bmp";
        JSONObject data = CrashReporter.payload(CrashReporter.SPRITE_WARNING_KIND, "dragon-ball-super",
            reason, "stage: 0", reason, "0.18.32", "auto-test-sprite");
        assertEquals("Błąd graficzny", data.getString("category"));
        assertEquals(CrashReporter.SPRITE_WARNING_KIND, AppLogcat.reportKind(reason));
        assertTrue(data.getString("description").contains("000307.bmp"));
    }

    @Test public void errorIsDurableBeforeNetworkAndRepeatedEventIsDeduplicated() {
        Context context = RuntimeEnvironment.getApplication();
        assertFalse(CrashReporter.enabled(context));
        assertTrue(CrashReporter.record(context, "Engine failure", "dragon-ball-super",
            "test crash", "stack", false));
        assertTrue(CrashReporter.record(context, "Engine failure", "dragon-ball-super",
            "test crash", "stack", false));
        File outbox = new File(context.getFilesDir(), "diagnostics/outbox");
        assertEquals(1, outbox.listFiles((dir, name) -> name.endsWith(".json")).length);
        assertTrue(new File(context.getFilesDir(), "diagnostics/engine-last.txt").isFile());
        CrashReporter.setEnabled(context, false);
        assertEquals(0, outbox.listFiles((dir, name) -> name.endsWith(".json")).length);
        assertTrue(CrashReporter.record(context, "Engine failure", "dragon-ball-super",
            "another error", "stack", false));
        assertEquals(0, outbox.listFiles((dir, name) -> name.endsWith(".json")).length);
        assertTrue(new File(context.getFilesDir(), "diagnostics/engine-last.txt").isFile());
    }

    @Test public void onlyPrimaryGameLogcatErrorsTriggerReports() {
        assertTrue(AppLogcat.isGameError("12-24 16:00:00.001 123 456 E OpenLF2: Engine error"));
        assertTrue(AppLogcat.isGameError("12-24 16:00:00.001 123 456 E SDL     : Audio failed"));
        assertFalse(AppLogcat.isGameError("12-24 16:00:00.001 123 456 W OpenLF2: warning"));
        assertFalse(AppLogcat.isGameError("12-24 16:00:00.001 123 456 E OpenLF2: Game preparation failed"));
        assertFalse(AppLogcat.isGameError("12-24 16:00:00.001 123 456 E OpenLF2:    at Example.method"));
        assertFalse(AppLogcat.isGameError("12-24 16:00:00.001 123 456 E AndroidRuntime: Fatal exception"));
    }
}
