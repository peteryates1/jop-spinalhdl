/*
  This file is part of JOP, the Java Optimized Processor
    see <http://www.jopdesign.com/>

  Copyright (C) 2001-2008, Martin Schoeberl (martin@jopdesign.com)

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU General Public License as published by
  the Free Software Foundation, either version 3 of the License, or
  (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

/*
 * Created on 30.07.2005
 *
 */
package jvm;

import jvm.math.*;
import jvm.obj.*;

/**
 * @author Martin Schoeberl (martin@jopdesign.com)
 *
 */
public class DoAll {

	public static void main(String[] args) {
		TestCase tc[] = {
				new Basic(),
				new Basic2(),
				new TypeMix(),
				new Static(),
				new Array(),
				new StringLiteral(),
				new ArrayTest2(),
				new ArrayTest3(),
				new ArrayMulti(),
				new Clinit(),
				new Clinit2(),
				new Iface(),
				new Conversion(),
				new FloatTest(),
				new StackManipulation(),
				new Imul(),
				new LongTest(),
				new LongField(),
				new MultiArray(),
				new Switch(),
				new InstanceCheckcast(),
				new Except(),
				new SystemCopy(),
				new CheckCast(),
				new Ifacmp(),
				new BranchTest1(),
				new BranchTest2(),
				new BranchTest3(),
				new Switch2(),
				new Logic1(),
				new Logic2(),
				new Logic3(),
				new InvokeSpecial(),
				new InvokeSuper(),
				new PutRef(),
				new NullPointer(),
				new NativeMethods(),

				// New arithmetic tests (no exceptions)
				new IntArithmetic(),
				new LongArithmetic(),
				new TypeConversion(),
				new ConstLoad(),

				// Exception tests
				new DivZero(),
				new AthrowTest(),
				new HwExceptionTest(),

				// Field type tests
				new IntField(),
				new ShortField(),
				new ByteField(),
				new CharField(),
				new BooleanField(),
				new FloatField(),
				new DoubleField(),
				new ObjectField(),

				// Class hierarchy tests
				new SuperTest(),
				new InstanceOfTest(),

				// Additional coverage tests
				new LongArrayBounds(),
				new FloatArray(),
				new DoubleArithmetic(),
				new LongStaticField(),

				// Bytecode injection tests
				new SwapTest(),

				// Link-time inlining (item 179): passes with it off and on
				new InlineTest(),
				new GeneralInlineTest(),
				new NullCheckInlineTest(),

				// Exception semantics (items 218, 219)
				new ExceptionHierarchyTest(),
				new ThrowNullTest(),
				new InterfaceMethodTest(),
				new StaticSyncTest(),

				// Regression tests
				new CachePersistence(),

				// String operations
				new StringConcat(),

				// JDK class library tests (Phases 1-4)
				new CollectionTest(),
				new WrapperTest(),
				new IoTest(),
				new MathTest(),

				// Phase 5 tests
				new ExtCollMinimal(),

				// Phase 7 tests
				new BigMathTest(),

				// Phase 8 tests
				new TextFormatTest(),

				// Phase 6 tests (Random may hang — needs investigation)
				// new UtilityTest(),

				// Phase 5 (heavy GC — last, may hang on constrained configs)
				// new ExtCollectionTest(),
		};

		// StringBufferTest: too cycle-intensive for BRAM sim (StringBuffer
		// creates many temporary objects). Run on SDRAM or FPGA targets.
		// DeepRecursion: runs from jvm.DeepAll, NOT from here. It needs ~250
		// stack words and the classic stack has 192 usable, so on a non-cache
		// config it overflows: EXC_SPOV is raised (items 133, 185) and, with no
		// room to recover there, reported uncaught -- the end of the suite.
		// The old comment here said "run via JopStackCacheSim which includes it
		// explicitly"; that sim ran DoAll, so each side pointed at the other and
		// the test ran nowhere (status item 133).
		
		// The count, so a harness can tell "every test passed" from "some never
		// printed": fpga/scripts/hw_verify.py requires this many `ok` lines.
		// Its own default was a hardcoded 66 that stayed 66 when the suite grew.
		System.out.println("DoAll: " + tc.length + " tests");

		for (int i=0; i<tc.length; ++i) {
			System.out.print(tc[i].toString());
			if (tc[i].test()) {
				System.out.println(" ok");
			} else {
				System.out.println(" failed!");
			}
		}
		
//		jbe.DoAll.main(args);
	}
}
