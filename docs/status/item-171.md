# Item 171 — ~~NetTest's TCP echo never serves again after a connection that does not close cleanly~~ — CLOSED 2026-10-31: every pool slot serves a client, aborted connections are released, and silent ones are dropped after 30 s

Moved out of `docs/current-status.md` on 2026-12-19 ([item 155](../current-status.md#item-155)):
its entry in the index is [item 171](../current-status.md#item-171).


**Found 2026-10-28** on the XC7A100T ([item 170](../current-status.md#item-170)). After one stalled
50 KB transfer, every later TCP check on that boot failed: the next
connection's 10 KB came back as 0 bytes, and the one after was refused.

**Why** (`java/apps/Small/src/test/NetTest.java:137-178`). The echo keeps ONE
client slot, `tcpClient`. It is cleared only when the connection reaches
CLOSE_WAIT with everything echoed, or reaches CLOSED. A connection the peer
abandons mid-transfer is never cleared. A new listener is opened when a client
is taken, so the next connection completes its handshake but is never promoted
to the slot, and nobody reads it (0 bytes back). Once that listener is used up
there is no listener at all, so the third connection is refused.

**Why it matters.** One lost frame on any board turns every later TCP check of
that boot into a failure, which misreports the network: item 170's link fault
looked like a TCP fault until the board was rebooted between checks. Fix:
abort and free a client that makes no progress for some seconds, or let a new
connection displace a dead one. The JOP TCP stack itself is not implicated by
this capture. It could not receive.

**Fixed 2026-10-31, test first on `jop-xc7a100t-1` (`xc7a100tDbMii`).** Two
more causes turned up beside the one above. A connection the stack aborts (an
RST, or retransmits exhausted) goes CLOSED but stays allocated until the
application calls `close()` on it, and NetTest dropped its reference without
that call, so every RST leaked one of the pool's four slots. And a client that
sends nothing, with nothing unacknowledged, is never timed out by the stack.

`fpga/scripts/net_echo_check.py <host>` checks each case and ends every check
with a fresh 10 KB echo. Red on the old NetTest: `idle` (a second client next
to a silent one) got 0 bytes back, and `reset` was refused on the 4th
connection, for good. NetTest v4 serves a client in every pool slot, closes
the connections the stack aborted, and aborts a client silent for 30 s
(`TCP_IDLE_MS`). Green: `echo`, `reset` (5 and 20 RSTs), `idle`, and `dead`
(all 4 slots held by silent clients, echo again after 40 s). `dead` is red on
a control build with the timeout disabled, so the timeout is what frees them.

**DhcpTest and `java.net`, 2026-10-31.** DhcpTest had NetTest's old echo
loop, and was red the same way (`idle` 0 bytes, `reset` refused at the 4th
connection). Its echo is now written on `ServerSocket`/`Socket` -- their only
hardware user -- with the same three fixes, and passes all five checks.
`ServerSocket.accept()` gave up on its port for good when a re-listen found
the pool full, and leaked a listener aborted mid-handshake; it now releases
that listener and retries the listen on every call. `dead` is red on a control
build with the old `accept()`, so that retry is what keeps the port served.
`Socket` gained `isPeerClosed()`, `idleTime()` and `abort()`, and its doc says
to `close()` a socket even after `isClosed()`. The aborted-listener path is not
exercised: a host cannot send an RST mid-handshake without raw sockets.

**HttpServer, 2026-10-31**, on `jop-ep4cgx150-1` (`ep4cgx150DbFull`, rebuilt:
its bitstream predated item 169). It serves one client at a time and dropped an
aborted connection without `close()`. Red on the old server: `http-reset` was
refused at the 5th connection and for good after it, and `http-idle` (a GET
behind a silent client) timed out, the server refusing every connection after
it. It now closes aborted connections, drops a client silent for 30 s, and
replaces a listener aborted mid-handshake; and it takes a DHCP lease like
NetTest, with no static fallback. Green: `http`, `http-reset` (20 RSTs),
`http-idle`, all by name (`jop-ep4cgx150-1.lan`).

Guard: `fpga/scripts/net_echo_check.py` (hardware, not CI).
