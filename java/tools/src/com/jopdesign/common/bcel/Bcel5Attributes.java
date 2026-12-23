// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.
package com.jopdesign.common.bcel;

import org.apache.bcel.classfile.Attribute;
import org.apache.bcel.classfile.Code;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.Field;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.classfile.Unknown;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Presents a class that BCEL 6 parsed the way BCEL 5.2 presented it, so the
 * linker sees the same attributes it always has (status item 213).
 *
 * <p>BCEL 5.2 parsed twelve attributes itself, {@link #KNOWN_TO_BCEL_5}. Every
 * other attribute went to the reader registered for its name, if any, and was
 * otherwise kept as {@link Unknown}. JOP registers its own readers for
 * annotations, {@code EnclosingMethod} and {@code StackMapTable}
 * ({@link CustomAttribute#registerDefaultReader()}), and its class model expects
 * their classes. BCEL 6 parses those attributes itself and consults a
 * registered reader only for names it does not know, so JOP's readers would
 * never run and every {@code instanceof} on their classes would quietly fail.
 *
 * <p>{@link #downgrade(JavaClass)} therefore rebuilds each attribute whose name
 * BCEL 5.2 did not know from its own bytes: through the reader registered here
 * for that name, or as {@link Unknown}. It must run on every class the linker
 * parses, before anything reads the class.
 */
public final class Bcel5Attributes {

    /** BCEL 5.2's {@code Constants.ATTRIBUTE_NAMES[0 .. KNOWN_ATTRIBUTES-1]}. */
    private static final Set<String> KNOWN_TO_BCEL_5 = new HashSet<String>(Arrays.asList(
            "SourceFile", "ConstantValue", "Code", "Exceptions", "LineNumberTable",
            "LocalVariableTable", "InnerClasses", "Synthetic", "Deprecated", "PMGClass",
            "Signature", "StackMap"));

    private static final Map<String, JopAttributeReader> READERS =
            new HashMap<String, JopAttributeReader>();

    private Bcel5Attributes() {
    }

    /** Where BCEL 5.2's {@code Attribute.addAttributeReader} was called. */
    public static void addReader(String name, JopAttributeReader reader) {
        READERS.put(name, reader);
    }

    /** Rebuilds the class's, its fields', its methods' and their code's attributes in place. */
    public static void downgrade(JavaClass javaClass) {
        ConstantPool cp = javaClass.getConstantPool();
        javaClass.setAttributes(downgrade(javaClass.getAttributes(), cp));
        for (Field f : javaClass.getFields()) {
            f.setAttributes(downgrade(f.getAttributes(), cp));
        }
        for (Method m : javaClass.getMethods()) {
            m.setAttributes(downgrade(m.getAttributes(), cp));
            for (Attribute a : m.getAttributes()) {
                if (a instanceof Code) {
                    Code code = (Code) a;
                    code.setAttributes(downgrade(code.getAttributes(), cp));
                }
            }
        }
    }

    private static Attribute[] downgrade(Attribute[] attributes, ConstantPool cp) {
        Attribute[] out = attributes.clone();
        for (int i = 0; i < out.length; i++) {
            Attribute a = out[i];
            if (a instanceof Unknown || a instanceof CustomAttribute
                    || KNOWN_TO_BCEL_5.contains(a.getName())) {
                continue;
            }
            out[i] = reread(a, cp);
        }
        return out;
    }

    private static Attribute reread(Attribute a, ConstantPool cp) {
        byte[] info;
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            a.dump(new DataOutputStream(bytes));
            byte[] whole = bytes.toByteArray();
            // dump() writes u2 name_index and u4 length before the attribute's own bytes
            info = Arrays.copyOfRange(whole, 6, whole.length);
        } catch (IOException e) {
            throw new IllegalStateException("cannot write attribute " + a.getName(), e);
        }
        if (info.length != a.getLength()) {
            throw new IllegalStateException("attribute " + a.getName() + " wrote " + info.length
                    + " bytes, but its length is " + a.getLength());
        }
        JopAttributeReader reader = READERS.get(a.getName());
        if (reader == null) {
            return new Unknown(a.getNameIndex(), info.length, info, cp);
        }
        Attribute r = reader.createAttribute(a.getNameIndex(), info.length,
                new DataInputStream(new ByteArrayInputStream(info)), cp);
        if (r == null) {
            // BCEL 5.2 put the null into the class's attribute array, to fail later
            throw new IllegalStateException("JOP's reader could not read attribute " + a.getName());
        }
        return r;
    }
}
