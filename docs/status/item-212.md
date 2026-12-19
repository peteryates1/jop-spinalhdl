# Item 212 — ~~The linker gives every compile-time constant a word in each image, and nothing reads them~~ — CLOSED 2026-12-19: no word for a compile-time constant; 385-499 words saved per image

Moved out of `docs/current-status.md` on 2026-12-19 when it closed ([item 155](../current-status.md#item-155)): its entry in the index is [item 212](../current-status.md#item-212).

> **CLOSED 2026-12-19.** `BuildVT` leaves a `static final` field with a
> `ConstantValue` attribute out of the class's field table, so it gets no
> static word. javac inlines every read of one and JOP never loaded the
> attribute -- the word held 0 and nothing read it. Left out, a read of one,
> were javac ever to emit it, fails the link ("field ... not found") instead
> of reading 0.
>
> | image (`ep4cgx150DbFull` unless named) | words before | after | saved |
> |---|---|---|---|
> | PhyRegs | 13,315 | 12,930 | 385 |
> | VgaTest | 13,232 | 12,847 | 385 |
> | NetTest | 18,825 | 18,361 | 464 |
> | HttpServer | 23,373 | 22,874 | 499 |
> | VgaDmaTest (`ep4cgx150DbVgaDma`) | 13,441 | 13,042 | 399 |
>
> More than Const's 239: the JDK classes' constants (`Float.MAX_VALUE`,
> `Integer`'s...), the drivers' masks and the net stack's go too. 1.5-2 KB
> of every image -- the most on the BRAM-only and MAX1000 builds, where
> memory runs out first.
>
> Verified: the six CI JopSim/RTL differentials, GcTenureDrift,
> IntHandlerGcTest; DoAll 68/68 on JopSim and on the RTL
> (`JopJvmTestsBramSim`); **on the board** (`ep4cgx150DbFull`, rebuilt with
> item 211's RTL, setup +0.450 ns): DoAll 68/68 x2, NetTest link up 100M,
> ping 5/5, `net_echo_check` echo/reset/idle PASS.
>
> **CI found what the dead words had hidden** (run 50507751432, README
> step 4: `JopCoreBramSim` stuck after `GC init`; JopSim: a
> ClassCastException in `JVM.f_checkcast` at boot). `HardwareObject.make`
> runs with `HardwareObject`'s constant pool, and `JVMHelp.makeHWObject`
> builds each driver's handle -- device address, method table -- at that
> class's static primitive fields + 2 * idx. `HardwareObject` declared **no**
> static fields, so its static pointer was the next class's: in the old
> HelloWorld image word 473, where handle 0 and handle 1 landed on
> `NumberFormatException.serialVersionUID` and
> `ArrayIndexOutOfBoundsException.serialVersionUID` -- dead constant longs,
> by luck. With them gone the pointer became 125, and the handles overwrote
> `initDone`, `mission`, `startTime` and `IOFactory.single`. Worse, seven
> drivers passed index 0: `SerialPort.instance0`, made at class
> initialisation, shared its handle with `EthMac`, `Mdio`, `SdNative`,
> `SdSpi`, `VgaDma` and `VgaText`, so a later `getInstance()` of any of them
> retargeted the serial port at that device's registers. Now
> `HardwareObject` declares 16 handle words, its only static ints, and each
> driver has its own index (`H_SERIAL` .. `H_VGA`).
>
> Guard: `.github/scripts/check-image-constants.sh` (CI, card-table-tests
> `gc`: GenBarrierTest and GcTenureDrift) -- a linked image holds no static
> word for `com.jopdesign.sys.Const`; red on images linked before the change
> (239 and 125 words). `DeviceRegisterMapTest` -- `HardwareObject` declares
> two handle words per index, every driver passes its own named index (red
> on HEAD ad701507: no slots); and the README walk-through's step 4, which
> caught it.


**Filed 2026-12-19** from item 211. JOPizer allocates a static-field word for
every `static final` field of each linked class, including compile-time
constants that javac has already copied into every use. `Const` alone takes
**239 words (~956 bytes) of every image** -- 122 before item 211, 117 with
its register maps -- all zero and never read (`PhyRegs` for
`ep4cgx150DbFull`: static words 208-446). The drivers' own `STATUS_*`
masks and the like cost the same wherever they are linked.

On the BRAM-only and MAX1000 builds memory is what runs out first. The fix
is in the linker: no word for a field with a `ConstantValue` attribute
(javac never emits `getstatic` for one). It moves every later static and so
every image's layout, so it needs the JopSim/RTL differentials, DoAll, and a
board run, and a guard that a linked image holds no word for a compile-time
constant.
