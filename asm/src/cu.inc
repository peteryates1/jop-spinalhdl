// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
//
// The compute-unit operations for `sthw` -- a COPY of jop.core.CuOp, which
// is the definition (status item 192). ComputeUnitOpTest fails if this
// file differs from CuOp.asmInclude. Bits [5:4] are the unit (ICU 0,
// FCU 1, LCU 2, DCU 3), bits [3:0] the operation.
#define CU_IMUL 0
#define CU_IDIV 1
#define CU_IREM 2
#define CU_IMUL_WIDE 3
#define CU_FADD 16
#define CU_FSUB 17
#define CU_FMUL 18
#define CU_FDIV 19
#define CU_FCMPL 20
#define CU_FCMPG 21
#define CU_I2F 22
#define CU_F2I 23
#define CU_LADD 32
#define CU_LSUB 33
#define CU_LMUL 34
#define CU_LDIV 35
#define CU_LREM 36
#define CU_LCMP 37
#define CU_LSHL 38
#define CU_LSHR 39
#define CU_LUSHR 40
#define CU_DADD 48
#define CU_DSUB 49
#define CU_DMUL 50
#define CU_DDIV 51
#define CU_DCMPL 52
#define CU_DCMPG 53
#define CU_F2D 54
#define CU_D2F 55
#define CU_I2D 56
#define CU_D2I 57
#define CU_L2D 58
#define CU_D2L 59
