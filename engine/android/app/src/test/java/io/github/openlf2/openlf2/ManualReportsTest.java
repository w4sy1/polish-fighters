package io.github.openlf2.openlf2;

import static org.junit.Assert.*;
import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class ManualReportsTest {
    private static String body(String ref) throws Exception {
        return new JSONObject().put("client_ref", ref).put("category", "Kampania")
            .put("title", "Stage").put("description", "NTSD no right movement")
            .put("module", "ntsd").put("logs", "Last Stage snapshot\nright=1 block=1\ntoken=private")
            .put("platform", "android").toString();
    }
    @Test public void manualReportSurvivesTimeoutAndReturnsRealServerNumber() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        CrashReporter.setEnabled(app, false);
        String ref = "cref-test-1234";
        assertEquals(ref, ManualReports.store(app, body(ref)));
        assertEquals(ref, ManualReports.store(app, body(ref)));
        File queue = new File(app.getFilesDir(), "diagnostics/manual-outbox");
        File pending = new File(queue, ref + ".json");
        assertTrue(pending.isFile());
        assertEquals("pending", ManualReports.status(app, ref));
        ManualReports.drain(app, data -> { throw new IOException("timeout"); });
        assertTrue(pending.isFile());
        assertTrue(pending.setLastModified(System.currentTimeMillis() - 21_000));
        assertTrue(new JSONObject(ManualReports.status(app, ref)).getBoolean("queued"));
        ManualReports.drain(app, data -> new JSONObject().put("ok", true));
        assertTrue(pending.isFile()); // missing acknowledgement number is not a success
        AtomicInteger posts = new AtomicInteger();
        ManualReports.drain(app, data -> {
            posts.incrementAndGet();
            assertEquals(ref, data.getString("client_ref"));
            assertEquals("Kampania", data.getString("category"));
            assertEquals("ntsd", data.getString("module"));
            assertTrue(data.getString("logs").contains("right=1 block=1"));
            assertFalse(data.toString().contains("private"));
            return new JSONObject().put("ok", true).put("report", "PF-BUG-000123");
        });
        assertFalse(pending.isFile());
        assertEquals("PF-BUG-000123", new JSONObject(ManualReports.status(app, ref)).getString("report"));
        assertEquals(ref, ManualReports.store(app, body(ref)));
        ManualReports.drain(app, data -> { posts.incrementAndGet(); return null; });
        assertEquals(1, posts.get());
        assertFalse(CrashReporter.enabled(app));
    }
    @Test public void invalidReferenceCannotEscapeOutbox() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        try { ManualReports.store(app, body("../../other")); fail("invalid reference accepted"); }
        catch (IllegalArgumentException expected) { }
        assertFalse(new File(app.getFilesDir(), "other.json").exists());
    }
}
