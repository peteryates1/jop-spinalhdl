// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

/**
 * A parameter a device type takes (status item 220, step 3.1): its name, the
 * values it accepts, its default, and what it means. A type lists its own
 * (`DeviceType.parameters`), and a DeviceInstance that gives one a value it
 * does not accept, or names one the type does not take, is refused when it is
 * made. The read sites take each value and its default from here.
 *
 * Until then a device's parameters were an untyped map read at some 30 sites,
 * each with its own default: a misspelt name was ignored, and two defaults
 * disagreed (a GMII PHY with no width got 8-bit ports and a 4-bit MAC).
 */
sealed trait DeviceParam {
  def name: String
  def doc: String
  /** Why `value` is refused, or None. */
  def refusal(value: Any): Option[String]
}

object DeviceParam {

  /** On or off: off unless given. */
  case class Flag(name: String, doc: String) extends DeviceParam {
    def refusal(value: Any): Option[String] = value match {
      case _: Boolean => None
      case other      => Some(s"'$name' takes true or false, not ${show(other)}")
    }
  }

  /** A whole number from `values`. When not given it is `default`; with no
    * default, the reader supplies one from its context (a UART's baud rate
    * is the console's). */
  case class Number(name: String, values: Values, default: Option[Int], doc: String) extends DeviceParam {
    default.foreach(d => require(values.contains(d), s"'$name': its default $d is not ${values.describe}"))
    def refusal(value: Any): Option[String] = value match {
      case v: Int if values.contains(v) => None
      case v: Int => Some(s"'$name' takes ${values.describe}, not $v")
      case other  => Some(s"'$name' takes ${values.describe}, not ${show(other)}")
    }
  }

  /** The values a Number accepts. */
  sealed trait Values {
    def contains(v: Int): Boolean
    def describe: String
  }

  /** `min` to `max`, both included. */
  case class Between(min: Int, max: Int) extends Values {
    require(min <= max, s"Between($min, $max) is empty")
    def contains(v: Int): Boolean = v >= min && v <= max
    def describe: String =
      if (max == Int.MaxValue) (if (min == 1) "a positive number" else s"at least $min")
      else s"$min to $max"
  }

  /** One of `choices`. */
  case class OneOf(choices: Seq[Int]) extends Values {
    require(choices.nonEmpty, "OneOf has no choices")
    def contains(v: Int): Boolean = choices.contains(v)
    def describe: String =
      if (choices.size == 1) s"${choices.head}" else s"${choices.init.mkString(", ")} or ${choices.last}"
  }

  /** A power of two, `min` to `max`. */
  case class PowerOfTwo(min: Int, max: Int) extends Values {
    require(min > 0 && min <= max, s"PowerOfTwo($min, $max) is empty")
    def contains(v: Int): Boolean = v >= min && v <= max && Integer.bitCount(v) == 1
    def describe: String =
      if (max >= (1 << 30)) s"a power of two, at least $min" else s"a power of two from $min to $max"
  }

  private def show(v: Any): String = v match {
    case s: String => s"\"$s\""
    case null      => "null"
    case other     => s"$other (${other.getClass.getSimpleName})"
  }
}
