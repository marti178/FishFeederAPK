package com.example.fishfeeder;

import android.Manifest;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelUuid;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final UUID SERVICE_UUID = UUID.fromString("5b857000-2f5c-4e7b-bb6d-4f77230c0001");
    private static final UUID CONFIG_UUID = UUID.fromString("5b857001-2f5c-4e7b-bb6d-4f77230c0001");

    private final Row[] rows = new Row[] {
            new Row(12, 0, 1, true),
            new Row(18, 0, 1, false),
            new Row(21, 0, 1, false)
    };

    private TextView status;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic configCharacteristic;
    private Button saveButton;
    private Button feedNowButton;
    private boolean mtuReady = false;

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice device = result.getDevice();
            stopScan();
            setStatus("Conectando...");
            gatt = device.connectGatt(MainActivity.this, false, gattCallback);
        }
    };

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt gatt, int statusCode, int newState) {
            if (newState == android.bluetooth.BluetoothProfile.STATE_CONNECTED) {
                runOnUiThread(() -> setStatus("Conectado. Buscando servicio..."));
                gatt.discoverServices();
            } else {
                runOnUiThread(() -> {
                    configCharacteristic = null;
                    mtuReady = false;
                    setButtonsEnabled(false);
                    setStatus("Desconectado");
                });
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt gatt, int statusCode) {
            BluetoothGattService service = gatt.getService(SERVICE_UUID);
            if (service != null) {
                configCharacteristic = service.getCharacteristic(CONFIG_UUID);
            }
            runOnUiThread(() -> {
                boolean ok = configCharacteristic != null;
                setButtonsEnabled(false);
                setStatus(ok ? "Ajustando conexion BLE..." : "Servicio no encontrado");
            });
            if (configCharacteristic != null && !gatt.requestMtu(247)) {
                mtuReady = true;
                runOnUiThread(() -> {
                    setButtonsEnabled(true);
                    setStatus("Listo para guardar");
                });
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt gatt, int mtu, int statusCode) {
            mtuReady = true;
            runOnUiThread(() -> {
                setButtonsEnabled(true);
                setStatus(statusCode == BluetoothGatt.GATT_SUCCESS
                        ? "Listo para guardar MTU " + mtu
                        : "Listo para guardar");
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int statusCode) {
            runOnUiThread(() -> setStatus(statusCode == BluetoothGatt.GATT_SUCCESS
                    ? "Configuracion enviada"
                    : "Error al enviar: " + statusCode));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestBlePermissions();

        BluetoothManager manager = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager.getAdapter();
        scanner = adapter.getBluetoothLeScanner();

        FrameLayout container = new FrameLayout(this);

        ImageView background = new ImageView(this);
        background.setImageResource(R.drawable.image_bubbles);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);

        container.addView(background);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);

        container.addView(root);

        setContentView(container);

        TextView title = new TextView(this);
        title.setText("Fish Feeder");
        title.setTextSize(26);
        root.addView(title);

        status = new TextView(this);
        status.setText("Pulsa el boton fisico BT y luego Buscar alimentador.");
        status.setTextSize(20);
        status.setTypeface(null, Typeface.BOLD);
        status.setPadding(0, 400, 0, 20);
        root.addView(status);

        Button scanButton = new Button(this);
        scanButton.setText("Buscar alimentador");
        scanButton.setTypeface(null, Typeface.BOLD);
        scanButton.setOnClickListener(v -> startScan());
        root.addView(scanButton);

        for (int i = 0; i < rows.length; i++) {
            int index = i;
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setPadding(0, 16, 0, 0);

            rows[i].enabledView = new CheckBox(this);
            rows[i].enabledView.setText("Horario " + (i + 1));
            rows[i].enabledView.setChecked(rows[i].enabled);
            line.addView(rows[i].enabledView);

            rows[i].timeButton = new Button(this);
            rows[i].timeButton.setText(timeText(rows[i]));
            rows[i].timeButton.setOnClickListener(v -> pickTime(index));
            line.addView(rows[i].timeButton);


            LinearLayout rationLayout = new LinearLayout(this);
            int margen = (int) (40 * getResources().getDisplayMetrics().density);

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            params.setMargins(margen, 0, 0, 0);


            rationLayout.setLayoutParams(params);
            rationLayout.setOrientation(LinearLayout.VERTICAL);

            TextView rationTitle = new TextView(this);
            rationTitle.setText("Raciones");
            rationTitle.setTypeface(null, Typeface.BOLD);

            rationLayout.addView(rationTitle);

            rows[i].rationsPicker = new NumberPicker(this);
            rows[i].rationsPicker.setMinValue(1);
            rows[i].rationsPicker.setMaxValue(9);
            rows[i].rationsPicker.setValue(rows[i].rations);


            rationLayout.addView(rows[i].rationsPicker);

            line.addView(rationLayout);


            root.addView(line);
        }

        saveButton = new Button(this);
        saveButton.setText("Guardar en alimentador");
        saveButton.setOnClickListener(v -> sendConfig(false));
        root.addView(saveButton);

        feedNowButton = new Button(this);
        feedNowButton.setText("Alimentar ahora");
        feedNowButton.setOnClickListener(v -> sendConfig(true));
        root.addView(feedNowButton);

        setButtonsEnabled(false);
    }

    private void requestBlePermissions() {
        List<String> permissions = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN);
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        requestPermissions(permissions.toArray(new String[0]), 1);
    }

    private boolean hasBlePermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void startScan() {
        if (!hasBlePermission()) {
            requestBlePermissions();
            Toast.makeText(this, "Permiso Bluetooth requerido", Toast.LENGTH_SHORT).show();
            return;
        }

        setStatus("Buscando FishFeeder...");
        ScanFilter filter = new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE_UUID)).build();
        ScanSettings settings = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        scanner.startScan(Arrays.asList(filter), settings, scanCallback);
    }

    private void stopScan() {
        try {
            scanner.stopScan(scanCallback);
        } catch (Exception ignored) {
        }
    }

    private void sendConfig(boolean feedNow) {
        if (configCharacteristic == null || gatt == null) {
            setStatus("No conectado");
            return;
        }
        if (!mtuReady) {
            setStatus("Esperando conexion BLE...");
            return;
        }

        StringBuilder json = new StringBuilder();
        json.append("{\"epoch\":").append(Instant.now().getEpochSecond());
        json.append(",\"tzOffsetSec\":").append(TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000);
        json.append(",\"feedNow\":").append(feedNow ? "true" : "false");
        json.append(",\"feedNowRations\":1");
        json.append(",\"schedules\":[");
        for (int i = 0; i < rows.length; i++) {
            Row row = rows[i];
            if (i > 0) json.append(",");
            json.append("{\"enabled\":").append(row.enabledView.isChecked() ? "true" : "false");
            json.append(",\"hour\":").append(row.hour);
            json.append(",\"minute\":").append(row.minute);
            json.append(",\"rations\":").append(row.rationsPicker.getValue());
            json.append("}");
        }
        json.append("]}");

        byte[] payload = json.toString().getBytes(StandardCharsets.UTF_8);
        configCharacteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        if (Build.VERSION.SDK_INT >= 33) {
            int result = gatt.writeCharacteristic(
                    configCharacteristic,
                    payload,
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            );
            setStatus(result == BluetoothStatusCodes.SUCCESS ? "Enviando..." : "No se pudo enviar: " + result);
        } else {
            configCharacteristic.setValue(payload);
            boolean started = gatt.writeCharacteristic(configCharacteristic);
            setStatus(started ? "Enviando..." : "No se pudo iniciar envio");
        }
    }

    private void pickTime(int index) {
        Row row = rows[index];
        TimePickerDialog dialog = new TimePickerDialog(this, (view, hourOfDay, minute) -> {
            row.hour = hourOfDay;
            row.minute = minute;
            row.timeButton.setText(timeText(row));
        }, row.hour, row.minute, true);
        dialog.show();
    }

    private String timeText(Row row) {
        return String.format(Locale.US, "%02d:%02d", row.hour, row.minute);
    }

    private void setButtonsEnabled(boolean enabled) {
        saveButton.setEnabled(enabled);
        feedNowButton.setEnabled(enabled);
    }

    private void setStatus(String text) {
        status.setText(text);
    }

    @Override
    protected void onDestroy() {
        stopScan();
        if (gatt != null) gatt.close();
        super.onDestroy();
    }

    private static class Row {
        int hour;
        int minute;
        int rations;
        boolean enabled;
        CheckBox enabledView;
        Button timeButton;
        NumberPicker rationsPicker;

        Row(int hour, int minute, int rations, boolean enabled) {
            this.hour = hour;
            this.minute = minute;
            this.rations = rations;
            this.enabled = enabled;
        }
    }
}
