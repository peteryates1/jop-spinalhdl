// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.system

import jop.config._
import spinal.core._
import jop.memory.CardTable

/**
 * The card table a single-core test harness has to provide itself.
 *
 * The table is a CLUSTER-level resource (see JopCluster — a per-core one is
 * item 1's bug), so a harness that instantiates JopCore directly has to build
 * it. Tying the port off instead would be quietly unsound rather than merely
 * wrong: the core answers CARD_SHIFT/CARD_COUNT from its own config, so GC.init
 * would see a card table, enable generational mode, and then mark into nothing —
 * every remembered-set entry lost, in exactly the sims that exist to exercise
 * generational GC.
 *
 * ONE COPY, FOR EVERY HARNESS. JopCoreTestHarness wired this inline and
 * JopCoreWithCacheTestHarness not at all: it took `hasCard = true`, exposed the
 * card port and drove nothing, so JopCardMarkSim — the end-to-end card-marking
 * check through the cache — could not elaborate, and nothing noticed because
 * nothing ran it (status item 139). SpinalHDL reports NO DRIVER only at
 * ELABORATION, so a port added to CardCtrlPort breaks a harness in the sims and
 * never in `sbt compile`; with one copy it is fixed for both or for neither.
 *
 * The wiring is JopCluster's for one core, through the same two calls:
 * `CardTable.snoop` marks from the core's own BMB port (the arbiter output on
 * SMP), and `CardTable.control` decodes the control writes. Before status item
 * 192 this file held a hand copy of the cluster's decode, so the single-core
 * sims tested the copy.
 *
 * Call it from the harness constructor, after the JopCore; a no-op when the
 * config has no card table.
 */
object CardTableTestWiring {
  def apply(jopCore: JopCore, config: JopCoreConfig): Unit =
    if (config.memConfig.hasCardTable) new Area {
      val mc = config.memConfig
      val ct = new CardTable(mc.cardCount, mc.cardShift, mc.addressWidth)
      val port = jopCore.io.card.get

      CardTable.snoop(ct, jopCore.io.bmb.cmd, mc.addressWidth)
      CardTable.control(ct, port.wr, port.sel, port.wrData, mc.addressWidth)

      port.rdData := ct.io.rdData
      // The clear-all sweep stalls the core until the table is clear (status
      // item 131).
      port.busy := ct.io.clrBusy
    }.setName("cardTable")
}
