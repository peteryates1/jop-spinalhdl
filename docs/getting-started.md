# Getting started: a Java program on JOP

JOP is a processor that runs Java bytecode itself. This page takes you from nothing to
a program of your own on it: first in a simulator, which needs no hardware, then on a
Colorlight i5, a small FPGA board with free tools.

Someone may have given you a platform archive already. If so, start at
[step 4](#4-to-6-build-it-and-run-it): a JDK is all you need.

## In the simulator

### 1 to 3: make the platform

You need a JDK (17 or later), [sbt](https://www.scala-sbt.org/download/), gcc, make and
Python 3.11 or later. This takes a few minutes, most of it sbt's first download.

```bash
# 1. The code
git clone https://github.com/peteryates1/jop-spinalhdl && cd jop-spinalhdl

# 2. JOP's microcode, once
make -C asm all

# 3. The platform: a folder with JOP's Java library, linker and simulator
make -C java platform JOP_PRESET=colorlightI5Sdram DESIGN=no
tar -C .. -xzf build/colorlightI5Sdram/platform.tar.gz
cp examples/hello/Hello.java ../jop-colorlightI5Sdram/
```

### 4 to 6: build it and run it

From here on you need only that folder and a JDK. Take it to another machine if you like.

```bash
# 4. Compile and link the program into an image
cd ../jop-colorlightI5Sdram
./jop build Hello.java

# 5. Run it in the simulator
./jop sim Hello.jop    # prints "Hello from JOP, 1 to 100 is 5050"

# 6. What this JOP is: its clock, memory and devices
./jop info    # prints "clock-hz = 40000000"
```

On Windows it is `jop.bat`. The lines before yours are JOP starting; `JVM exit!` is its end.

**Now change it.** Edit `Hello.java` and run `./jop sim Hello.java`, which builds it first.
A second or two shows you the result. `./jop` alone lists what it can do.

It is Java 8, with the library a program expects: strings, collections, lambdas, `Math`,
`printf`. There are no streams (`java.util.stream`), files or `Thread`, and a class that
is not there is an error when you compile. [Java on JOP](java-on-jop.md) says what differs;
`src.zip` has the library's source.

### Look inside it with a debugger

`jop debug` runs the program in the simulator and waits for a Java debugger. In one
terminal:

```
$ ./jop debug Hello.java
Listening for transport dt_socket at address: 8000
```

In another, `jdb`, which comes with the JDK:

```
$ jdb -attach 8000 -sourcepath .
main[1] stop at Hello:10
main[1] run
Breakpoint hit: "thread=main", Hello.main(), line=10 bci=21
main[1] locals
sum = 5050
main[1] set sum = 1
main[1] cont
```

The program goes on with your number and prints it. `next`, `step`, `where`, `dump` and
`catch` work as in any Java, and so does an IDE's "Remote Java Application" on port 8000;
for Eclipse there is [a shorter way](#in-eclipse).
What does not: having JOP run a method for you, as `print` does with an object's
`toString`; `dump` shows its fields.

On a board it is the same, with `--board`, if its design has the part for
it. On the i5 below that is `SWITCHES=debug` in step 7 and
`JOP_PRESET="colorlightI5Sdram debug"` in step 8; elsewhere `debug` after the preset's name.

```
$ ./jop debug Hello.java --board
```

### In Eclipse

With the plugin, Eclipse does all of this page itself: [getting started in
Eclipse](getting-started-eclipse.md). Without it, any Eclipse with its Java tools will do. `jop eclipse` writes a
project around your program, into the folder its source is in (or the one above, if that is
called `src`):

```
$ mkdir ../hello && cp Hello.java ../hello
$ ./jop eclipse ../hello/Hello.java
```

In Eclipse, **File > Import > General > Existing Projects into Workspace**, and choose that
folder. The editor knows JOP's library and its source, and marks what JOP does not have.

The project's folder `launches` has what you can start: right-click a file there.

| File | Menu | It |
|---|---|---|
| `hello Hello simulate` | Run As | builds the program and runs it in the simulator |
| `hello Hello debug in the simulator` | Debug As | the same, under Eclipse's debugger: breakpoints, also with a condition, stepping, variables |
| `hello Hello build` | Run As | makes the image, `Hello.jop` |

Once started, they are in the menus of the toolbar's buttons as well.

For a board, name the port its console is on, and what `jop load` needs. Then there are
three more: load the FPGA, run on the board, debug on the board.

```
$ ./jop eclipse ../hello/Hello.java --port /dev/ttyACM0 --load "-b colorlight-i5"
```

Run `jop eclipse` again when the platform's folder has moved, or for another program in
the same project; it writes its files anew and leaves alone a project it did not write. The
files name folders and ports of your computer, so do not share them.

## On a Colorlight i5

You need a Colorlight i5 module on its extension board, a USB cable, and Linux. The design is made with free tools. On Debian or Ubuntu:

```
sudo apt install yosys nextpnr-ecp5 fpga-trellis openfpgaloader
```

Your user must be allowed to use the serial port (on Debian, the `dialout` group) and
the USB probe (openFPGALoader's udev rules).

```bash
# 7. JOP as an FPGA design, about 3 minutes
cd ../jop-spinalhdl
make -C fpga/colorlight-i5 bitstream

# 8. The platform again, now with the design in it
make -C java platform JOP_PRESET=colorlightI5Sdram
tar -C .. -xzf build/colorlightI5Sdram/platform.tar.gz
cd ../jop-colorlightI5Sdram
```

Plug the board in, then:

```
./jop load -b colorlight-i5
./jop run Hello.java
```

`jop load` puts JOP into the FPGA, until the power goes. `jop run` sends your program and
shows what it prints; run it again as often as you like, without loading again. It finds the
serial port by itself: a board that waits for a program says so. If several do, it lists
them, and you name yours once, as in `--port /dev/ttyACM0`; `./jop ports` shows them all.

## If it does not work

| It says | It means |
|---|---|
| `no FPGA answers` | the board is off, or the probe is not yours to use: check the udev rules |
| `the FPGA on that cable is another one` | another board is on that cable; nothing was sent to it |
| `cannot open /dev/ttyACM0` | your user may not use the port: join the `dialout` group and log in again |
| `no JOP answers` | load the FPGA first; or it is another board's port |
| `is in use by process ...` | a terminal program has the port open: close it |
| `the bitstream is not of the design as it is now` | the code has changed since step 7: do it again |

## Where to go next

- **A project of your own:** with the repository at hand, a folder with your program and one
  command, `jop init <preset>`, take the place of steps 3 to 8. `jop sim`, `jop test`,
  `jop bitstream` and `jop run` make what they need by themselves, for any board here
  ([how](programmers-guide.md#a-project-for-a-design-of-this-repository)).
- **The library and the hardware from Java:** [the programmer's guide](programmers-guide.md).
- **Another board:** the README's [table of boards](../README.md#supported-fpga-boards).
  The QMTECH, Alchitry and CYC5000 boards need Intel's or AMD's tools.
- **A device of your own in hardware:** [components](../components/README.md).
- **How JOP works:** the README's [architecture](../README.md#architecture).

*Steps 2 to 6 are run by CI as they stand here, on every push. Steps 7 and 8 were run on
2026-12-26, and `jop load` and `jop run` that day on an i5 on another base board; on the
extension board this design has run before, but not with these two commands.*
