// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

/** Presets that build real hardware or simulations, by name for error output.
  * Shared by the tests that must hold for every preset. */
object TestPresets {
  def all: Seq[(String, JopConfig)] = Seq(
    "ep4cgx150Serial"          -> Presets("ep4cgx150Serial"),
    "ep4cgx150Bram"            -> Presets("ep4cgx150Bram"),
    "ep4cgx150BramGc"          -> Presets("ep4cgx150BramGc"),
    "ep4cgx150BramSerial"      -> Presets("ep4cgx150BramSerial"),
    "ep4cgx150HwMath"          -> Presets("ep4cgx150HwMath"),
    "ep4cgx150HwFloat"         -> Presets("ep4cgx150HwFloat"),
    "ep4cgx150McFallback"      -> Presets("ep4cgx150McFallback"),
    "ep4cgx150Smp(2)"          -> Presets("ep4cgx150Smp", "cores=2"),
    "cyc5000Serial"            -> Presets("cyc5000Serial"),
    "cyc5000Smp(2)"            -> Presets("cyc5000Smp", "cores=2"),
    "auSerial"                 -> Presets("auSerial"),
    "auMinimal"                -> JopConfig.auMinimal,
    "simulation"               -> JopConfig.simulation,
    "minimum"                  -> Presets("minimum"),
    "max1000Sdram"             -> Presets("max1000Sdram"),
    "max1000Small"             -> Presets("max1000Small"),
    "wukongSdram"              -> Presets("wukongSdram"),
    "wukongDdr3"               -> Presets("wukongDdr3"),
    "wukongBram"               -> Presets("wukongBram"),
    "wukongBramFull"           -> JopConfig.wukongBramFull,
    "wukongFull"               -> Presets("wukongFull"),
    "wukongDdr3AllCu"          -> Presets("wukongDdr3AllCu"),
    "wukongDdr3DspMul"         -> Presets("wukongDdr3DspMul"),
    "wukongDdr3Fcu"            -> Presets("wukongDdr3Fcu"),
    "wukongDdr3Lcu"            -> Presets("wukongDdr3Lcu"),
    "wukongNoDcu"              -> Presets("wukongNoDcu"),
    "wukongSdrAllCu"           -> Presets("wukongSdrAllCu"),
    "wukongSdrFull"            -> Presets("wukongSdrFull"),
    "wukongSmp(2)"             -> Presets("wukongSmp", "cores=2"),
    "wukongSmpMinimal(2)"      -> Presets("wukongSmpMinimal", "cores=2"),
    "wukongFullSmp(2)"         -> Presets("wukongFullSmp", "cores=2"),
    "wukongDual"               -> JopConfig.wukongDual,
    "wukongDualIndependent"    -> Presets("wukongDualIndependent"),
    "wukongDualIndependentSmp" -> Presets("wukongDualIndependent", "cores=2", "mhz=100"),
    "xc7a100tDbSerial"         -> Presets("xc7a100tDbSerial"),
    "xc7a100tDbFull"           -> Presets("xc7a100tDbFull"),
    "xc7a100tDbSmp(2)"         -> Presets("xc7a100tDbSmp", "cores=2"),
    "xc7k325tDdr3"             -> Presets("xc7k325tDdr3"),
    "xc7k325tSmp(2)"           -> Presets("xc7k325tSmp", "cores=2"),
    "ae115fbDdr2"              -> Presets("ae115fbDdr2"),
    "colorlightI5Bram"         -> Presets("colorlightI5Bram"),
    "colorlightI5Sdram"        -> Presets("colorlightI5Sdram"),
    "colorlightDbI9PlusSdram"  -> Presets("colorlightDbI9PlusSdram"))
}
