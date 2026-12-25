package io.github.openlf2.openlf2;

import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.Manifest;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import org.libsdl.app.SDLActivity;

/** Stages only the project's Lua modules before SDL starts the native entry point. */
public final class OpenLF2Activity extends SDLActivity {
    private static final String TAG = "OpenLF2";
    private static final String OPEN_ANDROID_TOOLS = "little_fighters_open_android_tools";
    private static final String OPEN_BLUETOOTH = "little_fighters_open_bluetooth";
    private LanWifiMode lanWifi;
    private File stagedScripts;
    private volatile boolean openAndroidTools;
    private static final int MOD_MANAGER = 7302;
    private volatile String modManagerResult;
    private volatile boolean engineFailureRecorded;
    @Override protected void main() {
        GameDiagnostics.write(this, "launch-last.txt", "Native engine launch\n" + android.os.Build.VERSION.RELEASE);
        takeAndroidToolsRequest(); takeBluetoothRequest(); // Discard requests left behind by an interrupted game.
        // Bluetooth opens another SDL activity in the same process after pairing.
        SDLActivity.nativeSetenv("SDL_ANDROID_ALLOW_RECREATE_ACTIVITY", "1");
        engineFailureRecorded = false;
        int result = SDLActivity.nativeRunMain(getMainSharedObject(), getMainFunction(), getArguments());
        openAndroidTools = result == 0 && takeAndroidToolsRequest();
        if (result != 0) {
            String reason = "Native engine exit code: " + result;
            GameDiagnostics.write(this, "native-return.txt", reason);
            if (!engineFailureRecorded) CrashReporter.record(this, "Native return", "", reason, reason, true);
        }
        AppLogcat.flush(this);
    }

    /** Invoked by the engine before recovering a failed package or returning from main. */
    public void recordEngineFailure(String message) {
        try {
            int newline = message.indexOf('\n');
            String module = newline < 0 ? "" : message.substring(0, newline);
            String reason = newline < 0 ? message : message.substring(newline + 1);
            AppLogcat.append("Engine error [" + module + "]: " + reason);
            AppLogcat.flush(this);
            engineFailureRecorded = CrashReporter.record(this, "Engine failure", module, reason, reason, true);
        } catch (RuntimeException ignored) { /* Diagnostics cannot stop the original recovery. */ }
    }

    /** Report an absent optional sound without marking the running engine as crashed. */
    public void recordEngineAudioWarning(String message) {
        try {
            int newline = message.indexOf('\n');
            String module = newline < 0 ? "" : message.substring(0, newline);
            String reason = newline < 0 ? message : message.substring(newline + 1);
            AppLogcat.append("Engine audio warning [" + module + "]: " + reason);
            AppLogcat.flush(this);
            CrashReporter.record(this, CrashReporter.AUDIO_WARNING_KIND, module, reason, reason, false);
        } catch (RuntimeException ignored) { /* Diagnostics cannot stop a running fight. */ }
    }

    /** A corrupt mod sprite is omitted only for that draw, not treated as an engine crash. */
    public void recordEngineSpriteWarning(String message) {
        try {
            int newline = message.indexOf('\n');
            String module = newline < 0 ? "" : message.substring(0, newline);
            String reason = newline < 0 ? message : message.substring(newline + 1);
            AppLogcat.append("Engine sprite warning [" + module + "]: " + reason);
            AppLogcat.flush(this);
            CrashReporter.record(this, CrashReporter.SPRITE_WARNING_KIND, module, reason, reason, false);
        } catch (RuntimeException ignored) { /* Diagnostics cannot stop a running fight. */ }
    }

    /** The player's explicit submission uses Android's report transport, not native cURL. */
    public String enqueueManualReport(String json) {
        try { return ManualReports.enqueue(this, json); }
        catch (Exception ignored) { return ""; }
    }

    public String manualReportStatus(String reference) {
        try { return ManualReports.status(this, reference); }
        catch (Exception ignored) { return ""; }
    }

    /** Reuses the existing diagnostics dialog; the main game menu is unchanged. */
    public void showGameDiagnostics() {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) GameDiagnostics.show(this);
        });
    }

    /** Called by the SDL main thread while the game's menu is active. */
    public void showModManager(String activePackage) {
        modManagerResult = null;
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) {
                startActivityForResult(new Intent(this, AndroidModsActivity.class)
                    .putExtra(AndroidModsActivity.FROM_RUNNING_GAME, true)
                    .putExtra(AndroidModsActivity.ACTIVE_PACKAGE, activePackage), MOD_MANAGER);
            }
        });
    }

    private final GameBluetooth gameBluetooth = new GameBluetooth(this);

    public String gameBluetooth(String command) {
        if ("status".equals(command)) return gameBluetooth.result();
        runOnUiThread(() -> gameBluetooth.command(command));
        return "";
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        gameBluetooth.permissionResult(request, results);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        gameBluetooth.activityResult(requestCode, resultCode);
        if (requestCode != MOD_MANAGER) return;
        String profile = resultCode == RESULT_OK && data != null
            ? data.getStringExtra(AndroidModsActivity.SELECTED_PROFILE) : null;
        modManagerResult = profile == null ? "" : profile;
    }

    public String modManagerResult() { return modManagerResult; }

    /** Called by the in-game Information menu. */
    public void checkGameUpdate() {
        runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) GitHubUpdates.check(this);
        });
    }

    private boolean takeAndroidToolsRequest() { return takeRequest(OPEN_ANDROID_TOOLS); }
    private boolean takeBluetoothRequest() { return takeRequest(OPEN_BLUETOOTH); }

    private boolean takeRequest(String key) {
        try {
            MobileCodeSettings settings = new MobileCodeSettings(getFilesDir());
            org.json.JSONObject document = settings.read();
            if (!document.optBoolean(key)) return false;
            document.remove(key);
            settings.write(document);
            return true;
        } catch (IOException | org.json.JSONException error) {
            Log.w(TAG, "Could not read or clear the Android tools request", error);
            return false;
        }
    }

    /** Called on entering Bluetooth mode, never on application startup.
     * Native menu wiring is still required; callers recheck after the system dialog.
     */
    public boolean requestBluetoothPermissions() {
        final String[] needed;
        if (Build.VERSION.SDK_INT >= 31) {
            needed = new String[] {Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE};
        } else if (Build.VERSION.SDK_INT >= 23) {
            needed = new String[] {Manifest.permission.ACCESS_FINE_LOCATION};
        } else {
            return true;
        }
        for (String permission : needed) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(needed, 4201));
                return false;
            }
        }
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        GameDiagnostics.install(this);
        try {
            if (!usesCurrentBundle()) {
                stagedScripts = new File(getFilesDir(), "scripts");
                copyAssetTree("scripts", stagedScripts);
            }
        } catch (IOException error) {
            Log.e(TAG, "Could not stage Lua modules", error);
            throw new IllegalStateException("Could not stage Lua modules", error);
        }
        super.onCreate(savedInstanceState);
        // Bootstrap can finish while unpacking; this activity remains visible during the game.
        if (!isFinishing()) CrashReporter.askConsent(this);
    }

    private boolean usesCurrentBundle() throws IOException {
        if (!new File(getFilesDir(), "game/.ready").isFile()) return false;
        try (InputStream id = getAssets().open("game-bundle.id")) {
            return true;
        } catch (FileNotFoundException absent) {
            // A small APK can update a previous full install. Use its own Lua
            // files and keep the already unpacked game data and modules.
            return false;
        }
    }

    @Override
    public void setOrientationBis(int width, int height, boolean resizable, String hint) {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    /**
     * getFilesDir(), passed to native main() as its first argument. The native entry point
     * (src/adapters/sdl/entry.cpp) used to ask SDL for this same directory instead
     * (SDL_GetAndroidInternalStoragePath()), but that returned a pointer that was not safely
     * readable by the time native code ran; this Activity already has the same path reliably,
     * from staging the Lua modules above.
     */
    @Override
    protected String[] getArguments() {
        try {
            String[] launch = getIntent().hasExtra("lan_host")
                ? GameLaunchArguments.lan(getFilesDir(), getIntent().getBooleanExtra("lan_host", false),
                    getIntent().getStringExtra("lan_address"), getIntent().getIntExtra("lan_port", 12345), stagedScripts)
                : GameLaunchArguments.build(getFilesDir(), getIntent().getStringExtra("bluetooth_role"),
                    getIntent().getIntExtra("bluetooth_port", 0), stagedScripts);
            String[] withVersion = java.util.Arrays.copyOf(launch, launch.length + 2);
            withVersion[launch.length] = "--android-version";
            withVersion[launch.length + 1] = BuildConfig.VERSION_NAME;
            return withVersion;
        } catch (IOException | org.json.JSONException error) {
            throw new IllegalStateException("Nie można odczytać wybranego modułu gry", error);
        }
    }

    @Override protected void onDestroy() {
        gameBluetooth.close();
        if (lanWifi != null) lanWifi.pause();
        BluetoothSession.closeCurrent();
        super.onDestroy();
        if (isFinishing() && openAndroidTools) {
            startActivity(new Intent(this, BluetoothLobbyActivity.class));
        }
    }

    /**
     * The Back key is the game's Esc. When no SDL view holds focus (for example right after
     * the account screen stops text input) Android used to finish the activity instead,
     * which closed the whole game. The soft keyboard still consumes Back before this point.
     */
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK
            && (event.getSource() & android.view.InputDevice.SOURCE_MOUSE) != android.view.InputDevice.SOURCE_MOUSE) {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                SDLActivity.onNativeKeyDown(android.view.KeyEvent.KEYCODE_BACK);
            } else if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                SDLActivity.onNativeKeyUp(android.view.KeyEvent.KEYCODE_BACK);
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
    @Override protected void onResume() {
        super.onResume();
        if (lanWifi == null) lanWifi = new LanWifiMode(this);
        lanWifi.resume(getIntent().hasExtra("lan_host"));
    }
    @Override protected void onPause() {
        if (lanWifi != null) lanWifi.pause();
        super.onPause();
    }

    private void copyAssetTree(String assetPath, File destination) throws IOException {
        String[] children = getAssets().list(assetPath);
        if (children == null) {
            throw new IOException("Cannot list " + assetPath);
        }
        if (children.length > 0) {
            if (!destination.isDirectory() && !destination.mkdirs()) {
                throw new IOException("Cannot create " + destination);
            }
            for (String child : children) {
                copyAssetTree(assetPath + "/" + child, new File(destination, child));
            }
            return;
        }
        try (InputStream source = getAssets().open(assetPath);
             OutputStream target = new FileOutputStream(destination)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = source.read(buffer)) != -1) {
                target.write(buffer, 0, count);
            }
        }
    }
}
