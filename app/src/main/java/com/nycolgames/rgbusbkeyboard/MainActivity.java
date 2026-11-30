package com.nycolgames.rgbusbkeyboard;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;

public class MainActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 100;
    private static final int REQUEST_ENABLE_BT = 101;
    private static final int REQUEST_DISCOVERABLE = 102;

    private static final int BG = Color.rgb(8, 10, 18);
    private static final int PANEL = Color.rgb(18, 22, 34);
    private static final int TEXT = Color.rgb(235, 242, 255);
    private static final int MUTED = Color.rgb(137, 151, 176);
    private static final int CYAN = Color.rgb(0, 225, 255);
    private static final int PINK = Color.rgb(255, 45, 165);
    private static final int GREEN = Color.rgb(65, 255, 160);

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Executor callbackExecutor = command -> mainHandler.post(command);
    private final Set<Integer> pressedUsages = new LinkedHashSet<>();
    private final Set<Integer> pressedModifiers = new LinkedHashSet<>();

    private BluetoothAdapter bluetoothAdapter;
    private BluetoothHidDevice hidDevice;
    private BluetoothDevice connectedHost;
    private boolean hidRegistered = false;
    private boolean profileProxyRequested = false;
    private boolean soundEnabled = true;
    private boolean vibrationEnabled = true;
    private ToneGenerator toneGenerator;
    private Vibrator vibrator;

    private TextView statusText;
    private TextView deviceText;
    private TextView helpText;
    private Button pairButton;
    private Button soundButton;
    private Button vibrationButton;
    private LinearLayout root;

    private static final byte[] KEYBOARD_REPORT_DESCRIPTOR = new byte[] {
        0x05, 0x01, 0x09, 0x06, (byte) 0xA1, 0x01,
        0x05, 0x07,
        0x19, (byte) 0xE0, 0x29, (byte) 0xE7,
        0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95, 0x08,
        (byte) 0x81, 0x02,
        (byte) 0x95, 0x01, 0x75, 0x08, (byte) 0x81, 0x01,
        (byte) 0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65,
        0x05, 0x07, 0x19, 0x00, 0x29, 0x65, (byte) 0x81, 0x00,
        (byte) 0xC0
    };

    private final BluetoothHidDevice.Callback hidCallback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
            hidRegistered = registered;
            if (!registered) {
                connectedHost = null;
                clearAllKeys();
                setStatus("HID NÃO REGISTRADO", PINK);
                setHelp("O Android encerrou o perfil HID. Toque em Preparar teclado para tentar novamente.");
            } else {
                setStatus(connectedHost == null ? "HID PRONTO • AGUARDANDO WINDOWS" : "CONECTADO AO WINDOWS", connectedHost == null ? CYAN : GREEN);
                setHelp("No Windows 11, adicione o telefone em Bluetooth e dispositivos.");
            }
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                connectedHost = device;
                setStatus("CONECTADO AO WINDOWS", GREEN);
                String hostName = "Computador pareado";
                try {
                    if (hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) {
                        String candidate = device.getName();
                        if (candidate != null && !candidate.trim().isEmpty()) hostName = candidate;
                    }
                } catch (SecurityException ignored) {}
                setDevice(hostName);
                setHelp("Pronto! Toque nas teclas para digitar no computador.");
                sendCurrentReport();
            } else if (state == BluetoothProfile.STATE_CONNECTING) {
                setStatus("CONECTANDO AO WINDOWS…", 0xFFFFD166);
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                connectedHost = null;
                clearAllKeys();
                setStatus(hidRegistered ? "HID PRONTO • DESCONECTADO" : "DESCONECTADO", MUTED);
                setDevice("Nenhum computador conectado");
                setHelp("Use o botão Tornar detectável e pareie pelo Windows.");
            }
        }

        @Override
        public void onSetProtocol(BluetoothDevice device, byte protocol) {
            // The keyboard report remains in the same 8-byte format.
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            if (hidDevice != null && type == BluetoothHidDevice.REPORT_TYPE_OUTPUT) {
                try {
                    hidDevice.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
                } catch (SecurityException ignored) {}
            }
        }
    };

    private final BluetoothProfile.ServiceListener profileListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile != BluetoothProfile.HID_DEVICE) return;
            hidDevice = (BluetoothHidDevice) proxy;
            registerHidApp();
        }

        @Override
        public void onServiceDisconnected(int profile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hidDevice = null;
                hidRegistered = false;
                connectedHost = null;
                setStatus("SERVIÇO BLUETOOTH INDISPONÍVEL", PINK);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN |
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );
        toneGenerator = new ToneGenerator(AudioManager.STREAM_MUSIC, 42);
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        buildInterface();
        checkBluetoothPermissions();
    }

    private void buildInterface() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(12, 7, 12, 6);
        GradientDrawable screenBackground = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[] { 0xFF080B14, 0xFF111A2C, 0xFF090D18 }
        );
        root.setBackground(screenBackground);
        setContentView(root);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(8, 0, 8, 0);
        header.setBackground(roundRect(0xFF131D30, 0xFF2B4262, 12));
        TextView brand = text("RGB", 20, CYAN, true);
        TextView brand2 = text("  USB KEYBOARD", 17, TEXT, true);
        LinearLayout brandGroup = new LinearLayout(this);
        brandGroup.setGravity(Gravity.CENTER_VERTICAL);
        brandGroup.addView(brand);
        brandGroup.addView(brand2);
        header.addView(brandGroup, new LinearLayout.LayoutParams(0, 35, 1));

        statusText = text("INICIALIZANDO BLUETOOTH…", 11, 0xFFFFD166, true);
        header.addView(statusText);
        root.addView(header, new LinearLayout.LayoutParams(-1, 44));

        LinearLayout controlRow = new LinearLayout(this);
        controlRow.setGravity(Gravity.CENTER_VERTICAL);
        pairButton = actionButton("TORNAR DETECTÁVEL", CYAN);
        pairButton.setOnClickListener(v -> makeDiscoverable());
        soundButton = actionButton("♪ SOM: ON", PINK);
        soundButton.setOnClickListener(v -> {
            soundEnabled = !soundEnabled;
            soundButton.setText(soundEnabled ? "♪ SOM: ON" : "♪ SOM: OFF");
        });
        vibrationButton = actionButton("VIBRAÇÃO: ON", 0xFF9B6BFF);
        vibrationButton.setOnClickListener(v -> {
            vibrationEnabled = !vibrationEnabled;
            vibrationButton.setText(vibrationEnabled ? "VIBRAÇÃO: ON" : "VIBRAÇÃO: OFF");
        });
        controlRow.addView(pairButton, new LinearLayout.LayoutParams(0, 40, 2.1f));
        controlRow.addView(soundButton, new LinearLayout.LayoutParams(0, 40, 1f));
        controlRow.addView(vibrationButton, new LinearLayout.LayoutParams(0, 40, 1.25f));
        root.addView(controlRow);

        LinearLayout statusPanel = new LinearLayout(this);
        statusPanel.setOrientation(LinearLayout.HORIZONTAL);
        statusPanel.setGravity(Gravity.CENTER_VERTICAL);
        statusPanel.setPadding(10, 2, 10, 2);
        statusPanel.setBackground(roundRect(PANEL, 0xFF29344A, 10));
        deviceText = text("Nenhum computador conectado", 10, MUTED, true);
        statusPanel.addView(deviceText, new LinearLayout.LayoutParams(0, 25, 1));
        helpText = text("Aguardando inicialização do perfil HID…", 9, MUTED, false);
        statusPanel.addView(helpText, new LinearLayout.LayoutParams(0, 25, 1.6f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, 38);
        sp.setMargins(0, 4, 0, 4);
        root.addView(statusPanel, sp);

        LinearLayout keyboard = new LinearLayout(this);
        keyboard.setOrientation(LinearLayout.VERTICAL);
        keyboard.setGravity(Gravity.CENTER);
        keyboard.setPadding(2, 1, 2, 1);
        root.addView(keyboard, new LinearLayout.LayoutParams(-1, 0, 1f));

        addRow(keyboard, new String[][] {
            {"ESC","Esc"},{"F1","F1"},{"F2","F2"},{"F3","F3"},{"F4","F4"},
            {"F5","F5"},{"F6","F6"},{"F7","F7"},{"F8","F8"},{"F9","F9"},
            {"F10","F10"},{"F11","F11"},{"F12","F12"},{"DELETE","Del"}
        });

        addRow(keyboard, new String[][] {
            {"BACKTICK","`"},{"1","1"},{"2","2"},{"3","3"},{"4","4"},{"5","5"},
            {"6","6"},{"7","7"},{"8","8"},{"9","9"},{"0","0"},{"MINUS","-"},
            {"EQUAL","="},{"BACKSPACE","⌫"}
        });

        addRow(keyboard, new String[][] {
            {"TAB","Tab"},{"Q","Q"},{"W","W"},{"E","E"},{"R","R"},{"T","T"},
            {"Y","Y"},{"U","U"},{"I","I"},{"O","O"},{"P","P"},{"LBRACKET","["},
            {"RBRACKET","]"},{"BACKSLASH","\\"}
        });

        addRow(keyboard, new String[][] {
            {"CAPSLOCK","Caps"},{"A","A"},{"S","S"},{"D","D"},{"F","F"},{"G","G"},
            {"H","H"},{"J","J"},{"K","K"},{"L","L"},{"SEMICOLON",";"},{"QUOTE","'"},
            {"ENTER","Enter"}
        });

        addRow(keyboard, new String[][] {
            {"LSHIFT","Shift"},{"Z","Z"},{"X","X"},{"C","C"},{"V","V"},{"B","B"},
            {"N","N"},{"M","M"},{"COMMA",","},{"PERIOD","."},{"SLASH","/"},
            {"UP","↑"},{"RSHIFT","Shift"}
        });

        addRow(keyboard, new String[][] {
            {"LCTRL","Ctrl"},{"LGUI","Win"},{"LALT","Alt"},{"SPACE","ESPAÇO"},
            {"RALT","Alt"},{"LEFT","←"},{"DOWN","↓"},{"RIGHT","→"}
        });

        TextView footer = text("RGB GAMING MODE  •  BLUETOOTH HID  •  O layout de caracteres segue o Windows", 9, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        root.addView(footer, new LinearLayout.LayoutParams(-1, 18));
        animateBrand(brand);
    }

    private void addRow(LinearLayout parent, String[][] keys) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < keys.length; i++) {
            String id = keys[i][0];
            String label = keys[i][1];
            int hue = (int) ((i * 35f + keys.length * 10f) % 360);
            int accent = Color.HSVToColor(new float[]{hue, 0.86f, 1f});
            Button key = actionButton(label, accent);
            key.setBackground(keyBackground(accent));
            key.setElevation(4f);
            key.setShadowLayer(5f, 0f, 0f, accent);
            key.setIncludeFontPadding(false);
            key.setMinWidth(0);
            key.setMinimumWidth(0);
            key.setTextSize(label.length() > 5 ? 10 : (label.length() > 3 ? 12 : 16));
            key.setOnTouchListener((view, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        view.setScaleX(0.95f);
                        view.setScaleY(0.93f);
                        keyDown(id);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.setScaleX(1f);
                        view.setScaleY(1f);
                        keyUp(id);
                        return true;
                    default:
                        return true;
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, keyWeight(id));
            params.setMargins(3, 2, 3, 2);
            row.addView(key, params);
        }
        parent.addView(row, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private float keyWeight(String id) {
        if (id.equals("SPACE")) return 4.3f;
        if (id.equals("BACKSPACE") || id.equals("ENTER") || id.equals("TAB")) return 1.55f;
        if (id.equals("LSHIFT") || id.equals("RSHIFT") || id.equals("LCTRL")) return 1.5f;
        if (id.equals("CAPSLOCK")) return 1.3f;
        return 1f;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }

    private Button actionButton(String value, int accent) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(TEXT);
        button.setAllCaps(false);
        button.setTextSize(11);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setPadding(5, 0, 5, 0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setBackground(roundRect(0xFF19253A, accent, 11));
        button.setElevation(3f);
        return button;
    }

    private GradientDrawable keyBackground(int accent) {
        GradientDrawable drawable = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] { 0xFF26344B, 0xFF111A29 }
        );
        drawable.setCornerRadius(10);
        drawable.setStroke(2, accent);
        return drawable;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        drawable.setStroke(2, stroke);
        return drawable;
    }

    private void animateBrand(View brand) {
        brand.animate().alpha(0.62f).setDuration(850).withEndAction(
            () -> brand.animate().alpha(1f).setDuration(850).withEndAction(
                () -> animateBrand(brand)
            ).start()
        ).start();
    }

    private boolean hasPermission(String permission) {
        return Build.VERSION.SDK_INT < 31 || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void checkBluetoothPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            List<String> needed = new ArrayList<>();
            if (!hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) needed.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (!hasPermission(Manifest.permission.BLUETOOTH_ADVERTISE)) needed.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            if (!needed.isEmpty()) {
                requestPermissions(needed.toArray(new String[0]), REQUEST_PERMISSIONS);
                return;
            }
        }
        initializeBluetooth();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSIONS) {
            boolean ok = grantResults.length > 0;
            for (int result : grantResults) if (result != PackageManager.PERMISSION_GRANTED) ok = false;
            if (ok) initializeBluetooth();
            else {
                setStatus("PERMISSÃO NECESSÁRIA", PINK);
                setHelp("Permita Dispositivos por perto para usar o teclado Bluetooth.");
            }
        }
    }

    private void initializeBluetooth() {
        BluetoothManager manager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        bluetoothAdapter = manager == null ? null : manager.getAdapter();
        if (bluetoothAdapter == null) {
            setStatus("BLUETOOTH NÃO DISPONÍVEL", PINK);
            setHelp("Este dispositivo não oferece Bluetooth clássico.");
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            setStatus("ATIVE O BLUETOOTH", 0xFFFFD166);
            try {
                startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQUEST_ENABLE_BT);
            } catch (SecurityException e) {
                setHelp("Não foi possível solicitar a ativação do Bluetooth.");
            }
            return;
        }
        requestHidProfile();
    }

    private void requestHidProfile() {
        if (profileProxyRequested || bluetoothAdapter == null) return;
        profileProxyRequested = true;
        setStatus("CARREGANDO PERFIL HID…", 0xFFFFD166);
        setHelp("Verificando se o fabricante disponibiliza Bluetooth HID Device.");
        try {
            boolean requested = bluetoothAdapter.getProfileProxy(this, profileListener, BluetoothProfile.HID_DEVICE);
            if (!requested) {
                profileProxyRequested = false;
                setStatus("HID NÃO SUPORTADO", PINK);
                setHelp("O sistema deste celular não disponibilizou o serviço Bluetooth HID Device.");
            }
        } catch (RuntimeException e) {
            profileProxyRequested = false;
            setStatus("HID INDISPONÍVEL", PINK);
            setHelp("Não foi possível acessar o perfil HID neste aparelho.");
        }
    }

    private void registerHidApp() {
        if (hidDevice == null || hidRegistered) return;
        try {
            BluetoothHidDeviceAppSdpSettings settings = new BluetoothHidDeviceAppSdpSettings(
                "RGB USB Keyboard",
                "RGB Bluetooth HID Keyboard",
                "NycolGames",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                KEYBOARD_REPORT_DESCRIPTOR
            );
            boolean accepted = hidDevice.registerApp(settings, null, null, callbackExecutor, hidCallback);
            if (!accepted) {
                setStatus("REGISTRO HID RECUSADO", PINK);
                setHelp("O serviço Bluetooth do fabricante recusou o registro do teclado.");
            } else {
                setStatus("REGISTRANDO TECLADO HID…", 0xFFFFD166);
            }
        } catch (RuntimeException e) {
            setStatus("FALHA AO REGISTRAR HID", PINK);
            setHelp("Verifique a permissão Bluetooth e a compatibilidade do aparelho.");
        }
    }

    private void makeDiscoverable() {
        if (!hasPermission(Manifest.permission.BLUETOOTH_ADVERTISE)) {
            checkBluetoothPermissions();
            return;
        }
        if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled()) {
            initializeBluetooth();
            return;
        }
        if (!hidRegistered) {
            if (hidDevice != null) registerHidApp();
            Toast.makeText(this, "Aguarde o perfil HID ficar pronto.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            intent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300);
            startActivityForResult(intent, REQUEST_DISCOVERABLE);
        } catch (SecurityException e) {
            setStatus("NÃO FOI POSSÍVEL ANUNCIAR", PINK);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ENABLE_BT) {
            if (resultCode == RESULT_OK) {
                profileProxyRequested = false;
                requestHidProfile();
            } else {
                setStatus("BLUETOOTH DESATIVADO", PINK);
            }
        } else if (requestCode == REQUEST_DISCOVERABLE) {
            if (resultCode > 0) {
                setHelp("Telefone detectável. No Windows 11, adicione um dispositivo Bluetooth.");
                if (hidDevice != null && !hidRegistered) mainHandler.postDelayed(this::registerHidApp, 500);
            } else {
                setHelp("A detecção foi cancelada. Você pode tentar novamente.");
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (bluetoothAdapter != null && bluetoothAdapter.isEnabled() && hidDevice != null && !hidRegistered) {
            mainHandler.postDelayed(this::registerHidApp, 500);
        }
    }

    private int usageFor(String id) {
        if (id.length() == 1 && id.charAt(0) >= 'A' && id.charAt(0) <= 'Z') return 0x04 + id.charAt(0) - 'A';
        if (id.length() == 1 && id.charAt(0) >= '1' && id.charAt(0) <= '9') return 0x1E + id.charAt(0) - '1';
        if (id.equals("0")) return 0x27;
        switch (id) {
            case "ENTER": return 0x28;
            case "ESC": return 0x29;
            case "BACKSPACE": return 0x2A;
            case "TAB": return 0x2B;
            case "SPACE": return 0x2C;
            case "MINUS": return 0x2D;
            case "EQUAL": return 0x2E;
            case "LBRACKET": return 0x2F;
            case "RBRACKET": return 0x30;
            case "BACKSLASH": return 0x31;
            case "SEMICOLON": return 0x33;
            case "QUOTE": return 0x34;
            case "BACKTICK": return 0x35;
            case "COMMA": return 0x36;
            case "PERIOD": return 0x37;
            case "SLASH": return 0x38;
            case "CAPSLOCK": return 0x39;
            case "F1": return 0x3A;
            case "F2": return 0x3B;
            case "F3": return 0x3C;
            case "F4": return 0x3D;
            case "F5": return 0x3E;
            case "F6": return 0x3F;
            case "F7": return 0x40;
            case "F8": return 0x41;
            case "F9": return 0x42;
            case "F10": return 0x43;
            case "F11": return 0x44;
            case "F12": return 0x45;
            case "DELETE": return 0x4C;
            case "RIGHT": return 0x4F;
            case "LEFT": return 0x50;
            case "DOWN": return 0x51;
            case "UP": return 0x52;
            default: return 0;
        }
    }

    private int modifierFor(String id) {
        switch (id) {
            case "LCTRL": return 0xE0;
            case "LSHIFT": return 0xE1;
            case "LALT": return 0xE2;
            case "LGUI": return 0xE3;
            case "RCTRL": return 0xE4;
            case "RSHIFT": return 0xE5;
            case "RALT": return 0xE6;
            case "RGUI": return 0xE7;
            default: return 0;
        }
    }

    private void keyDown(String id) {
        playKeyFeedback();
        int modifier = modifierFor(id);
        int usage = usageFor(id);
        if (modifier != 0) pressedModifiers.add(modifier);
        else if (usage != 0) pressedUsages.add(usage);
        sendCurrentReport();
    }

    private void keyUp(String id) {
        int modifier = modifierFor(id);
        int usage = usageFor(id);
        if (modifier != 0) pressedModifiers.remove(modifier);
        else if (usage != 0) pressedUsages.remove(usage);
        sendCurrentReport();
    }

    private void clearAllKeys() {
        pressedModifiers.clear();
        pressedUsages.clear();
        sendCurrentReport();
    }

    private void sendCurrentReport() {
        if (hidDevice == null || connectedHost == null || !hidRegistered) return;
        if (!hasPermission(Manifest.permission.BLUETOOTH_CONNECT)) return;
        byte[] report = new byte[8];
        for (Integer modifier : pressedModifiers) {
            int bit = modifier - 0xE0;
            if (bit >= 0 && bit < 8) report[0] = (byte) (report[0] | (1 << bit));
        }
        int index = 2;
        for (Integer usage : pressedUsages) {
            if (index >= report.length) break;
            report[index++] = (byte) (usage & 0xFF);
        }
        try {
            hidDevice.sendReport(connectedHost, 0, report);
        } catch (SecurityException ignored) {
            setStatus("PERMISSÃO BLUETOOTH PERDIDA", PINK);
        }
    }

    private void playKeyFeedback() {
        if (soundEnabled && toneGenerator != null) toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP2, 28);
        if (vibrationEnabled && vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= 26) vibrator.vibrate(VibrationEffect.createOneShot(10, VibrationEffect.DEFAULT_AMPLITUDE));
            else vibrator.vibrate(10);
        }
    }

    private void setStatus(String value, int color) {
        runOnUiThread(() -> {
            if (statusText != null) {
                statusText.setText("● " + value);
                statusText.setTextColor(color);
            }
        });
    }

    private void setDevice(String value) {
        runOnUiThread(() -> { if (deviceText != null) deviceText.setText(value); });
    }

    private void setHelp(String value) {
        runOnUiThread(() -> { if (helpText != null) helpText.setText(value); });
    }

    @Override
    protected void onDestroy() {
        clearAllKeys();
        if (hidDevice != null) {
            try {
                if (hidRegistered) hidDevice.unregisterApp();
                if (bluetoothAdapter != null) bluetoothAdapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice);
            } catch (SecurityException ignored) {}
        }
        if (toneGenerator != null) toneGenerator.release();
        super.onDestroy();
    }
}
