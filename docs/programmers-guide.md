# I/O Programmer's Guide

This document describes the Java API for JOP's I/O devices. Each device has a
**hardware object** (`com.jopdesign.hw.*`) that maps volatile fields directly
to I/O registers — field reads and writes become I/O reads and writes with no
overhead. Hardware objects are the recommended way to access I/O.

## Hardware Object Pattern

Each device is a singleton obtained via `getInstance()`. Fields are `volatile`
and map sequentially to I/O registers starting at the device's base address.
Reading a field reads the corresponding hardware register; writing a field
writes it.

```java
import com.jopdesign.hw.VgaText;

VgaText vga = VgaText.getInstance();
vga.statusControl = 1;                    // enable VGA (write to register +0)
int status = vga.statusControl;           // read status (read from register +0)
```

The hardware object classes are in `java/runtime/src/jop/com/jopdesign/hw/`,
except those of devices described with RegIf (the GPIO): these are generated
beside `Const.java`, in the build's `java/gen/com/jopdesign/hw/`
([below](#writing-a-device-with-regif)).

## Available Devices

| Class | Device | Java Constant | Preset device |
|---|---|---|---|
| `SysDevice` | System registers | `IO_SYS_DEVICE` | always |
| `SerialPort` | UART serial port, [see UART](#uart) | `IO_STATUS` | `DeviceType.Uart` |
| `EthMac` | Ethernet MAC | `IO_ETH` | `DeviceType.Ethernet` |
| `Mdio` | MDIO PHY management | `IO_MDIO` | `DeviceType.Ethernet` |
| `SdSpi` | SD card (SPI mode) | `IO_SD_SPI` | `DeviceType.SdSpi` |
| `SdNative` | SD card (native 4-bit) | `IO_SD` | `DeviceType.SdNative` |
| `VgaText` | VGA text controller | `IO_VGA` | `DeviceType.VgaText` |
| `VgaDma` | VGA DMA framebuffer | `IO_VGA_DMA` | `DeviceType.VgaDma` |
| `Gpio` | General-purpose pins | `IO_GPIO` | `DeviceType.Gpio` |
| `Xadc` | The FPGA's temperature and supplies | `IO_XADC` | `DeviceType.Xadc` |
| `Leds` | The board's lights that the design leaves | `IO_LEDS` | `DeviceType.Leds`, the switch `leds` |
| `Buttons` | The board's buttons | `IO_BUTTONS` | `DeviceType.Buttons`, the switch `buttons` |

A device is present when the preset lists it among its devices, e.g. a
`[systems.devices.eth]` table with `type = "ethernet"` in its file,
`presets/<assembly>/<name>.toml`. The
generated `Const.java` gives every device an address, and each optional one a
presence flag by type (`HAS_ETHERNET`, `HAS_SD_SPI`, `HAS_SD_NATIVE`,
`HAS_VGA_DMA`, `HAS_VGA_TEXT`, `HAS_CONFIG_FLASH`, `HAS_GPIO`, `HAS_XADC`,
`HAS_LEDS`, `HAS_BUTTONS`; `HAS_SD_CARD` and `HAS_VGA`
are either of a pair). An absent device's address is `IO_ABSENT` (0x80-0x8F), or
`IO_ABSENT_WIDE` (-256..-129) for one described with RegIf: blocks the allocator
never hands out, so they decode to nothing and read 0. The
drivers check the flag: `getInstance()` returns null and `EthDriver.init()`
false when the device is absent (status [item 121](current-status.md#item-121)).
Const.java finds each device by its TYPE, whatever the preset names it, and a
build can have one device of each of these types. SD SPI and SD Native are
mutually exclusive. VGA Text and VGA DMA are mutually exclusive (same output pins).

---

## SysDevice -- System Registers

```java
SysDevice sys = SysDevice.getInstance();
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `cntInt` | +0 | Clock cycle counter | Interrupt enable |
| `uscntTimer` | +1 | Microsecond counter | Timer compare |
| `intNr` | +2 | Interrupt source | SW interrupt trigger |
| `wd` | +3 | Cycles run in a collector's halt | Watchdog |
| `exception` | +4 | Exception type | Exception trigger |
| `lock_acquire` | +5 | bit 0 waiting for a lock, bit 1 no lock left | Lock acquire |
| `cpuId` | +6 | CPU ID | Lock release |
| `signal` | +7 | Boot signal | Boot signal set |
| `intMask` | +8 | Every other core has stopped | Interrupt mask |
| `clearInt` | +9 | -- | Clear all interrupts |
| `deadLine` | +10 | -- | -- (this JOP has no deadline register) |
| `nrCpu` | +11 | CPU count | -- |
| `perfCounter` | +12 | The chosen stall counter | Choose one; negative clears all. Only with the switch `perf` |

Three more, up to +15, have no field:
[the register map](architecture/system-configuration.md#sys-io-register-map).

### Timing

```java
SysDevice sys = SysDevice.getInstance();
int start = sys.cntInt;
// ... work ...
int cycles = sys.cntInt - start;
```

### A light on the board

```java
Led.set(true);              // com.jopdesign.hw.Led
```

Each core switches one light of its own, core 0 the board's first; `Led.has()` says if there is one for this
core. One that blinks by itself once a second is the design's: it is loaded, whatever the program does.
A design with no light for programs, such as that of a bare Colorlight i5, has no `Led`. The board's other lights are [`Leds`](#leds-and-buttons).

---

## UART

`System.in` and `System.out` are the console. Its registers, for a program that must not
wait:

| Constant | Read | Write |
|---|---|---|
| `Const.IO_STATUS` | bit 0 (`MSK_UA_TDRE`) TX has space, bit 1 (`MSK_UA_RDRF`) RX has data | Interrupt enable: bit 0 TX, bit 1 RX |
| `Const.IO_UART` | RX byte (consumes from FIFO) | TX byte (pushes to FIFO) |

`com.jopdesign.hw.SerialPort.instance0` has the same two as `status` and `data`, with `read()`, `write()`,
`rxFull()` and `txEmpty()`.

UART config: 8N1, 2 Mbaud if the preset does not say otherwise, 16 bytes of TX FIFO and 512 of RX.

### Send / Receive

```java
// Blocking send
while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_TDRE) == 0) { }
Native.wr('A', Const.IO_UART);

// Blocking receive
while ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_RDRF) == 0) { }
int ch = Native.rd(Const.IO_UART);

// Non-blocking receive
if ((Native.rd(Const.IO_STATUS) & Const.MSK_UA_RDRF) != 0) {
    int c = Native.rd(Const.IO_UART);
}
```

### Multi-Core Note

Only core 0 has a UART. Other cores' reads return 0.

---

## EthMac -- Ethernet MAC

```java
EthMac eth = EthMac.getInstance();
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `statusControl` | +0 | Status | Control (flush) |
| `txAvailability` | +1 | TX free words | -- |
| `txData` | +2 | -- | TX data push |
| `rxData` | +3 | RX data pop | -- |
| `rxStats` | +4 | Errors/drops (auto-clear) | -- |

Registers +5 to +7 exist only in a build with the MAC's receive capture
(`rxCapture`, a diagnostic) or its hardware echo (`udpEcho`); see `Mac.scala`.

The register interface is the same whatever the PHY link: GMII at 1 Gb/s, MII at
100 Mb/s, or RGMII at 100 Mb/s; the preset decides. Which board runs which, and
how to test it: [networking.md](peripherals/networking.md); the DB_FPGA's PHY:
[db-fpga-ethernet.md](peripherals/db-fpga-ethernet.md).

### Status Bits

| Constant | Bit | Meaning |
|---|---|---|
| `STATUS_TX_FLUSH` | 0 | TX flush active |
| `STATUS_TX_READY` | 1 | TX ready |
| `STATUS_RX_FLUSH` | 4 | RX flush active |
| `STATUS_RX_VALID` | 5 | RX frame available |

### Transmit

Write frame length in bits first, then data words (little-endian byte order):

```java
int frameBytes = 42;
eth.txData = frameBytes * 8;                       // length in bits
eth.txData = EthMac.le(0xFF, 0xFF, 0xFF, 0xFF);   // dst MAC [0:3]
eth.txData = EthMac.le(0xFF, 0xFF, 0x02, 0x00);   // dst [4:5] + src [0:1]
// ... remaining words ...
```

### Receive

```java
if (eth.rxValid()) {
    int bitLen = eth.rxData;                // first pop = frame length in bits
    int words = (bitLen + 31) / 32;
    for (int i = 0; i < words; i++) {
        int word = eth.rxData;              // data words (auto-pop)
    }
}
```

### Stats and Flush

```java
int stats = eth.rxStats;                    // auto-clears on read
int errors = EthMac.errors(stats);
int drops = EthMac.drops(stats);

eth.flush();                                // flush TX + RX
// ... wait ...
eth.unflush();
```

---

## Mdio -- MDIO PHY Management

```java
Mdio mdio = Mdio.getInstance();
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `command` | +0 | bit0=busy | go/write |
| `data` | +1 | Read data [15:0] | Write data [15:0] |
| `address` | +2 | -- | regAddr[4:0], phyAddr[9:5] |
| `phyReset` | +3 | -- | PHY reset (bit0) |
| `intControl` | +4 | Interrupt pending | Interrupt enable mask |

### Read / Write PHY Register

```java
int phyId = mdio.read(0, 2);     // read PHY 0, register 2 (ID1)

mdio.write(0, 0, 0x1200);        // write PHY 0, register 0 (restart auto-neg)
```

These methods handle addressing, go/busy polling, and return the result.

### PHY Reset

```java
mdio.assertReset();
// delay ~10ms
mdio.releaseReset();
// delay ~150ms for PHY to initialize
```

### Interrupt Control

| Constant | Bit | Source |
|---|---|---|
| `INT_ETH_RX` | 0 | Ethernet RX frame available |
| `INT_ETH_TX` | 1 | Ethernet TX complete |
| `INT_MDIO` | 2 | MDIO operation complete |

---

## SdSpi -- SD Card (SPI Mode)

```java
SdSpi sd = SdSpi.getInstance();
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `statusControl` | +0 | Status | Control (CS, intEnable) |
| `txRxData` | +1 | RX byte [7:0] | TX byte (starts transfer) |
| `clockDivider` | +2 | Clock divider [15:0] | Set divider |

SPI Mode 0 (CPOL=0, CPHA=0). `SPI_CLK = sys_clk / (2 * (divider + 1))`.
Default divider=199 gives ~200 kHz at 80 MHz.

**Note**: SD SPI and SD Native are mutually exclusive (share pins).

### Status Bits

| Constant | Bit | Meaning |
|---|---|---|
| `STATUS_BUSY` | 0 | SPI transfer in progress |
| `STATUS_CARD_PRESENT` | 1 | SD card detected |
| `STATUS_INT_ENABLE` | 2 | Interrupt enabled |

### SPI Transfer

```java
sd.csAssert();                       // CS low
int rx = sd.transfer(0x40 | 0);      // send CMD0, receive response
sd.csDeassert();                     // CS high

sd.send(0xFF);                       // send byte, ignore response
int b = sd.receive();                // send 0xFF, return response
```

### Clock Speed

```java
sd.setClockDivider(1);  // ~20 MHz at 80 MHz sys clock
```

### Card Detection

```java
if (sd.isCardPresent()) { ... }
```

---

## SdNative -- SD Card (Native 4-bit Mode)

```java
SdNative sd = SdNative.getInstance();
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `statusControl` | +0 | Status | Control (sendCmd/abort/openDrain) |
| `cmdArgResponse0` | +1 | CMD response [31:0] | CMD argument |
| `cmdIndexResponse1` | +2 | CMD response [63:32] | CMD index/flags |
| `response2` | +3 | CMD response [95:64] | -- |
| `response3` | +4 | CMD response [127:96] | -- |
| `dataFifo` | +5 | FIFO pop | FIFO push |
| `occupancyClkDiv` | +6 | RX FIFO occupancy | Clock divider [9:0] |
| `crcDataCtrl` | +7 | CRC error flags | Data xfer control |
| `cardBusWidth` | +8 | cardPresent, busWidth4 | Set busWidth4 |
| `blockLength` | +9 | -- | Block length in bytes |

Hardware handles CRC7 (CMD) and CRC16 (DATA). 512-byte block FIFO.

### Status Bits

| Constant | Bit | Meaning |
|---|---|---|
| `STATUS_CMD_BUSY` | 0 | CMD in progress |
| `STATUS_CMD_RESP_VALID` | 1 | Response received |
| `STATUS_CMD_RESP_ERR` | 2 | Response CRC error |
| `STATUS_CMD_TIMEOUT` | 3 | CMD timeout |
| `STATUS_DATA_BUSY` | 4 | Data transfer in progress |
| `STATUS_DATA_CRC_ERR` | 5 | Data CRC error |
| `STATUS_DATA_TIMEOUT` | 6 | Data timeout |
| `STATUS_CARD_PRESENT` | 7 | Card detected |
| `STATUS_FIFO_FULL` | 9 | FIFO full |
| `STATUS_FIFO_EMPTY` | 10 | FIFO empty |
| `STATUS_FIFO_HAS_DATA` | 11 | FIFO has data |

### Send Command

```java
// CMD0 (GO_IDLE): no argument, no response
sd.sendCmd(0, 0, false, false);
sd.waitCmd();

// CMD17 (READ_SINGLE_BLOCK): arg=block address, short response
sd.sendCmd(17, blockAddr, true, false);
int st = sd.waitCmd();
int resp = sd.cmdArgResponse0;  // R1 response
```

### Data Read

```java
sd.setBlockLength(512);
sd.sendCmd(17, blockAddr, true, false);
sd.waitCmd();
sd.startRead();
sd.waitData();
for (int i = 0; i < 128; i++) {   // 512 bytes = 128 words
    int word = sd.dataFifo;
}
```

### Data Write

```java
sd.setBlockLength(512);
// Fill FIFO before sending CMD24
for (int i = 0; i < 128; i++) {
    sd.dataFifo = data[i];
}
sd.sendCmd(24, blockAddr, true, false);
sd.waitCmd();
sd.startWrite();
int st = sd.waitData();
if ((st & SdNative.STATUS_DATA_CRC_ERR) != 0) {
    // card rejected the write (CRC error)
}
```

`startRead()` and `startWrite()` both clear `dataCrcError`, `dataTimeout`,
and `dataCrcFlags`. The FIFO is only reset on `startRead()` or abort, so
write data must be pushed to the FIFO before calling `startWrite()`.

### Configuration

```java
sd.setClockDivider(3);      // 10 MHz at 80 MHz sys clock
sd.setBusWidth4(true);       // enable 4-bit data bus
```

Clock formula: `SD_CLK = sys_clk / (2 * (div + 1))`. Common divider
values at 80 MHz: 0 = 40 MHz, 1 = 20 MHz, 3 = 10 MHz, 99 = 400 kHz
(init speed). Default divider is 99 (~400 kHz for SD card initialization).

### Hardware Notes

- **Control register caveat**: Writing the control register (addr +0)
  always updates `openDrain` from bit 2. Use `CTRL_OPEN_DRAIN` during
  card init (CMD0 through CMD2), clear it after CMD3.
- **Response register persistence**: The CMD response register is NOT
  cleared on `sendCmd`. If a command times out, the response register
  retains the stale value from the previous successful command.
- **Clock speed constraints**: On the QMTECH EP4CGX150 + DB_FPGA board,
  CMD24 (WRITE_BLOCK) times out at 20 MHz (divider=1) and 13.3 MHz
  (divider=2) due to signal integrity on the SD card traces. CMD17
  (READ_SINGLE_BLOCK) works at 20 MHz. Use divider=3 (10 MHz) or
  slower for reliable operation. Other boards may differ.

---

## VgaText -- VGA Text Controller

```java
VgaText vga = VgaText.getInstance();
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `statusControl` | +0 | Status | Control (enable) |
| `cursorPos` | +1 | Cursor position | Set cursor |
| `charAttr` | +2 | -- | Write char+attr (auto-advance) |
| `defaultAttr` | +3 | Default attribute | Set default attr |
| `paletteWrite` | +4 | -- | Palette write |
| `columns` | +5 | Columns (80) | -- |
| `rows` | +6 | Rows (30) | -- |
| `directWrite` | +7 | -- | Direct write (no cursor change) |
| `clearScreen` | +8 | -- | Clear screen |
| `scrollUp` | +9 | -- | Scroll up 1 row |

80x30 characters, 8x16 font, 640x480@60Hz, RGB565 output.
See [db-fpga-vga-text.md](peripherals/db-fpga-vga-text.md) for hardware setup.

### Status Bits

| Constant | Bit | Meaning |
|---|---|---|
| `STATUS_ENABLED` | 0 | Output active |
| `STATUS_VBLANK` | 1 | Vertical blanking |
| `STATUS_BUSY` | 2 | Scroll/clear in progress |

### Quick Start

```java
VgaText vga = VgaText.getInstance();
vga.enable();
vga.clear(VgaText.attr(VgaText.WHITE, VgaText.BLACK));
vga.setCursor(0, 0);
vga.writeString("Hello VGA!", VgaText.attr(VgaText.YELLOW, VgaText.BLUE));
```

### Text Output

```java
vga.setCursor(10, 5);                                       // column 10, row 5
vga.writeChar('A', VgaText.attr(VgaText.WHITE, VgaText.BLACK));  // at cursor, advances
vga.writeString("Hello", 0x0F);                              // string at cursor
vga.writeAt('X', 0x1E, 79, 0);                              // direct: col 79, row 0
```

### Screen Operations

```java
vga.setDefaultAttr(VgaText.attr(VgaText.WHITE, VgaText.BLUE));
vga.clear();               // clears with default attr, waits for completion
vga.clear(0x0F);           // clears with specific attr
vga.scroll();              // scroll up, clears bottom row
```

### Color Constants

```java
VgaText.BLACK, VgaText.BLUE, VgaText.GREEN, VgaText.CYAN,
VgaText.RED, VgaText.MAGENTA, VgaText.BROWN, VgaText.LIGHT_GRAY,
VgaText.DARK_GRAY, VgaText.LIGHT_BLUE, VgaText.LIGHT_GREEN, VgaText.LIGHT_CYAN,
VgaText.LIGHT_RED, VgaText.LIGHT_MAGENTA, VgaText.YELLOW, VgaText.WHITE
```

Build attribute: `VgaText.attr(fg, bg)` returns `(bg << 4) | fg`.

See `java/apps/Small/src/test/VgaTest.java` for a complete hardware test.

---

## VgaDma -- VGA DMA Framebuffer Controller

```java
VgaDma vga = VgaDma.getInstance();
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `statusControl` | +0 | Status (enabled/vsync/underrun) | Control (enable/clearVsync) |
| `baseAddr` | +1 | Framebuffer base address | Set base address (byte addr) |
| `fbSize` | +2 | Framebuffer size in bytes | Set size |

Reads an RGB565 framebuffer from SDRAM via DMA and outputs 640x480@60Hz VGA.
Two RGB565 pixels per 32-bit word: low 16 bits = first pixel, high 16 bits =
second pixel. Default framebuffer size: 640x480x2 = 614,400 bytes.

**Mutually exclusive** with VGA Text (same output pins). Present in the
`ep4cgx150DbVgaDma` preset, which swaps `ep4cgx150DbFull`'s VGA text device for
`DeviceType.VgaDma`. Build with `make -C fpga/qmtech-ep4cgx150-sdram dbfpga-vgadma`.
It meets timing since 2026-12-09 ([item 73](current-status.md#item-73)).

### Status Bits (read)

| Constant | Bit | Meaning |
|---|---|---|
| `STATUS_ENABLED` | 0 | DMA output active |
| `STATUS_VSYNC_PENDING` | 1 | Vsync event occurred (cleared by write) |
| `STATUS_UNDERRUN` | 2 | FIFO underrun (pixels lost) |

### Control Bits (write)

| Constant | Bit | Meaning |
|---|---|---|
| `CTRL_ENABLE` | 0 | Enable DMA display |
| `CTRL_CLEAR_VSYNC` | 1 | Clear vsync pending flag |

### Quick Start

```java
VgaDma vga = VgaDma.getInstance();

// Allocate framebuffer in SDRAM (word address → byte address)
int[] fb = new int[153600];   // 640*480/2 words
int ref = Native.toInt(fb);
int dataWordAddr = Native.rdMem(ref);
int byteAddr = dataWordAddr << 2;

vga.setFramebuffer(byteAddr, 640 * 480 * 2);
vga.enable();
```

### Framebuffer Format

RGB565: `R[15:11] G[10:5] B[4:0]`. Each 32-bit word contains two pixels:

```
Word:  [pixel1(31:16)][pixel0(15:0)]
        ─────────────  ─────────────
        second pixel    first pixel
```

Common RGB565 colors:

| Color | Value |
|---|---|
| Red | `0xF800` |
| Green | `0x07E0` |
| Blue | `0x001F` |
| White | `0xFFFF` |
| Black | `0x0000` |
| Cyan | `0x07FF` |
| Magenta | `0xF81F` |
| Yellow | `0xFFE0` |

### Writing Pixels

Pack two RGB565 pixels into a word and write to the framebuffer array:

```java
// Pack two pixels: pixel0 in low half, pixel1 in high half
int word = (pixel0 & 0xFFFF) | ((pixel1 & 0xFFFF) << 16);
fb[y * 320 + x/2] = word;    // 320 words per line (640 pixels / 2)
```

For direct SDRAM writes (bypassing Java arrays), use `Native.wrMem()`:

```java
int fbWordAddr = fbByteAddr >> 2;
Native.wrMem(word, fbWordAddr + y * 320 + x/2);
```

### Vsync Synchronization

The controller generates a vsync interrupt at the start of each vertical
blanking period (~60 Hz). Use this to synchronize framebuffer updates:

```java
vga.clearVsync();
while (!vga.isVsyncPending()) { }  // wait for next vsync
// Safe to update framebuffer here
```

### Underrun Detection

A FIFO underrun means the DMA couldn't keep up with pixel output, causing
black pixels. Check after enabling:

```java
if (vga.isUnderrun()) {
    // DMA bandwidth insufficient — reduce SDRAM contention
}
```

### DMA Timing

The DMA engine reads one full frame per refresh cycle. It restarts at the end
of vsync (start of back porch), giving 33 lines (~26,400 pixel clocks) to
pre-fill the CDC FIFO before active display begins. The FIFO is drained during
vertical blanking to prevent stale data at frame boundaries.

See `java/apps/Small/src/test/VgaDmaTest.java` for a complete hardware test.

---

## Gpio -- General-Purpose Pins

```java
Gpio gpio = Gpio.getInstance();		// null if this build has none
```

| Field | Register | Read | Write |
|---|:---:|---|---|
| `out` | +0 | as written | the level each driven pin has |
| `dir` | +1 | as written | 1 drives the pin, 0 leaves it an input (0 at reset) |
| `in` | +2 | the pins themselves | -- |
| `changed` | +3 | pins that have changed, either way | write 1 to clear |
| `intEnable` | +4 | as written | pins whose change interrupts |

Bit i is pin i, 1 to 32 pins (the device's `width`); `Const.GPIO_OUT_PINS_MASK`
has a one for each. `in` reads the pads, so a pin you drive reads back what is
really on it. Clear `changed` before you rely on it: a pin's first level after
reset may count as a change.

```java
gpio.dir = 0x0f;			// drive pins 0-3
gpio.out = 0x05;
boolean pressed = (gpio.in & 0x10) == 0;	// pin 4, an input
```

A change on an enabled pin interrupts once. The handler takes what changed and
clears exactly that, so a pin that changes after the read interrupts again:

```java
JVMHelp.addInterruptHandler(Const.INT_GPIO, new Runnable() {
	public void run() {
		int c = gpio.changed;
		gpio.changed = c;
		// ... act on c
	}
});
gpio.changed = -1;
gpio.intEnable = 0x10;
Native.wr(1 << Const.INT_GPIO, Const.IO_INTMASK);
Native.wr(1, Const.IO_INT_ENA);
```

A preset with one is `ep4cgx150Gpio`, whose 11 pins are the DB_FPGA V4's
seven-segment display. The test app is `java/apps/Small/src/test/GpioTest.java`.

**A design can have several.** `ep4cgx150TwoGpio` has a second one, `leds`, on the
V4's five LEDs. One of them carries the type's names: the one the design calls
`gpio`, or else the first by name. Any other carries its own: ports `leds_0` to
`leds_4`, and `Const.IO_LEDS`, `HAS_LEDS`, `INT_LEDS` and `LEDS_OUT_PINS_MASK`.

```java
Gpio display = Gpio.getInstance();              // the first
Gpio leds = Gpio.getInstance(Const.IO_LEDS);    // another, by its address
```

---

## Leds and Buttons

The board's other lights, and its buttons, are devices that you switch on: in Eclipse, set *Lights for
programs* and *Buttons for programs* to `yes` in **Properties > JOP > Settings**; or in `jop.toml`:

```toml
switches = ["leds", "buttons"]
```

The design has to be built and loaded with them. `jop settings` offers each only where the board has some.

```java
Leds leds = Leds.getInstance();             // com.jopdesign.hw; null if the design has none
leds.on = 1 << 2;                           // light 2, and no other
leds.on = -1;                               // all

Buttons buttons = Buttons.getInstance();
boolean down = (buttons.pressed & 1) != 0;  // button 0, now
if ((buttons.clicked & 1) != 0) {           // button 0 has been pressed
	buttons.clicked = 1;                    // seen: a 1 clears it
}
```

| Field of `Leds` | | |
|---|:---:|---|
| `on` | +0 | bit i is light i, and **1 is lit** whatever the board; 0 after reset |
| `count` | +1 | how many there are |

| Field of `Buttons` | | |
|---|:---:|---|
| `pressed` | +0 | bit i is button i, and **1 is pressed** whatever the board |
| `clicked` | +1 | which have been pressed, also while the program was busy; stays until you write a 1 |
| `intEnable` | +2 | which interrupt when they are pressed, with `Const.INT_BUTTONS`, as in [Gpio](#gpio----general-purpose-pins) |
| `count` | +3 | how many there are |

A button bounces when it is pressed: for some milliseconds it is on and off. The design sees to that, by looking
once in 10 ms, so a press is one press.

**The design keeps its own lights:** the one that [`Led`](#a-light-on-the-board) switches, one for each core, and the one
that blinks. So a board with two lights has none left, and more cores leave fewer. The reset button is not among
the buttons.

| Board | Lights, with one core | Buttons |
|---|---|---|
| EP4CGX150 with the DB_FPGA V4 | 5, LED2 to LED6 of the DB_FPGA | 6: `sw0` of the core board, then SW1 to SW5 of the DB_FPGA |
| EP4CGX150 with the DB_FPGA V5 | none | 1, `sw0` |
| XC7A100T with the DB_FPGA V5 | none | none |
| XC7K325T | 1, LED3 | 1, SW2 |
| Wukong | none | 1, KEY1 |
| A-E115FB | 2, D5 and D6 | 1, KEY2 |
| MAX1000, CYC5000 | 6 | 1, `USER_BTN` |
| Alchitry Au V2 | 6 | none |
| Colorlight i5 or i9+ on the Atari 800 base board | 6 | none |
| Colorlight i5 on its ext board | none | none |

A design with two systems can have neither. The simulator takes such a program too: `on` reads as
written, and nobody presses a button. `java/apps/Small/src/test/LedsButtons.java` is a program to try.

---

## Xadc -- The FPGA's Temperature and Supplies

Every Xilinx 7-series FPGA has one sensor. `xc7k325tDdr3` has the device; any other
one-system preset of a 7-series board gets it with the switch `xadc`:
`make ... CFG="xc7a100tDbSerial xadc"`.

```java
Xadc x = Xadc.getInstance();		// null if this build has none
int milliC = Sensors.milliCelsius(x.temperature);
int milliV = Sensors.milliVolts(x.vccint);
if ((x.status & Const.XADC_STATUS_HOT) != 0) { /* do less */ }
```

| Field | Register | Value |
|---|:---:|---|
| `temperature`, `temperatureMax` | +0, +1 | now, and the highest since the FPGA was configured |
| `vccint`, `vccintMin` | +2, +3 | the logic's 1.0 V, and the lowest |
| `vccaux`, `vccauxMin` | +4, +5 | the 1.8 V, and the lowest |
| `vccbram`, `vccbramMin` | +6, +7 | the block RAMs' 1.0 V, and the lowest |
| `status` | +8 | `READY`, and the alarms `HOT` (85 C, until below 60), `OVER_TEMPERATURE` (125 C), `VCCINT_BAD`, `VCCAUX_BAD`, `VCCBRAM_BAD` |

All are read-only 12-bit codes, new every 0.2 ms: a step is 0.12 C, or 0.7 mV. There
is no interrupt. A DDR3 design reads the sensor whether or not it has the device,
because its memory controller follows the temperature. The test app is
`java/apps/Small/src/test/XadcTest.java`, which prints the readings on a board.

---

## A project for a design of this repository

A folder with your Java and a `jop.toml`, which says which design it is for. `jop` here is the
repository's, `<repository>/jop`; put a link to it on your path.

```bash
cd hello                    # with src/Hello.java
jop init xc7k325tDdr3       # writes jop.toml; jop presets --about lists what there is, and what ran on a board
jop sim                     # in JopSim
jop model                   # on the design itself, simulated; needs Verilator
jop debug --model           # the same, for jdb or an IDE to attach to on port 8000
jop test                    # its tests, in the simulator; --model or --board elsewhere
jop bitstream               # builds its design for the FPGA: ten to thirty minutes, once
jop run                     # on the board; builds the design if nobody has, and loads it if the board has another one
jop debug --board           # on the board, with a debugger
```

```toml
preset = "xc7k325tDdr3"
switches = ["debug=PICO_UART0"]     # what is changed in it
main = "src/Hello.java"
src = ["../library/src"]            # folders with more of its classes
system = "sdr"                      # only for a design with two: the one that the program is for
test = "test"                       # its tests; this folder if nothing is said
port = "/dev/ttyACM0"               # the board's console; without this line jop finds it
debug-port = "/dev/ttyACM1"         # its debugger's line, if it has one of its own
```

**Tests** are JUnit 5's, in the project's folder `test` (or where `test = "..."` in `jop.toml` says):

```java
class CartTest {
	@Test
	void adds() {
		Cart cart = new Cart();
		cart.add(5);
		assertEquals(5, cart.total());
	}
}
```

`jop test` runs them all in the simulator, `jop test CartTest` those of one class; with `--model` in hardware simulation, with
`--board` on the board. A test that fails is told with JUnit's own message and its line; one that does not come back is given up
after a while, and the others run on. There are `@Test`, `@RepeatedTest`, `@BeforeEach`, `@AfterEach`, `@BeforeAll`, `@AfterAll`,
`@Nested`, `@Disabled`, `@DisplayName`, `Assertions` but for `assertTimeout` and `assertLinesMatch`, and `Assumptions`. There
are no tests with parameters, no extensions, and no reflection: JOP has none, and `jop` finds the tests before they run. How it is held to
JUnit: `.github/scripts/check-tests.py`.

**The FPGA's design:** `jop bitstream` builds it, with whatever tools its maker has: one recipe for each, `fpga/design`, takes any preset with
any switches. It is built again only if it is another design. `jop load` puts it into the board, through the programmer that has
an FPGA of this kind; of several, the one that you name once with `--programmer` is remembered. `jop run` and `jop debug --board` ask the
chip which design it has, by a fingerprint in the bitstream, and load this one if it is another; one that has not been built yet they build
first, if a board for it is connected. With `--as-it-is` they run on what the board has.
One that misses its timing is not loaded, except by `jop load --anyway`. `jop fpga` says how things are.

If the repository has changed since the design was built, `jop run`, `jop load` and `jop fpga` say so, and go on with what is built. Whether
it would be another design now is for `jop bitstream` to find out. That takes a minute or two if it is the same one; the FPGA's tools do not
run, and nothing is said any more.

A tool that is missing is named, with where to get it. Quartus can be any version but for the A-E115FB: its DDR2 controller is made by 18.1's wizard,
which also needs a screen, or the package `xvfb` in place of one.

**The board's serial port** need not be named. `jop run` takes the one that this kind of board was on the
last time, or the one where a JOP waits for a program; a debugger's own line is looked for beside the
console, on the same adapter. If that does not settle it, `jop` lists what there is, and the one that you name with
`--port` or `--debug-port` is remembered. To find it `jop` only listens: nothing is sent to your other
devices. `jop ports` shows them all.

**A design with two systems**, as `wukongDualIndependent` has on its one FPGA, each with its own memory and console: a program is for the one
or the other, and `jop.toml` says which, `system = "sdr"`. It gets that one's constants, and the simulators simulate that one; a second
project is for the other. Loading the FPGA starts both. Nothing tells their consoles apart, so `jop run` asks once which port is
this one's, naming what it is connected to on the board; the other system's is then the one that is left. Without `system`, `jop sim` takes the first
system, and `jop run` refuses.

The first command makes the design's [platform](#writing-java-for-jop-without-this-repository)
in `.jop`, in about a minute; it is made again when `jop.toml` asks for another design or the
repository has changed, and not otherwise. `jop make` does only that. The board has to hold the
design: that is built and loaded as before.

**What can be changed in it:** `jop settings` lists the switches, what each is at, what it can be in
this design, or why it cannot be set. One that is only on or off is its name alone, `"debug"`; `"debug=yes"`
is the same. Take a switch out of `jop.toml` again, and the design's own value is back.

**A design of its own:** `jop design` copies the preset's file into the project as `design.toml`,
and `jop.toml` then says `design = "design.toml"` in place of `preset`. What can be in it is what
can be in a [preset](architecture/system-configuration.md): the board stays as it is named there,
and the cores, clocks, caches, compute units and devices are the project's to change.

`jop model --console /tmp/jop` gives the program a serial port of that name, for PuTTY or any
other terminal, and begins it when one has opened that; `jop model --board --console /tmp/jop` is a board that waits there for
`jop run --port /tmp/jop` ([more](architecture/serial-remote-debug.md#the-hardware-as-a-program)).

**JOP's own microcode, step by step:** `jop microcode` stops the simulated design at its first
microinstruction after reset, before there is any Java.

```
$ jop microcode
jvm_start              jvm.asm:246       nop   // this gets never executed
    A 0 0x0  B 0 0x0  SP 127  VP 0
> b iadd
  iadd                   jvm.asm:1585
> c
breakpoint: iadd                   jvm.asm:1585      iadd:  add nxt
    A 1 0x1  B 0 0x0  SP 82  VP 75
> s
istore_2               jvm.asm:1534      istore_2: st2 nxt
    A 1 0x1  B 7276 0x1c6c  SP 81  VP 75
```

`h` lists the commands. A breakpoint is a bytecode's name, another label, or a line; `n` goes to the
next bytecode, `x` shows the stack, `v` the microcode's variables, `t 100` a trace. A and B are the
stack's top two words. What is shown is what the microinstruction finds.

**The boot loader's** is another one: `jop microcode --board --console /tmp/jop`, and
`jop run --port /tmp/jop` in a second terminal sends it a program, as to a board, and waits for as long
as you look. This is the simulated design only; no board's design can stop like this. In Eclipse, [the
plugin](getting-started-eclipse.md#jops-own-microcode) does the same.

**From a Java breakpoint into the microcode and back** is Eclipse's, or another program's:
`jop debug --model --microcode <port>` serves the Java debugger as ever, and on that port the microcode
([how the two take turns](architecture/serial-remote-debug.md#java-and-the-microcode-in-one-session)).

---

## Writing Java for JOP without this repository

`make -C java platform JOP_PRESET=<preset>` writes `build/<config>/platform.tar.gz`: a
folder for someone who writes Java for that design. They need a JDK, 17 or later, and
nothing else; for a board, openFPGALoader, and Linux or macOS.

```bash
tar xzf platform.tar.gz && cd jop-ep4cgx150Serial
./jop build Hello.java      # Hello.jop, the same image this repository makes
./jop sim Hello.jop         # in JopSim, with the design's clock, cores and devices
./jop model Hello.java      # on the design itself, simulated, if the platform was made with MODEL=yes
./jop debug Hello.java      # in the simulator, for jdb or an IDE to attach to on port 8000;
                            # with --board on the board, if its design has debug,
                            # and --debug-port if the debugger has a line of its own
./jop eclipse Hello.java    # an Eclipse project around it, which does all this from there
./jop load -c cmsisdap      # the design into the FPGA; needs openFPGALoader
./jop run Hello.jop
./jop info                  # what the platform is
```

[How debugging works](architecture/serial-remote-debug.md) says what a debugger can do.

`jop load` takes openFPGALoader's options for the cable, and sends nothing to an FPGA
that is not this design's. The design is in the archive if it was built before the
archive was made. `src.zip` has the library's sources. It has the network and FAT32 libraries. It carries the shared MAC address, and
`JOP_INSTANCE=<unit>` makes one for a unit of `setup/units.toml`
([status item 223](current-status.md#item-223)).

---

## Writing a Device with RegIf

SpinalHDL's RegIf describes registers and their fields once. A JOP device
written with it gets its decode, its Java driver, its constants in
`Const.java` and an SVD file from that description
([status item 220](current-status.md#item-220), step 3.3). The GPIO is the
example to copy.

1. **The peripheral** is written once, for any bus, in the hardware project
   (`hw.periph.Gpio`). It takes its bus as a parameter, and describes its
   registers in address order on the `BusIf` that gives it:

   ```scala
   class Gpio[P <: Bundle with IMasterSlave](bus: RegisterBus[P], pins: Int) extends Component with RegisterDevice {
     val ioBus: P = slave(bus.port(8))                    // 8 words
     val registers = bus.interface(ioBus, "Gpio")
     val OUT = registers.newReg("The level each driven pin has")
     val outPins = OUT.field(Bits(pins bits), AccessType.RW, "bit i is pin i's level")(SymbolName("PINS"))
     ...
   }
   ```

   JOP's device is that peripheral on JOP's bus, with its interrupt and pins
   named (`jop.io.Gpio`):

   ```scala
   case class Gpio(width: Int) extends hw.periph.Gpio(JopRegisterBus, width) with RegIfDevice { ... }
   ```

   On another bus it is the same peripheral with another `RegisterBus`; APB3's
   is `Apb3RegisterBus`. `hw.periph.CHeader` writes its registers for a C
   program.

2. **The device type** extends `RegIfDeviceType`: a key for the preset files, a
   Java name, the window's `addrBits`, `interruptCount`, its parameters, its
   ports and their wiring, and `component`. JOP's own go in
   `DeviceRegistry.builtin`. One from another repository is plugged in, with
   nothing here changed ([components](../components/README.md)).
3. **Its JopSim model** is a class that implements `SimDevice`: a read and a
   write of a register, by its number. The type's `simModel` gives the Java that
   makes one (`new GpioSim(8)`), and the build writes `SimDevices.java` from the
   design's devices. Without one JopSim reads 0 there, and says so.
4. **`java/Makefile`** lists the device's source among `Const.java`'s inputs.
   `check-generated-deps.sh` fails until it does.

Every build then has `com.jopdesign.hw.Gpio`, `Const.IO_GPIO`, `HAS_GPIO` and
`INT_GPIO`, and `GPIO_REG_OUT`, `GPIO_OUT_PINS_MASK` and so on. A build that has
the device has `java/gen/jop.svd` too. The device sits in the wide I/O window,
-32768..-257, and may have up to 128 words. A design may have several of a type.

The bus takes a read's data in the cycle of its strobe and has no wait state,
so a RegIf RAM or a halt is refused. A register's change made by the hardware
goes after its field is described, so that it wins over a write in the same
cycle: `when(event)(sticky := True)`.

---

## Fat32FileSystem -- FAT32 Filesystem

`Fat32FileSystem` is a pure-Java FAT32 filesystem layer — not a hardware
object. It runs on top of the `SdNative` or `SdSpi` block device interface.
Source: `java/fat32/src/com/jopdesign/fat32/`.

### Key Classes

| Class | Description |
|-------|-------------|
| `BlockDevice` | Interface: `init()`, `readBlock(sector, buf)`, `writeBlock(sector, buf)` |
| `SdNativeBlockDevice` | `BlockDevice` using SD Native mode (4-bit bus) |
| `SdSpiBlockDevice` | `BlockDevice` using SD SPI mode (1-bit bus) |
| `Sector` | `int[128]` sector buffer with byte/LE16/LE32 accessors and dirty tracking |
| `Fat32FileSystem` | Mount, FAT access, directory listing, file create/delete/open |
| `Fat32InputStream` | `InputStream` for reading files (follows FAT chain) |
| `Fat32OutputStream` | `OutputStream` for writing files (extends chain, updates dir on close) |
| `DirEntry` | Directory entry: short name, long name (LFN), attributes, cluster, size |

### Quick Start

```java
import com.jopdesign.fat32.*;

// Init block device and mount
SdNativeBlockDevice sd = new SdNativeBlockDevice();
sd.init();
Fat32FileSystem fs = new Fat32FileSystem(sd);
fs.mount(0);  // partition 0

// List root directory
DirEntry[] entries = fs.listDir(fs.getRootCluster());
for (int i = 0; i < entries.length; i++) {
    JVMHelp.wr(entries[i].getName());
    JVMHelp.wr('\n');
}

// Create and write a file (LFN names supported)
DirEntry file = fs.createFile(fs.getRootCluster(), "Hello from JOP.txt");
Fat32OutputStream out = fs.openFileForWrite(file);
String msg = "Hello, World!\r\n";
for (int i = 0; i < msg.length(); i++) out.write(msg.charAt(i));
out.close();  // mandatory

// Read a file
DirEntry found = fs.findFile(fs.getRootCluster(), "Hello from JOP.txt");
Fat32InputStream in = fs.openFile(found);
int ch;
while ((ch = in.read()) != -1) JVMHelp.wr((char) ch);
in.close();

// Delete a file
fs.deleteFile(found);
```

### Build

The FAT32 module lives outside the standard JOP source tree. Add it with
`EXTRA_SRC`:

```bash
cd java/apps/Small
make clean && make all APP_NAME=Fat32Test EXTRA_SRC=../../fat32/src
```

For full documentation see [FAT32 Filesystem](peripherals/fat32-filesystem.md).

---

## Low-Level I/O Access

All I/O can also be accessed directly via `Native.rd(addr)` and
`Native.wr(value, addr)` using constants from `Const.java`. This is useful
for hardware debugging or when a hardware object is not available.

### I/O Address Map

The system's registers are at fixed addresses (`Const.IO_SYS_DEVICE`, `IO_STATUS`, `IO_UART`).
Every other device gets its address for each design, so use its constant and never a number:
[the address map](architecture/system-configuration.md#io-address-map) says how they are given out.

### Low-Level Example

```java
// Direct register access (equivalent to VgaText methods)
Native.wr(1, Const.IO_VGA + 0);                          // enable
Native.wr(0x0F, Const.IO_VGA + 3);                       // default attr
Native.wr(0, Const.IO_VGA + 8);                          // clear
while ((Native.rd(Const.IO_VGA + 0) & 4) != 0) { }      // wait busy

Native.wr((0 & 0x7F) | ((0 & 0x1F) << 8), Const.IO_VGA + 1);  // cursor (0,0)
Native.wr(('H' & 0xFF) | ((0x0F & 0xFF) << 8), Const.IO_VGA + 2);  // write 'H'
```

### I/O Routing

The memory controller detects I/O addresses by bits [31:30] = `11`. I/O reads
and writes are single-cycle (no wait states). `ioAddr` is the address's low 8
bits, or its low 16 in a build with a device in the wide window. It is
decoded by `JopIoSpace` predicates in `JopMemoryConfig.scala`.

Source files: `JopMemoryConfig.scala` (`JopIoSpace`), `JopCore.scala`.

## See Also

- [DB_FPGA Ethernet](peripherals/db-fpga-ethernet.md) -- GMII architecture, pin mapping, PHY config
- [DB_FPGA SD Card](peripherals/db-fpga-sd-card.md) -- SD Native and SPI mode, pin mapping, clock constraints
- [DB_FPGA VGA Text](peripherals/db-fpga-vga-text.md) -- VGA text setup guide and troubleshooting
- [DB_FPGA VGA DMA](peripherals/db-fpga-vga-dma.md) -- VGA DMA framebuffer setup guide
- [System Configuration](architecture/system-configuration.md) -- presets, device maps, board configs
- [Implementation Notes](architecture/implementation-notes.md) -- Architecture details
