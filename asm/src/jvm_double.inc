// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

//
//  jvm_double.inc — Double-precision hardware compute unit handlers
//
//  These handlers dispatch to the DoubleComputeUnit (DCU, unit=3) via
//  the stop/sthw/wait/ldop microcode pattern.
//
//  DCU unit selector = 3 (sthw bits[5:4] = 11)
//  DCU opcodes: dadd=0, dsub=1, dmul=2, ddiv=3, dcmpl=4, dcmpg=5,
//               f2d=6, d2f=7, i2d=8, d2i=9, l2d=10, d2l=11
//
//  Operand mapping (DCU IDLE state):
//    4-operand binary: value1=opStack[3]:opStack[2], value2=opStack[1]:opStack[0]
//    2-operand (d2i/d2f/d2l): opStack[1]:opStack[0] = double value
//    2-operand (l2d): opStack[1]:opStack[0] = long value
//    1-operand (i2d/f2d): opStack[0] = int/float value
//

// ====================================================================
// Binary double ops: dadd, dsub, dmul, ddiv
// Stack: ..., value1_hi, value1_lo, value2_hi, value2_lo (TOS=value2_lo)
// Result: 2 words (hi, lo)
// ====================================================================

dadd:
dadd_hw:
			stop				// pop value2_lo -> opStack[0]
			stop				// pop value2_hi -> opStack[1]
			stop				// pop value1_lo -> opStack[2]
			stop				// pop value1_hi -> opStack[3]
			sthw CU_DADD
			wait
			wait
			ldop				// push result_hi
			ldop nxt			// push result_lo

dsub:
dsub_hw:
			stop
			stop
			stop
			stop
			sthw CU_DSUB
			wait
			wait
			ldop
			ldop nxt

dmul:
dmul_hw:
			stop
			stop
			stop
			stop
			sthw CU_DMUL
			wait
			wait
			ldop
			ldop nxt

ddiv:
ddiv_hw:
			stop
			stop
			stop
			stop
			sthw CU_DDIV
			wait
			wait
			ldop
			ldop nxt

// ====================================================================
// Double compare: dcmpl, dcmpg
// Stack: ..., value1_hi, value1_lo, value2_hi, value2_lo (TOS=value2_lo)
// Result: 1 word (-1, 0, or 1)
// ====================================================================

dcmpl:
dcmpl_hw:
			stop
			stop
			stop
			stop
			sthw CU_DCMPL
			wait
			wait
			ldop nxt			// push single result

dcmpg:
dcmpg_hw:
			stop
			stop
			stop
			stop
			sthw CU_DCMPG
			wait
			wait
			ldop nxt

// ====================================================================
// Conversions: 1 operand → 2-word result
// ====================================================================

// f2d: float (1 word) → double (2 words)
// Stack: ..., float_value (TOS=float)
f2d:
f2d_hw:
			stop				// pop float -> opStack[0]
			sthw CU_F2D
			wait
			wait
			ldop				// push result_hi
			ldop nxt			// push result_lo

// i2d: int (1 word) → double (2 words)
// Stack: ..., int_value (TOS=int)
i2d:
i2d_hw:
			stop				// pop int -> opStack[0]
			sthw CU_I2D
			wait
			wait
			ldop
			ldop nxt

// ====================================================================
// Conversions: 2 operands → 2-word result
// ====================================================================

// l2d: long (2 words) → double (2 words)
// Stack: ..., long_hi, long_lo (TOS=long_lo)
l2d:
l2d_hw:
			stop				// pop long_lo -> opStack[0]
			stop				// pop long_hi -> opStack[1]
			sthw CU_L2D
			wait
			wait
			ldop
			ldop nxt

// ====================================================================
// Conversions: 2 operands → 1-word result
// ====================================================================

// d2i: double (2 words) → int (1 word)
// Stack: ..., double_hi, double_lo (TOS=double_lo)
d2i:
d2i_hw:
			stop				// pop double_lo -> opStack[0]
			stop				// pop double_hi -> opStack[1]
			sthw CU_D2I
			wait
			wait
			ldop nxt			// push single int result

// d2f: double (2 words) → float (1 word)
// Stack: ..., double_hi, double_lo (TOS=double_lo)
d2f:
d2f_hw:
			stop
			stop
			sthw CU_D2F
			wait
			wait
			ldop nxt			// push single float result

// ====================================================================
// Conversions: 2 operands → 2-word result
// ====================================================================

// d2l: double (2 words) → long (2 words)
// Stack: ..., double_hi, double_lo (TOS=double_lo)
d2l:
d2l_hw:
			stop
			stop
			sthw CU_D2L
			wait
			wait
			ldop
			ldop nxt
