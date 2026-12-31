// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package com.jopdesign.sys;

public class JVM {
	static void f_nop() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_aconst_null() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iconst_m1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iconst_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iconst_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iconst_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iconst_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iconst_4() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iconst_5() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lconst_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lconst_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fconst_0() { JVMHelp.noim(); /* jvm.asm */ }
	static int f_fconst_1() { 
		return 0x3f800000;
	}
	static int f_fconst_2() { 
		return 0x40000000;
	}
	static void f_dconst_0() { JVMHelp.noim();}
	static long f_dconst_1() { 
		return 0x3ff0000000000000L;
	}
	static void f_bipush() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_sipush() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ldc() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ldc_w() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ldc2_w() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_aload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iload_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iload_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iload_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iload_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lload_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lload_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lload_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lload_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fload_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fload_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fload_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fload_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dload_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dload_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dload_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dload_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_aload_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_aload_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_aload_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_aload_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iaload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_laload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_faload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_daload() { JVMHelp.noim();}
	static void f_aaload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_baload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_caload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_saload() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_istore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lstore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fstore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dstore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_astore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_istore_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_istore_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_istore_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_istore_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lstore_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lstore_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lstore_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lstore_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fstore_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fstore_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fstore_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fstore_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dstore_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dstore_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dstore_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dstore_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_astore_0() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_astore_1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_astore_2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_astore_3() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iastore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lastore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_fastore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dastore() { JVMHelp.noim();}
	static void f_aastore(int ref, int index, int value) {
		// Covariant store check. `Object[] o = new Foo[1]; o[0] = new Bar();`
		// type-checks at compile time and must throw at run time; JOP could not
		// check it at all before the element class was recorded (item 26).
		//
		// Inlined fast path, because aastore is hot and a helper call is ~142
		// cycles: a 1-D reference array whose element class is exactly the
		// value's class, which is what almost every store looks like. Three
		// reads and no call. Anything else goes to arrayStoreOk.
		if (value != 0) {
			int desc = Native.rdMem(ref + GC.OFF_ELEM);
			int elem = desc & JVMHelp.ARRAY_ELEM_MASK;
			boolean ok = desc == 0;
			if (!ok && (desc >>> JVMHelp.ARRAY_DIM_SHIFT) == 1 && elem >= 16
					&& Native.rdMem(value + GC.OFF_TYPE) == GC.IS_OBJ
					&& Native.rdMem(value + GC.OFF_MTAB_ALEN)
							- Const.CLASS_HEADR == elem) {
				ok = true;
			}
			if (!ok && !JVMHelp.arrayStoreOk(ref, value)) {
				{ Internal.renew(JVMHelp.ASExc); throw JVMHelp.ASExc; }
			}
		}
		synchronized (GC.mutex) {
			// snapshot-at-beginning barrier
			int oldVal = Native.arrayLoad(ref, index);
			// THE SAME HANDLE-RANGE SCREEN AS THE OTHER TWO BARRIERS -- item
			// 141. This was the THIRD open-coded push to the grey list, and it
			// was missed when the other two were fixed: the item recorded "it
			// was a fourth path" and stopped enumerating, so this one kept the
			// unscreened test.
			//
			// It matters because a String LITERAL lives BELOW mem_start (item
			// 136 gives it a real OFF_TYPE but not a heap address), and under
			// that layout an overwritten literal passes both original terms --
			// its OFF_SPACE word is 0, which never equals toSpace (1 or 2), and
			// for "" the OFF_GREY word is the char[] length, legitimately 0.
			// The push then writes GC.grayList over the literal's array length
			// and hands the collector an address it must not trace.
			//
			// Inline, and it calls nothing: GC.push() would take GC.mutex,
			// which this block already holds and which is NOT reentrant.
			if (oldVal != 0
				&& oldVal >= GC.mem_start && oldVal < GC.handleEnd
				&& (oldVal & 0x7) == 0
				&& Native.rdMem(oldVal+GC.OFF_SPACE) != GC.toSpace
				&& Native.rdMem(oldVal+GC.OFF_GREY)==0) {
				// Mark grey
				Native.wrMem(GC.grayList, oldVal+GC.OFF_GREY);
				GC.grayList = oldVal;			
			}				
			Native.arrayStore(ref, index, value);
		}
	}
	static void f_bastore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_castore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_sastore() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_pop() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_pop2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dup() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dup_x1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dup_x2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dup2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dup2_x1() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dup2_x2() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_swap() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iadd() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_ladd(int ah, int al, int bh, int bl) {

		int carry = ((al>>>1) + (bl>>>1) + (al & bl & 1)) >>> 31;
		return Native.makeLong(ah+bh+carry, al+bl);
	}
	static int f_fadd(int a, int b) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.float_add(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_dadd(long a, long b) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.double_add(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static void f_isub() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lsub(long a, long b) {
		return a + (~b) + 1;
	}
	static int f_fsub(int a, int b) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.float_sub(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_dsub( long a, long b) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.double_sub(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static void f_imul() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lmul(long a, long b) {
		boolean positive = true;
		if (a < 0) {
			a = -a;
			positive = false;
		}
		if (b < 0) {
			b = -b;
			positive = !positive;
		}
		long aa = a;
		long res = 0;
		for (int i = 0; i < 64; i = i + 8) // @WCA loop=8
		{
			long bb = b;
			int am = ((int) aa) & 0x000000FF;
			for (int j = 0; j < 64; j = j + 8) // @WCA loop=8
			{
				int bm = ((int) bb) & 0x000000FF;
				long sres = 0;
				if (i + j < 64)
					sres = Native.makeLong(0, am * bm) << (i + j);
				res += sres;
				bb = bb >>> 8;
			}
			aa = aa >>> 8;
		}
		if (!positive)
			res = -res;
		return res;
	}
	static int f_fmul(int a, int b) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.float_mul(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_dmul(long a, long b) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.double_mul(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_idiv(int a, int b) {
		if (b == 0) {
			// division by zero exception
			{ Internal.renew(JVMHelp.ArithExc); throw JVMHelp.ArithExc; }
		}
		if (b == 0x80000000) {
			if (a == 0x80000000)
				return 1;
			else
				return 0;
		}
		boolean neg = false;
		if (a < 0) {
			neg = true;
			a = -a;
		}
		if (b < 0) {
			neg = !neg;
			b = -b;
		}
		int c = 0;
		int r = 0;
		for (int i = 0; i < 32; ++i) { // @WCA loop=32
			c <<= 1;
			r <<= 1;
			if (a < 0) {
				r |= 1;
			}
			a <<= 1;
			// r < 2b, so it can reach 2^31, which is negative as a signed
			// number and still >= b: compare it unsigned (status item 183).
			if (r < 0 || r >= b) {
				r -= b;
				c |= 1;
			}
		}
		if (neg) {
			c = -c;
		}
		return c;
	}
	static  long f_ldiv(long a, long b) {
		if (b==0) {
			// division by zero exception
			{ Internal.renew(JVMHelp.ArithExc); throw JVMHelp.ArithExc; }
		}
		if(b==0x8000000000000000L) {
			if(a==0x8000000000000000L) return 1;
			else return 0;
		}
		boolean neg = false;
		if (a<0) {
			neg = true;
			a = -a;
		}
		if (b<0) {
			neg = !neg;
			b = -b;
		}
		long c = 0;
		long r = 0;
		for (int i=0; i<64; ++i) { // @WCA loop=64 
			c <<= 1;
			r <<= 1;
			if (a < 0) {
				r |= 1;
			}
			a <<= 1;
			if ((r-1)>=(b-1)) //over/underflow problem - other testcases??
			{
				r -= b;
				c |= 1;
			}
		}
		if (neg) {
			c = -c;
		}
		return c;	
	}
	static int f_fdiv(int a, int b) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.float_div(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_ddiv(long a, long b) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.double_div(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_irem(int a, int b) {
		if (b==0) {
			// division by zero exception
			{ Internal.renew(JVMHelp.ArithExc); throw JVMHelp.ArithExc; }
		}
		if(b==0x80000000) {
			if(a==0x80000000) return 0;
			else return a;
		}
		boolean neg = false;
		if (a<0) {
			neg = true;
			a = -a;
		}
		if (b<0) {
			b = -b;
		}
		int r = 0;
		for (int i=0; i<32; ++i) { // @WCA loop=32
			r <<= 1;
			if (a < 0) {
				r |= 1;
			}
			a <<= 1;
			// r < 2b, so it can reach 2^31, which is negative as a signed
			// number and still >= b: compare it unsigned (status item 183).
			if (r < 0 || r >= b) {
				r -= b;
			}
		}
		if (neg) {
			r = -r;
		}
		return r;
	}
	static long f_lrem(long a, long b) {
		if (b==0) {
			// division by zero exception
			{ Internal.renew(JVMHelp.ArithExc); throw JVMHelp.ArithExc; }
		}
		if(b==0x8000000000000000L) {
			if(a==0x8000000000000000L) return 0;
			else return a;
		}
		boolean neg = false;
		if (a<0) {
			neg = true;
			a = -a;
		}
		if (b<0) {
			b = -b;
		}
		long r = 0;
		for (int i=0; i<64; ++i) { // @WCA loop=64
			r <<= 1;
			if (a < 0) {
				r |= 1;
			}
			a <<= 1;
			// r < 2b, so it can reach 2^63, which is negative as a signed
			// number and still >= b: compare it unsigned (status item 183).
			if (r < 0 || r >= b) {
				r -= b;
			}
		}
		if (neg) {
			r = -r;
		}
		return r;
	}
	static int f_frem(int a, int b) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.float_rem(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_drem(long a, long b) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.double_rem(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static void f_ineg() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lneg(long a) {
		return ~a+1;
	}
	static int f_fneg(int a) { 
		return a ^ 0x80000000;
	}
	static long f_dneg(long a) {
		return a ^ 0x8000000000000000L;
	}
	static void f_ishl() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lshl(int ah, int al, int cnt) {
		cnt &= 0x3F;
		if ((cnt == 0))
			return Native.makeLong(ah, al);
		if (cnt > 31) {
			ah = al << (cnt - 32);
			al = 0;
		} else {
			ah = ah << cnt;
			ah += al >>> (32 - cnt);
			al = al << cnt;
		}
		return Native.makeLong(ah, al);
	}
	static void f_ishr() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lshr(int ah, int al, int cnt) {
		cnt &= 0x3F;
		if (cnt == 0)
			return Native.makeLong(ah, al);
		if (cnt > 31) {
			al = ah >> (cnt - 32);
			if (ah < 0)
				ah = -1;
			else
				ah = 0;
		} else {
			al = al >>> cnt;
			al += ah << (32 - cnt);
			ah = ah >> cnt;
		}
		return Native.makeLong(ah, al);
	}
	static void f_iushr() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lushr(int ah, int al, int cnt) {
		cnt &= 0x3F;
		if ((cnt==0)) return Native.makeLong(ah, al);	
		if (cnt>31) {
			al = ah >>> (cnt-32);
			ah = 0;
		} else {
			al = al >>> cnt;
			al += ah << (32-cnt);
			ah = ah >>> cnt;
		}
		return Native.makeLong(ah, al);
	}
	static void f_iand() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_land(int ah, int al, int bh, int bl) {
		ah &= bh;
		al &= bl;
		return Native.makeLong(ah, al);
	}
	static void f_ior() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lor(int ah, int al, int bh, int bl) {
		ah |= bh;
		al |= bl;
		return Native.makeLong(ah, al);
	}
	static void f_ixor() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_lxor(int ah, int al, int bh, int bl) {
		ah ^= bh;
		al ^= bl;
		return Native.makeLong(ah, al);
	}
	static void f_iinc() { JVMHelp.noim(); /* jvm.asm */ }
	static long f_i2l(int a) {
		return Native.makeLong(a>>31, a);
	}
	static int f_i2f(int a) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.intToFloat(a);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_i2d(int a) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.intToDouble(a);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static void f_l2i() { JVMHelp.noim(); /* jvm.asm */ }
	static int f_l2f(long a) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.longToFloat(a);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_l2d(long a) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.longToDouble(a);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_f2i(int a) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.intValue(a);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_f2l(int a) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.longValue(a);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_f2d(int f) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.floatToDouble(f);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_d2i(long d) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.intValue(d);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static long f_d2l(long d) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.longValue(d);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_d2f(long d) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.doubleToFloat(d);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_i2b(int a) {
		a &= 0xff;
		if ((a & 0x80)!=0) {
			a |= 0xffffff00;
		}
		return a;
	}
	static void f_i2c() { JVMHelp.noim(); /* jvm.asm */ }
	static int f_i2s(int a) {
		a &= 0xffff;
		if ((a&0x8000) != 0) {
			a |= 0xffff0000;
		}
		return a;
	}
	static int f_lcmp(int ah, int al, int bh, int bl) {
		// overflow, underflow, if a and b have different signs
		if ((ah >= 0) && (bh < 0))
			return 1;
		if ((ah < 0) && (bh >= 0))
			return -1;
		// I didn't have it in my first implementation
		long a = Native.makeLong(ah, al) - Native.makeLong(bh, bl);
		al = (int) a;
		ah = (int) (a >>> 32);
		if ((ah | al) == 0)
			return 0;
		if (ah >= 0) {
			return 1;
		} else {
			return -1;
		}
	}
	static int f_fcmpl(int a, int b) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.float_cmpl(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_fcmpg(int a, int b) {
		if (Const.SUPPORT_FLOAT) {
			return SoftFloat32.float_cmpg(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_dcmpl(long a, long b) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.double_cmpl(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static int f_dcmpg(long a, long b) {
		if (Const.SUPPORT_DOUBLE) {
			return SoftFloat64.double_cmpg(a, b);
		} else {
			JVMHelp.noim();
			return 0;
		}
	}
	static void f_ifeq() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ifne() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_iflt() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ifge() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ifgt() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ifle() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_icmpeq() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_icmpne() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_icmplt() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_icmpge() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_icmpgt() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_icmple() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_acmpeq() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_if_acmpne() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_goto() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jsr() { JVMHelp.noim();}
	static void f_ret() { JVMHelp.noim();}
	static void f_tableswitch(int idx) {
		int i;
		int sp = Native.getSP();			// sp of ();
		int pc = Native.rdIntMem(sp-3)-1;	// one to high
		i = Native.rdIntMem(sp);			// mp
		int start = Native.rdMem(i)>>>10;	// address of method

		// memory is addressed in 32 bit words!
		i = (pc>>>2)+1+start;	// points to default word

		int low = Native.rdMem(i+1);

		// if (idx<low || idx>high) {
		if (idx<low || idx>Native.rdMem(i+2)) {
			pc += Native.rdMem(i);		// default case
		} else {
			pc += Native.rdMem(i+3+idx-low);
		}
		Native.wrIntMem(pc, sp-3);
	}
	static void f_lookupswitch(int key) {
		int i, j;
		int sp = Native.getSP();			// sp of ();
		int pc = Native.rdIntMem(sp-3)-1;	// one to high
		i = Native.rdIntMem(sp);			// mp
		int start = Native.rdMem(i)>>>10;	// address of method
		// memory is addressed in 32 bit words!
		i = (pc>>>2)+1+start;	// points to default word
		int off = Native.rdMem(i);	// default offset
		int cnt = Native.rdMem(i+1);
		i += 2;						// point to pairs
		for (j=0; j<cnt; ++j) {
			if (Native.rdMem(i+(j<<1)) == key) {
				off = Native.rdMem(i+(j<<1)+1);		// found match
				break;
			}
		}
		Native.wrIntMem(pc+off, sp-3);
	}
	static void f_ireturn() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_lreturn() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_freturn() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_dreturn() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_areturn() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_return() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_getstatic() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_putstatic() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_getfield() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_putfield() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_invokevirtual() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_invokespecial() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_invokestatic() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_invokeinterface() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_unused_ba() { JVMHelp.noim();}
	static int f_new(int cons) {
		return GC.newObject(cons);
	}
	static int f_newarray(int count, int type) {
		// A 1-D primitive array: descriptor is (1 << 24) | atype.
		return JVMHelp.newArrayDesc(count, type,
				(1 << JVMHelp.ARRAY_DIM_SHIFT) | type);
	}
	static int f_anewarray(int count, int cons) {
		// cons is the COMPONENT type: a class address for `new Foo[n]`, or an
		// array descriptor for `new int[n][]`. Adding one to the dim field
		// promotes either uniformly, because a plain class address has dim 0.
		// It used to be discarded — "should be different for the GC!!!" — which
		// is why checkcast could not decide reference arrays.
		return JVMHelp.newArrayDesc(count, GC.IS_REFARR,
				cons + (1 << JVMHelp.ARRAY_DIM_SHIFT));
	}
	static void f_arraylength() { JVMHelp.noim(); /* jvm.asm */ }
	static Throwable f_athrow(Throwable t) {
		// HOLD INTERRUPTS FOR THE UNWIND, and release the hold where it ends if
		// no monitor is held (the lock count, RAM_LOCKCNT, is 0) -- inline at
		// both ends, as a method here would shift the bytecode dispatch. The release is ALSO what ends the
		// hold a hardware exception sets (status items 186, 196): Sys holds
		// interrupts when it raises one, and without the release a caught
		// NullPointerException or bounds exception leaves them held for good
		// (JopExcIntSim goes red). The program's own enable (IO_INT_ENA) is
		// never touched, so a program that had interrupts off still has them
		// off.
		//
		// This was Native.lock(0)/unlock(0), the monitor microcode, which has
		// the same effect on the hold through the lock count. But under IHLU a
		// lock on 0 needs a lock slot, so an IllegalMonitorStateException for a
		// FULL lock table could never be thrown: its own athrow asked for a
		// slot, raised EXC_MON again, and recursed until the stack was gone
		// (status item 192, LockTableFull). Under CmpSync it was the global
		// lock, which stopped every other core for the length of the unwind;
		// nothing here needs that -- the walk reads only this core's stack and
		// the immutable method structures.
		Native.wr(1, Const.IO_INT_HOLD);
		// ATHROW OF NULL THROWS NullPointerException (JVMS 6.5; status item
		// 219, ThrowNullTest). The walk below matches handlers with
		// f_instanceof, which is 0 for null, so until 2026-12-25 only a
		// catch-all handler caught `throw null`, and what it caught was null.
		// JVMHelp.NPExc is the microcode's own NullPointerException; before
		// JVMHelp.init it is null too, as it is for the microcode. A statement,
		// not a method: JVM's methods are the bytecode dispatch table.
		if (t == null) Internal.renew(t = JVMHelp.NPExc);
		int i, j;
		// get frame pointer
		int fp = Native.getSP()-4;
		// For a run of tests, who it comes from (Trace, status item 244).
		if (Trace.frames != null && Trace.last != Native.toInt(t)) {
			Trace.last = Native.toInt(t);
			int n = 0;
			int f = fp;
			while (f > JVMHelp.stackBottomFp && n < Trace.frames.length) {
				j = Native.rdIntMem(f+4);
				Trace.frames[n++] = (Native.rdMem(j) >>> 10 << 2) + Native.rdIntMem(f+1) - 1;
				i = Native.rdMem(j+1);
				i = Native.rdIntMem(f+2) + (i & 0x1f) + ((i >>> 5) & 0x1f);
				if (i >= f) break;		// as below: a stack descends
				f = i;
			}
			Trace.depth = n;
		}
		while (fp > JVMHelp.stackBottomFp) {
			// save frame information
			int pc = Native.rdIntMem(fp+1)-1; // correct one-off
			int vp = Native.rdIntMem(fp+2);
			int cp = Native.rdIntMem(fp+3);
			int mp = Native.rdIntMem(fp+4);
			// locate exception table
			i = Native.rdMem(mp);
			int tabstart = (i >>> 10) + (i & 0x3ff);
			i = Native.rdMem(tabstart);
			int tablen = i & 0xffff;
			int isSync = i & 0x10000;
			int isStat = i & 0x20000;
			// search exception table
			for (j = tabstart+1; j < tabstart+1+(tablen<<1); j+=2) {
				// extract table entry
				i = Native.rdMem(j);
				int begin = i >> 16;
				int end = i & 0xffff;
				i = Native.rdMem(j+1);
				int target = i >> 16;
				int type = i & 0xffff;
				// check if applicable
				if (pc >= begin && pc < end) {
					if (type == 0
						|| f_instanceof(Native.toInt(t), Native.rdMem(cp+type)) != 0) {
						// compute correct stack pointer
						i = Native.rdMem(mp+1);
						int sp = vp + (i & 0x1f) + ((i >>> 5) & 0x1f) + 4;
						// fake return frame
						Native.wrIntMem(sp, fp+0);
						Native.wrIntMem(target, fp+1);
						// RELEASE BEFORE setSP, never after (status item 189).
						// After setSP(fp+4) this method's own locals -- t
						// among them -- lie ABOVE the stack pointer, so
						// anything pushed there overwrites them: the
						// release's arguments land in exactly t's slot. The
						// hardware survived that only because its top two
						// stack words are registers and they never reached
						// stack RAM; JopSim keeps the whole stack in one
						// array and returned null (DoAll stopped at
						// Except.throw3). Releasing first leaves nothing
						// between setSP and `aload t; areturn`, as before:
						// an interrupt after the release but before setSP
						// lands above this frame, which is harmless.
						if (Native.rdIntMem(Const.RAM_LOCKCNT) == 0) Native.wr(0, Const.IO_INT_HOLD);
						// return with faked frame
						Native.setSP(fp+4);
						return t;
					}
				}
			}
			// do monitorexit if necessary
			if (isSync != 0) {
				// what the method locked (InsertSynchronized): `this`, its first
				// argument, or its class's object, just before the class struct that
				// the constant pool refers back to
				i = isStat != 0 ? Native.rdMem(cp+Const.CP_CLASS) + Const.CLASS_OBJECT : Native.rdIntMem(vp);
 				Native.unlock(i);
			}
			// go up one frame
			i = Native.rdMem(mp+1);
			int next = vp + (i & 0x1f) + ((i >>> 5) & 0x1f);
			// A stack descends. `next` is computed from frame words that an
			// exception-time fault may have corrupted, and nothing forced it to
			// decrease, so a bad frame spun this unwind forever WITH THE GLOBAL
			// LOCK HELD. Give up and report instead.
			if (next >= fp) break;
			fp = next;
		}
		// RELEASE THE HOLD BEFORE REPORTING, as a caught exception does.
		//
		// Until item 192 this released the global lock (`Native.lock(0)` at
		// the top). It used to say "no need to unlock if we're about to crash
		// anyway", which is true on one core and fatal on SMP: CmpSync halted
		// every non-owner while it was held, so an uncaught exception on ANY
		// core stopped the whole cluster. f_athrow no longer takes that lock.
		if (Native.rdIntMem(Const.RAM_LOCKCNT) == 0) Native.wr(0, Const.IO_INT_HOLD);
		// REPORT FROM THE BOTTOM OF THE STACK, without a stack cache (status
		// item 198). The report -- printing, then the frame trace -- goes
		// deeper than the walk above. After a StackOverflowError, which since
		// item 198 is unwound on top of the overflowed stack, it ran past the
		// RAM's top into the microcode scratch and hung after "saved sp=". The
		// program ends here, so the frames below are not needed again: keep
		// what the report uses in statics, move SP to the bottom, and report
		// from there. The trace still reads the frames up where they are.
		// (The helpers live in JVMHelp: JVM's methods are the bytecode
		// dispatch table, in bytecode order, and a method added here shifts it.)
		if (Const.STACK_CACHE == 0) {
			JVMHelp.uncaught = t;
			JVMHelp.uncaughtSp = Native.getSP();
			Native.setSP(JVMHelp.stackBottomFp + 4);
			JVMHelp.reportUncaught();
		}
		JVMHelp.reportUncaught(t, Native.getSP());
		return t;
	}
	static int f_checkcast(int objref, int cons) {
		if (objref==0) {
			return objref;
		}
		int type = Native.rdMem(objref+GC.OFF_TYPE);
		if (type != GC.IS_OBJ || (cons >>> JVMHelp.ARRAY_DIM_SHIFT) != 0) {
			if (JVMHelp.arrayCastOk(objref, type, cons)) {
				return objref;
			}
			{ Internal.renew(JVMHelp.CCExc); throw JVMHelp.CCExc; }
		}
		int p = Native.rdMem(objref+GC.OFF_MTAB_ALEN);	// ptr to MTAB
		p -= Const.CLASS_HEADR;							// start of class info
		// check against interface
		int ifidx = Native.rdMem(cons+Const.CLASS_SUPER);
		if (ifidx < 0) {
			int iftab = Native.rdMem(p+Const.CLASS_IFTAB);
			if (iftab == 0) {
				// the class does not implement any interface
				{ Internal.renew(JVMHelp.CCExc); throw JVMHelp.CCExc; }
			} else {
				// check if the appropriate bit is set
				int i = Native.rdMem(iftab-((-ifidx+31)>>>5));
				if (((i >>> (~ifidx & 0x1f)) & 1) != 0) {
					return objref;
				} else {
					{ Internal.renew(JVMHelp.CCExc); throw JVMHelp.CCExc; }
				}
			}
		}
		// search for superclass
		for (;;) {
			// always check this bound with TypeGraphTool!
			if (p==cons) { // @WCA loop <= 5
				return objref;
			} else {
				p = Native.rdMem(p+Const.CLASS_SUPER);	// super class ptr
				if (p==0) { Internal.renew(JVMHelp.CCExc); throw JVMHelp.CCExc; }
			}
		}		
	}
	static int f_instanceof(int objref, int cons) {
		if (objref==0) {
			return 0;
		}
		// Same array screen as f_checkcast — see arrayCastOk. This path is also
		// how catch clauses are matched (f_athrow), so a garbage walk here was
		// reachable from exception dispatch.
		int type = Native.rdMem(objref+GC.OFF_TYPE);
		if (type != GC.IS_OBJ || (cons >>> JVMHelp.ARRAY_DIM_SHIFT) != 0) {
			return JVMHelp.arrayCastOk(objref, type, cons) ? 1 : 0;
		}
		int p = Native.rdMem(objref+GC.OFF_MTAB_ALEN);	// handle indirection
		p -= Const.CLASS_HEADR;							// start of class info
		// check against interface
		int ifidx = Native.rdMem(cons+Const.CLASS_SUPER);
		if (ifidx < 0) {
			int iftab = Native.rdMem(p+Const.CLASS_IFTAB);
			if (iftab == 0) {
				// the class does not implement any interface
				return 0;
			} else {
				// check if the appropriate bit is set
				int i = Native.rdMem(iftab-((-ifidx+31)>>>5));
				return (i >>> (~ifidx & 0x1f)) & 1;
			}
		}
		// search for superclass
		for (;;) {
			// always check this bound with TypeGraphTool!
			if (p==cons) { // @WCA loop <= 5
				return 1;
			} else {
				p = Native.rdMem(p+Const.CLASS_SUPER);
				if (p==0) return 0;
			}
		}
	}
	static void f_monitorenter() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_monitorexit() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_wide() { JVMHelp.noim();}
	static int f_multianewarray() {
//		JVMHelp.wr("multianewarray - GC issue?");
//		JVMHelp.wr("\r\n");
		//
		// be careful! We have to manipulate the stack frame.
		// If the layout changes we have to change this method.
		//
		int ret = 0;
		int i, j;
		int sp = Native.getSP();			// sp after call of f_multi();
		int fp = sp-4;		// first frame point is easy, since last sp points to the end of the frame
		// pc points to the next byte - the first index byte
		int pc = Native.rdIntMem(fp+1);
		int cp = Native.rdIntMem(fp+3);
		int mp = Native.rdIntMem(fp+4);
		int start = Native.rdMem(mp)>>>10;	// address of method
		// memory is addressed in 32 bit words!
		// get index into cpool and array type
		j = Native.rdMem(start+(pc>>2));
		for (i=(pc&0x03); i<3; ++i) j >>= 8;
		j &= 0xff;
		j <<= 8;
		++pc;
		int type = Native.rdMem(start+(pc>>2));
		for (i=(pc&0x03); i<3; ++i) type >>= 8;
		type &= 0xff;
		type += j;
		type += cp;
		type = Native.rdMem(type);
		// The cp entry holds a primitive array type code (4..11) when the
		// element type is primitive, and 0 when it is a reference — there is no
		// primitive code for that case. Passing the 0 straight to f_newarray
		// below created every inner array with OFF_TYPE = IS_OBJ, so the GC
		// could neither compute its size (it dereferenced the length as a method
		// table) nor scan its elements as references: a handler stored in
		// JVMHelp.ih[core][nr] (new Runnable[cpus][NUM_INTERRUPTS]) was invisible
		// to the collector. Reference arrays use type 1, as f_anewarray does.
		// No 'type == 0 -> IS_REFARR' fixup any more: `type` is a descriptor
		// now, and multiNew derives each level's GC type from its own
		// dimensionality and the element code.
		++pc;	// now to dimensions
		int dim = Native.rdMem(start+(pc>>2));
		for (i=(pc&0x03); i<3; ++i) dim >>= 8;
		dim &= 0xff;
		// correct pc to point to the next instruction
		Native.wrIntMem(pc+1, fp+1);
		// int vp = Native.rdIntMem(fp+2);
		// sp is now the previous sp
		sp = Native.rdIntMem(fp);
		sp -= dim;		// correct the sp
		Native.wrIntMem(sp, fp);
		// Any number of dimensions, built by JVMHelp.multiNew. This was
		// hardcoded to exactly 2 and printed "dimensions not supported" for
		// anything else, so `new int[a][b][c]` was an unimplemented trap.
		//
		// The constant-pool code is the INNERMOST element type — for "[[[I" it
		// is 10, because JOPizer derives it from the last two characters of the
		// class name. Every level above the innermost is a reference array
		// regardless. Getting that wrong at two levels was `78cc968`; multiNew
		// has to get it right at all of them.
		if (dim < 1 || dim > JVMHelp.MAX_ARRAY_DIM) {
			System.out.print(dim);
			System.out.println(" dimensions not supported");
			JVMHelp.noim();
		}
		// `type` is the array descriptor (dim << 24) | elem for this array
		// class. Its dim is the dimensionality of the TYPE, which can exceed
		// the operand: `new int[a][b][]` is `multianewarray [[[I 2`, three
		// dimensions but only two levels allocated.
		int descDim = type >>> JVMHelp.ARRAY_DIM_SHIFT;
		int elem = type & JVMHelp.ARRAY_ELEM_MASK;
		if (descDim < dim) {
			descDim = dim;      // unresolvable descriptor: assume fully allocated
		}
		return JVMHelp.multiNew(0, dim, descDim, elem, sp);
	}
	static void f_ifnull() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_ifnonnull() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_goto_w() { JVMHelp.noim();}
	static void f_jsr_w() { JVMHelp.noim();}
	static void f_breakpoint() { JVMHelp.noim();}
	static void f_resCB() { JVMHelp.noim();}
	static void f_resCC() { JVMHelp.noim();}
	static void f_resCD() { JVMHelp.noim();}
	static void f_resCE() { JVMHelp.noim();}
	static void f_resCF() { JVMHelp.noim();}
	static void f_jopsys_null() { JVMHelp.noim();}
	static void f_jopsys_rd() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_wr() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_rdmem() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_wrmem() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_rdint() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_wrint() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_getsp() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_setsp() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_getvp() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_setvp() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_resDB() { JVMHelp.noim();}
	static void f_resDC() { JVMHelp.noim();}
	static void f_resDD() { JVMHelp.noim();}
	static void f_resDE() { JVMHelp.noim();}
	static void f_resDF() { JVMHelp.noim();}
	static void f_resE0() { JVMHelp.noim();}
	static void f_putstatic_ref(int val, int addr) {
		synchronized (GC.mutex) {
		// snapshot-at-beginning barrier
			int oldVal = Native.getStatic(addr);
			// Is it white?
			// SCREEN THE CANDIDATE AGAINST THE HANDLE AREA -- status item 141.
			// GC.pushFast/push/pushYoung all do this and say so at GC.java:146;
			// this barrier open-codes the push and skipped it, so any reference
			// below mem_start -- every link-time String literal, for instance --
			// reached the write below and had GREY_END scribbled into
			// `ref + OFF_GREY`, i.e. into the program image.
			//
			// It was a silent no-op only by luck: +5 of a literal is a character
			// or the next literal's first word, so the `== 0` gate stayed shut.
			// Item 136's layout puts the char[] length there, which is 0 for "",
			// and the gate opened.
			//
			// Guard inline rather than calling GC.push: that takes GC.mutex,
			// which is already held here and is NOT reentrant.
			if (oldVal != 0
				&& oldVal >= GC.mem_start && oldVal < GC.handleEnd
				&& (oldVal & 0x7) == 0
				&& Native.rdMem(oldVal+GC.OFF_SPACE) != GC.toSpace
				&& Native.rdMem(oldVal+GC.OFF_GREY)==0) {
				// Mark grey
				Native.wrMem(GC.grayList, oldVal+GC.OFF_GREY);
				GC.grayList = oldVal;
			}				
		}
		Native.putStatic(val, addr);
	}
	static void f_resE2() { JVMHelp.noim();}
	static void f_putfield_ref(int ref, int value, int index) {
		synchronized (GC.mutex) {
			// snapshot-at-beginning barrier
			int oldVal = Native.getField(ref, index);
			// Is it white?
			// SCREEN THE CANDIDATE AGAINST THE HANDLE AREA -- status item 141.
			// GC.pushFast/push/pushYoung all do this and say so at GC.java:146;
			// this barrier open-codes the push and skipped it, so any reference
			// below mem_start -- every link-time String literal, for instance --
			// reached the write below and had GREY_END scribbled into
			// `ref + OFF_GREY`, i.e. into the program image.
			//
			// It was a silent no-op only by luck: +5 of a literal is a character
			// or the next literal's first word, so the `== 0` gate stayed shut.
			// Item 136's layout puts the char[] length there, which is 0 for "",
			// and the gate opened.
			//
			// Guard inline rather than calling GC.push: that takes GC.mutex,
			// which is already held here and is NOT reentrant.
			if (oldVal != 0
				&& oldVal >= GC.mem_start && oldVal < GC.handleEnd
				&& (oldVal & 0x7) == 0
				&& Native.rdMem(oldVal+GC.OFF_SPACE) != GC.toSpace
				&& Native.rdMem(oldVal+GC.OFF_GREY)==0) {
				// Mark grey
				Native.wrMem(GC.grayList, oldVal+GC.OFF_GREY);
				GC.grayList = oldVal;
			}				
		}
		Native.putField(ref, index, value);
	}
	static void f_resE4() { JVMHelp.noim();}
	static void f_resE5() { JVMHelp.noim();}
	static void f_resE6() { JVMHelp.noim();}
	static void f_resE7() { JVMHelp.noim();}
	static void f_jopsys_memcpy() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_getfield() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_jopsys_putfield() { JVMHelp.noim(); /* jvm.asm */ }
	static void f_resEB() { JVMHelp.noim();}
	static void f_resEC() { JVMHelp.noim();}
	static void f_resED() { JVMHelp.noim();}
	static void f_resEE() { JVMHelp.noim();}
	static void f_resEF() { JVMHelp.noim();}
	static void f_resF0() { JVMHelp.noim();}
	static void f_resF1() { JVMHelp.noim();}
	static void f_resF2() { JVMHelp.noim();}
	static void f_resF3() { JVMHelp.noim();}
	static void f_resF4() { JVMHelp.noim();}
	static void f_resF5() { JVMHelp.noim();}
	static void f_resF6() { JVMHelp.noim();}
	static void f_resF7() { JVMHelp.noim();}
	static void f_resF8() { JVMHelp.noim();}
	static void f_resF9() { JVMHelp.noim();}
	static void f_resFA() { JVMHelp.noim();}
	static void f_resFB() { JVMHelp.noim();}
	static void f_resFC() { JVMHelp.noim();}
	static void f_resFD() { JVMHelp.noim();}
	static void f_sys_noim() { JVMHelp.noim(); }
	static void f_sys_init() { JVMHelp.noim(); }
}
