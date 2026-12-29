#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Serial .jop download tool for JOP FPGA boards.

Streaming protocol with ready handshake, XOR checksum + retry:
  1. Parse .jop file (decimal text, skip // comments)
  2. First word = total length; verify against parsed count
  3. Wait for FPGA ready byte (0xAA), send ACK (0x55)
  4. Stream all 32-bit words as 4 bytes MSB-first (no per-byte echo)
  5. Read 4-byte XOR checksum from FPGA, verify against host-computed
  6. Send ACK (0x00) on match, NACK (0xFF) on mismatch; NACK triggers retry
  7. Optionally monitor UART output after download (-e flag)

The ready handshake solves DDR3 timing: MIG calibration holds the JOP
processor in reset for several seconds after FPGA programming. The FPGA
sends 0xAA periodically once ready; the host waits for it before streaming.

Usage: python3 download.py [-e] [-r|-R] <jop_file> <serial_port> <baud_rate>
  -e: Continue monitoring UART output after download

THE PORT AND THE RATE ARE REQUIRED; there are no defaults (status item 126).
This defaulted to 2000000 while monitor.py defaulted to 1000000 -- two answers
to one question, and neither was the build's: the rate is baked in at
elaboration and recorded in the build summary. A default reached this script
whenever a caller lost its argument, and on a 1 Mbaud build it printed garbage
that looked like a dead board. It also guessed the port when none was given,
taking the only UART usb_serial_map listed; a port is named by its board's
console alias instead, which usb_serial_map resolves (--by-id).

Use `make download` from a board directory, or fpga/scripts/run_bench, which
derive both from the build (fpga/scripts/summary_baud, the unit's console).
"""

import os
import sys
import struct
import time
# Imported here but REQUIRED only once the arguments are known to be complete:
# a missing rate is refused even where pyserial is not installed (CI's guard).
try:
    import serial
except ImportError:  # pragma: no cover - reported in main()
    serial = None


MAX_RETRIES = 3
CHUNK_SIZE = 256  # bytes per write() call: a bridge that is full drops the whole of one
READY_BYTE = 0xAA  # FPGA sends this when ready
READY_ACK = 0x55   # Host sends this to acknowledge
READY_TIMEOUT = 30  # seconds to wait for FPGA ready


def parse_jop_file(filepath):
    """Parse a .jop file into a list of 32-bit unsigned words."""
    words = []
    with open(filepath, "r") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            if "//" in line:
                line = line[: line.index("//")]
            while "/*" in line and "*/" in line:
                start = line.index("/*")
                end = line.index("*/") + 2
                line = line[:start] + line[end:]
            for token in line.replace(",", " ").split():
                token = token.strip()
                if not token:
                    continue
                try:
                    val = int(token)
                    words.append(val & 0xFFFFFFFF)
                except ValueError:
                    continue
    return words


def pack_words(words):
    """Pack word list into bytes (MSB-first) and compute XOR checksum."""
    checksum = 0
    data = bytearray(len(words) * 4)
    for i, word in enumerate(words):
        struct.pack_into(">I", data, i * 4, word)
        checksum ^= word
    return bytes(data), checksum & 0xFFFFFFFF


def print_progress(done, total, width=50):
    """Print a progress bar."""
    frac = done / total if total > 0 else 1.0
    filled = int(width * frac)
    bar = "#" * filled + " " * (width - filled)
    sys.stderr.write(f"\r [{bar}] {done}/{total}")
    sys.stderr.flush()


def wait_for_ready(ser):
    """Wait for FPGA ready byte (0xAA), then send ACK (0x55).

    The FPGA sends 0xAA every ~500 ms once it has booted and memory is
    ready. We wait up to READY_TIMEOUT seconds, consuming and discarding
    any non-0xAA bytes (noise, stale data from prior runs).

    Returns True if handshake succeeded, False on timeout.
    """
    ser.reset_input_buffer()
    ser.timeout = 0.1  # 100 ms poll intervals
    t0 = time.monotonic()
    dots = 0

    sys.stderr.write("Waiting for FPGA ready ")
    sys.stderr.flush()

    while time.monotonic() - t0 < READY_TIMEOUT:
        b = ser.read(1)
        if b and b[0] == READY_BYTE:
            # Got 0xAA — send ACK
            ser.write(bytes([READY_ACK]))
            ser.flush()
            sys.stderr.write(" ready!\n")
            sys.stderr.flush()
            # Drain any remaining 0xAA bytes from the USB serial pipeline.
            # The FPGA may have sent multiple 0xAA bytes before seeing
            # our 0x55 ACK; those bytes can be in-flight in the FTDI
            # chip's buffer or the USB transfer pipeline.
            time.sleep(0.05)
            ser.reset_input_buffer()
            # Active drain: keep reading until 20ms of silence
            ser.timeout = 0.02
            while ser.read(64):
                pass
            ser.timeout = 0.1
            return True

        # Print a dot every ~1 second
        elapsed = time.monotonic() - t0
        if int(elapsed) > dots:
            dots = int(elapsed)
            sys.stderr.write(".")
            sys.stderr.flush()

    sys.stderr.write(f" timeout ({READY_TIMEOUT}s)\n")
    sys.stderr.flush()
    return False


def stream_download(ser, data, total_words):
    """Stream packed data to serial port in chunks with progress.

    NEVER FASTER THAN THE LINE, nor after a pause. Most paths apply USB
    backpressure, so write() blocks and the pacing sleeps ~0 -- the CH340 and
    the DB V5's RP2040 both behave that way. A Pico 2 W's CDC-UART bridge does
    not: it accepts bytes at USB speed and drops what its buffer cannot hold,
    and the loader in the FPGA then waits for ever for the rest.

    So each write has its own time, a little more than the line takes, counted
    from the write before it. Until 2026-12-29 the time was counted from the
    start, in writes of 4096 bytes: with no margin, and any pause of the
    computer's was caught up with at USB speed. On the XC7K325T board, 14 of 60
    loads stuck, each time short of exactly 4096 bytes (test_download.py).
    """
    total_bytes = len(data)
    # 10 bits per byte on the wire: 8 data + start + stop; and 2 % over.
    seconds_per_byte = 10.0 / ser.baudrate * 1.02
    due = time.monotonic()
    for sent in range(0, total_bytes, CHUNK_SIZE):
        chunk = data[sent:sent + CHUNK_SIZE]
        ser.write(chunk)
        due = max(due, time.monotonic()) + len(chunk) * seconds_per_byte
        time.sleep(max(0.0, due - time.monotonic()))
        if sent % 8192 == 0:
            print_progress(sent // 4, total_words)
    print_progress(total_words, total_words)
    sys.stderr.write("\n")
    # Wait for all data to be transmitted
    ser.flush()


def verify_checksum(ser, expected_checksum):
    """Read 4-byte XOR checksum from FPGA, compare, send ACK/NACK."""
    # Give FPGA time to process the last bytes and compute checksum
    ser.timeout = 10  # generous timeout for checksum response
    cksum_bytes = ser.read(4)
    if len(cksum_bytes) != 4:
        print(f"  Checksum timeout: got {len(cksum_bytes)} bytes", file=sys.stderr)
        return False

    fpga_checksum = struct.unpack(">I", cksum_bytes)[0]
    if fpga_checksum == expected_checksum:
        ser.write(b'\x00')  # ACK
        ser.flush()
        return True
    else:
        print(f"  Checksum mismatch: expected 0x{expected_checksum:08x}, "
              f"got 0x{fpga_checksum:08x}", file=sys.stderr)
        ser.write(b'\xff')  # NACK
        ser.flush()
        return False


RESET_MAGIC = b"R"


def send_reset(ser, baud, settle=0.4):
    """Reset the JOP core over the serial line, without reprogramming the FPGA.

    The FPGA trigger is a UART BREAK followed by 'R'. A break is a framing
    violation -- at 8N1 the longest low run a valid frame can produce is 9
    bit-times against the receiver's 13 bit-time threshold -- so no data an
    application receives can ever forge it. The confirming byte covers what a
    break alone does not: a floating line looks like an infinite break, bridges
    can glitch the line on open/close, and at a mismatched baud a 0x00 reads as
    a break.

    HOW THE BREAK IS GENERATED, and why not pyserial's send_break(). Measured
    on a CP2102N: send_break() is accepted by the ioctl and never reaches the
    wire -- the FPGA's own UartCtrl, which discards TX while a break is
    asserted, showed no suppression during a 2-second break, and the core never
    reset. Rather than depend on each bridge's break support (CP2102N, CH340,
    FT2232H and DAPLink CDC all differ), generate the break out of ORDINARY
    DATA: drop the host baud, send 0x00, restore it. At 1/16th baud a 0x00
    holds the line low for 9 host bits = 144 bit-times at the FPGA's rate, far
    past the 13 needed. Every bridge can do this, because it is just a byte.

    Requires a bitstream with UartResetEscape (2026-08-18 or later). On older
    ones it is inert: the low period is discarded and 'R' is consumed as
    ordinary input, so it is safe to send unconditionally.
    """
    low = min(9600, baud // 16)
    ser.reset_input_buffer()
    ser.baudrate = low
    ser.write(b"\x00")
    ser.flush()
    time.sleep(0.01)                 # let it clear the USB buffer and the wire
    ser.baudrate = baud
    ser.write(RESET_MAGIC)           # inside the FPGA's 100 ms window
    ser.flush()
    time.sleep(settle)               # reset hold, then boot up to the ready byte
    ser.reset_input_buffer()


USAGE = (
    "Usage: python3 download.py [-e] [-r|-R] <jop_file> <serial_port> <baud_rate>\n"
    "  -e  monitor UART output after download\n"
    "  -r  reset the core over UART first (no FPGA reprogram needed)\n"
    "  -R  reset only, then exit (no jop_file needed)\n"
    "  The port and the rate are required: the rate is the build's (its\n"
    "  summary, fpga/scripts/summary_baud), the port its board's console\n"
    "  alias resolved by usb_serial_map (--by-id). `make download` derives both."
)


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("-")]
    flags = {a for a in sys.argv[1:] if a.startswith("-")}

    echo_mode = "-e" in flags
    # -r: reset the core first, so a new app can be downloaded without
    # reprogramming the FPGA. -R: reset only, download nothing.
    do_reset = "-r" in flags or "-R" in flags
    reset_only = "-R" in flags

    if len(args) < 1 and not reset_only:
        print(
            USAGE,
            file=sys.stderr,
        )
        sys.exit(1)

    # With -R there is no file argument, so the positional slots shift down.
    jop_file = args[0] if not reset_only else None
    pos = args if not reset_only else [None] + args
    # NO DEFAULTS (status item 126): the rate is the build's, the port the
    # board's. Refuse before opening anything.
    port = pos[1] if len(pos) > 1 and pos[1] else None
    if port is None:
        print("download.py: no serial port given.\n" + USAGE, file=sys.stderr)
        sys.exit(1)
    if len(pos) < 3 or not pos[2]:
        print(f"download.py: no baud rate given for {port}.\n" + USAGE, file=sys.stderr)
        sys.exit(1)
    try:
        baud = int(pos[2])
    except ValueError:
        print(f"download.py: the baud rate '{pos[2]}' is not a number.\n" + USAGE,
              file=sys.stderr)
        sys.exit(1)
    if serial is None:
        print("download.py: pyserial is not installed (python3 -m pip install pyserial)",
              file=sys.stderr)
        sys.exit(1)

    if reset_only:
        # exclusive=True -- item 143. pyserial defaults to a NON-exclusive open,
        # so a second reader (a leaked download.py from an earlier run, a stray
        # monitor) attaches happily and the two split the byte stream. The
        # symptom is 'device reports readiness to read but returned no data',
        # which is indistinguishable from a dead board or a stalled CH340 --
        # three leaked holders once cost an afternoon of hardware diagnosis.
        # With TIOCEXCL the second opener fails immediately, naming the port.
        ser = serial.Serial(port, baud, timeout=2, exclusive=True)
        ser.dtr = True
        print(f"Opened {ser.port} at {ser.baudrate} baud")
        send_reset(ser, baud)
        print("Reset sent (BREAK + 'R')")
        ser.close()
        return

    words = parse_jop_file(jop_file)
    if not words:
        print("Error: no data parsed from .jop file", file=sys.stderr)
        sys.exit(1)

    expected_len = words[0]
    if expected_len != len(words):
        print(
            f"Warning: header says {expected_len} words, parsed {len(words)}",
            file=sys.stderr,
        )

    bc_words = words[1] - 1 if len(words) > 1 else 0
    total_bytes = len(words) * 4
    print(f"Parsed {jop_file}: {len(words)} words ({total_bytes // 1024} KB)")
    print(f"  * {bc_words} words of Java bytecode ({bc_words * 4 // 1024} KB)")
    print(f"  * {len(words)} words external RAM ({total_bytes // 1024} KB)")

    data, checksum = pack_words(words)

    # exclusive=True -- see the note above (item 143).
    ser = serial.Serial(port, baud, timeout=2, exclusive=True)
    ser.dtr = True   # required for RP2040 DirtyJTAG CDC bridge (cdc_uart.c stops on DTR=0)
    ser.reset_input_buffer()
    ser.reset_output_buffer()
    print(f"Opened {ser.port} at {ser.baudrate} baud")

    if do_reset:
        # Before the ready handshake, not after: the reset restarts the boot
        # loader, which is what emits the 0xAA we are about to wait for.
        send_reset(ser, baud)
        print("Reset sent (BREAK + 'R')")

    for attempt in range(1, MAX_RETRIES + 1):
        if attempt > 1:
            print(f"Retry {attempt}/{MAX_RETRIES}...")

        # Wait for FPGA ready handshake
        if not wait_for_ready(ser):
            print("Error: FPGA not responding (no ready signal)",
                  file=sys.stderr)
            ser.close()
            sys.exit(1)

        t0 = time.monotonic()
        print(f"Streaming {total_bytes} bytes...")
        stream_download(ser, data, len(words))
        elapsed = time.monotonic() - t0
        rate = total_bytes / elapsed / 1024
        print(f"Sent in {elapsed:.1f}s ({rate:.0f} KB/s). Verifying checksum...")

        if verify_checksum(ser, checksum):
            print(f"Download OK (checksum 0x{checksum:08x})")
            break
        else:
            if attempt == MAX_RETRIES:
                print(f"Download failed after {MAX_RETRIES} attempts", file=sys.stderr)
                ser.close()
                sys.exit(1)
    else:
        ser.close()
        sys.exit(1)

    if echo_mode:
        ser.timeout = 0.1  # short timeout so partial reads flush promptly
        print("Monitoring UART output (Ctrl+C to exit)...")
        try:
            while True:
                data = ser.read(1)  # block for first byte (up to timeout)
                if data:
                    data += ser.read(ser.in_waiting)  # grab any remaining
                    sys.stdout.buffer.write(data)
                    sys.stdout.flush()
        except KeyboardInterrupt:
            print("\nDone.")
    ser.close()


if __name__ == "__main__":
    main()
