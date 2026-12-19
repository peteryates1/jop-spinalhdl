# Item 174 — ~~Every JOP image has the same MAC and IP, so two boards cannot share the LAN~~ — CLOSED 2026-10-31: each unit on the LAN has its own MAC and hostname, and NetTest takes a DHCP lease

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 174](../current-status.md#item-174).


**Found 2026-10-28** ([item 170](../current-status.md#item-170)'s test trap). `NetConfig` gives
every image MAC 02:00:00:00:00:01 and IP 192.168.0.123. A second live JOP
board pulls that MAC to its own switch port, and unicast traffic for the
board under test goes there: an MII NetTest run received almost nothing while
EthRxDiag ran on the Wukong. More i9+ modules on Atari-800-derived base boards
are planned, all on the LAN at once.

**Plan:** board instances, `docs/architecture/board-instances.md`. Each
physical unit gets an entry in the setup layer ([item 173](../current-status.md#item-173)) with
its own MAC (`02:4A:4F:50:00:nn`, assigned explicitly, so it works whatever
the FPGA), its hostname, its fitted parts, and its probe and console serials.
IP comes from DHCP; whether the router's DNS resolves the names is to be
measured. The DHCP client needs the hostname option (12), a transaction ID
seeded from the MAC, and a check of the reply's hardware address: today every
board starts from the same ID, `0x4A4F5001`, and matches replies on it alone.

**Step 1 done 2026-10-28:** the instance registry, `jop.setup.Instances`, with
`jop-i9plus-1` and `jop-i5-1`; `ColorlightAtari800BaseV1Unit2` is gone, and both
units are instances of one base board design. `InstanceTest` failed first on
the shared design still naming a unit's probe. `check-probe-selection.sh`
reads the instances, proved red three ways. The i5 unit passed DoAll through
`hw_verify`, which now finds its probe and console via the instance.

**Step 2 done 2026-10-28:** each instance's image carries its own MAC and
hostname. `Const.java` gets `ETH_MAC_HI`/`ETH_MAC_LO`/`ETH_HOSTNAME` from the
instance; `NetConfig` defaults from them; `java/Makefile` regenerates
`Const.java` when `jop/setup/` changes, and `check-generated-deps.sh` asserts
it (red first). On the i5 unit NetTest prints `MAC=02:4A:4F:50:00:02`, every
frame it sent came from that MAC, and every network check passed. Boards no
instance covers still share 02:00:00:00:00:01.

**Step 3 done 2026-10-28:** the DHCP client sends the instance name (option
12), seeds its transaction ID from a hash of the MAC, and checks the reply's
hardware address. Checked on the wire, red first: both units booted DhcpTest
at once and got their own leases (`jop-i9plus-1` .238, `jop-i5-1` .239). The router
names each lease, but only in reverse: forward lookups of local names go
unanswered, and its DHCP hands out the ISP's DNS. Name -> address is therefore
open. The cheapest route measured: this host already multicasts LLMNR queries
for bare names, and a small responder in the net stack would answer them.

**Step 4 done 2026-10-31:** the tools work by instance name. `--instance`
on hw_verify and the descriptor and constant mains, `JOP_INSTANCE=` for a
Java tree of the unit's own (`build/<config>/java/<name>/`, the bitstream
still per preset), and `make download INSTANCE=`. Test first in Scala and
through `make -p`; `jop-i5-1` and `jop-i9plus-1` passed DoAll 68/68 by name.

**Every unit has its own MAC, 2026-10-31** ([item 173](../current-status.md#item-173)): the
EP4CGX150, XC7A100T, Wukong and A-E115FB are instances too, so every board on
the LAN has a MAC and hostname of its own (checked on the wire for
jop-xc7a100t-1); boards off the LAN or with no unit keep 02:00:00:00:00:01.

**NetTest on DHCP, 2026-10-31 -- item closed.** NetTest v3 takes a lease,
sending its unit's name; with no lease in 30 s it prints `DHCP: no lease` and
stops (no static fallback, by the user's call). Red first on hardware: the v2
image on `jop-xc7a100t-1` never printed `DHCP: BOUND`. v3 bound 192.168.0.229
(gw .1, DNS .2); Pi-hole resolved `jop-xc7a100t-1.lan` to it, and ping, UDP echo and TCP echo all answered by
name. The no-lease path has not run on hardware (it needs a LAN without
DHCP). HttpServer moved to DHCP too, under item 171.

Guard: `spinalhdl/src/test/scala/jop/config/InstanceTest.scala` (each unit's
MAC and hostname in its image, every Ethernet preset on a unit with a MAC),
`check-generated-deps.sh` (Const.java follows the instances) and
`check-probe-selection.sh` (unit facts only in instances). **No guard** for
NetTest's DHCP path itself: it has no simulation, so it is checked on hardware.

**Renamed 2026-10-31:** the i9+ unit is `jop-i9plus-1` (it is an i9+, not an i9); the measurements above were taken under its old name, `jop-i9-1`.

**Names resolve, 2026-10-29:** the user moved DHCP and DNS to Pi-hole on the Pi
4 (192.168.0.2), with the router's DHCP off. Pi-hole resolves `jop-i9plus-1` ->
.227 and `jop-i5-1` -> .228. On a simultaneous boot it offered both units the
same address; the second REQUEST got a NAK, and that client restarted with a
new transaction ID and bound .228 -- the race step 3's fixes are for.
