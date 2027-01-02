#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 Peter Yates
# DISCIPLINE: docs/testing-discipline.md — "assert on content, never an exit status".
# PROVED RED 2026-09-11:
#   test_truncated_tail_is_not_a_leak   — red with the `(?=\s*\n)` anchor removed
#                                         from judge_soak (the state before
#                                         39611af): "free floor fell 5311223".
#   test_monotone_series_is_not_called_a_sawtooth
#                                       — red against judge_soak as it stood:
#                                         the verdict read "sawtooth band 1000"
#                                         for a series that never once rose.
# PROVED RED 2026-10-12:
#   test_a_spliced_forward_jump_does_not_end_the_soak, test_a_round_no_32_bit_
#   counter_can_print_is_dropped -- red against judge_soak's "rounds must
#   advance" alone: the merged record became the round reached and every later
#   record was dropped as a replay.
#   test_a_merged_free_value_does_not_end_the_soak -- red with only the round
#   rules: the grown free value became the cliff reference.
# PROVED RED 2026-10-13:
#   test_a_run_missing_two_tests_is_not_a_pass, test_an_explicit_count_cannot_
#   lower_the_announced_one, test_no_count_at_all_is_not_a_pass and
#   test_doall_announces_its_count_in_the_format_judged -- red against the
#   verdict as it stood (ok >= --expect-ok, default 66), which was first moved
#   unchanged out of main() into judge_count so the tests could reach it.
# PROVED RED 2026-11-10:
#   test_an_image_that_links_the_network_stack_is_checked_against_it -- red
#   before linked_library_dirs existed (AttributeError), when the stale check
#   read only the app's and the runtime's sources.
# PROVED RED 2026-12-09:
#   test_a_timed_out_download_leaves_nothing_running -- red against run_app as
#   it stood (subprocess.run with a timeout, which kills only the process it
#   started): "the downloader's helper (pid 326564) outlived the run".
# PROVED RED 2026-12-27:
#   test_a_missing_or_old_image_is_told_how_to_be_built -- red before build_hint
#   existed (AttributeError), when main() wrote two hints, each wrong in its way.
# If you change these, re-prove them.
# ---------------------------------------------------------------------------
# hw_verify decides whether a hardware run counts as a pass, and until now
# NOTHING tested it. Two defects it shipped were both in the judging, not the
# driving: a truncated last line read as a real datum (39611af), and a verdict
# line that describes every series as a "sawtooth band" including the five
# boards whose free memory never rises at all (item 64).
#
# Run: python3 fpga/scripts/test_hw_verify.py
# ---------------------------------------------------------------------------
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import hw_verify  # noqa: E402


def soak_log(samples):
    return "".join(f"R{r} f={f}\n" for r, f in samples)


def test_truncated_tail_is_not_a_leak():
    """A run cut off mid-line ends on a VALID-LOOKING partial record.

    `R356153 f=5` is what `R356153 f=5311228` looks like when the read stops.
    A parser that accepts it takes 5 as the low-water mark and reports a
    multi-megabyte leak on a board whose free memory never moved. It fails in
    exactly one direction -- a truncated number is always smaller -- so this is
    false leaks, never missed ones.
    """
    flat = [(r, 5311228) for r in range(0, 40000, 10)]
    out = soak_log(flat) + "R356153 f=5"  # no trailing newline: cut mid-line
    ok, msg = hw_verify.judge_soak(out, min_rounds=1000, drift=4096)
    assert ok, f"truncated tail read as a leak: {msg}"
    assert "5311228" in msg, msg


def test_real_floor_drop_is_still_caught():
    """The companion: the guard above must not have disarmed the check."""
    sinking = [(r, 5311228 - r // 10) for r in range(0, 40000, 10)]
    ok, msg = hw_verify.judge_soak(soak_log(sinking), min_rounds=1000, drift=100)
    assert not ok, f"a floor falling 4000 bytes was passed: {msg}"
    assert "possible leak" in msg, msg


def test_monotone_series_is_not_called_a_sawtooth():
    """Five of six boards produce a series that NEVER rises (item 64).

    Calling that a "sawtooth band" in the verdict is what let the item reason
    for a fortnight about a leak inside a band that does not exist. The verdict
    must say which shape it saw, because the shape is the finding.
    """
    staircase = [(r, 5311228 - r // 40) for r in range(0, 40000, 10)]
    ok, msg = hw_verify.judge_soak(soak_log(staircase), min_rounds=1000, drift=100000)
    assert ok, msg
    assert "sawtooth" not in msg, f"a monotone staircase described as sawtooth: {msg}"
    assert "never rose" in msg or "0 recover" in msg, msg


def test_oscillating_series_is_still_called_a_sawtooth():
    """The companion: a series that does recover must still read as one."""
    saw = [(r, 5311228 - (r % 1000)) for r in range(0, 40000, 10)]
    ok, msg = hw_verify.judge_soak(soak_log(saw), min_rounds=1000, drift=100000)
    assert ok, msg
    assert "sawtooth" in msg, f"an oscillating series not described as sawtooth: {msg}"


def test_a_stale_image_is_refused(tmp=None):
    """An app image older than its source must not be run.

    THIS COST A WRONG CONCLUSION on 2026-09-14. A test vehicle was added to
    SmpGcTest to provoke item 158, hw_verify was run, and the result said the
    vehicle did not provoke anything. It had run a .jop built four hours before
    the source was edited: hw_verify downloads whatever image is present and
    never rebuilds. The rebuilt image reported haltLeak 5213 on the first round.

    A stale image fails in the most expensive direction -- it produces a clean,
    plausible result for code that was never executed.
    """
    import tempfile, time
    with tempfile.TemporaryDirectory() as d:
        src = os.path.join(d, "App.java")
        jop = os.path.join(d, "App.jop")
        open(jop, "w").write("image")
        time.sleep(0.01)
        open(src, "w").write("source")      # source is NEWER
        stale = hw_verify.stale_sources(jop, [d])
        assert stale, "a source newer than the image was not reported"
        assert "App.java" in stale[0], stale


def test_a_current_image_is_accepted():
    """The companion: an image newer than its sources must run."""
    import tempfile, time
    with tempfile.TemporaryDirectory() as d:
        src = os.path.join(d, "App.java")
        jop = os.path.join(d, "App.jop")
        open(src, "w").write("source")
        time.sleep(0.01)
        open(jop, "w").write("image")       # image is NEWER
        assert hw_verify.stale_sources(jop, [d]) == [], "a current image was called stale"


def test_an_image_that_links_the_network_stack_is_checked_against_it():
    """NetTest is built with EXTRA_SRC=../../net/src, and the stale check looked
    only at the app's and the runtime's sources: on 2026-11-10 the stack was
    being changed under a NetTest that hw_verify would have run unrebuilt,
    the old stack, with a clean verdict. The image's link map names every
    class it holds, so it says which library trees the image came from."""
    import tempfile
    net = os.path.join(hw_verify.ROOT, "java", "net", "src")
    fat = os.path.join(hw_verify.ROOT, "java", "fat32", "src")
    with tempfile.TemporaryDirectory() as d:
        jop = os.path.join(d, "NetTest.jop")
        open(jop, "w").write("image")
        open(jop + ".link.txt", "w").write(
            "static java.lang.Float.MAX_VALUEF 4\n"
            "static com.jopdesign.net.NetConfig.macHiI 21\n")
        assert hw_verify.linked_library_dirs(jop) == [net], hw_verify.linked_library_dirs(jop)
        open(jop + ".link.txt", "w").write("static com.jopdesign.fat32.FsInfo.xI 3\n")
        assert hw_verify.linked_library_dirs(jop) == [fat], hw_verify.linked_library_dirs(jop)
        # An image linking neither (DoAll) is not held to them
        open(jop + ".link.txt", "w").write("static java.lang.Float.MAX_VALUEF 4\n")
        assert hw_verify.linked_library_dirs(jop) == []
        # No map to read: every library tree, a rebuild being cheaper than
        # a run of code that is not in the image
        os.remove(jop + ".link.txt")
        assert hw_verify.linked_library_dirs(jop) == [net, fat]


def test_a_stale_bitstream_is_refused():
    """A bitstream older than the RTL it was built from must not be programmed.

    THIS COST AN AFTERNOON on 2026-09-14. The CYC5000 appeared to hang at its
    first GC: IO_GC_HALTED read 0 where an identical board read 1, with
    byte-identical RTL, byte-identical constants and the same .jop. The board
    was running a .rbf from THREE DAYS EARLIER -- `make all` rebuilds the .sof
    and only `make program` regenerates the .rbf, while find_bitstream prefers
    the .rbf for openFPGALoader. So the register being polled did not exist in
    the bitstream on the chip.

    It cost so much because every artefact that was easy to check was correct.
    DoAll passed on the stale bitstream, which made it look like a software bug.
    """
    import tempfile, time
    with tempfile.TemporaryDirectory() as d:
        rtl = os.path.join(d, "rtl"); os.makedirs(rtl)
        bit = os.path.join(d, "top.rbf")
        open(bit, "w").write("bitstream")
        time.sleep(0.01)
        open(os.path.join(rtl, "Top.v"), "w").write("module")   # RTL is NEWER
        stale = hw_verify.stale_sources(bit, [rtl], exts=(".v", ".vhd"))
        assert stale, "RTL newer than the bitstream was not reported"
        assert "Top.v" in stale[0], stale


def test_a_current_bitstream_is_accepted():
    """The companion: a bitstream newer than its RTL must program."""
    import tempfile, time
    with tempfile.TemporaryDirectory() as d:
        rtl = os.path.join(d, "rtl"); os.makedirs(rtl)
        bit = os.path.join(d, "top.rbf")
        open(os.path.join(rtl, "Top.v"), "w").write("module")
        time.sleep(0.01)
        open(bit, "w").write("bitstream")                        # bitstream NEWER
        assert hw_verify.stale_sources(bit, [rtl], exts=(".v", ".vhd")) == [], \
            "a current bitstream was called stale"


def test_a_max10s_svf_is_what_openfpgaloader_is_given():
    """A MAX 10 has no .rbf (status item 84). Beside its .svf there are a .sof, which
    openFPGALoader does not read, and a .pof, which would go into the chip's flash."""
    import tempfile
    with tempfile.TemporaryDirectory() as d:
        for n in ("design.sof", "design.pof", "design.svf"):
            open(os.path.join(d, n), "w").write("x")
        assert hw_verify.find_bitstream(d, "openfpgaloader").endswith("design.svf")
        assert hw_verify.find_bitstream(d, "quartus").endswith("design.sof")


def test_midstream_corruption_is_not_a_leak():
    """A UART capture can be corrupted in the MIDDLE, not only at the end.

    The 39611af fix anchored each record to a following newline, which drops a
    record truncated where the capture stops. It does nothing for this, seen on
    wukongFull 2026-09-14:

        R704395 f=261779028
        R704396 f=2            <- truncated, and followed by a newline
        R704395 f=261779028    <- the round number goes BACKWARDS

    A chunk of the stream was replayed, and the splice left one short record
    with a newline after it. That 2 became the low-water mark and the judge
    reported "free floor fell 261900882 bytes" on a board whose free memory had
    moved by 122 KB.

    One corrupt sample must not be able to define the floor.
    """
    # THE CORRUPT SAMPLE MUST LAND IN THE LATE HALF, which is where it was on
    # wukongFull (round 704396 of 726932, ~97% through). Put it in the early
    # half and the test passes against the UNFIXED code: judge_soak compares an
    # early floor against a late one, so a low outlier before the midpoint only
    # makes the drop negative. That is passing for the wrong reason, and the
    # first version of this test did exactly that.
    good = [(r, 261779028) for r in range(0, 40000, 10)]
    cut = int(len(good) * 0.97)
    out = soak_log(good[:cut]) + "R38800 f=2\n" + soak_log(good[cut:])
    ok, msg = hw_verify.judge_soak(out, min_rounds=1000, drift=4096)
    assert ok, f"one corrupt sample read as a leak: {msg}"


def test_replayed_chunk_is_dropped():
    """Rounds must advance; a replayed chunk is corruption, not data."""
    good = [(r, 500000) for r in range(0, 40000, 10)]
    out = soak_log(good) + soak_log(good[:500])      # stream replays its start
    ok, msg = hw_verify.judge_soak(out, min_rounds=1000, drift=4096)
    assert ok, f"a replayed chunk was read as a fault: {msg}"
    assert "39990" in msg, f"the replay should not change the round reached: {msg}"


def test_a_spliced_forward_jump_does_not_end_the_soak():
    """A lost burst can MERGE two lines into a record whose round runs AHEAD.

    The A-E115FB soak, 2026-10-12 (CH340 at 2 Mbaud, 3.37 M rounds) lost about
    37 bytes here and joined what was left:

        R53097 f=1067378748
        R53053100 f=1067378748     <- "R530" + "53100": two lines merged
        R53101 f=1067378748

    "Rounds must advance" took 53053100 as the new high-water mark, so every
    later record looked like a replay: 3,315,314 of 3,368,293 samples were
    thrown away and the verdict, "free floor fell 399872 bytes between rounds
    5307 and 102849328495", was judged on the 2 % that survived. Dropping
    data that freely can hide a leak as easily as invent one.

    A record out of order with two neighbours that agree with each other is
    the corrupt one, not everything after it.
    """
    good = [(r, 500000) for r in range(0, 40000)]
    cut = len(good) // 2
    out = soak_log(good[:cut]) + "R20053100 f=500000\n" + soak_log(good[cut:])
    ok, msg = hw_verify.judge_soak(out, min_rounds=1000, drift=4096)
    assert ok, f"a spliced record failed the soak: {msg}"
    assert msg.startswith("39999 rounds"), f"the splice should not set the round reached: {msg}"
    assert "1 corrupt record(s) dropped" in msg, f"only the spliced record should go: {msg}"


def test_a_round_no_32_bit_counter_can_print_is_dropped():
    """GcStressTest's counter is a Java int; a longer number is a merge."""
    good = [(r, 500000) for r in range(0, 40000)]
    out = soak_log(good[:30000]) + "R102849328495 f=500000\n" + soak_log(good[30000:])
    ok, msg = hw_verify.judge_soak(out, min_rounds=1000, drift=4096)
    assert ok and msg.startswith("39999 rounds"), f"an impossible round was taken as data: {msg}"


def test_a_merged_free_value_does_not_end_the_soak():
    """The same loss can merge the FREE value instead: the A-E115FB soak had
    "R137554 f=10673444956" between two records of f=1067344956. A value that
    grew passes the cliff rule (which catches truncation, i.e. shrinking) and
    becomes the reference, after which every real record is "below half" of it
    and is dropped. Under 2**31 here, so only the neighbour rule can see it."""
    good = [(r, 150000000) for r in range(0, 40000)]
    cut = len(good) // 2
    out = soak_log(good[:cut]) + "R20000 f=1500000000\n" + soak_log(good[cut + 1:])
    ok, msg = hw_verify.judge_soak(out, min_rounds=1000, drift=4096)
    assert ok and msg.startswith("39999 rounds"), f"a merged free value ended the soak: {msg}"
    assert "1 corrupt record(s) dropped" in msg, f"only the merged record should go: {msg}"


def test_a_failed_test_is_counted_as_a_failure():
    """`failed!` is what DoAll prints, and the judge could not see it.

    judge() matched `fail` as a whole word, to avoid flagging a test NAMED
    something like HwExceptionTest. But DoAll.java:149 prints " failed!", and
    `fail` followed by `ed` fails the trailing word-boundary, so the match never
    fired. Every hardware run reported fail=0 by construction.

    Found 2026-09-15 when DeepRecursion failed on the DB V5 and hw_verify said
    "ok=68 fail=0 ... PASS" while the console said "DeepRecursion failed!".
    """
    out = "Basic ok\nDeepRecursion failed!\nArray ok\nJVM exit!\n"
    ok, fails, exited, crashed = hw_verify.judge(out)
    assert fails == 1, f"a failing test was not counted: fails={fails}"
    assert ok == 2, f"ok count wrong: {ok}"


def test_a_test_named_for_an_exception_is_not_a_failure():
    """The companion, and the reason the regex was tight in the first place.

    A test NAME is not a failure. Widening the pattern must not start counting
    HwExceptionTest, or the judge swaps one blind spot for a noisy one.
    """
    out = "HwExceptionTest ok\nExcept ok\nNullPointer ok\nJVM exit!\n"
    ok, fails, exited, crashed = hw_verify.judge(out)
    assert fails == 0, f"test names counted as failures: fails={fails}"
    assert ok == 3, f"ok count wrong: {ok}"



# --------------------------------------------------------------------------
# How many `ok` lines make a pass. --expect-ok defaulted to 66, which was the
# suite's size when the default was written; DoAll grew to 68 and the default
# did not, so a run in which two tests never printed anything still passed.
# The count now comes from the app: DoAll prints "DoAll: N tests" (N =
# tc.length) before it starts, and that is the bar.
# --------------------------------------------------------------------------

def doall_log(announced, oks):
    head = f"DoAll: {announced} tests\n" if announced is not None else ""
    return head + "".join(f"T{i} ok\n" for i in range(oks)) + "JVM exit!\n"


def test_a_run_missing_two_tests_is_not_a_pass():
    """66 of 68 announced tests printed `ok`: two never ran, or their output was
    lost. Under the old default of 66 this was a pass."""
    good, _ = hw_verify.judge_count(doall_log(68, 66))
    assert not good, "66 ok lines against 68 announced tests was judged a pass"


def test_every_announced_test_passing_is_a_pass():
    good, _ = hw_verify.judge_count(doall_log(68, 68))
    assert good, "68 ok lines against 68 announced tests was not a pass"


def test_an_explicit_count_cannot_lower_the_announced_one():
    """`--expect-ok 68` is written in the README. When the suite grows to 69 the
    flag must not become the next stale 66: the announced count is a floor."""
    good, _ = hw_verify.judge_count(doall_log(69, 68), expect_ok=68)
    assert not good, "--expect-ok 68 let 68 ok lines pass against 69 announced"


def test_no_count_at_all_is_not_a_pass():
    """No announcement and no --expect-ok: nothing says how many should pass, so
    no number of `ok` lines is enough."""
    good, _ = hw_verify.judge_count(doall_log(None, 70))
    assert not good, "a run with no expected count was judged a pass"


def test_an_explicit_count_serves_an_app_that_announces_none():
    good, _ = hw_verify.judge_count(doall_log(None, 3), expect_ok=3)
    assert good, "--expect-ok 3 with 3 ok lines and no announcement was not a pass"


def test_doall_announces_its_count_in_the_format_judged():
    """The app and the judge must agree on the line, or the bar disappears: the
    first test would then read as an app that announces nothing."""
    src = open(os.path.join(hw_verify.ROOT, "java/apps/JvmTests/src/jvm/DoAll.java")).read()
    assert 'System.out.println("DoAll: " + tc.length + " tests");' in src, \
        "DoAll.java does not print its test count"
    good, _ = hw_verify.judge_count("DoAll: 2 tests\nA ok\nB ok\nJVM exit!\n")
    assert good, "an announced 2-test run with 2 ok lines was not a pass"

def test_a_timed_out_download_leaves_nothing_running():
    """Status item 143: a console run that ends on its timeout must stop
    EVERYTHING the downloader started, not just the process hw_verify started.

    The fake download.py starts a helper that outlives it unless its whole
    session is stopped, as `make download` leaves download.py when only make
    is killed. The helper's stdout is /dev/null, so a leak shows up as a
    survivor and not as a hang on the pipe."""
    import tempfile, time
    with tempfile.TemporaryDirectory() as tmp:
        pidfile = os.path.join(tmp, "helper.pid")
        with open(os.path.join(tmp, "download.py"), "w") as f:
            f.write(
                "import subprocess, sys, time\n"
                "h = subprocess.Popen([sys.executable, '-c', 'import time; time.sleep(600)'],\n"
                "                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)\n"
                f"open({pidfile!r}, 'w').write(str(h.pid))\n"
                "print('downloading', flush=True)\n"
                "time.sleep(600)\n")
        saved = hw_verify.SCRIPTS, hw_verify.resolve
        hw_verify.SCRIPTS = tmp
        hw_verify.resolve = lambda *a: "/dev/null"
        helper = None
        try:
            t0 = time.time()
            out = hw_verify.run_app({"CONSOLE_ALIAS": "fake", "BAUD": "115200"}, "fake.jop", 2)
            assert time.time() - t0 < 15, "run_app did not return near its timeout"
            assert "downloading" in out, f"the downloader's output was lost: {out!r}"
            helper = int(open(pidfile).read())
            time.sleep(0.2)
            alive = os.path.exists(f"/proc/{helper}") and \
                open(f"/proc/{helper}/stat").read().split(") ")[1][0] != "Z"
            assert not alive, f"the downloader's helper (pid {helper}) outlived the run"
        finally:
            hw_verify.SCRIPTS, hw_verify.resolve = saved
            if helper:
                try:
                    os.kill(helper, 9)
                except OSError:
                    pass



def test_a_missing_or_old_image_is_told_how_to_be_built():
    """The hint names the design that was asked for: with its switch left out, as it
    was, it builds another design's image, and with the instance inside the preset's
    quotes, as in the other hint, it builds none."""
    lines = [l.strip() for l in
             hw_verify.build_hint("JvmTests/LongStack", "ae115fbDdr2", ["stackcache=131072"], "unit-1").splitlines()]
    assert len(lines) == 3, lines
    for l in lines:
        assert 'JOP_PRESET="ae115fbDdr2 stackcache=131072" JOP_INSTANCE=unit-1' in l, l
    assert "java/apps/JvmTests " in lines[1] and lines[2].endswith("APP_NAME=LongStack"), lines
    plain = hw_verify.build_hint("JvmTests/DoAll", "wukongDdr3", [], None)
    assert 'JOP_PRESET="wukongDdr3"' in plain and "JOP_INSTANCE" not in plain, plain


if __name__ == "__main__":
    tests = [v for k, v in sorted(globals().items()) if k.startswith("test_")]
    bad = 0
    for t in tests:
        try:
            t()
            print(f"  ok   {t.__name__}")
        except AssertionError as e:
            print(f"  FAIL {t.__name__}: {e}")
            bad += 1
    print(f"  {len(tests) - bad}/{len(tests)} hw_verify judging tests passed")
    sys.exit(1 if bad else 0)
