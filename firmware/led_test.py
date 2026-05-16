import array
import machine
import rp2
import time


LED_RGB_PIN = 16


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


sm = rp2.StateMachine(0, ws2812, freq=8_000_000, sideset_base=machine.Pin(LED_RGB_PIN))
pixel = array.array("I", [0])
sm.active(1)


def led(red, green, blue):
    pixel[0] = (green << 16) | (red << 8) | blue
    sm.put(pixel, 8)
    time.sleep_us(80)


while True:
    led(0, 0, 0)
    time.sleep_ms(500)
    led(40, 0, 0)
    time.sleep_ms(500)
    led(0, 40, 0)
    time.sleep_ms(500)
    led(0, 0, 40)
    time.sleep_ms(500)
    led(20, 20, 20)
    time.sleep_ms(500)
