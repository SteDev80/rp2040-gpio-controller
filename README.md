# RP2040 GPIO Controller

Progetto Android nativo per controllare una RP2040-Zero via USB OTG, con firmware CircuitPython e MicroPython inclusi.

![Test LED su hardware reale](docs/screenshots/hardware-led-test.jpg)

## Funzioni

- griglia GPIO con pulsanti ON/OFF
- spegnimento rapido di tutti i GPIO mostrati
- test LED RGB integrato della scheda con colori personalizzati e preset
- ciclo automatico di test colori LED
- PWM con pin, frequenza e duty cycle
- 16 controlli PWM indipendenti, uno per canale logico
- stop PWM su un pin
- lettura input digitale con pull `NONE`, `UP` o `DOWN`
- lettura ADC sui 4 pin compatibili
- 2 bus SPI configurabili con write, read e write/read
- 2 bus I2C configurabili con scan, write e read
- 2 UART configurabili con invio testo e lettura
- comando libero seriale
- log delle risposte della scheda

## Screenshot

| GPIO | LED/PWM |
| --- | --- |
| ![GPIO grid](docs/screenshots/gpio-grid.jpg) | ![LED and PWM](docs/screenshots/led-pwm-panel.jpg) |

| SPI | I2C/UART |
| --- | --- |
| ![SPI panel](docs/screenshots/spi-panel.jpg) | ![I2C and UART panel](docs/screenshots/i2c-uart-panel.jpg) |

| Log funzionante | Log prima della correzione CircuitPython |
| --- | --- |
| ![Working log](docs/screenshots/log-led-working.jpg) | ![CircuitPython REPL issue](docs/screenshots/log-before-circuitpython-fix.jpg) |

## Firmware CircuitPython

Se sulla scheda vedi messaggi come `Adafruit CircuitPython` o `CIRCUITPY`, usa questi file:

```text
firmware/circuitpython/boot.py
firmware/circuitpython/code.py
```

Copiali nella root del drive `CIRCUITPY`, poi riavvia la scheda. `boot.py` abilita la seriale dati USB usata dall'app Android; senza questo passaggio i comandi finiscono nel REPL, non nel programma.

## Firmware MicroPython

Copia sulla scheda il file:

```text
firmware/main.py
```

Comandi supportati:

```text
D,pin,stato
LED,rosso,verde,blu
LEDB,NEOPIXEL
LEDB,PIO
LEDT
P,pin,frequenza,duty_percento
S,pin
I,pin,NONE|UP|DOWN
A,pin
SPI,C,bus,sck,mosi,miso,baud
SPI,W,bus,hex
SPI,R,bus,byte
SPI,WR,bus,hex
I2C,C,bus,scl,sda,freq
I2C,S,bus
I2C,W,bus,addr,hex
I2C,R,bus,addr,byte
UART,C,bus,tx,rx,baud
UART,W,bus,hex
UART,R,bus,byte
X,0
pin,stato
```

Il formato `pin,stato` resta disponibile per compatibilita con la prima versione.

## Build APK

Da questa cartella:

```powershell
.\gradlew.bat assembleDebug
```

APK generato:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Uso

1. Se usi CircuitPython, copia `firmware/circuitpython/boot.py` e `firmware/circuitpython/code.py` nella root di `CIRCUITPY`.
2. Se usi MicroPython, copia `firmware/main.py` sulla scheda.
3. Installa l'APK sul telefono.
4. Collega la scheda via cavo USB OTG dati senza premere BOOT.
5. Accetta il permesso USB Android e premi `Cerca e collega RP2040`.

Il LED RGB integrato della RP2040-Zero e un WS2812 collegato di norma a GPIO16.
Per evitare blocchi del colore, GPIO16 viene riservato al pannello `LED RGB scheda` e non viene usato come GPIO/PWM/periferica generica.
