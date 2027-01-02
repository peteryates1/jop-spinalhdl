// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

/**
 * The device types a design can name by key (status item 220, step 3.1): the
 * built-in ones, and any a component adds (`builtin + MyType`). A key taken
 * twice is refused, so a name in a configuration means one type. Step 3.2's
 * data files name their devices through it.
 *
 * It is a value, not a global table a type joins as a side effect: a design
 * says which types it can name, and two designs in one JVM cannot see each
 * other's.
 */
case class DeviceRegistry(types: Seq[DeviceType]) {
  locally {
    val twice = types.groupBy(_.key).collect { case (k, ts) if ts.size > 1 => k }.toSeq.sorted
    require(twice.isEmpty, s"device type key(s) taken twice: ${twice.mkString(", ")}")
  }

  /** The keys, in the order the types were given. */
  def keys: Seq[String] = types.map(_.key)

  def byKey(key: String): Option[DeviceType] = types.find(_.key == key)

  /** The type named `key`, or, where that has a dot in it, the Scala object of
    * that name: a component's type (step 3.8). Any other is refused, naming the
    * known ones. */
  def apply(key: String): DeviceType = byKey(key).getOrElse(
    if (key.contains('.')) DeviceRegistry.load(key)
    else throw new IllegalArgumentException(s"no device type '$key' (known: ${keys.mkString(", ")}; " +
      "a component's is named by its Scala object, as sha256.Sha256Type)"))

  /** What a preset file calls `t`: its key, or its Scala object's name. */
  def nameOf(t: DeviceType): String = if (byKey(t.key).contains(t)) t.key else t.getClass.getName.stripSuffix("$")

  /** This registry and `t`. */
  def +(t: DeviceType): DeviceRegistry = DeviceRegistry(types :+ t)
}

object DeviceRegistry {
  import DeviceType._

  private def load(name: String): DeviceType = {
    val made = try Class.forName(name + "$").getField("MODULE$").get(null) catch { case _: ReflectiveOperationException =>
      val there = Components.default.names
      throw new IllegalArgumentException(s"no device type '$name': no Scala object has that name " +
        s"(components/ has ${if (there.isEmpty) "none" else there.mkString(", ")})") }
    made match {
      case t: DeviceType => t
      case _ => throw new IllegalArgumentException(s"'$name' is not a device type")
    }
  }

  /** JOP's own device types. */
  val builtin: DeviceRegistry = DeviceRegistry(Seq(Uart, Ethernet, SdNative, SdSpi, VgaDma, VgaText, CfgFlash, Gpio, Xadc, Leds, Buttons))
}
