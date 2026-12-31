package com.nexusgrup.pos;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends Activity {
    private WebView webView;
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private String selectedPrinterAddress = "";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        webView.setWebViewClient(new WebViewClient());
        webView.loadUrl("file:///android_asset/index.html");
        setContentView(webView);
    }

    public class AndroidBridge {
        @JavascriptInterface
        public String getDeviceId() {
            return Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        }

        @JavascriptInterface
        public String getPairedPrinters() {
            JSONArray arr = new JSONArray();
            try {
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter != null && adapter.isEnabled()) {
                    Set<BluetoothDevice> devices = adapter.getBondedDevices();
                    for (BluetoothDevice d : devices) {
                        JSONObject o = new JSONObject();
                        o.put("name", d.getName());
                        o.put("address", d.getAddress());
                        arr.put(o);
                        if (selectedPrinterAddress.isEmpty()) selectedPrinterAddress = d.getAddress();
                    }
                }
            } catch (Exception ignored) {}
            return arr.toString();
        }

        @JavascriptInterface
        public void printThermal(final String text) {
            new Thread(() -> {
                try {
                    BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                    if (adapter == null || !adapter.isEnabled()) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Aktifkan Bluetooth dulu!", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    if (selectedPrinterAddress.isEmpty()) {
                        Set<BluetoothDevice> devices = adapter.getBondedDevices();
                        if (!devices.isEmpty()) {
                            selectedPrinterAddress = devices.iterator().next().getAddress();
                        }
                    }
                    if (selectedPrinterAddress.isEmpty()) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Belum ada printer yang di-pair!", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    BluetoothDevice device = adapter.getRemoteDevice(selectedPrinterAddress);
                    BluetoothSocket socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
                    socket.connect();
                    OutputStream os = socket.getOutputStream();
                    os.write(text.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                    Thread.sleep(500);
                    socket.close();
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Struk berhasil dicetak!", Toast.LENGTH_SHORT).show());
                } catch (Exception e) {
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Gagal print: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }).start();
        }
    }

    @Override
    public void onBackPressed() {
        webView.evaluateJavascript("window.handleAndroidBack ? window.handleAndroidBack() : 'EXIT'", value -> {
            if ("\"EXIT\"".equals(value)) {
                finish();
            }
        });
    }
}
