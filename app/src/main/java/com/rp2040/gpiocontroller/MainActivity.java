package com.rp2040.gpiocontroller;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {
    private static final String ACTION_USB_PERMISSION = "com.rp2040.gpiocontroller.USB_PERMISSION";
    private static final int RASPBERRY_PI_VENDOR_ID = 0x2E8A;
    private static final int USB_TIMEOUT_MS = 1000;
    private static final int[] GPIO_PINS = {
            0, 1, 2, 3, 4, 5, 6, 7,
            8, 9, 10, 11, 12, 13, 14, 15,
            17, 18, 19, 20, 21, 22,
            26, 27, 28, 29
    };
    private static final int BOARD_LED_PIN = 16;

    private UsbManager usbManager;
    private UsbDevice selectedDevice;
    private UsbDeviceConnection connection;
    private UsbInterface controlInterface;
    private UsbInterface dataInterface;
    private UsbEndpoint bulkInEndpoint;
    private UsbEndpoint bulkOutEndpoint;
    private Thread readerThread;
    private volatile boolean reading;

    private TextView statusText;
    private TextView pwmDutyText;
    private TextView logText;
    private Button connectButton;
    private Button allOffButton;
    private Button pwmStartButton;
    private Button pwmStopButton;
    private Button inputReadButton;
    private Button adcReadButton;
    private Button sendButton;
    private EditText pwmPinInput;
    private EditText pwmFreqInput;
    private EditText inputPinInput;
    private EditText adcPinInput;
    private EditText customCommandInput;
    private SeekBar pwmDutySeek;
    private Spinner pullSpinner;
    private Spinner spiBusSpinner;
    private EditText spiSckInput;
    private EditText spiMosiInput;
    private EditText spiMisoInput;
    private EditText spiBaudInput;
    private EditText spiHexInput;
    private EditText spiReadLenInput;
    private Spinner i2cBusSpinner;
    private EditText i2cSclInput;
    private EditText i2cSdaInput;
    private EditText i2cFreqInput;
    private EditText i2cAddressInput;
    private EditText i2cHexInput;
    private EditText i2cReadLenInput;
    private Spinner uartBusSpinner;
    private EditText uartTxInput;
    private EditText uartRxInput;
    private EditText uartBaudInput;
    private EditText uartTextInput;
    private EditText uartReadLenInput;
    private EditText ledRedInput;
    private EditText ledGreenInput;
    private EditText ledBlueInput;
    private final List<Button> peripheralButtons = new ArrayList<>();
    private final List<PwmChannelUi> pwmChannels = new ArrayList<>();
    private final Map<Integer, Button> gpioButtons = new HashMap<>();
    private final Map<Integer, Boolean> gpioStates = new HashMap<>();

    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action)) {
                UsbDevice device = getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice.class);
                if (device != null) {
                    log("USB collegata: " + describeDevice(device));
                    scanForDevice();
                }
                return;
            }

            if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action)) {
                UsbDevice device = getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice.class);
                if (device != null) {
                    log("USB scollegata: " + describeDevice(device));
                    if (selectedDevice != null && selectedDevice.getDeviceName().equals(device.getDeviceName())) {
                        disconnect();
                    }
                }
                return;
            }

            if (!ACTION_USB_PERMISSION.equals(action)) {
                return;
            }

            UsbDevice device = getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice.class);
            boolean granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
            if (granted && device != null) {
                selectedDevice = device;
                log("Permesso USB concesso.");
                connectToSelectedDevice();
            } else {
                log("Permesso USB negato.");
                updateUiState();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        usbManager = (UsbManager) getSystemService(Context.USB_SERVICE);
        registerUsbReceiver();
        buildUi();
        handleAttachedDevice(getIntent());
        scanForDevice();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleAttachedDevice(intent);
    }

    @Override
    protected void onDestroy() {
        disconnect();
        unregisterReceiver(usbReceiver);
        super.onDestroy();
    }

    private void registerUsbReceiver() {
        IntentFilter filter = new IntentFilter(ACTION_USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(usbReceiver, filter);
        }
    }

    private void buildUi() {
        int pad = dp(16);
        ScrollView page = new ScrollView(this);
        page.setBackgroundColor(0xFFF6F8FA);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad + getStatusBarPadding(), pad, pad);
        page.addView(root);

        TextView title = new TextView(this);
        title.setText("RP2040 GPIO");
        title.setTextSize(28);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(0xFF111827);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("GPIO, 16 PWM, 2 SPI, 2 I2C, 2 UART e 4 ADC via USB OTG.");
        subtitle.setTextSize(15);
        subtitle.setTextColor(0xFF4B5563);
        subtitle.setPadding(0, dp(4), 0, dp(12));
        root.addView(subtitle);

        statusText = text("Stato: non collegato", 16, true);
        root.addView(statusText);

        connectButton = actionButton("Cerca e collega RP2040");
        connectButton.setOnClickListener(v -> scanForDevice());
        root.addView(connectButton);

        root.addView(sectionTitle("Uscite digitali"));
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(4);
        grid.setUseDefaultMargins(false);
        for (int pin : GPIO_PINS) {
            Button button = compactButton("GPIO " + pin + "\nOFF");
            button.setOnClickListener(v -> toggleDigitalPin(pin));
            gpioButtons.put(pin, button);
            gpioStates.put(pin, false);
            grid.addView(button, gridParams());
        }
        root.addView(grid);

        allOffButton = actionButton("Spegni tutti i GPIO");
        allOffButton.setOnClickListener(v -> allDigitalOff());
        root.addView(allOffButton);

        root.addView(sectionTitle("LED RGB scheda"));
        root.addView(createBoardLedPanel());

        root.addView(sectionTitle("PWM"));
        LinearLayout pwmRow = new LinearLayout(this);
        pwmRow.setOrientation(LinearLayout.HORIZONTAL);
        pwmPinInput = numericInput("Pin");
        pwmPinInput.setText("2");
        pwmFreqInput = numericInput("Hz");
        pwmFreqInput.setText("1000");
        pwmRow.addView(pwmPinInput, weightedInputParams(true));
        pwmRow.addView(pwmFreqInput, weightedInputParams(false));
        root.addView(pwmRow);

        pwmDutyText = text("Duty: 50%", 15, false);
        root.addView(pwmDutyText);
        pwmDutySeek = new SeekBar(this);
        pwmDutySeek.setMax(100);
        pwmDutySeek.setProgress(50);
        pwmDutySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                pwmDutyText.setText("Duty: " + progress + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        root.addView(pwmDutySeek);

        LinearLayout pwmButtons = new LinearLayout(this);
        pwmButtons.setOrientation(LinearLayout.HORIZONTAL);
        pwmStartButton = actionButton("Avvia PWM");
        pwmStartButton.setOnClickListener(v -> startPwm());
        pwmStopButton = actionButton("Stop PWM");
        pwmStopButton.setOnClickListener(v -> stopPwm());
        pwmButtons.addView(pwmStartButton, weightedButtonParams(true));
        pwmButtons.addView(pwmStopButton, weightedButtonParams(false));
        root.addView(pwmButtons);

        root.addView(sectionTitle("16 canali PWM"));
        for (int channel = 0; channel < 16; channel++) {
            root.addView(createPwmChannelRow(channel));
        }

        root.addView(sectionTitle("Ingressi"));
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputPinInput = numericInput("Pin input");
        inputPinInput.setText("2");
        pullSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                new String[]{"NONE", "UP", "DOWN"}
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        pullSpinner.setAdapter(adapter);
        pullSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, android.view.View view, int position, long id) {
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        inputRow.addView(inputPinInput, weightedInputParams(true));
        inputRow.addView(pullSpinner, weightedInputParams(false));
        root.addView(inputRow);

        inputReadButton = actionButton("Leggi input digitale");
        inputReadButton.setOnClickListener(v -> readInput());
        root.addView(inputReadButton);

        LinearLayout adcRow = new LinearLayout(this);
        adcRow.setOrientation(LinearLayout.HORIZONTAL);
        adcPinInput = numericInput("Pin ADC 26-29");
        adcPinInput.setText("26");
        adcReadButton = actionButton("Leggi ADC");
        adcReadButton.setOnClickListener(v -> readAdc());
        adcRow.addView(adcPinInput, weightedInputParams(true));
        adcRow.addView(adcReadButton, weightedButtonParams(false));
        root.addView(adcRow);

        root.addView(sectionTitle("SPI"));
        root.addView(createSpiPanel());

        root.addView(sectionTitle("I2C"));
        root.addView(createI2cPanel());

        root.addView(sectionTitle("UART"));
        root.addView(createUartPanel());

        root.addView(sectionTitle("Comando libero"));
        customCommandInput = textInput("Es. D,5,1 oppure P,2,1000,50");
        customCommandInput.setImeOptions(EditorInfo.IME_ACTION_SEND);
        customCommandInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendCustomCommand();
                return true;
            }
            return false;
        });
        root.addView(customCommandInput);

        sendButton = actionButton("Invia comando");
        sendButton.setOnClickListener(v -> sendCustomCommand());
        root.addView(sendButton);

        root.addView(sectionTitle("Log"));
        logText = text("", 14, false);
        logText.setTextIsSelectable(true);
        logText.setMinHeight(dp(160));
        root.addView(logText);

        setContentView(page);
        log("Carica main.py aggiornato sulla scheda, poi collega l'RP2040-Zero via OTG senza premere BOOT.");
        updateUiState();
    }

    private LinearLayout createBoardLedPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);

        LinearLayout rgbRow = new LinearLayout(this);
        rgbRow.setOrientation(LinearLayout.HORIZONTAL);
        ledRedInput = numericInput("R 0-255");
        ledRedInput.setText("32");
        ledGreenInput = numericInput("G 0-255");
        ledGreenInput.setText("0");
        ledBlueInput = numericInput("B 0-255");
        ledBlueInput.setText("0");
        rgbRow.addView(ledRedInput, weightedInputParams(true));
        rgbRow.addView(ledGreenInput, weightedInputParams(false));
        rgbRow.addView(ledBlueInput, weightedInputParams(false));
        panel.addView(rgbRow);

        Button custom = actionButton("Imposta colore");
        custom.setOnClickListener(v -> setBoardLedFromInputs());
        peripheralButtons.add(custom);
        panel.addView(custom);

        Button test = actionButton("Test ciclo colori");
        test.setOnClickListener(v -> sendCommand("LEDT"));
        peripheralButtons.add(test);
        panel.addView(test);

        LinearLayout presetsOne = new LinearLayout(this);
        presetsOne.setOrientation(LinearLayout.HORIZONTAL);
        Button red = actionButton("Rosso");
        Button green = actionButton("Verde");
        Button blue = actionButton("Blu");
        red.setOnClickListener(v -> setBoardLed(40, 0, 0));
        green.setOnClickListener(v -> setBoardLed(0, 40, 0));
        blue.setOnClickListener(v -> setBoardLed(0, 0, 40));
        peripheralButtons.add(red);
        peripheralButtons.add(green);
        peripheralButtons.add(blue);
        presetsOne.addView(red, weightedButtonParams(true));
        presetsOne.addView(green, weightedButtonParams(false));
        presetsOne.addView(blue, weightedButtonParams(false));
        panel.addView(presetsOne);

        LinearLayout presetsTwo = new LinearLayout(this);
        presetsTwo.setOrientation(LinearLayout.HORIZONTAL);
        Button white = actionButton("Bianco");
        Button yellow = actionButton("Giallo");
        Button off = actionButton("Spegni LED");
        white.setOnClickListener(v -> setBoardLed(30, 30, 30));
        yellow.setOnClickListener(v -> setBoardLed(40, 30, 0));
        off.setOnClickListener(v -> setBoardLed(0, 0, 0));
        peripheralButtons.add(white);
        peripheralButtons.add(yellow);
        peripheralButtons.add(off);
        presetsTwo.addView(white, weightedButtonParams(true));
        presetsTwo.addView(yellow, weightedButtonParams(false));
        presetsTwo.addView(off, weightedButtonParams(false));
        panel.addView(presetsTwo);
        return panel;
    }

    private LinearLayout createPwmChannelRow(int channel) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(0, dp(4), 0, dp(6));

        TextView label = text("PWM " + channel, 15, true);
        block.addView(label);

        LinearLayout inputs = new LinearLayout(this);
        inputs.setOrientation(LinearLayout.HORIZONTAL);
        EditText pin = numericInput("Pin");
        pin.setText(String.valueOf(channel));
        EditText freq = numericInput("Hz");
        freq.setText("1000");
        EditText duty = numericInput("%");
        duty.setText("50");
        inputs.addView(pin, weightedInputParams(true));
        inputs.addView(freq, weightedInputParams(false));
        inputs.addView(duty, weightedInputParams(false));
        block.addView(inputs);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        Button start = actionButton("Avvia canale " + channel);
        Button stop = actionButton("Stop");
        PwmChannelUi ui = new PwmChannelUi(channel, pin, freq, duty, start, stop);
        pwmChannels.add(ui);
        start.setOnClickListener(v -> startPwmChannel(ui));
        stop.setOnClickListener(v -> stopPwmChannel(ui));
        buttons.addView(start, weightedButtonParams(true));
        buttons.addView(stop, weightedButtonParams(false));
        block.addView(buttons);
        return block;
    }

    private LinearLayout createSpiPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);

        spiBusSpinner = busSpinner();
        panel.addView(spiBusSpinner);

        LinearLayout pins = new LinearLayout(this);
        pins.setOrientation(LinearLayout.HORIZONTAL);
        spiSckInput = numericInput("SCK");
        spiSckInput.setText("2");
        spiMosiInput = numericInput("MOSI");
        spiMosiInput.setText("3");
        spiMisoInput = numericInput("MISO");
        spiMisoInput.setText("4");
        pins.addView(spiSckInput, weightedInputParams(true));
        pins.addView(spiMosiInput, weightedInputParams(false));
        pins.addView(spiMisoInput, weightedInputParams(false));
        panel.addView(pins);

        spiBaudInput = numericInput("Baud");
        spiBaudInput.setText("1000000");
        panel.addView(spiBaudInput);

        Button configure = actionButton("Configura SPI");
        configure.setOnClickListener(v -> configureSpi());
        peripheralButtons.add(configure);
        panel.addView(configure);

        spiHexInput = textInput("Dati HEX, es. 9F");
        panel.addView(spiHexInput);
        spiReadLenInput = numericInput("Byte da leggere");
        spiReadLenInput.setText("1");
        panel.addView(spiReadLenInput);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button write = actionButton("Write");
        Button read = actionButton("Read");
        Button transfer = actionButton("Write/Read");
        write.setOnClickListener(v -> spiWrite());
        read.setOnClickListener(v -> spiRead());
        transfer.setOnClickListener(v -> spiWriteRead());
        peripheralButtons.add(write);
        peripheralButtons.add(read);
        peripheralButtons.add(transfer);
        actions.addView(write, weightedButtonParams(true));
        actions.addView(read, weightedButtonParams(false));
        actions.addView(transfer, weightedButtonParams(false));
        panel.addView(actions);
        return panel;
    }

    private LinearLayout createI2cPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);

        i2cBusSpinner = busSpinner();
        panel.addView(i2cBusSpinner);

        LinearLayout pins = new LinearLayout(this);
        pins.setOrientation(LinearLayout.HORIZONTAL);
        i2cSclInput = numericInput("SCL");
        i2cSclInput.setText("5");
        i2cSdaInput = numericInput("SDA");
        i2cSdaInput.setText("4");
        i2cFreqInput = numericInput("Hz");
        i2cFreqInput.setText("400000");
        pins.addView(i2cSclInput, weightedInputParams(true));
        pins.addView(i2cSdaInput, weightedInputParams(false));
        pins.addView(i2cFreqInput, weightedInputParams(false));
        panel.addView(pins);

        Button configure = actionButton("Configura I2C");
        configure.setOnClickListener(v -> configureI2c());
        peripheralButtons.add(configure);
        panel.addView(configure);

        LinearLayout data = new LinearLayout(this);
        data.setOrientation(LinearLayout.HORIZONTAL);
        i2cAddressInput = textInput("Addr, es. 0x3C");
        i2cAddressInput.setText("0x3C");
        i2cReadLenInput = numericInput("Byte");
        i2cReadLenInput.setText("1");
        data.addView(i2cAddressInput, weightedInputParams(true));
        data.addView(i2cReadLenInput, weightedInputParams(false));
        panel.addView(data);

        i2cHexInput = textInput("Dati HEX");
        panel.addView(i2cHexInput);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button scan = actionButton("Scan");
        Button write = actionButton("Write");
        Button read = actionButton("Read");
        scan.setOnClickListener(v -> i2cScan());
        write.setOnClickListener(v -> i2cWrite());
        read.setOnClickListener(v -> i2cRead());
        peripheralButtons.add(scan);
        peripheralButtons.add(write);
        peripheralButtons.add(read);
        actions.addView(scan, weightedButtonParams(true));
        actions.addView(write, weightedButtonParams(false));
        actions.addView(read, weightedButtonParams(false));
        panel.addView(actions);
        return panel;
    }

    private LinearLayout createUartPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);

        uartBusSpinner = busSpinner();
        panel.addView(uartBusSpinner);

        LinearLayout pins = new LinearLayout(this);
        pins.setOrientation(LinearLayout.HORIZONTAL);
        uartTxInput = numericInput("TX");
        uartTxInput.setText("0");
        uartRxInput = numericInput("RX");
        uartRxInput.setText("1");
        uartBaudInput = numericInput("Baud");
        uartBaudInput.setText("115200");
        pins.addView(uartTxInput, weightedInputParams(true));
        pins.addView(uartRxInput, weightedInputParams(false));
        pins.addView(uartBaudInput, weightedInputParams(false));
        panel.addView(pins);

        Button configure = actionButton("Configura UART");
        configure.setOnClickListener(v -> configureUart());
        peripheralButtons.add(configure);
        panel.addView(configure);

        uartTextInput = textInput("Testo da inviare");
        panel.addView(uartTextInput);
        uartReadLenInput = numericInput("Byte da leggere");
        uartReadLenInput.setText("32");
        panel.addView(uartReadLenInput);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button write = actionButton("Invia testo");
        Button read = actionButton("Leggi");
        write.setOnClickListener(v -> uartWrite());
        read.setOnClickListener(v -> uartRead());
        peripheralButtons.add(write);
        peripheralButtons.add(read);
        actions.addView(write, weightedButtonParams(true));
        actions.addView(read, weightedButtonParams(false));
        panel.addView(actions);
        return panel;
    }

    private Spinner busSpinner() {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_spinner_item,
                new String[]{"0", "1"}
        );
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        return spinner;
    }

    private TextView sectionTitle(String value) {
        TextView view = text(value, 18, true);
        view.setPadding(0, dp(18), 0, dp(6));
        return view;
    }

    private TextView text(String value, int size, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(0xFF111827);
        view.setPadding(0, dp(5), 0, dp(5));
        if (bold) {
            view.setTypeface(null, Typeface.BOLD);
        }
        return view;
    }

    private EditText numericInput(String hint) {
        EditText editText = textInput(hint);
        editText.setInputType(InputType.TYPE_CLASS_NUMBER);
        return editText;
    }

    private EditText textInput(String hint) {
        EditText editText = new EditText(this);
        editText.setHint(hint);
        editText.setTextSize(15);
        editText.setSingleLine(true);
        editText.setPadding(dp(12), 0, dp(12), 0);
        editText.setBackgroundColor(0xFFFFFFFF);
        editText.setTextColor(0xFF111827);
        editText.setHintTextColor(0xFF6B7280);
        editText.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(52)
        ));
        return editText;
    }

    private Button actionButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setMinHeight(dp(52));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(54)
        );
        params.setMargins(0, dp(8), 0, 0);
        button.setLayoutParams(params);
        return button;
    }

    private Button compactButton(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(58));
        return button;
    }

    private GridLayout.LayoutParams gridParams() {
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = 0;
        params.height = dp(62);
        params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        params.setMargins(dp(3), dp(3), dp(3), dp(3));
        return params;
    }

    private LinearLayout.LayoutParams weightedInputParams(boolean first) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(52), 1);
        params.setMargins(first ? 0 : dp(5), dp(6), first ? dp(5) : 0, 0);
        return params;
    }

    private LinearLayout.LayoutParams weightedButtonParams(boolean first) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(54), 1);
        params.setMargins(first ? 0 : dp(5), dp(8), first ? dp(5) : 0, 0);
        return params;
    }

    private void toggleDigitalPin(int pin) {
        boolean next = !Boolean.TRUE.equals(gpioStates.get(pin));
        sendCommand("D," + pin + "," + (next ? 1 : 0));
        setPinVisualState(pin, next);
    }

    private void allDigitalOff() {
        sendCommand("X,0");
        for (int pin : GPIO_PINS) {
            setPinVisualState(pin, false);
        }
    }

    private void setBoardLedFromInputs() {
        Integer red = readNumber(ledRedInput, "Rosso non valido");
        Integer green = readNumber(ledGreenInput, "Verde non valido");
        Integer blue = readNumber(ledBlueInput, "Blu non valido");
        if (red == null || green == null || blue == null) {
            return;
        }
        if (!isByteColor(red) || !isByteColor(green) || !isByteColor(blue)) {
            Toast.makeText(this, "I colori devono essere tra 0 e 255", Toast.LENGTH_SHORT).show();
            return;
        }
        setBoardLed(red, green, blue);
    }

    private void setBoardLed(int red, int green, int blue) {
        ledRedInput.setText(String.valueOf(red));
        ledGreenInput.setText(String.valueOf(green));
        ledBlueInput.setText(String.valueOf(blue));
        sendCommand("LED," + red + "," + green + "," + blue);
    }

    private boolean isByteColor(int value) {
        return value >= 0 && value <= 255;
    }

    private void setPinVisualState(int pin, boolean on) {
        gpioStates.put(pin, on);
        Button button = gpioButtons.get(pin);
        if (button == null) {
            return;
        }
        button.setText("GPIO " + pin + "\n" + (on ? "ON" : "OFF"));
        button.setTextColor(on ? 0xFFFFFFFF : 0xFF111827);
        button.setBackgroundColor(on ? 0xFF16A34A : 0xFFE5E7EB);
    }

    private void startPwm() {
        Integer pin = readNumber(pwmPinInput, "Pin PWM non valido");
        Integer freq = readNumber(pwmFreqInput, "Frequenza non valida");
        if (pin == null || freq == null) {
            return;
        }
        if (isBoardLedPin(pin)) {
            return;
        }
        if (freq < 1) {
            Toast.makeText(this, "La frequenza deve essere almeno 1 Hz", Toast.LENGTH_SHORT).show();
            return;
        }
        sendCommand("P," + pin + "," + freq + "," + pwmDutySeek.getProgress());
    }

    private void stopPwm() {
        Integer pin = readNumber(pwmPinInput, "Pin PWM non valido");
        if (pin != null) {
            if (isBoardLedPin(pin)) {
                return;
            }
            sendCommand("S," + pin);
            setPinVisualState(pin, false);
        }
    }

    private void startPwmChannel(PwmChannelUi ui) {
        Integer pin = readNumber(ui.pinInput, "Pin PWM non valido");
        Integer freq = readNumber(ui.freqInput, "Frequenza PWM non valida");
        Integer duty = readNumber(ui.dutyInput, "Duty PWM non valido");
        if (pin == null || freq == null || duty == null) {
            return;
        }
        if (isBoardLedPin(pin)) {
            return;
        }
        if (duty < 0 || duty > 100) {
            Toast.makeText(this, "Duty deve essere tra 0 e 100", Toast.LENGTH_SHORT).show();
            return;
        }
        sendCommand("P," + pin + "," + freq + "," + duty);
        log("PWM channel " + ui.channel + " -> GPIO " + pin);
    }

    private void stopPwmChannel(PwmChannelUi ui) {
        Integer pin = readNumber(ui.pinInput, "Pin PWM non valido");
        if (pin != null) {
            if (isBoardLedPin(pin)) {
                return;
            }
            sendCommand("S," + pin);
        }
    }

    private void configureSpi() {
        Integer sck = readNumber(spiSckInput, "SCK non valido");
        Integer mosi = readNumber(spiMosiInput, "MOSI non valido");
        Integer miso = readNumber(spiMisoInput, "MISO non valido");
        Integer baud = readNumber(spiBaudInput, "Baud SPI non valido");
        if (sck != null && mosi != null && miso != null && baud != null) {
            if (isBoardLedPin(sck) || isBoardLedPin(mosi) || isBoardLedPin(miso)) {
                return;
            }
            sendCommand("SPI,C," + selectedBus(spiBusSpinner) + "," + sck + "," + mosi + "," + miso + "," + baud);
        }
    }

    private void spiWrite() {
        String hex = cleanHex(spiHexInput);
        if (hex != null) {
            sendCommand("SPI,W," + selectedBus(spiBusSpinner) + "," + hex);
        }
    }

    private void spiRead() {
        Integer len = readNumber(spiReadLenInput, "Lunghezza SPI non valida");
        if (len != null) {
            sendCommand("SPI,R," + selectedBus(spiBusSpinner) + "," + len);
        }
    }

    private void spiWriteRead() {
        String hex = cleanHex(spiHexInput);
        if (hex != null) {
            sendCommand("SPI,WR," + selectedBus(spiBusSpinner) + "," + hex);
        }
    }

    private void configureI2c() {
        Integer scl = readNumber(i2cSclInput, "SCL non valido");
        Integer sda = readNumber(i2cSdaInput, "SDA non valido");
        Integer freq = readNumber(i2cFreqInput, "Frequenza I2C non valida");
        if (scl != null && sda != null && freq != null) {
            if (isBoardLedPin(scl) || isBoardLedPin(sda)) {
                return;
            }
            sendCommand("I2C,C," + selectedBus(i2cBusSpinner) + "," + scl + "," + sda + "," + freq);
        }
    }

    private void i2cScan() {
        sendCommand("I2C,S," + selectedBus(i2cBusSpinner));
    }

    private void i2cWrite() {
        String address = cleanAddress(i2cAddressInput);
        String hex = cleanHex(i2cHexInput);
        if (address != null && hex != null) {
            sendCommand("I2C,W," + selectedBus(i2cBusSpinner) + "," + address + "," + hex);
        }
    }

    private void i2cRead() {
        String address = cleanAddress(i2cAddressInput);
        Integer len = readNumber(i2cReadLenInput, "Lunghezza I2C non valida");
        if (address != null && len != null) {
            sendCommand("I2C,R," + selectedBus(i2cBusSpinner) + "," + address + "," + len);
        }
    }

    private void configureUart() {
        Integer tx = readNumber(uartTxInput, "TX non valido");
        Integer rx = readNumber(uartRxInput, "RX non valido");
        Integer baud = readNumber(uartBaudInput, "Baud UART non valido");
        if (tx != null && rx != null && baud != null) {
            if (isBoardLedPin(tx) || isBoardLedPin(rx)) {
                return;
            }
            sendCommand("UART,C," + selectedBus(uartBusSpinner) + "," + tx + "," + rx + "," + baud);
        }
    }

    private void uartWrite() {
        String text = uartTextInput.getText().toString();
        if (text.isEmpty()) {
            Toast.makeText(this, "Scrivi testo UART", Toast.LENGTH_SHORT).show();
            return;
        }
        sendCommand("UART,W," + selectedBus(uartBusSpinner) + "," + toHex(text.getBytes(StandardCharsets.UTF_8)));
    }

    private void uartRead() {
        Integer len = readNumber(uartReadLenInput, "Lunghezza UART non valida");
        if (len != null) {
            sendCommand("UART,R," + selectedBus(uartBusSpinner) + "," + len);
        }
    }

    private void readInput() {
        Integer pin = readNumber(inputPinInput, "Pin input non valido");
        if (pin != null) {
            if (isBoardLedPin(pin)) {
                return;
            }
            String pull = String.valueOf(pullSpinner.getSelectedItem());
            sendCommand("I," + pin + "," + pull);
        }
    }

    private void readAdc() {
        Integer pin = readNumber(adcPinInput, "Pin ADC non valido");
        if (pin != null) {
            sendCommand("A," + pin);
        }
    }

    private void sendCustomCommand() {
        String command = customCommandInput.getText().toString().trim();
        if (command.isEmpty()) {
            Toast.makeText(this, "Scrivi un comando", Toast.LENGTH_SHORT).show();
            return;
        }
        sendCommand(command);
    }

    private Integer readNumber(EditText input, String errorMessage) {
        try {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) {
                throw new NumberFormatException();
            }
            return Integer.parseInt(text);
        } catch (NumberFormatException error) {
            Toast.makeText(this, errorMessage, Toast.LENGTH_SHORT).show();
            return null;
        }
    }

    private String selectedBus(Spinner spinner) {
        return String.valueOf(spinner.getSelectedItem());
    }

    private boolean isBoardLedPin(int pin) {
        if (pin != BOARD_LED_PIN) {
            return false;
        }
        Toast.makeText(this, "GPIO16 e riservato al LED RGB della scheda", Toast.LENGTH_SHORT).show();
        return true;
    }

    private String cleanHex(EditText input) {
        String value = input.getText().toString().replace(" ", "").trim();
        if (value.isEmpty()) {
            Toast.makeText(this, "Inserisci dati HEX", Toast.LENGTH_SHORT).show();
            return null;
        }
        if (!value.matches("[0-9a-fA-F]+")) {
            Toast.makeText(this, "HEX non valido", Toast.LENGTH_SHORT).show();
            return null;
        }
        return value.toUpperCase(Locale.US);
    }

    private String cleanAddress(EditText input) {
        String value = input.getText().toString().trim();
        if (value.isEmpty()) {
            Toast.makeText(this, "Indirizzo mancante", Toast.LENGTH_SHORT).show();
            return null;
        }
        try {
            Integer.decode(value);
            return value;
        } catch (NumberFormatException error) {
            Toast.makeText(this, "Indirizzo non valido", Toast.LENGTH_SHORT).show();
            return null;
        }
    }

    private String toHex(byte[] bytes) {
        char[] hex = new char[bytes.length * 2];
        char[] digits = "0123456789ABCDEF".toCharArray();
        for (int i = 0; i < bytes.length; i++) {
            int value = bytes[i] & 0xFF;
            hex[i * 2] = digits[value >>> 4];
            hex[i * 2 + 1] = digits[value & 0x0F];
        }
        return new String(hex);
    }

    private void handleAttachedDevice(Intent intent) {
        if (intent == null || !UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            return;
        }
        UsbDevice device = getParcelableExtra(intent, UsbManager.EXTRA_DEVICE, UsbDevice.class);
        if (device != null && isSupportedDevice(device)) {
            selectedDevice = device;
            requestPermissionIfNeeded(device);
        }
    }

    private void scanForDevice() {
        disconnectConnectionOnly();
        selectedDevice = null;

        for (UsbDevice device : usbManager.getDeviceList().values()) {
            log("Trovato: " + describeDevice(device));
            if (isSupportedDevice(device)) {
                selectedDevice = device;
                break;
            }
        }

        if (selectedDevice == null) {
            statusText.setText("Stato: RP2040 seriale non rilevato");
            log("Nessun RP2040/MicroPython seriale trovato.");
            updateUiState();
            return;
        }

        statusText.setText("Stato: rilevato " + describeDevice(selectedDevice));
        requestPermissionIfNeeded(selectedDevice);
        updateUiState();
    }

    private boolean isSupportedDevice(UsbDevice device) {
        if (device.getVendorId() == RASPBERRY_PI_VENDOR_ID) {
            return true;
        }
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface usbInterface = device.getInterface(i);
            if (usbInterface.getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA
                    || usbInterface.getInterfaceClass() == UsbConstants.USB_CLASS_COMM) {
                return true;
            }
        }
        return false;
    }

    private void requestPermissionIfNeeded(UsbDevice device) {
        if (usbManager.hasPermission(device)) {
            connectToSelectedDevice();
            return;
        }

        PendingIntent permissionIntent = PendingIntent.getBroadcast(
                this,
                0,
                new Intent(ACTION_USB_PERMISSION).setPackage(getPackageName()),
                PendingIntent.FLAG_IMMUTABLE
        );
        usbManager.requestPermission(device, permissionIntent);
        log("Richiesto permesso USB ad Android.");
    }

    private void connectToSelectedDevice() {
        if (selectedDevice == null || !usbManager.hasPermission(selectedDevice)) {
            updateUiState();
            return;
        }

        disconnectConnectionOnly();
        UsbSerialParts parts = findUsbSerialParts(selectedDevice);
        if (parts == null) {
            log("Errore: interfaccia seriale CDC non trovata.");
            updateUiState();
            return;
        }

        connection = usbManager.openDevice(selectedDevice);
        if (connection == null) {
            log("Errore: impossibile aprire la connessione USB.");
            updateUiState();
            return;
        }

        controlInterface = parts.controlInterface;
        dataInterface = parts.dataInterface;
        bulkInEndpoint = parts.bulkInEndpoint;
        bulkOutEndpoint = parts.bulkOutEndpoint;

        if (controlInterface != null && !connection.claimInterface(controlInterface, true)) {
            log("Errore: interfaccia controllo CDC occupata.");
            disconnectConnectionOnly();
            updateUiState();
            return;
        }
        if (!connection.claimInterface(dataInterface, true)) {
            log("Errore: interfaccia dati CDC occupata.");
            disconnectConnectionOnly();
            updateUiState();
            return;
        }

        configureCdcAcm();
        startReader();
        statusText.setText("Stato: collegato a " + describeDevice(selectedDevice));
        log("Connesso. Puoi usare GPIO, PWM, SPI, I2C, UART, input e ADC.");
        updateUiState();
    }

    private UsbSerialParts findUsbSerialParts(UsbDevice device) {
        UsbInterface control = null;
        UsbInterface data = null;
        UsbEndpoint bulkIn = null;
        UsbEndpoint bulkOut = null;

        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface usbInterface = device.getInterface(i);
            if (usbInterface.getInterfaceClass() == UsbConstants.USB_CLASS_COMM && control == null) {
                control = usbInterface;
            }
            if (usbInterface.getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA) {
                data = usbInterface;
            }
        }

        if (data == null) {
            data = findInterfaceWithBulkInOut(device);
        }
        if (data == null) {
            return null;
        }

        for (int i = 0; i < data.getEndpointCount(); i++) {
            UsbEndpoint endpoint = data.getEndpoint(i);
            if (endpoint.getType() == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (endpoint.getDirection() == UsbConstants.USB_DIR_IN) {
                    bulkIn = endpoint;
                } else if (endpoint.getDirection() == UsbConstants.USB_DIR_OUT) {
                    bulkOut = endpoint;
                }
            }
        }

        if (bulkIn == null || bulkOut == null) {
            return null;
        }

        UsbSerialParts parts = new UsbSerialParts();
        parts.controlInterface = control;
        parts.dataInterface = data;
        parts.bulkInEndpoint = bulkIn;
        parts.bulkOutEndpoint = bulkOut;
        return parts;
    }

    private UsbInterface findInterfaceWithBulkInOut(UsbDevice device) {
        for (int i = 0; i < device.getInterfaceCount(); i++) {
            UsbInterface usbInterface = device.getInterface(i);
            boolean hasBulkIn = false;
            boolean hasBulkOut = false;
            for (int j = 0; j < usbInterface.getEndpointCount(); j++) {
                UsbEndpoint endpoint = usbInterface.getEndpoint(j);
                if (endpoint.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    continue;
                }
                if (endpoint.getDirection() == UsbConstants.USB_DIR_IN) {
                    hasBulkIn = true;
                } else if (endpoint.getDirection() == UsbConstants.USB_DIR_OUT) {
                    hasBulkOut = true;
                }
            }
            if (hasBulkIn && hasBulkOut) {
                return usbInterface;
            }
        }
        return null;
    }

    private void configureCdcAcm() {
        if (controlInterface == null || connection == null) {
            return;
        }
        byte[] lineCoding = new byte[]{
                (byte) 0x80, 0x25, 0x00, 0x00,
                0x00,
                0x00,
                0x08
        };
        int requestType = UsbConstants.USB_DIR_OUT | UsbConstants.USB_TYPE_CLASS | 0x01;
        connection.controlTransfer(requestType, 0x20, 0, controlInterface.getId(), lineCoding, lineCoding.length, USB_TIMEOUT_MS);
        connection.controlTransfer(requestType, 0x22, 0x03, controlInterface.getId(), null, 0, USB_TIMEOUT_MS);
    }

    private void sendCommand(String command) {
        if (connection == null || bulkOutEndpoint == null) {
            Toast.makeText(this, "RP2040 non collegato", Toast.LENGTH_SHORT).show();
            return;
        }

        String line = command.endsWith("\n") ? command : command + "\n";
        byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        int written = connection.bulkTransfer(bulkOutEndpoint, bytes, bytes.length, USB_TIMEOUT_MS);
        if (written < 0) {
            log("Invio fallito: " + command);
            Toast.makeText(this, "Invio fallito", Toast.LENGTH_SHORT).show();
            return;
        }
        log("> " + command);
    }

    private void startReader() {
        reading = true;
        readerThread = new Thread(() -> {
            byte[] buffer = new byte[256];
            while (reading && connection != null && bulkInEndpoint != null) {
                int read = connection.bulkTransfer(bulkInEndpoint, buffer, buffer.length, 250);
                if (read > 0) {
                    String text = new String(buffer, 0, read, StandardCharsets.UTF_8);
                    runOnUiThread(() -> log(text.trim()));
                }
            }
        });
        readerThread.start();
    }

    private void disconnect() {
        disconnectConnectionOnly();
        selectedDevice = null;
        statusText.setText("Stato: non collegato");
        updateUiState();
    }

    private void disconnectConnectionOnly() {
        reading = false;
        if (readerThread != null) {
            try {
                readerThread.join(400);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            readerThread = null;
        }

        if (connection != null) {
            if (dataInterface != null) {
                connection.releaseInterface(dataInterface);
            }
            if (controlInterface != null) {
                connection.releaseInterface(controlInterface);
            }
            connection.close();
        }

        connection = null;
        controlInterface = null;
        dataInterface = null;
        bulkInEndpoint = null;
        bulkOutEndpoint = null;
    }

    private void updateUiState() {
        boolean connected = connection != null && bulkOutEndpoint != null;
        for (Button button : gpioButtons.values()) {
            button.setEnabled(connected);
        }
        allOffButton.setEnabled(connected);
        pwmStartButton.setEnabled(connected);
        pwmStopButton.setEnabled(connected);
        inputReadButton.setEnabled(connected);
        adcReadButton.setEnabled(connected);
        sendButton.setEnabled(connected);
        for (Button button : peripheralButtons) {
            button.setEnabled(connected);
        }
        for (PwmChannelUi ui : pwmChannels) {
            ui.startButton.setEnabled(connected);
            ui.stopButton.setEnabled(connected);
        }
        connectButton.setText(connected ? "Ricollega / cerca di nuovo" : "Cerca e collega RP2040");
    }

    private String describeDevice(UsbDevice device) {
        return String.format(
                Locale.US,
                "VID %04X / PID %04X / %s",
                device.getVendorId(),
                device.getProductId(),
                device.getDeviceName()
        );
    }

    private <T> T getParcelableExtra(Intent intent, String name, Class<T> type) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return intent.getParcelableExtra(name, type);
        }
        Object value = intent.getParcelableExtra(name);
        return type.isInstance(value) ? type.cast(value) : null;
    }

    private void log(String message) {
        if (message == null || message.isEmpty()) {
            return;
        }
        logText.append(message + "\n");
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int getStatusBarPadding() {
        int resourceId = getResources().getIdentifier("status_bar_height", "dimen", "android");
        if (resourceId <= 0) {
            return dp(12);
        }
        return Math.max(getResources().getDimensionPixelSize(resourceId), dp(12));
    }

    private static class UsbSerialParts {
        UsbInterface controlInterface;
        UsbInterface dataInterface;
        UsbEndpoint bulkInEndpoint;
        UsbEndpoint bulkOutEndpoint;
    }

    private static class PwmChannelUi {
        final int channel;
        final EditText pinInput;
        final EditText freqInput;
        final EditText dutyInput;
        final Button startButton;
        final Button stopButton;

        PwmChannelUi(int channel, EditText pinInput, EditText freqInput, EditText dutyInput, Button startButton, Button stopButton) {
            this.channel = channel;
            this.pinInput = pinInput;
            this.freqInput = freqInput;
            this.dutyInput = dutyInput;
            this.startButton = startButton;
            this.stopButton = stopButton;
        }
    }
}
