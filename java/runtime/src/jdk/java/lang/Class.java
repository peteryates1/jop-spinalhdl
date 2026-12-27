// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import java.io.Serializable;

import com.jopdesign.sys.Const;
import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.Native;

/**
 * A class as an object: Foo.class and getClass(), without reflection (status item 224).
 *
 * The linker writes one in the image just before a class's structure, at
 * Const.CLASS_OBJECT from it (JopClassInfo): for each class that a literal names, and
 * for every class if the program calls getClass(). An array type's is made here when it
 * is first asked for, since arrays have no structure.
 */
public final class Class<T> implements Serializable {

	private static final long serialVersionUID = 6439331877174428760L;

	private static final int DIM = 24;		// JVMHelp.ARRAY_DIM_SHIFT
	private static final int ELEM = (1 << DIM) - 1;
	private static final String CODES = "....ZCFDBSIJ";

	// The linker fills these by their names, and the object has room for these four.

	/** The address of the class's structure; for an array its descriptor, (dimensions << 24) |
	 *  element, where a primitive element is 4 to 11, and 12 is void; for a primitive type that alone. */
	int struct;
	/** The address of the name: its length, then two characters to a word. */
	private int text;
	/** The address of an enum's own static array of its constants, or 0. */
	private int values;
	/** The next one made here. */
	private Class<?> next;

	private static Class<?> made;

	private Class(int descriptor) {
		struct = descriptor;
	}

	/** An array type's, or a primitive one's. The linker calls it for String[].class. */
	static synchronized Class<?> ofArray(int descriptor) {
		Class<?> c = made;
		while (c != null && c.struct != descriptor) c = c.next;
		if (c == null) {
			c = new Class<Object>(descriptor);
			c.next = made;
			made = c;
		}
		return c;
	}

	private static Class<?> at(int struct) {
		return struct == 0 ? null : (Class<?>) JVMHelp.classObject(struct);
	}

	private static int above(int struct) {
		return Native.rdMem(struct + Const.CLASS_SUPER);	// 0 for Object, negative for an interface
	}

	/** The enum that a constant is of, which for one with a body is its superclass. */
	static Class<?> ofEnum(Enum<?> constant) {
		int s = JVMHelp.structOf(constant), of = Enum.class.struct;
		while (above(s) != of) s = above(s);
		return at(s);
	}

	public String getName() {
		if (isPrimitive()) return primitive(struct);
		if (!isArray()) {
			int n = Native.rdMem(text);
			char[] name = new char[n];
			for (int i = 0; i < n; ++i) name[i] = (char) (Native.rdMem(text + 1 + (i >> 1)) >>> ((i & 1) << 4));
			return new String(name);
		}
		StringBuilder s = new StringBuilder();
		for (int d = struct >>> DIM; d > 0; --d) s.append('[');
		int elem = struct & ELEM;
		if (elem < 16) return s.append(CODES.charAt(elem)).toString();
		return s.append('L').append(at(elem).getName()).append(';').toString();
	}

	private static String primitive(int code) {
		switch (code) {
			case 4: return "boolean";
			case 5: return "char";
			case 6: return "float";
			case 7: return "double";
			case 8: return "byte";
			case 9: return "short";
			case 10: return "int";
			case 11: return "long";
			default: return "void";
		}
	}

	/** Without its package and the class it is in. Those are read off the name. */
	public String getSimpleName() {
		if (isArray()) return getComponentType().getSimpleName() + "[]";
		String name = getName();
		int from = name.lastIndexOf('.') + 1, inner = name.lastIndexOf('$') + 1;
		if (inner > from) {
			from = inner;
			// a local class has a number before its name, an anonymous one a number alone
			while (from < name.length() && Character.isDigit(name.charAt(from))) ++from;
		}
		return name.substring(from);
	}

	public String toString() {
		return (isInterface() ? "interface " : isPrimitive() ? "" : "class ") + getName();
	}

	public boolean isArray() {
		return struct >>> DIM != 0;
	}

	public boolean isPrimitive() {
		return struct < 16;
	}

	public boolean isInterface() {
		return !isArray() && !isPrimitive() && above(struct) < 0;
	}

	public boolean isEnum() {
		return values != 0;
	}

	public Class<?> getComponentType() {
		if (!isArray()) return null;
		int of = struct - (1 << DIM);
		return of >>> DIM != 0 || of < 16 ? ofArray(of) : at(of);
	}

	@SuppressWarnings("unchecked")
	public Class<? super T> getSuperclass() {
		if (isArray()) return (Class<? super T>) (Object) Object.class;
		return isPrimitive() || isInterface() ? null : (Class<? super T>) at(above(struct));
	}

	public boolean isInstance(Object obj) {
		return !isPrimitive() && JVMHelp.instanceOf(obj, struct);
	}

	public boolean isAssignableFrom(Class<?> other) {
		return assignable(other.struct, struct);
	}

	private static boolean assignable(int from, int to) {
		if (from == to) return true;
		if (from < 16 || to < 16) return false;
		int more = (from >>> DIM) - (to >>> DIM), elem = to & ELEM;
		if (more < 0 || elem < 16) return false;
		if (above(elem) == 0) return more > 0 || (from & ELEM) >= 16;		// to Object, or an array of it
		if (more > 0) return at(elem) == (Object) Cloneable.class || at(elem) == (Object) Serializable.class;
		return (from & ELEM) >= 16 && JVMHelp.classAssignable(from & ELEM, elem);
	}

	@SuppressWarnings("unchecked")
	public T cast(Object obj) {
		if (obj != null && !isInstance(obj)) throw new ClassCastException();
		return (T) obj;
	}

	@SuppressWarnings("unchecked")
	public <U> Class<? extends U> asSubclass(Class<U> of) {
		if (!of.isAssignableFrom(this)) throw new ClassCastException(toString());
		return (Class<? extends U>) this;
	}

	public String getTypeName() {
		return isArray() ? getComponentType().getTypeName() + "[]" : getName();
	}

	/** An enum's constants, in a new array; null for any other class. */
	@SuppressWarnings("unchecked")
	public T[] getEnumConstants() {
		return values == 0 ? null : ((T[]) Native.toObject(Native.rdMem(values))).clone();
	}

	/** Assertions are off. */
	public boolean desiredAssertionStatus() {
		return false;
	}
}
