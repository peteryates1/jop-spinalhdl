// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

// Behavioural model of the Xilinx 7-series BUFG primitive, for Verilator
// tests only (synthesis uses the real primitive): a global clock buffer is a
// wire as far as logic is concerned. jop.io.XilinxBufg instantiates it.
module BUFG (
  output O,
  input I
);
  assign O = I;
endmodule
