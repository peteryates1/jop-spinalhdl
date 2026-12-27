// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.sim

/**
 * What a simulation's UART output must say for the sim to pass: Left is a
 * failure and why, Right a pass. A sim that prints what it saw and exits 0
 * cannot fail, and item 176 found six of them; these are the verdicts they
 * share now. SimVerdictTest holds them to hw_verify.py's own cases.
 */
object SimVerdict {

  /** HelloWorld's verdict. */
  def helloWorld(out: String): Either[String, String] =
    if (out.contains("Hello World")) Right("Hello World")
    else Left("no 'Hello World' on the UART")

  /** DoAll's verdict -- and DeepAll's, which announces itself the same way --
    * by the rule `fpga/scripts/hw_verify.py` (`judge`,
    * `judge_count`) applies on a board, so a sim and a board pass the same
    * output: DoAll announces `DoAll: N tests` and has no summary line, so it
    * needs N `ok` lines, no `fail`/`failed`/`failure` as a word (a test NAMED
    * for an exception is not one), and no uncaught exception. The count comes
    * from DoAll, never from the sim: JopDcuCacheSim stopped at a 59 written
    * into it, nine tests short of the suite (item 177). */
  def doAll(out: String): Either[String, String] = {
    val oks = """(?m)\bok\s*$""".r.findAllIn(out).size
    val fails = """(?i)(?<![A-Za-z])fail(?:ed|ure|s)?(?![A-Za-z])""".r.findAllIn(out).size
    val crashed = "Uncaught exception".r.findAllIn(out).size
    announced(out) match {
      case None => Left("the suite never announced its test count")
      case Some(n) if oks < n || fails > 0 || crashed > 0 =>
        Left(s"$oks ok of $n tests, $fails fail, $crashed uncaught")
      case Some(n) => Right(s"$oks ok of $n tests")
    }
  }

  /** A suite whose overflow is UNCAUGHT and must END the program (SpOvWrap
    * catches nothing): it announces itself, prints no failure, the report is
    * exactly a StackOverflowError -- not another exception, not silence, not
    * the suite running on past the overflow (item 197) -- and the report
    * FINISHES: "JVM exit!" follows it. On 2026-12-07 the report hung after
    * "saved sp=", run into the microcode scratch from an overflowed stack,
    * and this still said PASS (item 198). */
  def fatalStackOverflow(out: String): Either[String, String] = {
    val fails = """(?i)(?<![A-Za-z])fail(?:ed|ure|s)?(?![A-Za-z])""".r.findAllIn(out).size
    if (announced(out).isEmpty) Left("the suite never announced its test count")
    else if (fails > 0) Left(s"$fails fail -- the program ran on past the overflow")
    else if (!out.contains("Uncaught exception: java.lang.StackOverflowError"))
      Left("no StackOverflowError reported")
    else if (!out.substring(out.indexOf("Uncaught exception: java.lang.StackOverflowError")).contains("JVM exit!"))
      Left("StackOverflowError reported, but the report never finished (no JVM exit!)")
    else Right("StackOverflowError reported, program ended")
  }

  /** The test count a suite announces before it starts, once it has: a line
    * `<Name>: N tests`, hw_verify.py's ANNOUNCE_RE exactly, so DoAll and
    * DeepAll both count. */
  def announced(out: String): Option[Int] =
    """(?m)^\s*\w+: (\d+) tests\s*$""".r.findFirstMatchIn(out).map(_.group(1).toInt)
}
