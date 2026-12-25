// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

import scala.jdk.CollectionConverters._

import org.tomlj.{Toml, TomlArray, TomlTable}
import spinal.core._

import hw.{MigProfile, PllDefinition, PllOutput, PllRole, SystemAssembly}
import jop.memory.JopMemoryConfig
import jop.pipeline.JumpTableInitData

/**
 * A JopConfig as TOML, and back (status item 220, step 3.2.2): the form a
 * preset takes as a data file.
 *
 * EACH CONFIGURATION CLASS IS DESCRIBED HERE, field by field (`specs`): a
 * field's name and its kind. A field is read by its name; an absent one takes
 * the class's own default (its constructor's, through Java reflection); an
 * unknown key, or a value of the wrong kind, is refused with its path
 * (`systems[0].coreConfig.memConfig.hasCardTable`). The writer leaves out
 * every value equal to its default, so a file holds what makes its preset
 * itself. ConfigTomlTest holds each description to its class -- the names
 * `productElementNames` gives, and the constructor's parameter types -- so a
 * field added, renamed or retyped fails it, naming the class.
 *
 * WHY NOT SCALA REFLECTION, as the plan had it: scala-reflect fails on its
 * first look at any type in package spinal.core (HertzNumber, which two
 * fields hold). Opening that package object it asserts ("assertion failed:
 * Bool": the package object has a member that clashes with class Bool), and
 * only later calls succeed, on a half-built table. A data-file reader is not
 * built on that.
 *
 * BY NAME, what is not plain data: the assembly (SystemAssembly.named), the
 * MIG profile, the jump table (simulation, serial, flash) and the
 * enumerations. A device is a table of its type's key (through a
 * DeviceRegistry), its board part, its mapping, and its parameters, which its
 * type's DeviceParams read.
 *
 * TWO THINGS `==` DOES NOT SEE, and the design does:
 *  - Map order. A Scala Map of up to four entries iterates in insertion
 *    order, and JOP's ports, pins and I/O addresses follow the device map's.
 *    So the writer keeps each map's order and the reader inserts in the
 *    file's (tomlj's key set is unordered; keys sort by their position).
 *  - How a number prints. BigDecimal(100) equals BigDecimal(100.0), and a
 *    generator prints each as it is. So a number is written as it prints and
 *    read back to the same form: a clock as "80 MHz" only where SpinalHDL's
 *    `80 MHz` makes exactly that value, else in exact hertz.
 * ConfigTomlTest holds every preset's round trip equal AND printing the same.
 */
object ConfigToml {

  /** `c` as TOML. */
  def write(c: JopConfig): String = render(encode(Klass(configSpec), c, "").asInstanceOf[Table])

  /** The configuration `text` holds, its devices' types named in `registry`. */
  def read(text: String, registry: DeviceRegistry = DeviceRegistry.builtin): JopConfig = {
    val toml = Toml.parse(text)
    require(!toml.hasErrors, s"TOML: ${toml.errors.asScala.map(_.toString).mkString("; ")}")
    decode(Klass(configSpec), toml, "", registry).asInstanceOf[JopConfig]
  }

  // ==========================================================================
  // The configuration classes, described
  // ==========================================================================

  /** What a field holds. */
  sealed trait Kind
  case object IntK extends Kind
  case object BigIntK extends Kind
  case object BoolK extends Kind
  case object StringK extends Kind
  case object DecimalK extends Kind
  case object HertzK extends Kind
  /** One of `all`, written by its name. */
  case class EnumK[T](what: String, all: () => Seq[T], nameOf: T => String) extends Kind
  case class OptionK(of: Kind) extends Kind
  case class SeqK(of: Kind) extends Kind
  /** A map with string keys, in its order. */
  case class MapK(of: Kind) extends Kind
  case class Klass(spec: Spec) extends Kind
  case object DeviceK extends Kind
  case object AssemblyK extends Kind
  case object JumpTableK extends Kind
  case object MemoryStyleK extends Kind
  case object MonitorK extends Kind

  /** A case class: its fields, in constructor order, by name and kind. */
  case class Spec(cls: Class[_], fields: Seq[(String, Kind)]) {
    private lazy val companion: AnyRef =
      Class.forName(cls.getName + "$", true, cls.getClassLoader).getField("MODULE$").get(null)
    /** Field i's default, if its constructor gives one. */
    lazy val defaults: Seq[Option[() => Any]] = fields.indices.map { i =>
      scala.util.Try(companion.getClass.getMethod("$lessinit$greater$default$" + (i + 1))).toOption
        .map(m => () => m.invoke(companion))
    }
    def construct(args: Seq[Any]): Any = {
      val ctor = cls.getConstructors.find(_.getParameterCount == fields.size).getOrElse(
        throw new IllegalStateException(s"${cls.getSimpleName} has no constructor of ${fields.size} parameters"))
      try ctor.newInstance(args.map(_.asInstanceOf[AnyRef]): _*)
      catch { case e: java.lang.reflect.InvocationTargetException => throw e.getCause }
    }
  }

  private def bootModes = Seq(BootMode.Serial, BootMode.Flash, BootMode.Simulation)
  private def arbiters = Seq(ArbiterType.RoundRobin, ArbiterType.Tdma)
  private def pllRoles = Seq(PllRole.System, PllRole.Sdram, PllRole.Eth, PllRole.Vga, PllRole.MigSys,
    PllRole.MigRef, PllRole.IdelayRef)

  val pllOutputSpec = Spec(classOf[PllOutput], Seq(
    "role" -> EnumK[PllRole]("PLL role", () => pllRoles, _.toString), "mhz" -> DecimalK,
    "phaseDeg" -> IntK, "phasePs" -> IntK, "tolerancePpm" -> IntK))

  val pllSpec = Spec(classOf[PllDefinition], Seq(
    "reference" -> StringK, "outputs" -> SeqK(Klass(pllOutputSpec)), "module" -> StringK, "instance" -> StringK))

  val memorySpec = Spec(classOf[JopMemoryConfig], Seq(
    "dataWidth" -> IntK, "addressWidth" -> IntK, "mainMemSize" -> BigIntK, "scratchSize" -> BigIntK,
    "burstLen" -> IntK, "useOcache" -> BoolK, "ocacheWayBits" -> IntK, "ocacheIndexBits" -> IntK,
    "ocacheMaxIndexBits" -> IntK, "useAcache" -> BoolK, "acacheWayBits" -> IntK, "acacheFieldBits" -> IntK,
    "acacheMaxIndexBits" -> IntK, "ocacheInvalOnStidx" -> BoolK, "acacheInvalOnStidx" -> BoolK,
    "stackRegionWordsPerCore" -> IntK, "hasBackendFill" -> BoolK, "hasCardTable" -> BoolK,
    "hasPerfCounters" -> BoolK, "cardTableBudgetBytes" -> IntK, "l2SetCount" -> IntK,
    "broadcastStores" -> BoolK, "registerCmdReady" -> BoolK, "l2MshrCount" -> IntK))

  val coreSpec = Spec(classOf[JopCoreConfig], Seq(
    "dataWidth" -> IntK, "pcWidth" -> IntK, "instrWidth" -> IntK, "jpcWidth" -> IntK, "ramWidth" -> IntK,
    "stackOverflowMarginOverride" -> OptionK(IntK), "blockBits" -> IntK, "fixedMethodCache" -> BoolK,
    "methodMaxSizeOverride" -> OptionK(IntK), "memConfig" -> Klass(memorySpec), "supersetJumpTable" -> JumpTableK,
    "cpuId" -> IntK, "cpuCnt" -> IntK, "clkFreq" -> HertzK, "useCmpSync" -> BoolK, "useStackCache" -> BoolK,
    "spillBaseAddrOverride" -> OptionK(IntK), "spillWordsOverride" -> OptionK(IntK), "useDspMul" -> BoolK,
    "useSyncRam" -> OptionK(BoolK), "memoryStyle" -> OptionK(MemoryStyleK), "devices" -> MapK(DeviceK),
    "ioBases" -> MapK(IntK), "bytecodes" -> MapK(StringK)))

  val systemSpec = Spec(classOf[JopSystem], Seq(
    "name" -> StringK, "memory" -> StringK, "bootMode" -> EnumK[BootMode]("boot mode", () => bootModes, _.toString),
    "arbiterType" -> EnumK[ArbiterType]("arbiter", () => arbiters, _.toString), "clkFreq" -> HertzK,
    "cpuCnt" -> IntK, "coreConfig" -> Klass(coreSpec), "perCoreConfigs" -> OptionK(SeqK(Klass(coreSpec))),
    "devices" -> MapK(DeviceK), "plls" -> SeqK(Klass(pllSpec))))

  val interconnectSpec = Spec(classOf[InterconnectConfig], Seq("fifoDepth" -> IntK, "dataWidth" -> IntK))

  val watchdogSpec = Spec(classOf[WatchdogConfig], Seq("timeoutMs" -> IntK))

  val configSpec = Spec(classOf[JopConfig], Seq(
    "assembly" -> AssemblyK, "systems" -> SeqK(Klass(systemSpec)), "interconnect" -> OptionK(Klass(interconnectSpec)),
    "monitors" -> SeqK(MonitorK), "migProfile" -> OptionK(EnumK[MigProfile]("MIG profile", () => MigProfile.all, _.name)),
    "clockName" -> OptionK(StringK)))

  /** Every class this describes, for ConfigTomlTest to hold to its class. */
  val specs: Seq[Spec] = Seq(configSpec, systemSpec, coreSpec, memorySpec, pllSpec, pllOutputSpec,
    interconnectSpec, watchdogSpec)

  private def jumpTables: Seq[(String, JumpTableInitData)] = Seq("simulation" -> JumpTableInitData.simulation,
    "serial" -> JumpTableInitData.serial, "flash" -> JumpTableInitData.flash)

  /** A device's own keys, beside its parameters. */
  private val deviceKeys = Seq("type", "part", "mapping")

  /** Equal, and printing the same: what the round trip must keep. */
  private def same(a: Any, b: Any): Boolean = a == b && String.valueOf(a) == String.valueOf(b)

  private def byName[T](what: String, all: Seq[T], name: String, path: String)(nameOf: T => String): T =
    all.find(nameOf(_) == name).getOrElse(throw new IllegalArgumentException(
      s"$path: no $what \"$name\" (known: ${all.map(nameOf).mkString(", ")})"))

  /** A clock: "<n> MHz" where SpinalHDL's `n MHz` makes exactly this value,
    * else exact hertz ("91675834 Hz": Ddr3_366's ui_clk, made from a Long). */
  private def hertz(h: HertzNumber): String = {
    val hz = h.toBigDecimal
    val mhz = hz / BigDecimal(1000000)
    if (mhz.isWhole && mhz.isValidInt && (mhz.toInt MHz).toBigDecimal.bigDecimal == hz.bigDecimal) s"${mhz.toInt} MHz"
    else s"${hz.bigDecimal.toPlainString} Hz"
  }

  private val mhzText = """(-?[0-9]+)(\.[0-9]+)? MHz""".r
  private val hzText = """(-?[0-9]+(?:\.[0-9]+)?) Hz""".r

  private def parseHertz(s: String, path: String): HertzNumber = s match {
    case mhzText(n, null) if BigInt(n).isValidInt => n.toInt MHz
    case mhzText(n, f)    => BigDecimal(n + f) MHz
    case hzText(n)        => HertzNumber(BigDecimal(n))
    case _ => throw new IllegalArgumentException(s"$path: a clock is \"<n> MHz\" or \"<n> Hz\", not \"$s\"")
  }

  private def sub(path: String, key: String): String = if (path.isEmpty) key else s"$path.$key"

  // ==========================================================================
  // Writing
  // ==========================================================================

  private sealed trait Node
  private case class Scalar(text: String) extends Node
  private case class Inline(entries: Seq[(String, Node)]) extends Node
  private case class Arr(items: Seq[Node]) extends Node
  private case class Table(entries: Seq[(String, Node)]) extends Node
  private case class Tables(items: Seq[Table]) extends Node
  /** Records of scalars only (PLL outputs): one inline table a line. */
  private case class InlineTables(items: Seq[Table]) extends Node

  private def quote(s: String): String =
    "\"" + s.flatMap {
      case '"' => "\\\""; case '\\' => "\\\\"; case '\n' => "\\n"; case '\t' => "\\t"; case c => c.toString
    } + "\""

  private def encode(k: Kind, v: Any, path: String): Node = {
    def cannot(what: String) = throw new IllegalArgumentException(s"$path: ConfigToml cannot write $what")
    k match {
      case IntK | BigIntK | BoolK => Scalar(v.toString)
      case StringK  => Scalar(quote(v.asInstanceOf[String]))
      case DecimalK => Scalar(v.asInstanceOf[BigDecimal].bigDecimal.toPlainString)
      case HertzK   => Scalar(quote(hertz(v.asInstanceOf[HertzNumber])))
      case e: EnumK[_] =>
        val en = e.asInstanceOf[EnumK[Any]]
        if (!en.all().exists(same(_, v))) cannot(s"the ${en.what} $v")
        Scalar(quote(en.nameOf(v)))
      case AssemblyK =>
        val a = v.asInstanceOf[SystemAssembly]
        if (!SystemAssembly.named(a.name).exists(same(_, a)))
          cannot(s"assembly ${a.name}: it is not one of SystemAssembly.all, which a file names it from")
        Scalar(quote(a.name))
      case JumpTableK =>
        Scalar(quote(jumpTables.find(j => same(j._2, v)).map(_._1).getOrElse(
          cannot("a jump table other than simulation, serial or flash"))))
      case MemoryStyleK => v match {
        case MemoryStyle.Generic => Scalar(quote("Generic"))
        case MemoryStyle.AlteraLpm(p) =>
          Inline(Seq("kind" -> Scalar(quote("AlteraLpm")), "mifBasePath" -> Scalar(quote(p))))
        case other => cannot(s"the memory style $other")
      }
      case MonitorK => v match {
        case w: WatchdogConfig =>
          Table(Seq("kind" -> Scalar(quote("WatchdogConfig"))) ++ caseTable(watchdogSpec, w, path).entries)
        case other => cannot(s"the monitor $other")
      }
      case DeviceK =>
        val d = v.asInstanceOf[DeviceInstance]
        d.deviceType.parameters.map(_.name).filter(deviceKeys.contains).foreach(n =>
          cannot(s"device type ${d.deviceType.key}: its parameter '$n' is a device's own key"))
        Table(Seq("type" -> Scalar(quote(d.deviceType.key))) ++
          d.devicePart.map(p => "part" -> Scalar(quote(p))) ++
          (if (d.mapping.isEmpty) Nil
           else Seq("mapping" -> Inline(d.mapping.toSeq.map { case (mk, x) => mk -> Scalar(quote(x)) }))) ++
          d.params.toSeq.map {
            case (pk, b: Boolean) => pk -> Scalar(b.toString)
            case (pk, n: Int)     => pk -> Scalar(n.toString)
            case (pk, x)          => cannot(s"device parameter $pk = $x: a parameter is a flag or a whole number")
          })
      case OptionK(of) => v match {
        case Some(x) => encode(of, x, path)
        case _       => cannot("None where the default is not None")
      }
      case SeqK(of) =>
        val items = v.asInstanceOf[Seq[Any]].zipWithIndex.map { case (x, i) => encode(of, x, s"$path[$i]") }
        if (items.isEmpty || !items.forall(_.isInstanceOf[Table])) Arr(items)
        else {
          val tables = items.map(_.asInstanceOf[Table])
          of match {
            case Klass(spec) if record(spec) => InlineTables(tables)
            case _                           => Tables(tables)
          }
        }
      case MapK(of) =>
        val entries = v.asInstanceOf[Map[String, Any]].toSeq.map { case (mk, x) => mk -> encode(of, x, sub(path, mk)) }
        if (entries.nonEmpty && entries.forall(_._2.isInstanceOf[Table])) Table(entries) else Inline(entries)
      case Klass(spec) => caseTable(spec, v, path)
    }
  }

  /** A case class's fields that are not their defaults. */
  private def caseTable(spec: Spec, v: Any, path: String): Table = {
    val p = v.asInstanceOf[Product]
    require(p.productArity == spec.fields.size,
      s"$path: a ${spec.cls.getSimpleName} has ${p.productArity} fields, and ConfigToml describes ${spec.fields.size}")
    Table(spec.fields.zipWithIndex.flatMap { case ((name, kind), i) =>
      val x = p.productElement(i)
      if (spec.defaults(i).exists(d => same(d(), x))) None else Some(name -> encode(kind, x, sub(path, name)))
    })
  }

  private def key(k: String): String = if (k.matches("[A-Za-z0-9_-]+")) k else quote(k)

  /** A class of scalars only (a PLL output): a list of them is written one
    * inline table a line, not a section each. By the class, not the value, so
    * a system that happens to hold only scalars is still a [[systems]]. */
  private def record(spec: Spec): Boolean = spec.fields.forall {
    case (_, IntK | BigIntK | BoolK | StringK | DecimalK | HertzK | _: EnumK[_]) => true
    case _ => false
  }

  /** Whether a node is written on its key's line (`k = v`), not as a section. */
  private def simple(n: Node): Boolean = n match {
    case _: Scalar | _: Inline | _: Arr | _: InlineTables => true
    case _ => false
  }

  private def inline(n: Node): String = n match {
    case Scalar(s)  => s
    case Inline(es) => if (es.isEmpty) "{}" else es.map { case (k, x) => s"${key(k)} = ${inline(x)}" }.mkString("{ ", ", ", " }")
    case Arr(items) => items.map(inline).mkString("[", ", ", "]")
    case InlineTables(items) => items.map(t => "  " + inline(Inline(t.entries)) + ",\n").mkString("[\n", "", "]")
    case other      => throw new IllegalStateException(s"not an inline value: $other")
  }

  private def render(root: Table): String = {
    val sb = new StringBuilder
    def line(s: String): Unit = sb.append(s).append('\n')
    def section(path: Seq[String], t: Table, element: Boolean): Unit = {
      val (flat, nested) = t.entries.partition(e => simple(e._2))
      if (path.nonEmpty && (element || flat.nonEmpty || nested.isEmpty)) {
        if (sb.nonEmpty) line("")
        val name = path.map(key).mkString(".")
        line(if (element) s"[[$name]]" else s"[$name]")
      }
      flat.foreach { case (k, n) => line(s"${key(k)} = ${inline(n)}") }
      nested.foreach {
        case (k, st: Table)     => section(path :+ k, st, element = false)
        case (k, Tables(items)) => items.foreach(section(path :+ k, _, element = true))
        case _                  =>
      }
    }
    section(Nil, root, element = false)
    sb.toString
  }

  // ==========================================================================
  // Reading
  // ==========================================================================

  private def jkey(k: String) = java.util.List.of(k)

  /** A table's keys in the order the file gives them. */
  private def keysOf(t: TomlTable): Seq[String] =
    t.keySet.asScala.toSeq.sortBy { k => val p = t.inputPositionOf(jkey(k)); (p.line, p.column) }

  private def show(v: Any): String = v match {
    case s: String    => "\"" + s + "\""
    case _: TomlTable => "a table"
    case _: TomlArray => "an array"
    case other        => String.valueOf(other)
  }

  private def decode(k: Kind, v: Any, path: String, reg: DeviceRegistry): Any = {
    def wrong(what: String) = throw new IllegalArgumentException(s"$path: $what, not ${show(v)}")
    def name(what: String): String = v match { case s: String => s; case _ => wrong(s"a $what's name") }
    k match {
      case IntK => v match {
        case l: java.lang.Long if l >= Int.MinValue && l <= Int.MaxValue => l.toInt
        case _ => wrong("a whole number")
      }
      case BigIntK => v match { case l: java.lang.Long => BigInt(l.longValue); case _ => wrong("a whole number") }
      case BoolK => v match { case b: java.lang.Boolean => b.booleanValue; case _ => wrong("true or false") }
      case StringK => v match { case s: String => s; case _ => wrong("a string") }
      case DecimalK => v match {
        case l: java.lang.Long   => BigDecimal(l.longValue)
        case d: java.lang.Double => BigDecimal(d.doubleValue)
        case _ => wrong("a number")
      }
      case HertzK => v match { case s: String => parseHertz(s, path); case _ => wrong("a clock, \"<n> MHz\"") }
      case e: EnumK[_] =>
        val en = e.asInstanceOf[EnumK[Any]]
        byName(en.what, en.all(), name(en.what), path)(en.nameOf)
      case AssemblyK => byName("assembly", SystemAssembly.all, name("assembly"), path)(_.name)
      case JumpTableK => byName("jump table", jumpTables, name("jump table"), path)(_._1)._2
      case MemoryStyleK => v match {
        case "Generic" => MemoryStyle.Generic
        case m: TomlTable if m.get(jkey("kind")) == "AlteraLpm" && m.keySet.asScala == Set("kind", "mifBasePath") =>
          MemoryStyle.AlteraLpm(decode(StringK, m.get(jkey("mifBasePath")), sub(path, "mifBasePath"), reg).asInstanceOf[String])
        case _ => wrong("a memory style: \"Generic\" or { kind = \"AlteraLpm\", mifBasePath = ... }")
      }
      case MonitorK => v match {
        case m: TomlTable if m.get(jkey("kind")) == "WatchdogConfig" =>
          watchdogSpec.construct(fieldsFrom(watchdogSpec, m, path, reg, Set("kind")))
        case _ => wrong("a monitor: a table with kind = \"WatchdogConfig\"")
      }
      case DeviceK => device(v, path, reg)
      case OptionK(of) => Some(decode(of, v, path, reg))
      case SeqK(of) => v match {
        case a: TomlArray => (0 until a.size).map(i => decode(of, a.get(i), s"$path[$i]", reg)).toList
        case _ => wrong("an array")
      }
      case MapK(of) => v match {
        case m: TomlTable => keysOf(m).foldLeft(Map.empty[String, Any])((acc, mk) =>
          acc + (mk -> decode(of, m.get(jkey(mk)), sub(path, mk), reg)))
        case _ => wrong("a table")
      }
      case Klass(spec) => v match {
        case m: TomlTable => spec.construct(fieldsFrom(spec, m, path, reg, Set.empty))
        case _ => wrong(s"a table (a ${spec.cls.getSimpleName})")
      }
    }
  }

  /** A case class's constructor arguments from table `m`: each field given,
    * or its default; an unknown key, or a field with no default left out, is
    * refused. `own` are keys the caller reads itself. */
  private def fieldsFrom(spec: Spec, m: TomlTable, path: String, reg: DeviceRegistry, own: Set[String]): Seq[Any] = {
    val names = spec.fields.map(_._1)
    keysOf(m).filterNot(k => own(k) || names.contains(k)).headOption.foreach(k =>
      throw new IllegalArgumentException(s"${sub(path, k)}: no such field (a ${spec.cls.getSimpleName} has " +
        s"${names.mkString(", ")})"))
    spec.fields.zipWithIndex.map { case ((name, kind), i) =>
      if (m.contains(jkey(name))) decode(kind, m.get(jkey(name)), sub(path, name), reg)
      else spec.defaults(i).map(_()).getOrElse(
        throw new IllegalArgumentException(s"${sub(path, name)}: must be given (it has no default)"))
    }
  }

  /** A device: its type's key, its board part, its mapping, and its
    * parameters, each read as its type's DeviceParam says; DeviceInstance
    * refuses what its type does not take. */
  private def device(v: Any, path: String, reg: DeviceRegistry): DeviceInstance = v match {
    case m: TomlTable =>
      val typeKey = m.get(jkey("type")) match {
        case s: String => s
        case null      => throw new IllegalArgumentException(s"${sub(path, "type")}: must be given (a device's type)")
        case other     => throw new IllegalArgumentException(s"${sub(path, "type")}: a device type's key, not ${show(other)}")
      }
      val dt = try reg(typeKey) catch { case e: IllegalArgumentException =>
        throw new IllegalArgumentException(s"${sub(path, "type")}: ${e.getMessage}") }
      dt.parameters.map(_.name).filter(deviceKeys.contains).foreach(n => throw new IllegalArgumentException(
        s"$path: device type ${dt.key}'s parameter '$n' is a device's own key, so a file cannot give it"))
      val part = Option(m.get(jkey("part"))).map(decode(StringK, _, sub(path, "part"), reg).asInstanceOf[String])
      val mapping = Option(m.get(jkey("mapping"))).map(
        decode(MapK(StringK), _, sub(path, "mapping"), reg).asInstanceOf[Map[String, String]])
      val params = keysOf(m).filterNot(deviceKeys.contains).foldLeft(Map.empty[String, Any]) { (acc, pk) =>
        val raw = m.get(jkey(pk))
        val value: Any = (dt.parameters.find(_.name == pk), raw) match {
          case (Some(_: DeviceParam.Flag), b: java.lang.Boolean) => b.booleanValue
          case (Some(_: DeviceParam.Number), l: java.lang.Long) if l >= Int.MinValue && l <= Int.MaxValue => l.toInt
          case (_, other) => other
        }
        acc + (pk -> value)
      }
      try DeviceInstance(dt, mapping.getOrElse(Map.empty), params, part)
      catch { case e: IllegalArgumentException => throw new IllegalArgumentException(s"$path: ${e.getMessage}") }
    case other => throw new IllegalArgumentException(s"$path: a device, as a table, not ${show(other)}")
  }
}
