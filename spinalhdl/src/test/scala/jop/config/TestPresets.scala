// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of a SpinalHDL implementation of JOP, the Java Optimized Processor
// (Copyright (C) 2001-2008 Martin Schoeberl), from which much of it is derived.

package jop.config

/** Presets that build real hardware or simulations, by name for error output.
  * Shared by the tests that must hold for every preset. */
object TestPresets {
  def all: Seq[(String, JopConfig)] = Seq(
    "ep4cgx150Serial"          -> JopConfig.ep4cgx150Serial,
    "ep4cgx150Bram"            -> JopConfig.ep4cgx150Bram,
    "ep4cgx150BramGc"          -> JopConfig.ep4cgx150BramGc,
    "ep4cgx150BramSerial"      -> JopConfig.ep4cgx150BramSerial,
    "ep4cgx150HwMath"          -> JopConfig.ep4cgx150HwMath,
    "ep4cgx150HwFloat"         -> JopConfig.ep4cgx150HwFloat,
    "ep4cgx150McFallback"      -> JopConfig.ep4cgx150McFallback,
    "ep4cgx150Smp(2)"          -> JopConfig.ep4cgx150Smp(2),
    "cyc5000Serial"            -> JopConfig.cyc5000Serial,
    "cyc5000Smp(2)"            -> JopConfig.cyc5000Smp(2),
    "auSerial"                 -> JopConfig.auSerial,
    "auMinimal"                -> JopConfig.auMinimal,
    "simulation"               -> JopConfig.simulation,
    "minimum"                  -> JopConfig.minimum,
    "max1000Sdram"             -> JopConfig.max1000Sdram,
    "ep4ce6Sdram"              -> JopConfig.ep4ce6Sdram,
    "wukongSdram"              -> JopConfig.wukongSdram,
    "wukongDdr3"               -> JopConfig.wukongDdr3,
    "wukongBram"               -> JopConfig.wukongBram,
    "wukongBramFull"           -> JopConfig.wukongBramFull,
    "wukongFull"               -> JopConfig.wukongFull,
    "wukongDdr3AllCu"          -> JopConfig.wukongDdr3AllCu,
    "wukongDdr3DspMul"         -> JopConfig.wukongDdr3DspMul,
    "wukongDdr3Fcu"            -> JopConfig.wukongDdr3Fcu,
    "wukongDdr3Lcu"            -> JopConfig.wukongDdr3Lcu,
    "wukongNoDcu"              -> JopConfig.wukongNoDcu,
    "wukongSdrAllCu"           -> JopConfig.wukongSdrAllCu,
    "wukongSdrFull"            -> JopConfig.wukongSdrFull,
    "wukongSmp(2)"             -> JopConfig.wukongSmp(2),
    "wukongSmpMinimal(2)"      -> JopConfig.wukongSmpMinimal(2),
    "wukongFullSmp(2)"         -> JopConfig.wukongFullSmp(2),
    "wukongDual"               -> JopConfig.wukongDual,
    "wukongDualIndependent"    -> JopConfig.wukongDualIndependent,
    "wukongDualIndependentSmp" -> JopConfig.wukongDualIndependentSmp(2, 100),
    "xc7a100tDbSerial"         -> JopConfig.xc7a100tDbSerial,
    "xc7a100tDbFull"           -> JopConfig.xc7a100tDbFull,
    "xc7a100tDbSmp(2)"         -> JopConfig.xc7a100tDbSmp(2),
    "ae115fbDdr2"              -> JopConfig.ae115fbDdr2,
    "colorlightI5Bram"         -> JopConfig.colorlightI5Bram,
    "colorlightI5Sdram"        -> JopConfig.colorlightI5Sdram,
    "colorlightDbI9PlusSdram"  -> JopConfig.colorlightDbI9PlusSdram())
}
