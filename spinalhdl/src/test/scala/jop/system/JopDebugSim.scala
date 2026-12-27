// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import java.io.{BufferedReader, InputStreamReader}
import java.net.{InetAddress, ServerSocket, Socket}
import java.util.concurrent.LinkedBlockingQueue

import spinal.core._
import spinal.core.sim._
import spinal.lib.bus.bmb._

import jop.config._
import jop.debug.DebugConfig
import jop.memory.JopMemoryConfig
import jop.utils.{JopFileLoader, JopSimDefaults}

/** JOP with what a debugger needs, on block RAM, the debugger's bytes at its pins. */
case class JopDebugHarness(cpuCnt: Int = 1, stackWords: Int = 0, debug: DebugConfig = DebugConfig(console = false),
    memSize: Int = 1 << 20) extends Component {
  val config = JopCoreConfig(cpuCnt = cpuCnt, debug = Some(debug), useStackCache = stackWords > 0,
    memConfig = JopMemoryConfig(mainMemSize = memSize, stackRegionWordsPerCore = stackWords, hasCardTable = true,
      cardTableBudgetBytes = 16 * 1024))

  val io = new Bundle {
    val rxData, txData = Bits(8 bits)
    val rxValid, txValid = Bool()
    in(rxData, rxValid)
    out(txData, txValid)
    val halted  = out Vec(Bool(), cpuCnt)
    val uartTxData  = out Bits(8 bits)
    val uartTxValid = out Bool()
  }

  val cluster = JopCluster(cpuCnt = cpuCnt, baseConfig = config,
    romInit = Some(JopFileLoader.loadMicrocodeRom(MicrocodePaths.simulationRom)),
    ramInit = Some(JopFileLoader.loadStackRam(MicrocodePaths.simulationRam)),
    jbcInit = Some(Seq.fill(config.jbcDepth)(BigInt(0))))
  val ram = BmbOnChipRam(p = cluster.bmbParameter, size = memSize, hexInit = null)
  ram.io.bus << cluster.io.bmb
  ram.ram.simPublic()
  /** Core 0's: it is at its first bytecode or past it; it is asked to halt. */
  val started = cluster.cores(0).io.dbg.started.simPublic()
  cluster.cores.foreach { c => c.io.pc.simPublic(); c.io.jpc.simPublic() }
  val asked   = cluster.cores(0).io.dbg.halt.simPublic()

  val transport = cluster.io.debugTransport.get
  transport.rxByte.valid := io.rxValid
  transport.rxByte.payload := io.rxData
  io.txData := transport.txByte.payload
  io.txValid := transport.txByte.valid
  transport.txByte.ready := True

  io.halted := cluster.io.halted
  io.uartTxData := cluster.io.uartTxData
  io.uartTxValid := cluster.io.uartTxValid

  /** Puts an image where the boot loader would. */
  def load(image: String): Unit =
    for ((w, i) <- JopFileLoader.loadJopFile(image).words.zipWithIndex) ram.ram.setBigInt(i, w)
}

/**
 * The RTL in the simulator's place, for `jop debug` (status item 224, step 5.6).
 *
 * `runMain jop.system.JopDebugSim <port>` waits on this port. A client says in one line
 * `<image> <port of jop debug> [cores=<n>] [stackcache=<words>]`, and gets what the
 * program prints until it ends; `quit` ends this. A design is compiled when it is first
 * asked for. check-debug.py --rtl has jop debug start such a client,
 * .github/scripts/rtl-simulator.py, where it would start JopSim, so that the same
 * sessions run on both.
 *
 * As JopSim it is halted when it starts: until the debugger has asked for that, the
 * clock runs only while a command is being answered, and then until core 0 is at its
 * first bytecode. While every core is halted it does not run either.
 */
object JopDebugSim extends App {
  private val designs = scala.collection.mutable.Map[(Int, Int), SimCompiled[JopDebugHarness]]()
  private def design(cores: Int, stackWords: Int) = designs.getOrElseUpdate((cores, stackWords), JopSimDefaults.config
    .withConfig(SpinalConfig(defaultClockDomainFrequency = FixedFrequency(100 MHz)))
    .allOptimisation
    .compile(JopDebugHarness(cores, stackWords)))
  private val door = new ServerSocket(args(0).toInt, 1, InetAddress.getLoopbackAddress)
  println("JopDebugSim: ready")

  while (true) {
    val client = door.accept()
    try {
      val line = new BufferedReader(new InputStreamReader(client.getInputStream)).readLine()
      if (line == "quit") sys.exit()
      val said = line.split(" ")
      val image = said(0)
      def option(name: String, otherwise: Int) =
        said.find(_.startsWith(name + "=")).fold(otherwise)(_.drop(name.length + 1).toInt)
      val on = design(option("cores", 1), option("stackcache", 0))
      val cycles = run(on, image, new Socket(InetAddress.getLoopbackAddress, said(1).toInt), client)
      println(s"JopDebugSim: $image, $cycles cycles")
    } catch {
      case e: java.io.IOException => println(s"JopDebugSim: $e")
    } finally client.close()
  }

  private def run(design: SimCompiled[JopDebugHarness], image: String, debugger: Socket, console: Socket): Long = {
    var cycles = 0L
    debugger.setTcpNoDelay(true)
    val bytes = new LinkedBlockingQueue[Integer]()  // not Int, whose null is 0
    val reader = new Thread(() => {
      try { for (b <- Iterator.continually(debugger.getInputStream.read()).takeWhile(_ >= 0)) bytes.put(b) }
      catch { case _: java.io.IOException => }
      bytes.put(-1)
    })
    reader.setDaemon(true)
    reader.start()

    try design.doSim(image) { dut =>
      dut.io.rxValid #= false
      dut.io.rxData #= 0
      dut.load(image)
      dut.clockDomain.forkStimulus(10)
      dut.clockDomain.waitSampling()

      var begun, over = false
      var quiet = 0
      val line = new StringBuilder
      while (!over) {
        val b: Integer = if (quiet > 80) bytes.take() else bytes.poll()
        if (b != null && b == -1) over = true
        else {
          dut.io.rxValid #= b != null
          if (b != null) dut.io.rxData #= b.intValue
          dut.clockDomain.waitSampling()
          cycles += 1
          begun ||= dut.asked.toBoolean
          // Since when there is nothing to do: no core runs, and nothing is said.
          val runs = begun && !(dut.started.toBoolean && dut.io.halted.forall(_.toBoolean))
          quiet = if (b != null || runs || dut.io.txValid.toBoolean) 0 else quiet + 1
          if (dut.io.txValid.toBoolean) debugger.getOutputStream.write(dut.io.txData.toInt)
          if (dut.io.uartTxValid.toBoolean) {
            val c = dut.io.uartTxData.toInt
            console.getOutputStream.write(c)
            if (c == '\n') line.clear() else line.append(c.toChar)
            // Where JopSim ends as well.
            if (line.toString.endsWith("JVM exit!")) over = true
          }
        }
      }
    } finally debugger.close()
    cycles
  }
}
