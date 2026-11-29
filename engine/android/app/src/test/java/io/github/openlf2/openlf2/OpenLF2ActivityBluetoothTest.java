package io.github.openlf2.openlf2;

import static org.junit.Assert.*;
import java.lang.reflect.Method;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OpenLF2ActivityBluetoothTest {
    @Test
    public void takeBluetoothRequestReadsAndClearsTheSettingsFlag() throws Exception {
        try (ActivityController<OpenLF2Activity> controller = Robolectric.buildActivity(OpenLF2Activity.class)) {
            OpenLF2Activity activity = controller.get();
            MobileCodeSettings settings = new MobileCodeSettings(activity.getFilesDir());
            org.json.JSONObject document = settings.read();
            document.put("little_fighters_open_bluetooth", true);
            settings.write(document);

            Method take = OpenLF2Activity.class.getDeclaredMethod("takeBluetoothRequest");
            take.setAccessible(true);
            assertTrue((Boolean) take.invoke(activity));
            assertFalse(settings.read().has("little_fighters_open_bluetooth"));
            assertFalse("a cleared flag must not be taken twice", (Boolean) take.invoke(activity));
        }
    }

    @Test
    public void bluetoothCommandsKeepTheGameActivityOpen() {
        OpenLF2Activity activity = Robolectric.buildActivity(OpenLF2Activity.class).get();
        assertEquals("", activity.gameBluetooth("cancel"));
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("", activity.gameBluetooth("status"));
        assertFalse(activity.isFinishing());
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }

    @Test
    public void normalFinishDoesNotOpenBluetoothPairing() {
        OpenLF2Activity activity = Robolectric.buildActivity(OpenLF2Activity.class).get();
        activity.finish();
        assertTrue(activity.isFinishing());
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }
}
