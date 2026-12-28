// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import org.scalatest.funsuite.AnyFunSuite
import spinal.core._

/**
 * A configuration as TOML and back (status item 220, step 3.2.2): ConfigToml
 * writes a JopConfig and reads it, by the configuration classes' own shape.
 *
 * `==` is not enough to call two configurations the same design. A Scala Map
 * of up to four entries iterates in insertion order, and JOP's port, pin and
 * I/O-address order follows the device map's. And BigDecimal(100) equals
 * BigDecimal(100.0), though generators print each as it is. So the guard
 * holds the printed forms equal too: toString shows both.
 */
class ConfigTomlTest extends AnyFunSuite {

  private def refused(toml: String): String =
    intercept[IllegalArgumentException](ConfigToml.read(toml)).getMessage

  // Each class ConfigToml describes, and an instance of it to name its fields.
  private lazy val instances: Map[Class[_], Product] = {
    val c = ConstraintSnapshots.resolve("wukongSdram")
    val pll = c.systems.head.plls.head
    Map(classOf[JopConfig] -> c, classOf[JopSystem] -> c.systems.head, classOf[JopCoreConfig] -> JopCoreConfig(),
      classOf[jop.memory.JopMemoryConfig] -> jop.memory.JopMemoryConfig(), classOf[hw.PllDefinition] -> pll,
      classOf[hw.PllOutput] -> pll.outputs.head,
      classOf[jop.debug.DebugConfig] -> jop.debug.DebugConfig())
  }

  /** The class a field of `kind` holds, as the constructor declares it. */
  private def holds(kind: ConfigToml.Kind): Class[_] = {
    import ConfigToml._
    kind match {
      case IntK => classOf[Int]; case BigIntK => classOf[BigInt]; case BoolK => classOf[Boolean]
      case StringK => classOf[String]; case DecimalK => classOf[BigDecimal]; case HertzK => classOf[HertzNumber]
      case OptionK(_) => classOf[Option[_]]; case SeqK(_) => classOf[Seq[_]]; case MapK(_) => classOf[Map[_, _]]
      case Klass(spec) => spec.cls; case DeviceK => classOf[DeviceInstance]
      case AssemblyK => classOf[hw.SystemAssembly]; case JumpTableK => classOf[jop.pipeline.JumpTableInitData]
      case MemoryStyleK => classOf[MemoryStyle]
      case _: EnumK[_] => classOf[AnyRef]
    }
  }

  /** Whether `kind` describes what `t` -- a constructor parameter's generic
    * type -- holds, type arguments too. A type argument erased to Object was
    * an Int or a Boolean (Option[Int], Map[String, Int]). */
  private def describes(kind: ConfigToml.Kind, t: java.lang.reflect.Type): Boolean = {
    import ConfigToml._
    (kind, t) match {
      case (IntK | BoolK, c: Class[_]) if c == classOf[Object] => true
      case (e: EnumK[_], c: Class[_]) => e.all().nonEmpty && e.all().forall(x => c.isInstance(x))
      case (OptionK(of), pt: java.lang.reflect.ParameterizedType) =>
        pt.getRawType == classOf[Option[_]] && describes(of, pt.getActualTypeArguments()(0))
      case (SeqK(of), pt: java.lang.reflect.ParameterizedType) =>
        pt.getRawType == classOf[Seq[_]] && describes(of, pt.getActualTypeArguments()(0))
      case (MapK(of), pt: java.lang.reflect.ParameterizedType) =>
        pt.getRawType == classOf[Map[_, _]] && pt.getActualTypeArguments()(0) == classOf[String] &&
          describes(of, pt.getActualTypeArguments()(1))
      case (_, c: Class[_]) => c == holds(kind)
      case _ => false
    }
  }

  test("each class ConfigToml describes is described whole: every field, by its name and kind") {
    assert(ConfigToml.specs.map(_.cls).toSet == instances.keySet)
    for (spec <- ConfigToml.specs) {
      val cls = spec.cls.getSimpleName
      val names = instances(spec.cls).productElementNames.toSeq
      assert(spec.fields.map(_._1) == names, s"$cls: described ${spec.fields.map(_._1)}, has $names")
      val ctor = spec.cls.getConstructors.find(_.getParameterCount == names.size).getOrElse(
        fail(s"$cls has no constructor of its ${names.size} fields"))
      for (((name, kind), t) <- spec.fields.zip(ctor.getGenericParameterTypes))
        assert(describes(kind, t), s"$cls.$name is a $t, which ConfigToml describes as $kind")
    }
  }

  // A setting that nothing reads does nothing, and says so nowhere (status item 235):
  // `arbiterType = "Tdma"` built the round-robin arbiter for nine months. A use is the
  // name in the code that is not its declaration or an argument given by name, so a name
  // that many things have (`name`, `outputs`) passes whatever becomes of the setting.
  test("every setting is read by the hardware or a generator, not only described") {
    import java.nio.file.{Files, Paths}
    import scala.jdk.CollectionConverters._
    val code = Seq("spinalhdl/src/main/scala", "hardware/src/main/scala").flatMap(d =>
        Files.walk(Paths.get(d)).iterator.asScala.filter(_.toString.endsWith(".scala")).toSeq)
      .filterNot(_.endsWith("ConfigToml.scala"))
      .map(p => new String(Files.readAllBytes(p), "UTF-8").replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""))
    assert(code.size > 100, "the sources are not where this looks for them")
    val unread = for (spec <- ConfigToml.specs; (name, _) <- spec.fields
                      if !code.exists(s"\\b$name\\b(?!\\s*:(?!:))(?!\\s*=(?!=))".r.findFirstIn(_).isDefined))
      yield s"${spec.cls.getSimpleName}.$name"
    assert(unread.isEmpty, "read by nothing")
  }

  test("every preset survives the round trip, printing the same") {
    for (name <- ConstraintSnapshots.presetNames) {
      val c = ConstraintSnapshots.resolve(name)
      val text = ConfigToml.write(c)
      val back = ConfigToml.read(text)
      assert(back == c, s"$name: read(write(c)) != c\n$text")
      assert(back.toString == c.toString, s"$name: equal, but printed differently\n$text")
      assert(ConfigToml.write(back) == text, s"$name: writing what was read gave other text")
    }
  }

  /** The smallest configuration: an assembly and a system's four required fields. */
  private val minimal =
    """assembly = "wukong-xc7a100t"
      |
      |[[systems]]
      |name = "main"
      |memory = "sdr"
      |bootMode = "Serial"
      |clkFreq = "100 MHz"
      |""".stripMargin

  test("the writer gives only what differs from the defaults") {
    val c = ConfigToml.read(minimal)
    assert(c.system.cpuCnt == 1 && c.system.clkFreq == (100 MHz))
    assert(ConfigToml.write(c) == minimal)
  }

  test("a device is its type, its board part and its parameters") {
    val c = ConfigToml.read(minimal +
      """
        |[systems.devices.uart]
        |type = "uart"
        |part = "CH340N"
        |baudRate = 1000000
        |""".stripMargin)
    val uart = c.systems.head.devices("uart")
    assert(uart.deviceType == DeviceType.Uart && uart.devicePart.contains("CH340N"))
    assert(uart.params == Map("baudRate" -> 1000000))
  }

  test("a clock that is not a whole number of megahertz is written in hertz, exactly") {
    // Ddr3_366's ui_clk: 91.675834 MHz, made from the profile as a Long.
    val c = jop.system.JopTopVerilog.resolvePreset("wukongDdr3Smp", Array("wukongDdr3Smp", "mig=Ddr3_366"))
    val text = ConfigToml.write(c)
    assert(text.contains("clkFreq = \"91675834 Hz\""), text)
    assert(ConfigToml.read(text).toString == c.toString)
  }

  test("an unknown key is refused, naming where it is") {
    assert(refused(minimal + "cpuCont = 2\n").contains("systems[0].cpuCont"))
    assert(refused("colour = \"red\"\n" + minimal).contains("colour"))
    assert(refused(minimal + "[systems.coreConfig.memConfig]\nhasCardTble = true\n")
      .contains("systems[0].coreConfig.memConfig.hasCardTble"))
  }

  test("a value of the wrong type, or a name it does not know, is refused") {
    assert(refused(minimal + "cpuCnt = \"two\"\n").contains("cpuCnt"))
    assert(refused(minimal.replace("\"Serial\"", "\"Serail\"")).contains("Serail"))
    assert(refused(minimal.replace("wukong-xc7a100t", "wukong-xc7a200t")).contains("wukong-xc7a200t"))
    assert(refused(minimal.replace("\"100 MHz\"", "\"100 MHZ\"")).contains("100 MHZ"))
    assert(refused(minimal + "[systems.devices.eth]\ntype = \"ethernett\"\n").contains("ethernett"))
  }

  test("a device's parameters are its type's: a bad one is refused when it is read") {
    assert(refused(minimal + "[systems.devices.eth]\ntype = \"ethernet\"\nphyDataWidht = 8\n")
      .contains("phyDataWidht"))
    assert(refused(minimal + "[systems.devices.eth]\ntype = \"ethernet\"\nphyAddr = 32\n").contains("phyAddr"))
  }

  // Until 2026-12-26 a device's `mapping` was read, kept and used by nothing: a
  // preset could name pins there and get its board part's instead.
  test("a device's pins are its board part's: `mapping` is refused") {
    assert(refused(minimal + "[systems.devices.eth]\ntype = \"ethernet\"\nmapping = { TXD0 = \"J2:1\" }\n")
      .contains("mapping"))
  }

  test("a field with no default must be given") {
    assert(refused(minimal.replace("memory = \"sdr\"\n", "")).contains("systems[0].memory"))
  }

  test("a broken file is refused with tomlj's own words") {
    assert(refused("assembly = \n").nonEmpty)
  }
}
