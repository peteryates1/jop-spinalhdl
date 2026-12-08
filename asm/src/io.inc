// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
//
// The I/O addresses and exception codes the microcode uses -- a COPY of
// jop.memory.JopIoSpace and jop.memory.ExcCode, which are the definition
// (status item 192). IoSpaceTest fails if this file differs from
// JopIoSpace.asmInclude. An I/O address is negative: 0xF0 is -16.
io_cnt = -16
io_us_cnt = -15
io_intnr = -14
io_gc_mutator = -13
io_excpt = -12
io_lock = -11
io_cpu_id = -10
io_signal = -9
io_gc_halted = -8
io_cpucnt = -5
io_perfcnt = -4
io_root_data = -3
io_mem_size = -2
io_fpu_cap = -1
io_int_ena = -16
io_timer = -15
io_swint = -14
io_wd = -13
io_unlock = -10
io_intmask = -8
io_intclearall = -7
io_gc_halt = -3
io_root_sel = -2
io_int_hold = -1
io_status = -18
io_uart = -17
io_cf_status = -18
io_cf_data = -17
usb_status = -18
usb_data = -17
exc_spov = 1
exc_np = 2
exc_ab = 3
exc_mon = 5
