package io.github.openlf2.openlf2;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import androidx.core.content.ContextCompat;
import org.json.JSONObject;

import org.json.JSONArray;

final class GameBluetooth {
    private final Activity activity;
    private final List<BluetoothDevice> peers = new ArrayList<>();
    private BluetoothSession session;
    private volatile String result = "";
    private int revision;

    GameBluetooth(Activity activity) { this.activity = activity; }
    String result() { return result; }

    @SuppressLint("MissingPermission")
    void command(String command) {
        if ("cancel".equals(command)) {
            close();
            return;
        }
        if (pendingAction != null || scanningAdapter != null || session != null) return;
        try {
            if ("search".equals(command)) connect(Action.SEARCH);
            else if ("host".equals(command)) connect(Action.HOST);
            else if ("join".equals(command)) connect(Action.JOIN);
            else if (command.startsWith("peer:")) {
                int index = Integer.parseInt(command.substring(5));
                BluetoothAdapter adapter = adapter();
                if (adapter != null && index >= 0 && index < peers.size()) start(adapter, peers.get(index));
            }
        } catch (SecurityException | IllegalArgumentException error) {
            message("Nie można połączyć się przez Bluetooth.");
        }
    }

    private void message(String text) { publish(text, null, null, 0, false); }
    private void publish(String text, JSONArray names, String role, int port, boolean busy) {
        try {
            JSONObject document = new JSONObject();
            document.put("message", text).put("busy", busy).put("revision", ++revision);
            if (names != null) document.put("peers", names);
            if (role != null) document.put("role", role).put("port", port);
            // Keep JSON ASCII across JNI's modified UTF-8 boundary.
            StringBuilder escaped = new StringBuilder();
            for (char ch : document.toString().toCharArray()) {
                if (ch < 128) escaped.append(ch);
                else escaped.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) ch));
            }
            result = escaped.toString();
        } catch (org.json.JSONException error) {
            throw new IllegalStateException(error);
        }
    }

    void close() {
        pendingAction = null;
        stopDiscovery();
        discovered.clear();
        peers.clear();
        if (session != null) session.close();
        session = null;
        result = "";
    }

    private static final int PERMISSIONS = 4212;
    private static final int ENABLE = 4213;
    private static final int DISCOVERABLE = 4214;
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
            if (ContextCompat.checkSelfPermission(activity, permissions.get(index)) == PackageManager.PERMISSION_GRANTED) {
                permissions.remove(index);
            }
        }
        if (Build.VERSION.SDK_INT >= 23 && !permissions.isEmpty()) {
            pendingAction = action;
            publish("Oczekiwanie na zgodę Androida…", null, null, 0, true);
            activity.requestPermissions(permissions.toArray(new String[0]), PERMISSIONS);
            return;
        }
        BluetoothAdapter adapter = adapter();
        if (adapter == null) {
            message("Ten telefon nie udostępnia Bluetooth. Wybierz grę lokalną.");
            return;
        }
        try {
            if (action == Action.HOST) {
                pendingAction = action;
                publish("Włącz wykrywalność telefonu…", null, null, 0, true);
                Intent visible = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
                visible.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
                activity.startActivityForResult(visible, DISCOVERABLE);
            } else if (!adapter.isEnabled()) {
                pendingAction = action;
                publish("Włącz Bluetooth…", null, null, 0, true);
                activity.startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), ENABLE);
            } else if (action == Action.SEARCH) {
                scan(adapter);
            } else {
                showPeers(adapter);
            }
        } catch (SecurityException | android.content.ActivityNotFoundException error) {
            pendingAction = null;
            android.util.Log.w("PF-Bluetooth", "System Bluetooth action failed", error);
            message("Nie można uruchomić Bluetooth. Sprawdź ustawienia i uprawnienia telefonu.");
        }
    }

    void permissionResult(int request, int[] results) {
        if (request != PERMISSIONS || activity.isFinishing()) return;
        Action action = pendingAction;
        pendingAction = null;
        if (action == null) return;
        if (results.length == 0) {
            message("Anulowano zgodę Androida.");
            return;
        }
        for (int result : results) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                message("Odmówiono dostępu do Bluetooth lub lokalizacji. Możesz ponowić próbę.");
                return;
            }
        }
        if (action != null) connect(action);
    }

    void activityResult(int request, int result) {
        if (activity.isFinishing()) return;
        if (request == DISCOVERABLE && pendingAction == Action.HOST) {
            pendingAction = null;
            BluetoothAdapter adapter = adapter();
            if (result > 0 && adapter != null) start(adapter, null);
            else message("Nie włączono wykrywalności gospodarza. Możesz ponowić próbę.");
        } else if (request == ENABLE && pendingAction != null) {
            Action action = pendingAction;
            pendingAction = null;
            if (result == Activity.RESULT_OK && action != null) connect(action);
            else message("Bluetooth pozostaje wyłączony.");
        }
    }

    @SuppressLint("MissingPermission")
    private void scan(BluetoothAdapter adapter) {
        discovered.clear();
        IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        // These are protected Android broadcasts from Bluetooth, which may use a separate UID.
        ContextCompat.registerReceiver(activity, discovery, filter, ContextCompat.RECEIVER_EXPORTED);
        scanningAdapter = adapter;
        boolean started = false;
        try {
            started = adapter.startDiscovery();
            if (started) {
                publish("Szukam urządzeń Bluetooth…", null, null, 0, true);
                mainHandler.postDelayed(finishDiscovery, 25_000);
                return;
            }
            message("Nie można rozpocząć wyszukiwania Bluetooth.");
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
        activity.unregisterReceiver(discovery);
        try {
            adapter.cancelDiscovery();
        } catch (SecurityException error) {
            android.util.Log.w("PF-Bluetooth", "Cannot cancel device discovery", error);
        }
    }


    @SuppressLint("MissingPermission")
    private void showPeers(BluetoothAdapter adapter) {
        try {
            peers.clear();
            peers.addAll(adapter.getBondedDevices());
            for (BluetoothDevice device : discovered) {
                if (device.getType() != BluetoothDevice.DEVICE_TYPE_LE && !peers.contains(device)) peers.add(device);
            }
            JSONArray names = new JSONArray();
            for (BluetoothDevice peer : peers) {
                String name = peer.getName();
                names.put(name == null ? peer.getAddress() : name);
            }
            publish(peers.isEmpty() ? "Brak urządzeń. Uruchom pokój na drugim telefonie."
                : "Wybierz gospodarza pokoju.", names, null, 0, false);
        } catch (SecurityException error) {
            message("Brak zgody na Bluetooth.");
        }
    }

    private void start(BluetoothAdapter adapter, BluetoothDevice peer) {
        publish(peer == null ? "Czekam na drugi telefon…" : "Łączenie z drugim telefonem…",
            null, null, 0, true);
        session = BluetoothSession.create();
        BluetoothSession attempt = session;
        attempt.start(adapter, peer, new BluetoothSession.Listener() {
            public void ready(String role, int port) { activity.runOnUiThread(() -> {
                if (session == attempt) publish("", null, role, port, false);
            }); }
            public void failed(String text) { activity.runOnUiThread(() -> {
                if (session != attempt) return;
                attempt.close();
                session = null;
                message(text);
            }); }
        });
    }
}
