// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.build;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.Attribute;
import org.apache.bcel.classfile.Code;
import org.apache.bcel.classfile.CodeException;
import org.apache.bcel.classfile.ConstantClass;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.ConstantString;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.ANEWARRAY;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.CPInstruction;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.FieldInstruction;
import org.apache.bcel.generic.GETSTATIC;
import org.apache.bcel.generic.INVOKESPECIAL;
import org.apache.bcel.generic.INVOKESTATIC;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.InvokeInstruction;
import org.apache.bcel.generic.LDC;
import org.apache.bcel.generic.NEW;
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.generic.PUTSTATIC;
import org.apache.bcel.generic.Type;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Leaves out of the image what the program cannot reach (status item 224): the linker
 * takes in whole classes, so every method of the library that shares a class with one
 * in use was in it, and with it the classes and strings that only those need.
 * <p>
 * It starts from boot, main and what the microcode calls, and follows the calls. A
 * virtual call reaches a class's method only if some code reached so far MAKES an
 * object of that class or one below it; JOP has no reflection and loads nothing at run
 * time, so there is no other way to have one. When neither a new object nor a new call
 * adds anything, the rest goes. What stays:
 * <ul>
 * <li>a method that is reached;</li>
 * <li>as a declaration without a body, one that a call names and no object there is
 *     can have: the call needs its place in the method table;</li>
 * <li>a class with something that stays, or that a cast, an array or a handler names,
 *     with its superclasses and interfaces. Its initialiser stays only if the class is
 *     used in a way that would initialise it in Java.</li>
 * </ul>
 * -Djop.unused=keep turns it off. -Djop.unused=trap keeps everything, and gives what
 * would have gone a body that says so and stops: a program run that way shows whether
 * the analysis is right, where a missing override would only give another answer.
 */
final class UnusedCode {

    static final String TRAP = "unreached";

    private final OldAppInfo ai;
    private final Set<OldMethodInfo> reached = new LinkedHashSet<OldMethodInfo>();
    private final Set<OldMethodInfo> named = new HashSet<OldMethodInfo>();
    private final Set<OldClassInfo> kept = new HashSet<OldClassInfo>();
    private final Set<OldClassInfo> initialised = new HashSet<OldClassInfo>();
    private final Set<OldClassInfo> made = new LinkedHashSet<OldClassInfo>();
    /** Named in making an array or by an array's cast: getClass() can lead to them. */
    private final Set<OldClassInfo> elements = new HashSet<OldClassInfo>();
    private final Deque<OldMethodInfo> toScan = new ArrayDeque<OldMethodInfo>();
    private final Set<String> seenCalls = new HashSet<String>();
    private final List<Call> calls = new ArrayList<Call>();

    /** A virtual call: of this method, on the class or interface it names. */
    private static final class Call {
        final OldClassInfo on;
        final String method;

        Call(OldClassInfo on, String method) {
            this.on = on;
            this.method = method;
        }
    }

    private UnusedCode(OldAppInfo ai) {
        this.ai = ai;
    }

    static void remove(OldAppInfo ai) {
        String mode = System.getProperty("jop.unused", "remove");
        if (mode.equals("keep")) return;
        if (!mode.equals("remove") && !mode.equals("trap")) {
            throw new IllegalArgumentException("-Djop.unused=" + mode + ": remove, trap or keep");
        }
        UnusedCode u = new UnusedCode(ai);
        u.follow();
        if (mode.equals("trap")) u.trap(); else u.leaveOut();
    }

    // ---- what is reached -----------------------------------------------------

    private void follow() {
        // The bytecodes that are Java methods, by their place in JVM; and JVMHelp's as
        // far as except(), which the microcode calls by its place.
        for (OldMethodInfo m : inOrder(ai.cliMap.get(JOPizer.jvmClass))) reach(m);
        for (OldMethodInfo m : inOrder(ai.cliMap.get(JOPizer.helpClass))) {
            reach(m);
            if (m.methodId.equals("except()V")) break;
        }
        reach(ai.cliMap.get(JOPizer.startupClass).getMethodInfo(JOPizer.bootMethod));
        reach(ai.cliMap.get(ai.mainClass).getMethodInfo(JOPizer.mainMethod));
        if (System.getProperty("jop.unused", "").equals("trap")) {
            reach(ai.cliMap.get(JOPizer.helpClass).getMethodInfo(TRAP + "()V"));
        }
        // The image's string constants are objects without a `new`.
        make(ai.cliMap.get(JOPizer.stringClass));
        while (!toScan.isEmpty()) scan(toScan.remove());
    }

    /** A class's methods in its class file's order. */
    private static List<OldMethodInfo> inOrder(OldClassInfo c) {
        List<OldMethodInfo> all = new ArrayList<OldMethodInfo>();
        for (Method m : c.clazz.getMethods()) all.add(c.getMethodInfo(m.getName() + m.getSignature()));
        return all;
    }

    private void keep(OldClassInfo c) {
        if (c == null || !kept.add(c)) return;
        keep(c.superClass);
        for (OldClassInfo i : c.allInterfaces()) keep(i);
    }

    /** It is used as Java would initialise it for: its own initialiser, and those above. */
    private void initialise(OldClassInfo c) {
        if (c == null || !initialised.add(c)) return;
        keep(c);
        initialise(c.superClass);
        for (OldClassInfo i : c.allInterfaces()) reach(i.getMethodInfo(OldAppInfo.clinitSig));
        reach(c.getMethodInfo(OldAppInfo.clinitSig));
    }

    private void make(OldClassInfo c) {
        if (c == null || !made.add(c)) return;
        initialise(c);
        for (Call call : new ArrayList<Call>(calls)) {
            if (c.isA(call.on)) reach(c.lookup(call.method));
        }
    }

    private void call(OldClassInfo on, String method) {
        if (!seenCalls.add(on.clazz.getClassName() + ' ' + method)) return;
        OldMethodInfo declared = on.lookup(method);
        if (declared != null) {
            named.add(declared);
            keep(declared.getCli());
        }
        calls.add(new Call(on, method));
        for (OldClassInfo c : new ArrayList<OldClassInfo>(made)) {
            if (c.isA(on)) reach(c.lookup(method));
        }
    }

    private void reach(OldMethodInfo m) {
        if (m == null || !reached.add(m)) return;
        keep(m.getCli());
        toScan.add(m);
    }

    private OldClassInfo classOf(Type t) {
        while (t instanceof ArrayType) t = ((ArrayType) t).getElementType();
        return t instanceof ObjectType ? ai.cliMap.get(((ObjectType) t).getClassName()) : null;
    }

    private void scan(OldMethodInfo m) {
        Code code = m.getMethod().getCode();
        if (code == null) return;
        OldClassInfo in = m.getCli();
        ConstantPool cp = in.clazz.getConstantPool();
        ConstantPoolGen cpg = new ConstantPoolGen(cp);
        // A static method or a constructor is used as Java would initialise its class for.
        if (m.getMethod().isStatic() || m.getMethod().getName().equals("<init>")) initialise(in);
        for (CodeException e : code.getExceptionTable()) {
            if (e.getCatchType() != 0) {
                keep(ai.cliMap.get(cp.getConstantString(e.getCatchType(), Const.CONSTANT_Class).replace('/', '.')));
            }
        }
        InstructionList il = new InstructionList(code.getCode());
        for (InstructionHandle ih = il.getStart(); ih != null; ih = ih.getNext()) {
            Instruction i = ih.getInstruction();
            if (!(i instanceof CPInstruction)) continue;
            if (i instanceof InvokeInstruction) {
                invoke((InvokeInstruction) i, cpg, in);
            } else if (i instanceof FieldInstruction) {
                OldClassInfo on = classOf(((FieldInstruction) i).getReferenceType(cpg));
                keep(on);
                if (i instanceof GETSTATIC || i instanceof PUTSTATIC) {
                    // The field may be a superclass's, or an interface's.
                    initialise(on);
                }
            } else if (i instanceof LDC) {
                org.apache.bcel.classfile.Constant co = cp.getConstant(((LDC) i).getIndex());
                if (co instanceof ConstantClass) {
                    // As an object it can give an enum's constants, so it is initialised.
                    String name = ((ConstantClass) co).getBytes(cp).replace('/', '.');
                    initialise(classOf(name.startsWith("[") ? Type.getType(name.replace('.', '/')) : new ObjectType(name)));
                    make(ai.cliMap.get("java.lang.Class"));
                } else if (co instanceof ConstantString) {
                    make(ai.cliMap.get(JOPizer.stringClass));
                }
            } else if (i instanceof NEW) {
                make(classOf(((NEW) i).getType(cpg)));
            } else {
                // a cast, instanceof, an array of it
                Type t = ((CPInstruction) i).getType(cpg);
                keep(classOf(t));
                if (i instanceof ANEWARRAY || t instanceof ArrayType) elements.add(classOf(t));
            }
        }
        il.dispose();
    }

    private void invoke(InvokeInstruction i, ConstantPoolGen cpg, OldClassInfo in) {
        OldClassInfo on = classOf(i.getReferenceType(cpg));
        if (on == null) return;            // Native, which is instructions
        keep(on);                          // the call names it, whoever's the method is
        String method = i.getMethodName(cpg) + i.getSignature(cpg);
        if (i instanceof INVOKESTATIC) {
            // getClass() gives an object of the image that no code makes.
            if (on.clazz.getClassName().equals(JOPizer.helpClass) && i.getMethodName(cpg).startsWith("class")
                    && !in.clazz.getClassName().equals(JOPizer.helpClass)) {
                make(ai.cliMap.get("java.lang.Class"));
            }
            reach(on.lookup(method));
        } else if (i instanceof INVOKESPECIAL) {
            // super.m() JOP looks up in the method table of the class above this one,
            // whichever the call names. Else: a constructor, X.super.m(), or a private
            // method, which the inliner can have moved to another class.
            boolean above = on != in && !on.clazz.isInterface() && !method.startsWith("<init>")
                    && in.superClass != null && in.superClass.isA(on);
            reach((above ? in.superClass : on).lookup(method));
        } else {
            call(on, method);
        }
    }

    // ---- what goes -----------------------------------------------------------

    private void leaveOut() {
        int methods = 0, gone = 0, bodies = 0, classes = ai.cliMap.size();
        for (Iterator<? extends OldClassInfo> it = ai.cliMap.values().iterator(); it.hasNext();) {
            OldClassInfo c = it.next();
            methods += c.clazz.getMethods().length;
            if (!kept.contains(c)) {
                gone += c.clazz.getMethods().length;
                it.remove();
                continue;
            }
            List<Method> stay = new ArrayList<Method>();
            for (OldMethodInfo m : inOrder(c)) {
                if (reached.contains(m)) {
                    stay.add(m.getMethod());
                } else if (named.contains(m)) {
                    if (m.getMethod().getCode() != null) {
                        m.setMethod(declaration(m.getMethod()));
                        ++bodies;
                    }
                    stay.add(m.getMethod());
                } else {
                    c.dropMethod(m);
                    ++gone;
                }
            }
            c.clazz.setMethods(stay.toArray(new Method[0]));
        }
        for (OldClassInfo c : ai.cliMap.values()) ((JopClassInfo) c).neverMade = true;
        for (Set<OldClassInfo> some : new Set[] { made, elements }) {
            for (OldClassInfo m : some) for (OldClassInfo c = m; c != null; c = c.superClass) ((JopClassInfo) c).neverMade = false;
        }
        JopClassInfo.recount(ai);
        System.out.println("unused: left out " + gone + " of " + methods + " methods, the bodies of " + bodies
                + " more, and " + (classes - ai.cliMap.size()) + " of " + classes + " classes");
    }

    /** The method without its body, as an abstract one has it. */
    private static Method declaration(Method m) {
        Method d = new Method(m);
        List<Attribute> rest = new ArrayList<Attribute>();
        for (Attribute a : m.getAttributes()) if (!(a instanceof Code)) rest.add(a);
        d.setAttributes(rest.toArray(new Attribute[0]));
        d.setAccessFlags(m.getAccessFlags() & ~(Const.ACC_SYNCHRONIZED | Const.ACC_FINAL) | Const.ACC_ABSTRACT);
        return d;
    }

    /** For a test of the analysis: whatever would go says so if it is called. */
    private void trap() {
        int n = 0;
        for (OldClassInfo c : ai.cliMap.values()) {
            JavaClass jc = c.clazz;
            ConstantPoolGen cpg = new ConstantPoolGen(jc.getConstantPool());
            int trap = cpg.addMethodref(JOPizer.helpClass, TRAP, "()V");
            List<Method> all = new ArrayList<Method>();
            for (OldMethodInfo m : inOrder(c)) {
                Method was = m.getMethod();
                if (was.getCode() != null && !reached.contains(m)) {
                    InstructionList il = new InstructionList();
                    if (m.methodId.equals(OldAppInfo.clinitSig)) {
                        // Boot runs every initialiser there is. One that is not wanted
                        // is gone from the real image, and nobody can call it.
                        il.append(org.apache.bcel.generic.InstructionConst.RETURN);
                    } else {
                        InstructionHandle say = il.append(new INVOKESTATIC(trap));
                        il.append(new org.apache.bcel.generic.GOTO(say));
                    }
                    org.apache.bcel.generic.MethodGen mg = new org.apache.bcel.generic.MethodGen(
                            was.getAccessFlags() & ~Const.ACC_SYNCHRONIZED, was.getReturnType(), was.getArgumentTypes(), null,
                            was.getName(), jc.getClassName(), il, cpg);
                    mg.setMaxStack();
                    mg.setMaxLocals();
                    m.setMethod(mg.getMethod());
                    ++n;
                }
                all.add(m.getMethod());
            }
            jc.setMethods(all.toArray(new Method[0]));
            jc.setConstantPool(cpg.getFinalConstantPool());
        }
        System.out.println("unused: " + n + " methods trap");
    }
}
