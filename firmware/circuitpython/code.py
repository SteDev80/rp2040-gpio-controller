import analogio
import board
import busio
import digitalio
import neopixel_write
import pwmio
import time
import usb_cdc


LED_RGB_PIN = 16
GPIO_DISPONIBILI = (
    0, 1, 2, 3, 4, 5, 6, 7,
    8, 9, 10, 11, 12, 13, 14, 15,
    17, 18, 19, 20, 21, 22,
    26, 27, 28, 29,
)


def pin(numero):
    return getattr(board, "GP" + str(numero))


seriale = usb_cdc.data
led_pin = digitalio.DigitalInOut(pin(LED_RGB_PIN))
led_pin.direction = digitalio.Direction.OUTPUT
digitali = {}
pwm_configurati = {}
adc_configurati = {}
spi_configurati = {}
i2c_configurati = {}
uart_configurati = {}


def scrivi(testo):
    if seriale is not None:
        seriale.write((testo + "\n").encode("utf-8"))


def libera_digitale(numero_pin):
    oggetto = digitali.pop(numero_pin, None)
    if oggetto is not None:
        oggetto.deinit()


def libera_pwm(numero_pin):
    pwm = pwm_configurati.pop(numero_pin, None)
    if pwm is not None:
        pwm.deinit()


def verifica_pin_non_led(numero_pin):
    if numero_pin == LED_RGB_PIN:
        raise ValueError("GPIO16 e riservato al LED RGB integrato. Usa LED,R,G,B")


def imposta_led_rgb(rosso, verde, blu):
    rosso = max(0, min(255, rosso))
    verde = max(0, min(255, verde))
    blu = max(0, min(255, blu))
    neopixel_write.neopixel_write(led_pin, bytes((verde, rosso, blu)))
    scrivi("OK,LED,{},{},{}".format(rosso, verde, blu))


def test_led_rgb():
    for colore in ((40, 0, 0), (0, 40, 0), (0, 0, 40), (25, 25, 25), (0, 0, 0)):
        rosso, verde, blu = colore
        neopixel_write.neopixel_write(led_pin, bytes((verde, rosso, blu)))
        time.sleep(0.35)
    scrivi("OK,LEDT")


def imposta_digitale(numero_pin, stato_pin):
    verifica_pin_non_led(numero_pin)
    libera_pwm(numero_pin)
    libera_digitale(numero_pin)
    uscita = digitalio.DigitalInOut(pin(numero_pin))
    uscita.direction = digitalio.Direction.OUTPUT
    uscita.value = bool(stato_pin)
    digitali[numero_pin] = uscita
    scrivi("OK,D,{},{}".format(numero_pin, stato_pin))


def imposta_pwm(numero_pin, frequenza, duty_percento):
    verifica_pin_non_led(numero_pin)
    libera_digitale(numero_pin)
    libera_pwm(numero_pin)
    duty_percento = max(0, min(100, duty_percento))
    pwm = pwmio.PWMOut(
        pin(numero_pin),
        frequency=frequenza,
        duty_cycle=int(65535 * duty_percento / 100),
    )
    pwm_configurati[numero_pin] = pwm
    scrivi("OK,P,{},{},{}".format(numero_pin, frequenza, duty_percento))


def ferma_pwm(numero_pin):
    verifica_pin_non_led(numero_pin)
    libera_pwm(numero_pin)
    imposta_digitale(numero_pin, 0)
    scrivi("OK,S,{}".format(numero_pin))


def leggi_input(numero_pin, pull_mode):
    verifica_pin_non_led(numero_pin)
    libera_pwm(numero_pin)
    libera_digitale(numero_pin)
    ingresso = digitalio.DigitalInOut(pin(numero_pin))
    ingresso.direction = digitalio.Direction.INPUT
    if pull_mode == "UP":
        ingresso.pull = digitalio.Pull.UP
    elif pull_mode == "DOWN":
        ingresso.pull = digitalio.Pull.DOWN
    valore = 1 if ingresso.value else 0
    digitali[numero_pin] = ingresso
    scrivi("OK,I,{},{}".format(numero_pin, valore))


def leggi_adc(numero_pin):
    adc = adc_configurati.get(numero_pin)
    if adc is None:
        adc = analogio.AnalogIn(pin(numero_pin))
        adc_configurati[numero_pin] = adc
    scrivi("OK,A,{},{}".format(numero_pin, adc.value))


def da_hex(testo):
    testo = testo.replace(" ", "")
    if len(testo) % 2:
        testo = "0" + testo
    return bytes.fromhex(testo)


def configura_spi(bus_id, sck, mosi, miso, baudrate):
    verifica_pin_non_led(sck)
    verifica_pin_non_led(mosi)
    verifica_pin_non_led(miso)
    vecchio = spi_configurati.pop(bus_id, None)
    if vecchio is not None:
        vecchio.deinit()
    spi = busio.SPI(clock=pin(sck), MOSI=pin(mosi), MISO=pin(miso))
    while not spi.try_lock():
        pass
    spi.configure(baudrate=baudrate)
    spi.unlock()
    spi_configurati[bus_id] = spi
    scrivi("OK,SPI,C,{}".format(bus_id))


def spi_write(bus_id, hex_data):
    spi = spi_configurati[bus_id]
    data = da_hex(hex_data)
    while not spi.try_lock():
        pass
    spi.write(data)
    spi.unlock()
    scrivi("OK,SPI,W,{},{}".format(bus_id, len(data)))


def spi_read(bus_id, lunghezza):
    spi = spi_configurati[bus_id]
    data = bytearray(lunghezza)
    while not spi.try_lock():
        pass
    spi.readinto(data, write_value=0)
    spi.unlock()
    scrivi("OK,SPI,R,{},{}".format(bus_id, bytes(data).hex()))


def spi_write_read(bus_id, hex_data):
    spi = spi_configurati[bus_id]
    tx = da_hex(hex_data)
    rx = bytearray(len(tx))
    while not spi.try_lock():
        pass
    spi.write_readinto(tx, rx)
    spi.unlock()
    scrivi("OK,SPI,WR,{},{}".format(bus_id, bytes(rx).hex()))


def configura_i2c(bus_id, scl, sda, freq):
    verifica_pin_non_led(scl)
    verifica_pin_non_led(sda)
    vecchio = i2c_configurati.pop(bus_id, None)
    if vecchio is not None:
        vecchio.deinit()
    i2c_configurati[bus_id] = busio.I2C(scl=pin(scl), sda=pin(sda), frequency=freq)
    scrivi("OK,I2C,C,{}".format(bus_id))


def i2c_scan(bus_id):
    i2c = i2c_configurati[bus_id]
    while not i2c.try_lock():
        pass
    indirizzi = [hex(indirizzo) for indirizzo in i2c.scan()]
    i2c.unlock()
    scrivi("OK,I2C,S,{},".format(bus_id) + "|".join(indirizzi))


def i2c_write(bus_id, indirizzo, hex_data):
    i2c = i2c_configurati[bus_id]
    data = da_hex(hex_data)
    while not i2c.try_lock():
        pass
    i2c.writeto(indirizzo, data)
    i2c.unlock()
    scrivi("OK,I2C,W,{},{},{}".format(bus_id, hex(indirizzo), len(data)))


def i2c_read(bus_id, indirizzo, lunghezza):
    i2c = i2c_configurati[bus_id]
    data = bytearray(lunghezza)
    while not i2c.try_lock():
        pass
    i2c.readfrom_into(indirizzo, data)
    i2c.unlock()
    scrivi("OK,I2C,R,{},{},{}".format(bus_id, hex(indirizzo), bytes(data).hex()))


def configura_uart(bus_id, tx, rx, baudrate):
    verifica_pin_non_led(tx)
    verifica_pin_non_led(rx)
    vecchio = uart_configurati.pop(bus_id, None)
    if vecchio is not None:
        vecchio.deinit()
    uart_configurati[bus_id] = busio.UART(tx=pin(tx), rx=pin(rx), baudrate=baudrate, timeout=0.05)
    scrivi("OK,UART,C,{}".format(bus_id))


def uart_write(bus_id, hex_data):
    uart = uart_configurati[bus_id]
    data = da_hex(hex_data)
    uart.write(data)
    scrivi("OK,UART,W,{},{}".format(bus_id, len(data)))


def uart_read(bus_id, lunghezza):
    uart = uart_configurati[bus_id]
    data = uart.read(lunghezza)
    if data is None:
        data = b""
    scrivi("OK,UART,R,{},{}".format(bus_id, data.hex()))


def spegni_tutto():
    for numero_pin in list(pwm_configurati.keys()):
        libera_pwm(numero_pin)
    for numero_pin in GPIO_DISPONIBILI:
        try:
            imposta_digitale(numero_pin, 0)
        except Exception:
            pass
    neopixel_write.neopixel_write(led_pin, bytes((0, 0, 0)))
    scrivi("OK,X,0")


def gestisci_comando(messaggio):
    parti = [parte.strip() for parte in messaggio.split(",")]
    if not parti or not parti[0]:
        return

    if len(parti) == 2 and parti[0].isdigit():
        imposta_digitale(int(parti[0]), int(parti[1]))
        return

    comando = parti[0].upper()

    if comando == "D" and len(parti) == 3:
        imposta_digitale(int(parti[1]), int(parti[2]))
    elif comando == "P" and len(parti) == 4:
        imposta_pwm(int(parti[1]), int(parti[2]), int(parti[3]))
    elif comando == "S" and len(parti) == 2:
        ferma_pwm(int(parti[1]))
    elif comando == "I" and len(parti) in (2, 3):
        leggi_input(int(parti[1]), parti[2].upper() if len(parti) == 3 else "NONE")
    elif comando == "A" and len(parti) == 2:
        leggi_adc(int(parti[1]))
    elif comando == "X" and len(parti) in (1, 2):
        spegni_tutto()
    elif comando == "LED" and len(parti) == 4:
        imposta_led_rgb(int(parti[1]), int(parti[2]), int(parti[3]))
    elif comando == "LEDT":
        test_led_rgb()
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
            scrivi("ERR,SPI formato")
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
            scrivi("ERR,I2C formato")
    elif comando == "UART" and len(parti) >= 3:
        azione = parti[1].upper()
        if azione == "C" and len(parti) == 6:
            configura_uart(int(parti[2]), int(parti[3]), int(parti[4]), int(parti[5]))
        elif azione == "W" and len(parti) == 4:
            uart_write(int(parti[2]), parti[3])
        elif azione == "R" and len(parti) == 4:
            uart_read(int(parti[2]), int(parti[3]))
        else:
            scrivi("ERR,UART formato")
    else:
        scrivi("ERR,Formato non riconosciuto")


neopixel_write.neopixel_write(led_pin, bytes((0, 0, 0)))
scrivi("OK,BOOT,CIRCUITPYTHON")

buffer = b""
while True:
    if seriale is None:
        time.sleep(0.1)
        continue

    if seriale.in_waiting:
        buffer += seriale.read(seriale.in_waiting)
        while b"\n" in buffer:
            riga, buffer = buffer.split(b"\n", 1)
            try:
                comando = riga.decode("utf-8").strip()
                if comando:
                    gestisci_comando(comando)
            except Exception as errore:
                scrivi("ERR," + str(errore))

    time.sleep(0.01)
