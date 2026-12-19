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
> Guard: `.github/scripts/check-image-constants.sh` (CI, card-table-tests
> `gc`: GenBarrierTest and GcTenureDrift) -- a linked image holds no static
> word for `com.jopdesign.sys.Const`; red on images linked before the change
> (239 and 125 words).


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
