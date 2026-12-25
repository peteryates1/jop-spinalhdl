#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
"""Extract the pin facts that hw.LitexBoardsTest compares from a checkout of
litex-boards (https://github.com/litex-hub/litex-boards, BSD-2-Clause), into
hardware/src/test/resources/hw/litex-boards-pins.tsv (status item 216).

Usage, from outside the checkout:

    python3 -I hardware/scripts/litex_boards_pins.py LITEX_BOARDS OUT.tsv

THE CHECKOUT IS DATA. Its Python files are read as text and parsed with the
ast module, never imported or run; its commit is read from .git as text, with
no git command run inside it. `-I` keeps the current directory and the
environment off the module path, so nothing there can stand in for a module
this script imports.

ONLY THE BOARDS THIS REPOSITORY HAS, AND ONLY THE FACTS THE TEST COMPARES.
BOARDS below names, for each board, where its pins are and what is left out
and why. Every other pin, connector pin and clock frequency found there goes
into the fixture, and the test fails on any fixture fact it does not compare.
The script stops if a named list, resource or connector is missing, if a
left-out entry matches nothing, or if a pin is neither an FPGA ball nor a
connector pin: a board that changed upstream is then seen, not skipped.
"""
import ast
import os
import re
import sys

# A package ball (B14, AF24) or a connector pin (J3:26, dimm:41).
BALL = re.compile(r"^[A-Z]{1,2}[0-9]{1,2}$")
CONNECTOR_PIN = re.compile(r"^[A-Za-z][A-Za-z0-9_]*:[0-9]+$")

# The sbt project reads the fixture from its test resources.
FIXTURE = "hardware/src/test/resources/hw/litex-boards-pins.tsv"

NO_FLASH = "ours describes no configuration flash on this board"
MIG = "the MIG owns the DDR3 pins; ours lists none"
DB_COL_CRS = "ours maps no COL or CRS on the DB_FPGA"
DB_SPI_SD = "the same four pins as sdcard, named for SPI mode"
DB_JP1 = "JP1, a 16-pin header; ours describes no device on it"

BOARDS = [
    dict(
        board="qmtech_ep4cgx150",
        file="platforms/qmtech_ep4cgx150.py",
        io=["_io", "Platform.core_resources"],
        connectors=["_connectors"],
        drop={
            "pin serial:0": "LiteX's console for the bare core board, an adapter on header "
                            "pins J3:7/8, used only without a daughterboard",
        }),
    dict(
        board="qmtech_artix7_fgg676",
        file="platforms/qmtech_artix7_fgg676.py",
        io=["_io", "Platform.__init__/io+="],
        # Platform.__init__ names the two core LEDs `core_leds_name`: user_led,
        # or onboard_led when a daughterboard is fitted.
        names={"core_leds_name": "user_led"},
        connectors=["_connectors"],
        drop={
            "pin prog_b:0": "the FPGA's PROGRAM_B; ours describes no configuration pins",
            "pin gpio_serial:0": "LiteX's console for the bare core board, an adapter on "
                                 "header pins J2:7/8",
            "pin spiflash4x:0": NO_FLASH,
            "pin ddram:0": MIG,
        }),
    dict(
        board="qmtech_daughterboard",
        file="extensions/qmtech.py",
        io=["QMTechDaughterboard.define_io/return"],
        connectors=["_QMTechDaughterboardBase.define_connectors/return"],
        drop={
            "pin user_btn": "Board.scala declares no V4 buttons (docs corrected from the "
                            "schematic in commit 4d9d5859)",
            "pin eth:0:col": DB_COL_CRS,
            "pin eth:0:crs": DB_COL_CRS,
            "pin spisdcard:0": DB_SPI_SD,
            "connector J1": DB_JP1,
        }),
    dict(
        board="qmtech_rp2040_daughterboard",
        file="extensions/qmtech.py",
        io=["QMTechRP2040Daughterboard.define_io/return"],
        connectors=["_QMTechDaughterboardBase.define_connectors/return"],
        drop={
            "pin eth:0:col": DB_COL_CRS,
            "pin eth:0:crs": DB_COL_CRS,
            "pin spisdcard:0": DB_SPI_SD,
            "connector J1": DB_JP1,
            **{f"pin rp2040:0:{g}": "ours declares only the RP2040's two UARTs, "
                                    "GPIO0/1 and GPIO4/5"
               for g in ["gpio2", "gpio3"] + [f"gpio{n}" for n in range(6, 16)]
               + [f"gpio{n}" for n in range(20, 24)]
               + ["gpio26_adc0", "gpio27_adc1", "gpio28_adc2", "gpio29_adc3"]},
        }),
    dict(
        board="qmtech_wukong",
        file="platforms/qmtech_wukong.py",
        # Ours is revision 3: the common list and that revision's.
        io=["_io_common", "_io_v3"],
        connectors=["_connectors"],
        drop={
            "pin spiflash:0": NO_FLASH,
            "pin spiflash4x:0": NO_FLASH,
            "pin ddram:0": MIG,
            "pin eth_clocks:0:tx": "the PHY's TX_CLK; ours does not map it on the Wukong",
            "connector j10": "a PMOD header ours does not describe",
            "connector j12": "a header ours does not describe",
            "connector jp2": "a header ours does not describe",
            "connector jp3": "a header ours does not describe",
            **{f"connector j11:{i}": "J11 pins 7-10; ours maps pins 1-4, where the "
                                     "Pico console rig mates"
               for i in range(4, 8)},
        }),
    dict(
        board="colorlight_i5",
        file="platforms/colorlight_i5.py",
        # The i5, revision 7.0; _io_v7_2 is the i9.
        io=["_io_v7_0"],
        connectors=["_connectors_v7_0"],
        drop={
            "pin cpu_reset_n:0": "the ext board's reset button; ours declares no reset "
                                 "on Colorlight's ext board",
            "pin spiflash:0": NO_FLASH,
            "pin gpdi:0": "the ext board's HDMI; ours does not describe it",
            **{f"connector pmod{c}": "an ext-board PMOD header; ours describes the "
                                     "module's SODIMM edge, and nothing maps the "
                                     "headers to SODIMM pins"
               for c in "cdefghijkl"},
            "clock eth_clocks:0:rx": "a PHY's receive clock; ours records no frequency for it",
            "clock eth_clocks:1:rx": "a PHY's receive clock; ours records no frequency for it",
        }),
    dict(
        board="colorlight_i9plus",
        file="platforms/colorlight_i9plus.py",
        io=["_io"],
        connectors=["_connectors"],
        drop={
            "pin user_led:0": "the module's LED D2; ours does not declare it (polarity "
                              "unverified)",
            "pin serial_rgb_led_dout:0": "on the CH347 ext board, which ours does not describe",
            "pin serial:0": "the CH347 ext board's console; its balls are compared as "
                            "SODIMM pins 41 and 51",
            "pin spiflash:0": NO_FLASH,
            "pin sdram:0:a[11]": "routed to an A11 the M12L64322A does not have (A0-A10)",
        }),
    dict(
        board="alchitry_au_v2",
        file="platforms/alchitry_au_v2.py",
        io=["_io"],
        connectors=[],
        drop={
            "pin i2c:0": "ours describes no I2C on the Au",
            "pin spiflash:0": NO_FLASH,
            "pin spiflash4x:0": NO_FLASH,
            "pin ddram:0": MIG,
        }),
    dict(
        board="trenz_max1000",
        file="platforms/trenz_max1000.py",
        io=["_io"],
        connectors=[],
        drop={
            "pin user_btn": "ours declares no buttons on the MAX1000",
            "pin spiflash:0": NO_FLASH,
            "pin spiflash4x:0": NO_FLASH,
            "pin bbio:0": "every user I/O again, LEDs included: LiteX's catch-all",
        }),
    dict(
        board="sitlinv_a_e115fb",
        file="platforms/sitlinv_a_e115fb.py",
        io=["_io"],
        connectors=[],
        drop={
            "pin serial:0": "GPIOs near the bank-voltage jumpers, for an adapter; ours "
                            "describes the on-board CH340 (H5/N1), which LiteX does not",
            "pin user_btn_n": "ours declares no user buttons on the A-E115FB",
        }),
]


def fail(msg):
    sys.exit(f"litex_boards_pins: {msg}")


def text(node, what):
    if isinstance(node, ast.Constant) and isinstance(node.value, str):
        return node.value
    fail(f"{what}: expected a string, found {ast.unparse(node)}")


def pin_list(args, what):
    """Pins("A B", "C") and connector strings: whitespace-separated, joined."""
    return " ".join(text(a, what) for a in args).split()


def call_name(node):
    return node.func.id if isinstance(node, ast.Call) and isinstance(node.func, ast.Name) else None


def class_def(tree, name):
    for n in tree.body:
        if isinstance(n, ast.ClassDef) and n.name == name:
            return n
    fail(f"no class {name}")


def method(cls, name):
    for n in cls.body:
        if isinstance(n, ast.FunctionDef) and n.name == name:
            return n
    fail(f"no method {cls.name}.{name}")


def assigned(body, name, where):
    for n in body:
        if isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == name for t in n.targets):
            return n.value
    fail(f"no assignment to {name} in {where}")


def find_list(tree, spec):
    """The list literal a spec names: `_io` (module level), `Class.attr`
    (class body), `Class.method/return` or `Class.method/io+=`."""
    loc, _, mode = spec.partition("/")
    if "." not in loc:
        node = assigned(tree.body, loc, "the module")
    else:
        cls_name, member = loc.split(".")
        cls = class_def(tree, cls_name)
        if not mode:
            node = assigned(cls.body, member, cls_name)
        else:
            fn = method(cls, member)
            found = [n for n in ast.walk(fn)
                     if (mode == "return" and isinstance(n, ast.Return) and isinstance(n.value, ast.List))
                     or (mode == "io+=" and isinstance(n, ast.AugAssign) and isinstance(n.target, ast.Name)
                         and n.target.id == "io" and isinstance(n.value, ast.List))]
            if len(found) != 1:
                fail(f"{spec}: expected one list, found {len(found)}")
            node = found[0].value
    if not isinstance(node, ast.List):
        fail(f"{spec}: not a list literal")
    return node


def resource_facts(t, names, what):
    """One IO resource, (name, number, Pins(...) | Subsignal(name, Pins(...)), ...),
    as (key, pin) pairs: name:n, name:n[k], name:n:sub or name:n:sub[k]."""
    if not isinstance(t, ast.Tuple) or len(t.elts) < 3:
        fail(f"{what}: not an IO resource: {ast.unparse(t)}")
    head = t.elts[0]
    if isinstance(head, ast.Name):
        if head.id not in names:
            fail(f"{what}: resource named by variable {head.id}, which BOARDS does not resolve")
        name = names[head.id]
    else:
        name = text(head, what)
    num = t.elts[1]
    if not (isinstance(num, ast.Constant) and isinstance(num.value, int)):
        fail(f"{what}: resource {name} has no number")
    base = f"{name}:{num.value}"

    def keyed(prefix, pins):
        return [(prefix, pins[0])] if len(pins) == 1 else [(f"{prefix}[{k}]", p) for k, p in enumerate(pins)]

    out = []
    for item in t.elts[2:]:
        kind = call_name(item)
        if kind == "Pins":
            out += keyed(base, pin_list(item.args, base))
        elif kind == "Subsignal":
            sub = text(item.args[0], base)
            pins = [p for a in item.args[1:] if call_name(a) == "Pins" for p in pin_list(a.args, f"{base}:{sub}")]
            if not pins:
                fail(f"{base}:{sub} has no Pins")
            out += keyed(f"{base}:{sub}", pins)
        elif kind is None and not isinstance(item, ast.Name):
            # A Name is an IOStandard held in a variable (the extensions' io_standard).
            fail(f"{base}: unexpected {ast.unparse(item)}")
    if not out:
        fail(f"{base} has no pins")
    return out


def connector_facts(t, what):
    """(name, {pin: ball}) or (name, "ball ball ..."), as (name:pin, ball) pairs."""
    if not isinstance(t, ast.Tuple) or len(t.elts) < 2:
        fail(f"{what}: not a connector: {ast.unparse(t)}")
    name = text(t.elts[0], what)
    if isinstance(t.elts[1], ast.Dict):
        d = t.elts[1]
        return [(f"{name}:{k.value}", text(v, name)) for k, v in zip(d.keys, d.values)]
    return [(f"{name}:{i}", p) for i, p in enumerate(pin_list(t.elts[1:], name))]


def class_constant(cls, attr):
    for n in cls.body:
        if isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == attr for t in n.targets):
            return n.value
    fail(f"no class attribute {cls.name}.{attr}")


def number(node, cls):
    """A period: numeric constants, + - * /, and the class's own constants."""
    if isinstance(node, ast.Constant) and isinstance(node.value, (int, float)):
        return float(node.value)
    if (isinstance(node, ast.Attribute) and isinstance(node.value, ast.Name)
            and node.value.id == "self"):
        return number(class_constant(cls, node.attr), cls)
    if isinstance(node, ast.BinOp):
        a, b = number(node.left, cls), number(node.right, cls)
        if isinstance(node.op, ast.Add):
            return a + b
        if isinstance(node.op, ast.Sub):
            return a - b
        if isinstance(node.op, ast.Mult):
            return a * b
        if isinstance(node.op, ast.Div):
            return a / b
    fail(f"cannot evaluate {ast.unparse(node)}")


def clock_facts(tree):
    """Each add_period_constraint(lookup_request(name[, n]), period) in
    Platform.do_finalize, as (key, frequency in Hz)."""
    cls = class_def(tree, "Platform")
    out = []
    for n in ast.walk(method(cls, "do_finalize")):
        if isinstance(n, ast.Call) and isinstance(n.func, ast.Attribute) and n.func.attr == "add_period_constraint":
            req = n.args[0]
            if not (isinstance(req, ast.Call) and isinstance(req.func, ast.Attribute)
                    and req.func.attr == "lookup_request"):
                fail(f"period constraint on {ast.unparse(req)}")
            name_node = req.args[0]
            if isinstance(name_node, ast.Attribute):
                name_node = class_constant(cls, name_node.attr)
            name = text(name_node, "lookup_request")
            idx = req.args[1].value if len(req.args) > 1 else 0
            res, _, sub = name.partition(":")
            key = f"{res}:{idx}" + (f":{sub}" if sub else "")
            out.append((key, round(1e9 / number(n.args[1], cls))))
    return out


def covers(drop_key, kind_key):
    return kind_key == drop_key or kind_key.startswith(drop_key + ":") or kind_key.startswith(drop_key + "[")


def board_facts(src, tree):
    """The kept facts as (kind, key, value) rows, and how many connector
    entries were left out by rule rather than by name."""
    facts = []
    for spec in src["io"]:
        for t in find_list(tree, spec).elts:
            facts += [("pin", k, v) for k, v in resource_facts(t, src.get("names", {}), f"{src['file']} {spec}")]
    for spec in src["connectors"]:
        for t in find_list(tree, spec).elts:
            facts += [("connector", k, v) for k, v in connector_facts(t, f"{src['file']} {spec}")]
    if any(isinstance(n, ast.ClassDef) and n.name == "Platform" for n in tree.body):
        facts += [("clock", k, str(v)) for k, v in clock_facts(tree)]

    seen = set()
    for kind, key, _ in facts:
        if (kind, key) in seen:
            fail(f"{src['board']}: {kind} {key} twice")
        seen.add((kind, key))

    unused = [d for d in src["drop"] if not any(covers(d, f"{k} {key}") for k, key, _ in facts)]
    if unused:
        fail(f"{src['board']}: left-out entries that match nothing: {unused}")
    kept = [f for f in facts if not any(covers(d, f"{f[0]} {f[1]}") for d in src["drop"])]

    # A connector entry that is not an FPGA pin -- GND, 5V, NC, an Ethernet
    # pair's net, LiteX's "-" placeholder -- is not a pin fact.
    out, rule_dropped = [], 0
    for kind, key, value in kept:
        if kind == "connector" and not (BALL.match(value) or CONNECTOR_PIN.match(value)):
            rule_dropped += 1
            continue
        if kind == "pin" and not (BALL.match(value) or CONNECTOR_PIN.match(value)):
            fail(f"{src['board']}: pin {key} is {value!r}, neither a ball nor a connector pin")
        out.append((kind, key, value))
    return out, rule_dropped


def head_commit(checkout):
    git = os.path.join(checkout, ".git")
    if not os.path.isdir(git):
        fail(f"{git} is not a directory: use a plain clone, not a worktree")
    head = open(os.path.join(git, "HEAD")).read().strip()
    if not head.startswith("ref: "):
        commit = head
    else:
        ref = head[5:]
        if not re.fullmatch(r"refs/[A-Za-z0-9._/-]+", ref) or ".." in ref:
            fail(f"unexpected HEAD in {git}: {head!r}")
        loose = os.path.join(git, ref)
        if os.path.isfile(loose):
            commit = open(loose).read().strip()
        else:
            packed = os.path.join(git, "packed-refs")
            lines = open(packed).read().splitlines() if os.path.isfile(packed) else []
            hits = [ln.split()[0] for ln in lines if ln.endswith(" " + ref)]
            commit = hits[0] if hits else ""
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        fail(f"cannot read the checkout's commit from {git}")
    return commit


def notice_lines(path):
    """A file's own notice: the header lines between "This file is part of
    LiteX-Boards." and its SPDX line (copyright holders, and credit such as
    "Modified from ... by ...")."""
    with open(path, encoding="utf-8") as f:
        header = [ln.strip() for ln in f]
    try:
        start = next(i for i, ln in enumerate(header) if "This file is part of LiteX-Boards." in ln)
        end = next(i for i, ln in enumerate(header) if i > start and "SPDX-License-Identifier" in ln)
    except StopIteration:
        fail(f"{path}: no LiteX-Boards notice header")
    notice = [ln.lstrip("#").strip() for ln in header[start + 1:end]]
    if not notice or any(not ln.startswith("#") for ln in header[start + 1:end]):
        fail(f"{path}: unexpected notice header")
    return [ln for ln in notice if ln]


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    checkout, out_path = sys.argv[1], sys.argv[2]
    pkg = os.path.join(checkout, "litex_boards")
    commit = head_commit(checkout)
    licence = open(os.path.join(checkout, "LICENSE"), encoding="utf-8").read().strip()
    if not licence.startswith("BSD 2-Clause License"):
        fail("LICENSE is no longer BSD 2-Clause: stop and settle the licence first")

    rows, notes, files = [], [], []
    for src in BOARDS:
        path = os.path.join(pkg, src["file"])
        with open(path, encoding="utf-8") as f:
            tree = ast.parse(f.read(), filename=path)
        facts, rule_dropped = board_facts(src, tree)
        rows += [(src["board"], kind, key, value) for kind, key, value in facts]
        notes.append((src, len(facts), rule_dropped))
        if src["file"] not in files:
            files.append(src["file"])

    lines = [
        "# SPDX-License-Identifier: BSD-2-Clause",
        "#",
        "# Pin facts from litex-boards, for hw.LitexBoardsTest (status item 216): the",
        "# boards this repository has, and from each only the facts that test compares.",
        "# GENERATED -- regenerate, never edit:",
        "#",
        "#   python3 -I hardware/scripts/litex_boards_pins.py <litex-boards checkout> \\",
        f"#     {FIXTURE}",
        "#",
        "# Source: https://github.com/litex-hub/litex-boards",
        f"# Commit: {commit}",
        "#",
        "# Boards (file under litex_boards/): facts kept; entries left out by name (each",
        "# a resource, subsignal, bit, connector, connector pin or clock) and by rule:",
    ]
    for src, kept, rule_dropped in notes:
        n = len(src["drop"])
        rule = f"; {rule_dropped} connector entries that are not FPGA pins" if rule_dropped else ""
        lines.append(f"#   {src['board']} ({src['file']}): {kept} facts kept; "
                     f"{n} {'entry' if n == 1 else 'entries'} left out by name{rule}")
    lines += [
        "# The script names each entry left out by name, and why.",
        "#",
        "# Columns: board, kind, key, value. kind `pin`: an IO resource as LiteX names",
        "# it -- name:number, then :subsignal, then [bit] for a bus -- and its FPGA ball",
        "# or connector pin. kind `connector`: connector:pin (or :index, for a",
        "# connector LiteX writes as a list) and its ball. kind `clock`: the resource's",
        "# period constraint, as a frequency in Hz.",
        "#",
        "# LICENCE. litex-boards is BSD-2-Clause, and so is this file, extracted from it",
        "# (THIRD-PARTY.md; the licence text is LICENSES/BSD-2-Clause.txt). The notices",
        "# of the files these facts come from:",
    ]
    for f in files:
        for c in notice_lines(os.path.join(pkg, f)):
            lines.append(f"#   litex_boards/{f}: {c}")
    lines += ["#", "# and the project's LICENSE, retained as its condition 1 requires:", "#"]
    lines += [("# " + ln).rstrip() for ln in licence.splitlines()]
    lines += ["#", "board\tkind\tkey\tvalue"]
    lines += ["\t".join(r) for r in rows]

    with open(out_path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    print(f"{out_path}: {len(rows)} facts from {len(BOARDS)} boards, litex-boards {commit[:8]}")


if __name__ == "__main__":
    main()
