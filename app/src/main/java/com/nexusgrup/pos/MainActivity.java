package com.nexusgrup.pos;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.app.AlertDialog;
import android.os.Bundle;
import android.webkit.WebChromeClient;
import android.webkit.ValueCallback;
import android.net.Uri;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends Activity {
    private ValueCallback<Uri[]> filePathCallback;
    private static final int FILE_CHOOSER_REQ = 1001;

    private WebView webView;
    private LinearLayout splashLayout;
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private String selectedPrinterAddress = "";

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Minta izin Bluetooth otomatis di Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_SCAN
                }, 101);
            }
        }

        FrameLayout root = new FrameLayout(this);

        // 1. WebView
        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        webView.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void print() {
                runOnUiThread(() -> {
                    android.print.PrintManager pm = (android.print.PrintManager) getSystemService(PRINT_SERVICE);
                    if (pm != null) {
                        android.print.PrintDocumentAdapter adapter = webView.createPrintDocumentAdapter("Laporan_NexusPOS");
                        pm.print("Laporan Nexus POS", adapter, new android.print.PrintAttributes.Builder().build());
                    }
                });
            }
        }, "AndroidPrint");
        webView.setWebViewClient(new WebViewClient() {
            private boolean handleUrl(String url) {
                if (url == null) return false;
                if (url.startsWith("file:///android_asset/")) {
                    return false;
                }
                if (url.startsWith("whatsapp://") || url.startsWith("http://") || url.startsWith("https://")
                        || url.startsWith("tel:") || url.startsWith("mailto:") || url.startsWith("intent://")) {
                    try {
                        Intent intent;
                        if (url.startsWith("intent://")) {
                            intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME);
                        } else {
                            intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url));
                        }
                        startActivity(intent);
                        return true;
                    } catch (Exception e) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Aplikasi tujuan tidak ditemukan", Toast.LENGTH_SHORT).show());
                        return true;
                    }
                }
                return false;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handleUrl(url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, android.webkit.WebResourceRequest request) {
                return handleUrl(request.getUrl().toString());
            }
        });
        
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;
                Intent intent = params.createIntent();
                try {
                    startActivityForResult(intent, FILE_CHOOSER_REQ);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        
        webView.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void exitApp() {
                runOnUiThread(() -> finish());
            }
        }, "NexusExitBridge");

        
        webView.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void saveJsonFile(String content, String fileName) {
                runOnUiThread(() -> {
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            android.content.ContentValues values = new android.content.ContentValues();
                            values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                            values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json");
                            values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS);
                            android.net.Uri uri = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                            if (uri != null) {
                                java.io.OutputStream out = getContentResolver().openOutputStream(uri);
                                out.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                                out.close();
                            }
                        } else {
                            java.io.File dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
                            if (!dir.exists()) dir.mkdirs();
                            java.io.File file = new java.io.File(dir, fileName);
                            java.io.FileOutputStream fos = new java.io.FileOutputStream(file);
                            fos.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            fos.close();
                        }
                        android.widget.Toast.makeText(MainActivity.this, "Backup tersimpan di folder Download/" + fileName, android.widget.Toast.LENGTH_LONG).show();
                    } catch (Exception e) {
                        android.widget.Toast.makeText(MainActivity.this, "Gagal simpan backup: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "NexusFileBridge");

        webView.loadUrl("file:///android_asset/index.html");
        root.addView(webView);

        // 2. Splash Screen 5 detik
        splashLayout = new LinearLayout(this);
        splashLayout.setOrientation(LinearLayout.VERTICAL);
        splashLayout.setGravity(Gravity.CENTER);
        splashLayout.setBackgroundColor(Color.parseColor("#0B0E11"));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams lpLogo = new LinearLayout.LayoutParams(260, 260);
        lpLogo.bottomMargin = 32;
        splashLayout.addView(logo, lpLogo);

        TextView title = new TextView(this);
        title.setText("NEXUS POS");
        title.setTextColor(Color.WHITE);
        title.setTextSize(26);
        title.setGravity(Gravity.CENTER);
        splashLayout.addView(title);

        TextView sub = new TextView(this);
        sub.setText("by NexusGrupID");
        sub.setTextColor(Color.parseColor("#38BDF8"));
        sub.setTextSize(13);
        sub.setGravity(Gravity.CENTER);
        splashLayout.addView(sub);

        root.addView(splashLayout);
        setContentView(root);

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            splashLayout.setVisibility(View.GONE);
        }, 5000);
    }

    public class AndroidBridge {
        @JavascriptInterface
        public String getDeviceId() {
            return Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        }

        @JavascriptInterface
        public void setPrinter(String address) {
            selectedPrinterAddress = address != null ? address : "";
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
                BluetoothSocket socket = null;
                try {
                    BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                    if (adapter == null || !adapter.isEnabled()) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Aktifkan Bluetooth dulu!", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    adapter.cancelDiscovery();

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

                    // Coba 3 metode koneksi agar kompatibel dengan semua printer thermal 58mm
                    try {
                        socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
                        socket.connect();
                    } catch (Exception e1) {
                        try {
                            socket = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
                            socket.connect();
                        } catch (Exception e2) {
                            Method m = device.getClass().getMethod("createRfcommSocket", int.class);
                            socket = (BluetoothSocket) m.invoke(device, 1);
                            socket.connect();
                        }
                    }

                    OutputStream os = socket.getOutputStream();
                    os.write(text.getBytes(StandardCharsets.UTF_8));
                    os.write(new byte[]{0x0A, 0x0A, 0x0A}); // Feed kertas
                    os.flush();
                    Thread.sleep(500);
                    socket.close();
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Struk berhasil dicetak!", Toast.LENGTH_SHORT).show());
                } catch (Exception e) {
                    if (socket != null) {
                        try { socket.close(); } catch (Exception ignored) {}
                    }
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "Gagal print: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }).start();
        }
    }

    @Override
    public void onBackPressed() {
        if (splashLayout != null && splashLayout.getVisibility() == View.VISIBLE) {
            return;
        }
        webView.evaluateJavascript("(function(){ if(document.body && document.body.innerText.includes('Aktivasi Nexus POS')) return 'EXIT'; return window.handleAndroidBack ? window.handleAndroidBack() : 'EXIT'; })()", value -> {
            if ("\"EXIT\"".equals(value)) {
                webView.evaluateJavascript("window._openExitModal && window._openExitModal()", null);
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQ) {
            if (filePathCallback != null) {
                Uri[] results = null;
                if (resultCode == RESULT_OK && data != null) {
                    if (data.getData() != null) {
                        results = new Uri[]{ data.getData() };
                    } else if (data.getClipData() != null) {
                        int count = data.getClipData().getItemCount();
                        results = new Uri[count];
                        for (int i = 0; i < count; i++) {
                            results[i] = data.getClipData().getItemAt(i).getUri();
                        }
                    }
                }
                filePathCallback.onReceiveValue(results);
                filePathCallback = null;
            }
        }
    }

}
