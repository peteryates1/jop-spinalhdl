// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java.lang.reflect;

import com.jopdesign.sys.JVMHelp;

/** Arrays whose type is known only at run time (status item 224), as in Java 8. */
public final class Array {

	private Array() {
	}

	public static Object newInstance(Class<?> componentType, int length) throws NegativeArraySizeException {
		if (componentType == void.class) throw new IllegalArgumentException();
		if (length < 0) throw new NegativeArraySizeException();
		return JVMHelp.newArrayOf(componentType, length);
	}

	public static Object newInstance(Class<?> componentType, int... dimensions) throws IllegalArgumentException, NegativeArraySizeException {
		if (dimensions.length == 0 || dimensions.length > 255) throw new IllegalArgumentException();
		return nest(componentType, dimensions, 0);
	}

	private static Object nest(Class<?> componentType, int[] dimensions, int at) {
		int n = dimensions[at];
		if (at == dimensions.length - 1) return newInstance(componentType, n);
		// The type of an element is that of an empty one.
		Class<?> element = componentType;
		for (int i = at + 1; i < dimensions.length; ++i) element = newInstance(element, 0).getClass();
		Object[] all = (Object[]) newInstance(element, n);
		for (int i = 0; i < n; ++i) all[i] = nest(componentType, dimensions, at + 1);
		return all;
	}

	private static IllegalArgumentException not(Object array) {
		if (array == null) throw new NullPointerException();
		return new IllegalArgumentException("Argument is not an array");
	}

	private static IllegalArgumentException mismatch() {
		return new IllegalArgumentException("argument type mismatch");
	}

	public static int getLength(Object array) throws IllegalArgumentException {
		if (array instanceof Object[]) return ((Object[]) array).length;
		if (array instanceof boolean[]) return ((boolean[]) array).length;
		if (array instanceof byte[]) return ((byte[]) array).length;
		if (array instanceof char[]) return ((char[]) array).length;
		if (array instanceof short[]) return ((short[]) array).length;
		if (array instanceof int[]) return ((int[]) array).length;
		if (array instanceof long[]) return ((long[]) array).length;
		if (array instanceof float[]) return ((float[]) array).length;
		if (array instanceof double[]) return ((double[]) array).length;
		throw not(array);
	}

	public static Object get(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof Object[]) return ((Object[]) array)[index];
		if (array instanceof boolean[]) return ((boolean[]) array)[index];
		if (array instanceof byte[]) return ((byte[]) array)[index];
		if (array instanceof char[]) return ((char[]) array)[index];
		if (array instanceof short[]) return ((short[]) array)[index];
		if (array instanceof int[]) return ((int[]) array)[index];
		if (array instanceof long[]) return ((long[]) array)[index];
		if (array instanceof float[]) return ((float[]) array)[index];
		if (array instanceof double[]) return ((double[]) array)[index];
		throw not(array);
	}

	/** A number may become a wider one, as in an assignment. */
	public static void set(Object array, int index, Object value) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof Object[]) {
			try {
				((Object[]) array)[index] = value;
			} catch (ArrayStoreException e) {
				throw new IllegalArgumentException("array element type mismatch");
			}
			return;
		}
		if (value instanceof Boolean) setBoolean(array, index, (Boolean) value);
		else if (value instanceof Byte) setByte(array, index, (Byte) value);
		else if (value instanceof Character) setChar(array, index, (Character) value);
		else if (value instanceof Short) setShort(array, index, (Short) value);
		else if (value instanceof Integer) setInt(array, index, (Integer) value);
		else if (value instanceof Long) setLong(array, index, (Long) value);
		else if (value instanceof Float) setFloat(array, index, (Float) value);
		else if (value instanceof Double) setDouble(array, index, (Double) value);
		else if (value == null) throw new NullPointerException();
		else throw mismatch();
	}

	public static boolean getBoolean(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof boolean[]) return ((boolean[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setBoolean(Object array, int index, boolean v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof boolean[]) ((boolean[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	public static byte getByte(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof byte[]) return ((byte[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setByte(Object array, int index, byte v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof byte[]) ((byte[]) array)[index] = v;
		else if (array instanceof short[]) ((short[]) array)[index] = v;
		else if (array instanceof int[]) ((int[]) array)[index] = v;
		else if (array instanceof long[]) ((long[]) array)[index] = v;
		else if (array instanceof float[]) ((float[]) array)[index] = v;
		else if (array instanceof double[]) ((double[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	public static char getChar(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof char[]) return ((char[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setChar(Object array, int index, char v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof char[]) ((char[]) array)[index] = v;
		else if (array instanceof int[]) ((int[]) array)[index] = v;
		else if (array instanceof long[]) ((long[]) array)[index] = v;
		else if (array instanceof float[]) ((float[]) array)[index] = v;
		else if (array instanceof double[]) ((double[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	public static short getShort(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof byte[]) return ((byte[]) array)[index];
		if (array instanceof short[]) return ((short[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setShort(Object array, int index, short v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof short[]) ((short[]) array)[index] = v;
		else if (array instanceof int[]) ((int[]) array)[index] = v;
		else if (array instanceof long[]) ((long[]) array)[index] = v;
		else if (array instanceof float[]) ((float[]) array)[index] = v;
		else if (array instanceof double[]) ((double[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	public static int getInt(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof byte[]) return ((byte[]) array)[index];
		if (array instanceof char[]) return ((char[]) array)[index];
		if (array instanceof short[]) return ((short[]) array)[index];
		if (array instanceof int[]) return ((int[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setInt(Object array, int index, int v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof int[]) ((int[]) array)[index] = v;
		else if (array instanceof long[]) ((long[]) array)[index] = v;
		else if (array instanceof float[]) ((float[]) array)[index] = v;
		else if (array instanceof double[]) ((double[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	public static long getLong(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof byte[]) return ((byte[]) array)[index];
		if (array instanceof char[]) return ((char[]) array)[index];
		if (array instanceof short[]) return ((short[]) array)[index];
		if (array instanceof int[]) return ((int[]) array)[index];
		if (array instanceof long[]) return ((long[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setLong(Object array, int index, long v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof long[]) ((long[]) array)[index] = v;
		else if (array instanceof float[]) ((float[]) array)[index] = v;
		else if (array instanceof double[]) ((double[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	public static float getFloat(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof byte[]) return ((byte[]) array)[index];
		if (array instanceof char[]) return ((char[]) array)[index];
		if (array instanceof short[]) return ((short[]) array)[index];
		if (array instanceof int[]) return ((int[]) array)[index];
		if (array instanceof long[]) return ((long[]) array)[index];
		if (array instanceof float[]) return ((float[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setFloat(Object array, int index, float v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof float[]) ((float[]) array)[index] = v;
		else if (array instanceof double[]) ((double[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	public static double getDouble(Object array, int index) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof byte[]) return ((byte[]) array)[index];
		if (array instanceof char[]) return ((char[]) array)[index];
		if (array instanceof short[]) return ((short[]) array)[index];
		if (array instanceof int[]) return ((int[]) array)[index];
		if (array instanceof long[]) return ((long[]) array)[index];
		if (array instanceof float[]) return ((float[]) array)[index];
		if (array instanceof double[]) return ((double[]) array)[index];
		if (array == null || !isArray(array)) throw not(array);
		throw mismatch();
	}

	public static void setDouble(Object array, int index, double v) throws IllegalArgumentException, ArrayIndexOutOfBoundsException {
		if (array instanceof double[]) ((double[]) array)[index] = v;
		else if (!isArray(array)) throw not(array);
		else throw mismatch();
	}

	private static boolean isArray(Object o) {
		if (o instanceof Object[]) return true;
		return o instanceof boolean[] || o instanceof byte[] || o instanceof char[] || o instanceof short[] || o instanceof int[] || o instanceof long[] || o instanceof float[] || o instanceof double[];
	}
}
