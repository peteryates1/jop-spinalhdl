// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.build;

import com.jopdesign.common.ClassInfo;
import com.jopdesign.common.MethodInfo;
import com.jopdesign.common.graphutils.ClassVisitor;
import org.apache.bcel.classfile.ConstantClass;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.INVOKEINTERFACE;
import org.apache.bcel.generic.INVOKESTATIC;
import org.apache.bcel.generic.INVOKEVIRTUAL;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.InvokeInstruction;
import org.apache.bcel.generic.LDC;
import org.apache.bcel.generic.ReferenceType;

import java.util.HashMap;
import java.util.Map;

/**
 * Sends the virtual calls whose receiver can be an array to ArrayCalls, because an array
 * has no method table on JOP (status item 224). They are few in kind: a call that names
 * Object, for what is declared as an Object may be an array; and clone, the one method
 * of an array type itself. javac names Object in every call of a method that an array
 * has from it, and in no call on another class. On an interface, javac names Object too
 * up to JDK 17, and the interface since; so calls of Object's methods on an interface
 * go the same way. Serializable is one that an array has. And no other interface need
 * declare the method, so it might have no place in the interface table.
 * <p>
 * And it completes the class literal of an array, String[].class: the constant is the
 * array's descriptor, a number, for an array has no class structure to have an object
 * with. Class.ofArray gives the object.
 * <p>
 * It runs before the inliner, which would otherwise take Object's own method for the
 * only one there is.
 */
public class ArrayReceiver implements ClassVisitor {

    private static final String CALLS = "java.lang.ArrayCalls";
    private static final String OBJECT = "java.lang.Object";
    private static final String CLASS = "java.lang.Class";

    /** ArrayCalls' method of the same name is static and takes the receiver first. */
    private static final Map<String, String> OBJECTS = new HashMap<String, String>();
    static {
        OBJECTS.put("hashCode()I", "(Ljava/lang/Object;)I");
        OBJECTS.put("equals(Ljava/lang/Object;)Z", "(Ljava/lang/Object;Ljava/lang/Object;)Z");
        OBJECTS.put("toString()Ljava/lang/String;", "(Ljava/lang/Object;)Ljava/lang/String;");
        OBJECTS.put("getClass()Ljava/lang/Class;", "(Ljava/lang/Object;)Ljava/lang/Class;");
    }
    private static final String CLONE = "(Ljava/lang/Object;)Ljava/lang/Object;";

    @Override
    public boolean visitClass(ClassInfo classInfo) {
        String name = classInfo.getClassName();
        // ArrayCalls' are the calls these end in, and Object's own are never on an array.
        if (name.equals(CALLS) || name.equals(OBJECT)) return true;
        for (MethodInfo method : classInfo.getMethods()) {
            if (!method.isAbstract() && !method.isNative()) redirect(method);
        }
        return true;
    }

    @Override
    public void finishClass(ClassInfo classInfo) {
    }

    private void redirect(MethodInfo method) {
        ConstantPoolGen cpg = method.getConstantPoolGen();
        InstructionList il = method.getCode().getInstructionList();
        boolean changed = false;
        for (InstructionHandle ih = il.getStart(); ih != null; ih = ih.getNext()) {
            Instruction i = ih.getInstruction();
            if (i instanceof LDC && cpg.getConstant(((LDC) i).getIndex()) instanceof ConstantClass
                    && ((ConstantClass) cpg.getConstant(((LDC) i).getIndex())).getBytes(cpg.getConstantPool()).startsWith("[")) {
                ih = il.append(ih, new INVOKESTATIC(cpg.addMethodref(CLASS, "ofArray", "(I)Ljava/lang/Class;")));
                changed = true;
                continue;
            }
            boolean ofInterface = i instanceof INVOKEINTERFACE;
            if (!(i instanceof INVOKEVIRTUAL) && !ofInterface) continue;
            InvokeInstruction call = (InvokeInstruction) i;
            ReferenceType on = call.getReferenceType(cpg);
            String to = ofInterface || on.toString().equals(OBJECT) ? OBJECTS.get(call.getMethodName(cpg) + call.getSignature(cpg))
                    : on instanceof ArrayType && call.getMethodName(cpg).equals("clone") ? CLONE : null;
            if (to == null) continue;
            ih.setInstruction(new INVOKESTATIC(cpg.addMethodref(CALLS, call.getMethodName(cpg), to)));
            changed = true;
        }
        if (changed) method.compile();
    }
}
