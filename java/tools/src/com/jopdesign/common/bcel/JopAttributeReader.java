// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.
package com.jopdesign.common.bcel;

import org.apache.bcel.classfile.Attribute;
import org.apache.bcel.classfile.ConstantPool;

import java.io.DataInputStream;

/**
 * Reads one kind of attribute into JOP's own class for it. BCEL 5.2's
 * {@code AttributeReader}, which BCEL 6 deprecates; JOP's readers are
 * registered with {@link Bcel5Attributes}, not with BCEL.
 */
public interface JopAttributeReader {

    /**
     * @param nameIndex the attribute's name in the constant pool
     * @param length the length of its bytes, after the name and length fields
     * @param in its bytes
     * @return the attribute, or null if it cannot be read
     */
    Attribute createAttribute(int nameIndex, int length, DataInputStream in, ConstantPool cp);
}
