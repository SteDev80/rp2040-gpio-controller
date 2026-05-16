import machine
import array
import neopixel
import rp2
import select
import sys
import time


LED_RGB_PIN = 16
LED_BACKEND = "NEOPIXEL"

pins_configurati = {}
pwm_configurati = {}
adc_configurati = {}
spi_configurati = {}
i2c_configurati = {}
uart_configurati = {}
gpio_disponibili = (
    0, 1, 2, 3, 4, 5, 6, 7,
    8, 9, 10, 11, 12, 13, 14, 15,
    17, 18, 19, 20, 21, 22,
    26, 27, 28, 29,
)

try:
    rp2.PIO(0).remove_program()
    rp2.PIO(1).remove_program()
except Exception:
    pass


@rp2.asm_pio(
    sideset_init=rp2.PIO.OUT_LOW,
    out_shiftdir=rp2.PIO.SHIFT_LEFT,
    autopull=True,
    pull_thresh=24,
)
def ws2812():
    T1 = 2
    T2 = 5
    T3 = 3
    wrap_target()
    label("bitloop")
    out(x, 1).side(0)[T3 - 1]
    jmp(not_x, "do_zero").side(1)[T1 - 1]
    jmp("bitloop").side(1)[T2 - 1]
    label("do_zero")
    nop().side(0)[T2 - 1]
    wrap()


led_sm = None
led_pixel = array.array("I", [0])
led_np = neopixel.NeoPixel(machine.Pin(LED_RGB_PIN, machine.Pin.OUT), 1)


def scrivi_led_pio(rosso, verde, blu):
    global led_sm
    if led_sm is None:
        led_sm = rp2.StateMachine(0, ws2812, freq=8_000_000, sideset_base=machine.Pin(LED_RGB_PIN))
        led_sm.active(1)
    # WS2812 usa ordine GRB. StateMachine.put(..., 8) sposta questi 24 bit nella posizione corretta.
    led_pixel[0] = ((verde & 0xFF) << 16) | ((rosso & 0xFF) << 8) | (blu & 0xFF)
    led_sm.put(led_pixel, 8)
    time.sleep_us(80)


def scrivi_led_neopixel(rosso, verde, blu):
    global led_sm
    if led_sm is not None:
        led_sm.active(0)
        led_sm = None
    led_np[0] = (rosso, verde, blu)
    led_np.write()
    time.sleep_us(80)


def scrivi_led_rgb(rosso, verde, blu):
    if LED_BACKEND == "PIO":
        scrivi_led_pio(rosso, verde, blu)
    else:
        scrivi_led_neopixel(rosso, verde, blu)


scrivi_led_rgb(0, 0, 0)


def libera_pwm(numero_pin):
    pwm = pwm_configurati.pop(numero_pin, None)
    if pwm is not None:
        pwm.deinit()


def configura_pin(numero_pin, modo=machine.Pin.OUT, pull=None):
    """
    Configura il pin solo la prima volta che viene usato in quel modo.
    """
    chiave = (numero_pin, modo, pull)
    if chiave not in pins_configurati:
        if pull is None:
            pins_configurati[chiave] = machine.Pin(numero_pin, modo)
        else:
            pins_configurati[chiave] = machine.Pin(numero_pin, modo, pull)
    return pins_configurati[chiave]


def verifica_pin_non_led(numero_pin):
    if numero_pin == LED_RGB_PIN:
        raise ValueError("GPIO16 e riservato al LED RGB integrato. Usa LED,R,G,B")


def imposta_digitale(numero_pin, stato_pin):
    verifica_pin_non_led(numero_pin)
    libera_pwm(numero_pin)
    pin_attuale = configura_pin(numero_pin, machine.Pin.OUT)
    pin_attuale.value(stato_pin)
    print(f"OK,D,{numero_pin},{stato_pin}")


def imposta_pwm(numero_pin, frequenza, duty_percento):
    verifica_pin_non_led(numero_pin)
    duty_percento = max(0, min(100, duty_percento))
    pin = machine.Pin(numero_pin)
    pwm = pwm_configurati.get(numero_pin)
    if pwm is None:
        pwm = machine.PWM(pin)
        pwm_configurati[numero_pin] = pwm
    pwm.freq(frequenza)
    pwm.duty_u16(int(65535 * duty_percento / 100))
    print(f"OK,P,{numero_pin},{frequenza},{duty_percento}")


def ferma_pwm(numero_pin):
    verifica_pin_non_led(numero_pin)
    libera_pwm(numero_pin)
    configura_pin(numero_pin, machine.Pin.OUT).value(0)
    print(f"OK,S,{numero_pin}")


def leggi_input(numero_pin, pull_mode):
    verifica_pin_non_led(numero_pin)
    libera_pwm(numero_pin)
    pull = None
    if pull_mode == "UP":
        pull = machine.Pin.PULL_UP
    elif pull_mode == "DOWN":
        pull = machine.Pin.PULL_DOWN
    valore = configura_pin(numero_pin, machine.Pin.IN, pull).value()
    print(f"OK,I,{numero_pin},{valore}")


def leggi_adc(numero_pin):
    adc = adc_configurati.get(numero_pin)
    if adc is None:
        adc = machine.ADC(numero_pin)
        adc_configurati[numero_pin] = adc
    valore = adc.read_u16()
    print(f"OK,A,{numero_pin},{valore}")


def da_hex(testo):
    testo = testo.replace(" ", "")
    if len(testo) % 2:
        testo = "0" + testo
    return bytes.fromhex(testo)


def configura_spi(bus_id, sck, mosi, miso, baudrate):
    verifica_pin_non_led(sck)
    verifica_pin_non_led(mosi)
    verifica_pin_non_led(miso)
    spi_configurati[bus_id] = machine.SPI(
        bus_id,
        baudrate=baudrate,
        sck=machine.Pin(sck),
        mosi=machine.Pin(mosi),
        miso=machine.Pin(miso),
    )
    print(f"OK,SPI,C,{bus_id}")


def spi_write(bus_id, hex_data):
    spi = spi_configurati[bus_id]
    data = da_hex(hex_data)
    spi.write(data)
    print(f"OK,SPI,W,{bus_id},{len(data)}")


def spi_read(bus_id, lunghezza):
    spi = spi_configurati[bus_id]
    data = spi.read(lunghezza, 0x00)
    print(f"OK,SPI,R,{bus_id},{data.hex()}")


def spi_write_read(bus_id, hex_data):
    spi = spi_configurati[bus_id]
    tx = da_hex(hex_data)
    rx = bytearray(len(tx))
    spi.write_readinto(tx, rx)
    print(f"OK,SPI,WR,{bus_id},{bytes(rx).hex()}")


def configura_i2c(bus_id, scl, sda, freq):
    verifica_pin_non_led(scl)
    verifica_pin_non_led(sda)
    i2c_configurati[bus_id] = machine.I2C(
        bus_id,
        scl=machine.Pin(scl),
        sda=machine.Pin(sda),
        freq=freq,
    )
    print(f"OK,I2C,C,{bus_id}")


def i2c_scan(bus_id):
    i2c = i2c_configurati[bus_id]
    indirizzi = [hex(addr) for addr in i2c.scan()]
    print("OK,I2C,S," + bus_id_str(bus_id) + "," + "|".join(indirizzi))


def i2c_write(bus_id, indirizzo, hex_data):
    i2c = i2c_configurati[bus_id]
    data = da_hex(hex_data)
    i2c.writeto(indirizzo, data)
    print(f"OK,I2C,W,{bus_id},{hex(indirizzo)},{len(data)}")


def i2c_read(bus_id, indirizzo, lunghezza):
    i2c = i2c_configurati[bus_id]
    data = i2c.readfrom(indirizzo, lunghezza)
    print(f"OK,I2C,R,{bus_id},{hex(indirizzo)},{data.hex()}")


def bus_id_str(bus_id):
    return str(bus_id)


def configura_uart(bus_id, tx, rx, baudrate):
    verifica_pin_non_led(tx)
    verifica_pin_non_led(rx)
    uart_configurati[bus_id] = machine.UART(
        bus_id,
        baudrate=baudrate,
        tx=machine.Pin(tx),
        rx=machine.Pin(rx),
    )
    print(f"OK,UART,C,{bus_id}")


def uart_write(bus_id, hex_data):
    uart = uart_configurati[bus_id]
    data = da_hex(hex_data)
    uart.write(data)
    print(f"OK,UART,W,{bus_id},{len(data)}")


def uart_read(bus_id, lunghezza):
    uart = uart_configurati[bus_id]
    data = uart.read(lunghezza)
    if data is None:
        data = b""
    print(f"OK,UART,R,{bus_id},{data.hex()}")


def imposta_led_rgb(rosso, verde, blu):
    libera_pwm(LED_RGB_PIN)
    rosso = max(0, min(255, rosso))
    verde = max(0, min(255, verde))
    blu = max(0, min(255, blu))
    scrivi_led_rgb(rosso, verde, blu)
    print(f"OK,LED,{rosso},{verde},{blu}")


def imposta_led_backend(nome_backend):
    global LED_BACKEND
    nome_backend = nome_backend.upper()
    if nome_backend not in ("NEOPIXEL", "PIO"):
        print("ERR,Backend LED deve essere NEOPIXEL oppure PIO")
        return
    LED_BACKEND = nome_backend
    scrivi_led_rgb(0, 0, 0)
    print("OK,LEDB," + LED_BACKEND)


def test_led_rgb():
    sequenza = (
        (40, 0, 0),
        (0, 40, 0),
        (0, 0, 40),
        (25, 25, 25),
        (0, 0, 0),
    )
    for rosso, verde, blu in sequenza:
        scrivi_led_rgb(rosso, verde, blu)
        time.sleep_ms(350)
    print("OK,LEDT")


def spegni_tutto():
    for numero_pin in list(pwm_configurati.keys()):
        libera_pwm(numero_pin)

    for numero_pin in gpio_disponibili:
        try:
            configura_pin(numero_pin, machine.Pin.OUT).value(0)
        except Exception:
            pass

    imposta_led_rgb(0, 0, 0)
    print("OK,X,0")


def gestisci_comando(messaggio):
    parti = [parte.strip() for parte in messaggio.split(",")]

    # Compatibilita con il primo formato: "PIN,STATO".
    if len(parti) == 2 and parti[0].isdigit():
        num_pin = int(parti[0])
        stato_pin = int(parti[1])
        if stato_pin not in (0, 1):
            print("ERR,STATO deve essere 0 oppure 1")
            return
        imposta_digitale(num_pin, stato_pin)
        return

    comando = parti[0].upper()

    if comando == "D" and len(parti) == 3:
        num_pin = int(parti[1])
        stato_pin = int(parti[2])
        if stato_pin not in (0, 1):
            print("ERR,STATO deve essere 0 oppure 1")
            return
        imposta_digitale(num_pin, stato_pin)
    elif comando == "P" and len(parti) == 4:
        imposta_pwm(int(parti[1]), int(parti[2]), int(parti[3]))
    elif comando == "S" and len(parti) == 2:
        ferma_pwm(int(parti[1]))
    elif comando == "I" and len(parti) in (2, 3):
        pull_mode = parti[2].upper() if len(parti) == 3 else "NONE"
        leggi_input(int(parti[1]), pull_mode)
    elif comando == "A" and len(parti) == 2:
        leggi_adc(int(parti[1]))
    elif comando == "X" and len(parti) in (1, 2):
        spegni_tutto()
    elif comando == "SPI" and len(parti) >= 3:
        azione = parti[1].upper()
        if azione == "C" and len(parti) == 7:
            configura_spi(int(parti[2]), int(parti[3]), int(parti[4]), int(parti[5]), int(parti[6]))
        elif azione == "W" and len(parti) == 4:
            spi_write(int(parti[2]), parti[3])
        elif azione == "R" and len(parti) == 4:
            spi_read(int(parti[2]), int(parti[3]))
        elif azione == "WR" and len(parti) == 4:
            spi_write_read(int(parti[2]), parti[3])
        else:
            print("ERR,SPI formato")
    elif comando == "I2C" and len(parti) >= 3:
        azione = parti[1].upper()
        if azione == "C" and len(parti) == 6:
            configura_i2c(int(parti[2]), int(parti[3]), int(parti[4]), int(parti[5]))
        elif azione == "S" and len(parti) == 3:
            i2c_scan(int(parti[2]))
        elif azione == "W" and len(parti) == 5:
            i2c_write(int(parti[2]), int(parti[3], 0), parti[4])
        elif azione == "R" and len(parti) == 5:
            i2c_read(int(parti[2]), int(parti[3], 0), int(parti[4]))
        else:
            print("ERR,I2C formato")
    elif comando == "UART" and len(parti) >= 3:
        azione = parti[1].upper()
        if azione == "C" and len(parti) == 6:
            configura_uart(int(parti[2]), int(parti[3]), int(parti[4]), int(parti[5]))
        elif azione == "W" and len(parti) == 4:
            uart_write(int(parti[2]), parti[3])
        elif azione == "R" and len(parti) == 4:
            uart_read(int(parti[2]), int(parti[3]))
        else:
            print("ERR,UART formato")
    elif comando == "LED" and len(parti) == 4:
        imposta_led_rgb(int(parti[1]), int(parti[2]), int(parti[3]))
    elif comando == "LEDB" and len(parti) == 2:
        imposta_led_backend(parti[1])
    elif comando == "LEDT":
        test_led_rgb()
    else:
        print("ERR,Formato non riconosciuto")


print("Sistema avviato. In attesa di comandi USB...")

ascoltatore_usb = select.poll()
ascoltatore_usb.register(sys.stdin, select.POLLIN)

while True:
    risultati = ascoltatore_usb.poll(10)

    if risultati:
        messaggio_ricevuto = sys.stdin.readline().strip()

        try:
            if messaggio_ricevuto:
                gestisci_comando(messaggio_ricevuto)
        except ValueError:
            print("ERR,Invia solo numeri validi")
        except Exception as errore:
            print("ERR," + str(errore))
