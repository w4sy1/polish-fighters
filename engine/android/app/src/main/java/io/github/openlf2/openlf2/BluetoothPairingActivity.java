package io.github.openlf2.openlf2;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import androidx.core.content.ContextCompat;
import org.json.JSONObject;

/**
 * Etap 1.14 / Etap 4A: dedicated Bluetooth pairing screen with exactly four
 * actions (search/host/join/back), reusing BluetoothSession's RFCOMM logic
 * unchanged. Replaces the room/tcp/lan/bluetooth rows that used to live
 * inside the Android tools screen's "network" dialog
 * (BluetoothLobbyActivity.showConnections) -- that screen keeps serving
 * little_fighters_open_android_tools unchanged (module picker, settings,
 * diagnostics; see StartScreenTest), this is a separate, narrower screen
 * reachable only through the new GRAJ ZDALNIE -> BLUETOOTH row.
 */
public final class BluetoothPairingActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base) { super.attachBaseContext(ClassicMenuData.localized(base)); }
    private TextView status;
    private final List<Button> actions = new ArrayList<>();
    private BluetoothSession session;
    private boolean transferred;
    private static final int PERMISSIONS = 4202;
    private static final int ENABLE = 4203;
    private static final int DISCOVERABLE = 4204;
    private enum Action { SEARCH, HOST, JOIN }
    private Action pendingAction;
    private BluetoothAdapter scanningAdapter;
    private final Set<BluetoothDevice> discovered = new LinkedHashSet<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable finishDiscovery = () -> {
        BluetoothAdapter adapter = scanningAdapter;
        if (adapter == null) return;
        stopDiscovery();
        showPeers(adapter);
    };
    private final BroadcastReceiver discovery = new BroadcastReceiver() {
        @SuppressWarnings("deprecation")
        @Override public void onReceive(Context context, Intent intent) {
            if (scanningAdapter == null) return;
            if (BluetoothDevice.ACTION_FOUND.equals(intent.getAction())) {
                BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                if (device != null) discovered.add(device);
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(intent.getAction())) {
                finishDiscovery.run();
            }
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_game_home);
        status = findViewById(R.id.pf_status);
        Button search = findViewById(R.id.pf_module);
        Button host = findViewById(R.id.pf_network);
        Button join = findViewById(R.id.pf_settings);
        Button back = findViewById(R.id.pf_quit);
        java.util.Collections.addAll(actions, search, host, join, back);
        search.setText("SZUKAJ URZĄDZEŃ");
        host.setText("UTWÓRZ POKÓJ");
        join.setText("DOŁĄCZ");
        back.setText("WSTECZ");
        search.setOnClickListener(v -> connect(Action.SEARCH));
        host.setOnClickListener(v -> connect(Action.HOST));
        join.setOnClickListener(v -> connect(Action.JOIN));
        back.setOnClickListener(v -> leave());
        Button cancel = findViewById(R.id.pf_cancel);
        cancel.setOnClickListener(v -> {
            stopDiscovery();
            BluetoothSession.closeCurrent(); session = null;
            for (Button action : actions) action.setEnabled(true);
            cancel.setVisibility(android.view.View.GONE);
            status.setText(R.string.pf_ready);
        });
    }
    @Override protected void onResume() {
        super.onResume();
        if (adapter() == null) status.setText("Ten telefon nie udostępnia Bluetooth. Wybierz grę lokalną.");
    }
    private BluetoothAdapter adapter() { return BluetoothAdapter.getDefaultAdapter(); }
    @SuppressLint("MissingPermission")
    private void connect(Action action) {
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (action == Action.SEARCH) permissions.add(Manifest.permission.BLUETOOTH_SCAN);
            if (action == Action.HOST) permissions.add(Manifest.permission.BLUETOOTH_ADVERTISE);
        } else if (Build.VERSION.SDK_INT >= 23 && action == Action.SEARCH) {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        for (int index = permissions.size() - 1; index >= 0; index--) {
            if (ContextCompat.checkSelfPermission(this, permissions.get(index)) == PackageManager.PERMISSION_GRANTED) {
                permissions.remove(index);
            }
        }
        if (Build.VERSION.SDK_INT >= 23 && !permissions.isEmpty()) {
            pendingAction = action;
            requestPermissions(permissions.toArray(new String[0]), PERMISSIONS);
            return;
        }
        BluetoothAdapter adapter = adapter();
        if (adapter == null) {
            status.setText("Ten telefon nie udostępnia Bluetooth. Wybierz grę lokalną.");
            return;
        }
        try {
            if (action == Action.HOST) {
                Intent visible = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
                visible.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
                startActivityForResult(visible, DISCOVERABLE);
            } else if (!adapter.isEnabled()) {
                pendingAction = action;
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), ENABLE);
            } else if (action == Action.SEARCH) {
                scan(adapter);
            } else {
                showPeers(adapter);
            }
        } catch (SecurityException | android.content.ActivityNotFoundException error) {
            pendingAction = null;
            android.util.Log.w("PF-Bluetooth", "System Bluetooth action failed", error);
            status.setText("Nie można uruchomić Bluetooth. Sprawdź ustawienia i uprawnienia telefonu.");
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != PERMISSIONS || isFinishing()) return;
        Action action = pendingAction;
        pendingAction = null;
        if (results.length == 0) return;
        for (int result : results) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                status.setText("Odmówiono dostępu do Bluetooth lub lokalizacji. Możesz ponowić próbę.");
                return;
            }
        }
        if (action != null) connect(action);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (isFinishing()) return;
        if (request == DISCOVERABLE) {
            BluetoothAdapter adapter = adapter();
            if (result > 0 && adapter != null) start(adapter, null);
            else status.setText("Nie włączono wykrywalności gospodarza. Możesz ponowić próbę.");
        } else if (request == ENABLE) {
            Action action = pendingAction;
            pendingAction = null;
            if (result == RESULT_OK && action != null) connect(action);
            else status.setText("Bluetooth pozostaje wyłączony.");
        }
    }

    @SuppressLint("MissingPermission")
    private void scan(BluetoothAdapter adapter) {
        discovered.clear();
        IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        // These are protected Android broadcasts from Bluetooth, which may use a separate UID.
        ContextCompat.registerReceiver(this, discovery, filter, ContextCompat.RECEIVER_EXPORTED);
        scanningAdapter = adapter;
        boolean started = false;
        try {
            started = adapter.startDiscovery();
            if (started) {
                for (Button action : actions) action.setEnabled(false);
                findViewById(R.id.pf_cancel).setVisibility(android.view.View.VISIBLE);
                status.setText("Szukam urządzeń Bluetooth…");
                mainHandler.postDelayed(finishDiscovery, 25_000);
                return;
            }
            status.setText("Nie można rozpocząć wyszukiwania Bluetooth.");
        } finally {
            if (!started) stopDiscovery();
        }
    }

    @SuppressLint("MissingPermission")
    private void stopDiscovery() {
        if (scanningAdapter == null) return;
        BluetoothAdapter adapter = scanningAdapter;
        scanningAdapter = null;
        mainHandler.removeCallbacks(finishDiscovery);
        unregisterReceiver(discovery);
        try {
            adapter.cancelDiscovery();
        } catch (SecurityException error) {
            android.util.Log.w("PF-Bluetooth", "Cannot cancel device discovery", error);
        }
        for (Button action : actions) action.setEnabled(true);
        findViewById(R.id.pf_cancel).setVisibility(android.view.View.GONE);
    }

    @SuppressLint("MissingPermission")
    private void showPeers(BluetoothAdapter adapter) {
        try {
            List<BluetoothDevice> peers = new ArrayList<>(adapter.getBondedDevices());
            for (BluetoothDevice device : discovered) {
                if (!peers.contains(device) && device.getType() != BluetoothDevice.DEVICE_TYPE_LE) peers.add(device);
            }
            if (peers.isEmpty()) {
                status.setText("Brak urządzeń. Utwórz pokój na drugim telefonie i ponów wyszukiwanie.");
                new AlertDialog.Builder(this).setTitle("Brak urządzeń Bluetooth")
                    .setMessage(status.getText()).setPositiveButton("OK", null)
                    .setNeutralButton("Ustawienia Bluetooth", (dialog, button) -> openBluetoothSettings())
                    .show();
                return;
            }
            status.setText("Wybierz gospodarza pokoju.");
            String[] labels = new String[peers.size()];
            for (int i = 0; i < peers.size(); i++) {
                BluetoothDevice device = peers.get(i);
                String name = device.getName();
                labels[i] = (name == null ? "Urządzenie Bluetooth" : name) + "\n" + device.getAddress();
            }
            new AlertDialog.Builder(this).setTitle("Wybierz telefon, który założył grę")
                .setItems(labels, (dialog, index) -> start(adapter, peers.get(index)))
                .setNegativeButton("Anuluj", null)
                .setNeutralButton("Ustawienia Bluetooth", (dialog, button) -> openBluetoothSettings()).show();
        } catch (SecurityException error) {
            status.setText("Brak zgody na Bluetooth. Sprawdź uprawnienia aplikacji.");
        }
    }

    private void openBluetoothSettings() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (android.content.ActivityNotFoundException error) {
            status.setText("Otwórz ustawienia Bluetooth telefonu, aby sparować urządzenia.");
        }
    }

    @Override protected void onStop() {
        if (scanningAdapter != null) {
            stopDiscovery();
            status.setText("Wyszukiwanie Bluetooth przerwano. Możesz je ponowić.");
        }
        super.onStop();
    }

    private void start(BluetoothAdapter adapter, BluetoothDevice peer) {
        findViewById(R.id.pf_cancel).setVisibility(android.view.View.VISIBLE);
        for (Button action : actions) action.setEnabled(false);
        status.setText(peer == null ? "Czekam na drugi telefon. Na nim wybierz DOŁĄCZ."
            : "Łączenie z drugim telefonem…");
        session = BluetoothSession.create();
        final BluetoothSession attempt = session;
        session.start(adapter, peer, new BluetoothSession.Listener() {
            public void ready(String role, int port) { runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && session == attempt) launch(role, port);
            }); }
            public void failed(String message) { runOnUiThread(() -> {
                if (session != attempt) return;
                if (transferred) {
                    Toast.makeText(getApplicationContext(), message, Toast.LENGTH_LONG).show();
                } else if (!isFinishing() && !isDestroyed()) {
                    status.setText(message + "\nMożesz ponowić połączenie.");
                    for (Button action : actions) action.setEnabled(true);
                }
            }); }
        });
    }
    private void launch(String role, int port) {
        Intent game = new Intent(this, OpenLF2Activity.class);
        game.putExtra("bluetooth_role", role); game.putExtra("bluetooth_port", port);
        transferred = true; startActivity(game); finish();
    }
    // Always returns to the real menu with little_fighters_start_menu='remote' saved, so the
    // Lua hub reopens directly on GRAJ ZDALNIE instead of its root (unlike the old
    // BluetoothLobbyActivity.launch(null,0), which left no flag and no RFCOMM link to tear down).
    private void leave() {
        stopDiscovery();
        if (session != null) { BluetoothSession.closeCurrent(); session = null; }
        try {
            MobileCodeSettings settings = new MobileCodeSettings(getFilesDir());
            JSONObject document = settings.read();
            document.put("little_fighters_start_menu", "remote");
            settings.write(document);
        } catch (java.io.IOException | org.json.JSONException error) {
            // Best effort: if the settings write fails the player still gets back to the
            // real menu, just not pre-opened on GRAJ ZDALNIE.
        }
        transferred = true;
        startActivity(new Intent(this, OpenLF2Activity.class));
        finish();
    }
    @Override public void onBackPressed() { leave(); }
    @Override protected void onDestroy() {
        if (!transferred && session != null) session.close();
        super.onDestroy();
    }
}
