// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.config

/**
 * The line rate of a console UART -- ONE answer, for the RTL, the build
 * summary the hosts read and hw_verify (status item 210). It was a `2000000`
 * fallback written four times.
 */
object ConsoleRate {
  /** The rate a console runs at when its preset names none. */
  val Default = 2000000

  /** The rate a preset's UART device runs at. */
  def of(d: DeviceInstance): Int =
    d.params.get("baudRate").map(_.asInstanceOf[Int]).getOrElse(default(d.devicePart))

  /** CH340-class bridges -- the Wukong's CH340N, the A-E115FB's CH340 --
    * garble at 2 Mbaud. Measured 2026-12-19 (UartStream, 1.56 MB at full line
    * rate, the same UART RTL on every board): CH340N 17,543 errors per million
    * at 2 Mbaud -- bytes changed and moved, text readable while numbers were
    * wrong -- and 72 at 1 Mbaud, whole chunks lost under saturation, none
    * garbled; the A-E115FB's CH340 1,172 at 2 Mbaud; the EP4CGX150's CP2102N
    * 0 at 2 Mbaud. ConsoleRateTest holds every preset to this. */
  val Ch340Max = 1000000

  def isCh340(part: Option[String]): Boolean = part.exists(_.startsWith("CH340"))

  /** The rate for a console bridge part when the preset names none. */
  def default(part: Option[String]): Int = if (isCh340(part)) Ch340Max else Default
}
