import usb_cdc


# The Android app must talk to the data serial port.
# The console remains enabled so you can still use the REPL from a PC.
usb_cdc.enable(console=True, data=True)
