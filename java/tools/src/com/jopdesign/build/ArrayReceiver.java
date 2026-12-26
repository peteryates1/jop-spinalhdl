// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.build;

import com.jopdesign.common.ClassInfo;
import com.jopdesign.common.MethodInfo;
import com.jopdesign.common.graphutils.ClassVisitor;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.INVOKESTATIC;
import org.apache.bcel.generic.INVOKEVIRTUAL;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.ReferenceType;

import java.util.HashMap;
import java.util.Map;

/**
 * Sends the virtual calls whose receiver can be an array to ArrayCalls, because an array
 * has no method table on JOP (status item 224). They are few in kind: a call that names
 * Object, for what is declared as an Object may be an array; and clone, the one method
 * of an array type itself. javac names Object in every call of a method that an array
 * has from it, and in no call on another class.
 * <p>
 * It runs before the inliner, which would otherwise take Object's own method for the
 * only one there is.
 */
public class ArrayReceiver implements ClassVisitor {

    private static final String CALLS = "java.lang.ArrayCalls";
    private static final String OBJECT = "java.lang.Object";

    /** ArrayCalls' method of the same name is static and takes the receiver first. */
    private static final Map<String, String> OBJECTS = new HashMap<String, String>();
    static {
        OBJECTS.put("hashCode()I", "(Ljava/lang/Object;)I");
        OBJECTS.put("equals(Ljava/lang/Object;)Z", "(Ljava/lang/Object;Ljava/lang/Object;)Z");
        OBJECTS.put("toString()Ljava/lang/String;", "(Ljava/lang/Object;)Ljava/lang/String;");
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
        boolean changed = false;
        for (InstructionHandle ih = method.getCode().getInstructionList().getStart(); ih != null; ih = ih.getNext()) {
            Instruction i = ih.getInstruction();
            if (!(i instanceof INVOKEVIRTUAL)) continue;
            INVOKEVIRTUAL call = (INVOKEVIRTUAL) i;
            ReferenceType on = call.getReferenceType(cpg);
            String to = on.toString().equals(OBJECT) ? OBJECTS.get(call.getMethodName(cpg) + call.getSignature(cpg))
                    : on instanceof ArrayType && call.getMethodName(cpg).equals("clone") ? CLONE : null;
            if (to == null) continue;
            ih.setInstruction(new INVOKESTATIC(cpg.addMethodref(CALLS, call.getMethodName(cpg), to)));
            changed = true;
        }
        if (changed) method.compile();
    }
}
