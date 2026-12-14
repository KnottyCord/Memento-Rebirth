# 3. Serial console (root shell)

You only need this **once**: to back up the frame and install the Wi-Fi access in doc 5.

## Where

- Front of the mainboard: small white 4-pin connector labeled **DEBUG** (`CONV1`), just below
  the lower USB port (USB 2.0, `CONU1`), above the metal Wi-Fi shield.
- Pin order, looking at the board with the USB ports on your **left** (25" frame):
  **NC, RX, TX, GND** from left to right. GND is the pin furthest from the USB ports.
- Back of the board, same pins, silk-screened **NC / RX / TX / GND**.
  The front connector can look mirrored; trust a multimeter over the labels:
  GND reads 0 Ω to the chassis, TX idles at about 3.3 V and flickers during boot.

![DEBUG connector pin order: NC, RX, TX, GND from left to right, USB ports on the left](img/debug-pinout.jpg)

The whole frame opened (mainboard on the left, backlight driver in the middle, Memento power
board on the right), the mainboard, and the corner with the USB ports and the DEBUG connector:

![Opened 25 inch frame](img/board-overview.jpg)

![Mainboard](img/board-mainboard.jpg)

![USB ports and DEBUG connector](img/board-debug-area.jpg)

## Adapter: 3.3 V only

The SoC's UART is 3.3 V and **not 5 V tolerant**. Things we ruled out:

- RS232 cables (±12 V) and RS485: will damage the port or not work.
- Cheap CH340G "ESP-01 programmer" boards: their TX idles at **5 V**. With an ESP-01 plugged in
  it reads 3.3 V only because the ESP's protection diodes are clamping it. Usable only with a
  divider (adapter TX → 1 kΩ → frame RX, 2 kΩ from frame RX to GND) plus 1 kΩ in series on
  frame TX.

What works: a Raspberry Pi's GPIO UART, a 3.3 V USB-TTL adapter, or an **ESP32-S3** running
`tools/esp32s3_uart_bridge` (what we used):

| Frame DEBUG | ESP32-S3 |
|---|---|
| TX | GPIO39 |
| RX | GPIO38 |
| GND | GND |
| NC | nothing |

Never connect a power pin to the frame; it powers itself.

## Terminal

PuTTY: Serial, your COM port, **115200**, 8 data bits, 1 stop bit, parity none,
**flow control None** (the XON/XOFF default blocks everything).

Power-cycle the frame: U-Boot and kernel logs scroll. When it settles, press Enter:

```
root@n301:/ #
```

`id` shows `uid=0(root) ... context=u:r:init_shell:s0`.

## Tips learned the hard way

- **Paste one line at a time.** Multi-line pastes drop characters.
- Long commands show a `<` at the end: the shell scrolled the line sideways, it's fine.
- Kernel messages interrupt your typing: `echo 1 > /proc/sys/kernel/printk`
  (the boot script in doc 5 does this automatically). `dmesg -n` is not supported.
- The stock app power-cycles the Wi-Fi driver every ~20 s while it can't find its network;
  that's the `RTL871X: module init/exit` spam.
- `am force-stop com.adrenaline.cadre` pauses the stock app.
