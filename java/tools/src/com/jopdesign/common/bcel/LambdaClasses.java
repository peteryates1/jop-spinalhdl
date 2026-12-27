// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.common.bcel;

import com.jopdesign.common.misc.JavaClassFormatError;
import org.apache.bcel.Const;
import org.apache.bcel.classfile.Attribute;
import org.apache.bcel.classfile.BootstrapMethod;
import org.apache.bcel.classfile.BootstrapMethods;
import org.apache.bcel.classfile.Constant;
import org.apache.bcel.classfile.ConstantCP;
import org.apache.bcel.classfile.ConstantClass;
import org.apache.bcel.classfile.ConstantInteger;
import org.apache.bcel.classfile.ConstantInterfaceMethodref;
import org.apache.bcel.classfile.ConstantInvokeDynamic;
import org.apache.bcel.classfile.ConstantMethodHandle;
import org.apache.bcel.classfile.ConstantMethodType;
import org.apache.bcel.classfile.ConstantNameAndType;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.InnerClass;
import org.apache.bcel.classfile.InnerClasses;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.classfile.StackMap;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.BasicType;
import org.apache.bcel.generic.ClassGen;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.FieldGen;
import org.apache.bcel.generic.GETSTATIC;
import org.apache.bcel.generic.INVOKEDYNAMIC;
import org.apache.bcel.generic.INVOKEINTERFACE;
import org.apache.bcel.generic.INVOKESPECIAL;
import org.apache.bcel.generic.INVOKESTATIC;
import org.apache.bcel.generic.INVOKEVIRTUAL;
import org.apache.bcel.generic.InstructionConst;
import org.apache.bcel.generic.InstructionFactory;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.generic.ReferenceType;
import org.apache.bcel.generic.Type;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * Lambdas and method references for JOP (status item 224, step 5.3). javac puts a
 * lambda's body into an ordinary method, and leaves making the object that calls it to
 * the machine: an invokedynamic, whose bootstrap is LambdaMetafactory. JOP has none, so
 * this writes the class that LambdaMetafactory would make: it implements the
 * interface, has a field for each captured value, and calls the method.
 * <p>
 * It is done as a class file is read, so nothing else in the linker knows of lambdas:
 * the classes made here are there for the class loader to find, as if from a file.
 * <p>
 * A lambda that captures nothing is one object, made by its class's initialiser, as it
 * is in practice in Java; another is a new object each time.
 */
public final class LambdaClasses {

    private static final String INVOKE = "java/lang/invoke/";
    private static final String FACTORY = "java.lang.invoke.LambdaMetafactory";
    /** LambdaMetafactory's flags, of which a serialisable one means nothing here. */
    private static final int FLAG_SERIALIZABLE = 1, FLAG_MARKERS = 2, FLAG_BRIDGES = 4;
    private static final String ONE = "one", MAKE = "make";

    private final ClassGen in;
    private final ConstantPoolGen cpg;
    private final ConstantPool cp;
    private final BootstrapMethod[] bootstraps;
    private final Map<String, JavaClass> made;
    private int count;

    private LambdaClasses(JavaClass c, BootstrapMethods b, Map<String, JavaClass> made) {
        this.in = new ClassGen(c);
        this.cpg = in.getConstantPool();
        this.cp = c.getConstantPool();
        this.bootstraps = b.getBootstrapMethods();
        this.made = made;
    }

    /**
     * The class without invokedynamic; the classes it now uses are added to
     * <code>made</code>, by their names. A class without any is returned as it is.
     */
    public static JavaClass translate(JavaClass c, Map<String, JavaClass> made) {
        for (Attribute a : c.getAttributes()) {
            if (a instanceof BootstrapMethods) return new LambdaClasses(c, (BootstrapMethods) a, made).translate();
        }
        return c;
    }

    private JavaClass translate() {
        for (Method m : in.getMethods()) {
            if (m.getName().equals("$deserializeLambda$")) {
                in.removeMethod(m);                     // JOP reads no objects from a stream
            } else if (m.getCode() != null) {
                MethodGen mg = new MethodGen(m, in.getClassName(), cpg);
                boolean changed = false;
                for (InstructionHandle ih = mg.getInstructionList().getStart(); ih != null; ih = ih.getNext()) {
                    if (!(ih.getInstruction() instanceof INVOKEDYNAMIC)) continue;
                    replace(ih, (INVOKEDYNAMIC) ih.getInstruction(), m);
                    changed = true;
                }
                if (!changed) continue;
                // The offsets in it are no longer right, and JOP has no verifier.
                for (Attribute a : mg.getCodeAttributes()) if (a instanceof StackMap) mg.removeCodeAttribute(a);
                mg.setMaxStack();
                in.replaceMethod(m, mg.getMethod());
                mg.getInstructionList().dispose();
            }
        }
        return clean(in.getJavaClass());
    }

    private JavaClassFormatError refuse(Method where, String why) {
        return new JavaClassFormatError(in.getClassName() + "." + where.getName() + " " + why + ", which JOP cannot run");
    }

    // ---- the place where a lambda is made ---------------------------------------

    private void replace(InstructionHandle ih, INVOKEDYNAMIC i, Method where) {
        ConstantInvokeDynamic site = (ConstantInvokeDynamic) cp.getConstant(i.getIndex());
        ConstantNameAndType call = (ConstantNameAndType) cp.getConstant(site.getNameAndTypeIndex());
        BootstrapMethod boot = bootstraps[site.getBootstrapMethodAttrIndex()];
        ConstantCP by = (ConstantCP) cp.getConstant(((ConstantMethodHandle) cp.getConstant(boot.getBootstrapMethodRef())).getReferenceIndex());
        if (!by.getClass(cp).equals(FACTORY)) {
            throw refuse(where, "uses invokedynamic with " + by.getClass(cp) + " (neither a lambda nor a method reference)");
        }
        String signature = call.getSignature(cp);
        Type[] captured = Type.getArgumentTypes(signature);
        ReferenceType type = (ReferenceType) Type.getReturnType(signature);

        int[] a = boot.getBootstrapArguments();
        List<String> interfaces = new ArrayList<String>();
        interfaces.add(((ObjectType) type).getClassName());
        // The method's erased type, and the same as this lambda's types have it.
        List<String> shapes = new ArrayList<String>();
        shapes.add(methodType(a[0]));
        String exact = methodType(a[2]);
        if (a.length > 3) {
            int flags = ((ConstantInteger) cp.getConstant(a[3])).getBytes(), at = 4;
            // Its class says so too, for the code casts it to every type it was declared with.
            if ((flags & FLAG_SERIALIZABLE) != 0 && !interfaces.contains("java.io.Serializable")) interfaces.add("java.io.Serializable");
            if ((flags & FLAG_MARKERS) != 0) {
                int n = ((ConstantInteger) cp.getConstant(a[at++])).getBytes();
                while (n-- > 0) {
                    String marker = ((ConstantClass) cp.getConstant(a[at++])).getBytes(cp).replace('/', '.');
                    if (!interfaces.contains(marker)) interfaces.add(marker);
                }
            }
            if ((flags & FLAG_BRIDGES) != 0) {
                int n = ((ConstantInteger) cp.getConstant(a[at++])).getBytes();
                while (n-- > 0) {
                    String bridge = methodType(a[at++]);
                    if (!shapes.contains(bridge)) shapes.add(bridge);
                }
            }
        }
        String name = in.getClassName() + "$$Lambda$" + ++count;
        made.put(name, new Maker(name, interfaces, captured, new Target((ConstantMethodHandle) cp.getConstant(a[1]))).
                write(call.getName(cp), shapes, exact));
        ih.setInstruction(captured.length == 0
                ? new GETSTATIC(cpg.addFieldref(name, ONE, new ObjectType(name).getSignature()))
                : new INVOKESTATIC(cpg.addMethodref(name, MAKE, Type.getMethodSignature(new ObjectType(name), captured))));
    }

    private String methodType(int index) {
        ConstantMethodType t = (ConstantMethodType) cp.getConstant(index);
        return cp.constantToString(t.getDescriptorIndex(), Const.CONSTANT_Utf8).replace("\"", "");
    }

    /** The method that does the lambda's work: its body, or the one that is referred to. */
    private final class Target {
        final int kind;
        final String owner, name, signature;
        final boolean ofInterface;
        final Type[] takes;             // with the receiver first, if it has one
        final Type gives;

        Target(ConstantMethodHandle h) {
            ConstantCP ref = (ConstantCP) cp.getConstant(h.getReferenceIndex());
            ConstantNameAndType nt = (ConstantNameAndType) cp.getConstant(ref.getNameAndTypeIndex());
            owner = ref.getClass(cp);
            name = nt.getName(cp);
            signature = nt.getSignature(cp);
            ofInterface = ref instanceof ConstantInterfaceMethodref;
            int k = h.getReferenceKind();
            Method own = owner.equals(in.getClassName()) ? in.containsMethod(name, signature) : null;
            if (own != null && own.isPrivate() && !name.equals("<init>")) {
                if (own.isStatic()) {
                    // The class made here calls it, and the inliner minds that it may.
                    own.setAccessFlags(own.getAccessFlags() & ~Const.ACC_PRIVATE | Const.ACC_PUBLIC);
                } else {
                    // JOP calls a private method by its address, from whatever class.
                    k = Const.REF_invokeSpecial;
                }
            }
            kind = k;
            Type[] args = Type.getArgumentTypes(signature);
            Type self = Type.getType(owner.startsWith("[") ? owner.replace('.', '/') : "L" + owner.replace('.', '/') + ";");
            if (kind == Const.REF_invokeStatic || kind == Const.REF_newInvokeSpecial) {
                takes = args;
            } else {
                takes = new Type[args.length + 1];
                takes[0] = self;
                System.arraycopy(args, 0, takes, 1, args.length);
            }
            gives = kind == Const.REF_newInvokeSpecial ? self : Type.getReturnType(signature);
        }
    }

    // ---- the lambda's class ----------------------------------------------------------

    private static final class Maker {
        final String name;
        final Type[] captured;
        final Target target;
        final ClassGen c;
        final ConstantPoolGen cpg;
        final InstructionFactory f;

        Maker(String name, List<String> interfaces, Type[] captured, Target target) {
            this.name = name;
            this.captured = captured;
            this.target = target;
            c = new ClassGen(name, "java.lang.Object", "<lambda>", Const.ACC_PUBLIC | Const.ACC_FINAL | Const.ACC_SUPER | Const.ACC_SYNTHETIC,
                    interfaces.toArray(new String[0]));
            c.setMajor(Const.MAJOR_1_8);
            cpg = c.getConstantPool();
            f = new InstructionFactory(c);
        }

        JavaClass write(String method, List<String> shapes, String exact) {
            for (int i = 0; i < captured.length; ++i) {
                c.addField(new FieldGen(Const.ACC_PRIVATE | Const.ACC_FINAL, captured[i], "c" + i, cpg).getField());
            }
            constructor();
            for (String shape : shapes) call(method, shape, exact);
            return c.getJavaClass();
        }

        private void add(int flags, Type gives, Type[] takes, String method, InstructionList il) {
            MethodGen m = new MethodGen(flags, gives, takes, null, method, name, il, cpg);
            m.setMaxStack();
            m.setMaxLocals();
            c.addMethod(m.getMethod());
            il.dispose();
        }

        private void constructor() {
            InstructionList il = new InstructionList(InstructionConst.ALOAD_0);
            il.append(f.createInvoke("java.lang.Object", "<init>", Type.VOID, Type.NO_ARGS, Const.INVOKESPECIAL));
            for (int i = 0, at = 1; i < captured.length; at += captured[i++].getSize()) {
                il.append(InstructionConst.ALOAD_0);
                il.append(InstructionFactory.createLoad(captured[i], at));
                il.append(f.createPutField(name, "c" + i, captured[i]));
            }
            il.append(InstructionConst.RETURN);
            add(Const.ACC_PUBLIC, Type.VOID, captured, "<init>", il);

            ObjectType self = new ObjectType(name);
            il = new InstructionList(f.createNew(self));
            il.append(InstructionConst.DUP);
            for (int i = 0, at = 0; i < captured.length; at += captured[i++].getSize()) {
                il.append(InstructionFactory.createLoad(captured[i], at));
            }
            il.append(f.createInvoke(name, "<init>", Type.VOID, captured, Const.INVOKESPECIAL));
            if (captured.length > 0) {
                il.append(InstructionConst.ARETURN);
                add(Const.ACC_PUBLIC | Const.ACC_STATIC, self, captured, MAKE, il);
            } else {
                c.addField(new FieldGen(Const.ACC_PUBLIC | Const.ACC_STATIC | Const.ACC_FINAL, self, ONE, cpg).getField());
                il.append(f.createPutStatic(name, ONE, self));
                il.append(InstructionConst.RETURN);
                add(Const.ACC_STATIC, Type.VOID, Type.NO_ARGS, "<clinit>", il);
            }
        }

        /** The interface's method, with this erased type; `exact` is what its types are here. */
        private void call(String method, String shape, String exact) {
            Type[] given = Type.getArgumentTypes(shape), are = Type.getArgumentTypes(exact);
            InstructionList il = new InstructionList();
            if (target.kind == Const.REF_newInvokeSpecial) {
                il.append(f.createNew((ObjectType) target.gives));
                il.append(InstructionConst.DUP);
            }
            for (int i = 0; i < captured.length; ++i) {
                il.append(InstructionConst.ALOAD_0);
                il.append(f.createGetField(name, "c" + i, captured[i]));
            }
            for (int i = 0, at = 1; i < given.length; at += given[i++].getSize()) {
                il.append(InstructionFactory.createLoad(given[i], at));
                convert(il, given[i], are[i], target.takes[captured.length + i]);
            }
            int ref = target.ofInterface ? cpg.addInterfaceMethodref(target.owner, target.name, target.signature)
                    : cpg.addMethodref(target.owner, target.name, target.signature);
            switch (target.kind) {
                case Const.REF_invokeStatic:
                    il.append(new INVOKESTATIC(ref));
                    break;
                case Const.REF_invokeVirtual:
                    il.append(new INVOKEVIRTUAL(ref));
                    break;
                case Const.REF_invokeInterface:
                    int words = 0;
                    for (Type t : target.takes) words += t.getSize();
                    il.append(new INVOKEINTERFACE(ref, words));
                    break;
                default:
                    il.append(new INVOKESPECIAL(ref));
            }
            Type gives = Type.getReturnType(shape), is = Type.getReturnType(exact);
            if (gives == Type.VOID) {
                if (target.gives.getSize() == 2) il.append(InstructionConst.POP2);
                else if (target.gives.getSize() == 1) il.append(InstructionConst.POP);
            } else {
                convert(il, target.gives, target.gives instanceof ReferenceType ? target.gives : is, gives);
            }
            il.append(InstructionFactory.createReturn(gives));
            add(Const.ACC_PUBLIC, gives, given, method, il);
        }

        /**
         * What LambdaMetafactory allows between the interface's method and the lambda's:
         * a cast, boxing, unboxing, and widening a number. `is` is what a reference is
         * known to be, where its declared type says less.
         */
        private void convert(InstructionList il, Type from, Type is, Type to) {
            if (from instanceof ReferenceType) {
                if (to instanceof ReferenceType) {
                    if (!is.equals(from) && !is.equals(Type.OBJECT) && is instanceof ReferenceType) il.append(f.createCheckCast((ReferenceType) is));
                    return;
                }
                BasicType plain = unboxed(is);
                if (plain == null) plain = (BasicType) to;
                ObjectType box = boxed(plain);
                if (!box.equals(from)) il.append(f.createCheckCast(box));
                il.append(f.createInvoke(box.getClassName(), plain + "Value", plain, Type.NO_ARGS, Const.INVOKEVIRTUAL));
                widen(il, plain, (BasicType) to);
            } else if (to instanceof ReferenceType) {
                ObjectType box = boxed((BasicType) from);
                il.append(f.createInvoke(box.getClassName(), "valueOf", box, new Type[] { from }, Const.INVOKESTATIC));
            } else {
                widen(il, (BasicType) from, (BasicType) to);
            }
        }

        private static boolean isInt(Type t) {
            return t == Type.INT || t == Type.SHORT || t == Type.BYTE || t == Type.CHAR || t == Type.BOOLEAN;
        }

        private void widen(InstructionList il, BasicType from, BasicType to) {
            if (from == to || isInt(from) && isInt(to)) return;
            il.append(f.createCast(isInt(from) ? Type.INT : from, to));
        }

        private static final BasicType[] PLAIN = { Type.BOOLEAN, Type.BYTE, Type.SHORT, Type.CHAR, Type.INT, Type.LONG, Type.FLOAT, Type.DOUBLE };
        private static final String[] BOXES = { "Boolean", "Byte", "Short", "Character", "Integer", "Long", "Float", "Double" };

        private static ObjectType boxed(BasicType t) {
            return new ObjectType("java.lang." + BOXES[Arrays.asList(PLAIN).indexOf(t)]);
        }

        /** The number that this class is a box of, or null. */
        private static BasicType unboxed(Type t) {
            for (BasicType p : PLAIN) if (boxed(p).equals(t)) return p;
            return null;
        }
    }

    // ---- what is left of invokedynamic ------------------------------------------------

    /**
     * Without the constants of invokedynamic, and the names of its classes, which the
     * linker would look for. Each place in the table stays, with a number in it.
     */
    private static JavaClass clean(JavaClass c) {
        ConstantPool cp = c.getConstantPool();
        Constant[] all = cp.getConstantPool();
        boolean[] gone = new boolean[all.length];
        for (int i = 1; i < all.length; ++i) {
            Constant k = all[i];
            if (k instanceof ConstantMethodHandle || k instanceof ConstantMethodType || k instanceof ConstantInvokeDynamic) gone[i] = true;
            if (k instanceof ConstantClass && ((ConstantClass) k).getBytes(cp).startsWith(INVOKE)) gone[i] = true;
            if (k instanceof ConstantCP && !(k instanceof ConstantInvokeDynamic)
                    && ((ConstantCP) k).getClass(cp).startsWith(INVOKE.replace('/', '.'))) gone[i] = true;
        }
        List<Attribute> attributes = new ArrayList<Attribute>();
        for (Attribute a : c.getAttributes()) {
            if (a instanceof BootstrapMethods) continue;
            if (a instanceof InnerClasses) {
                List<InnerClass> stay = new ArrayList<InnerClass>();
                for (InnerClass i : ((InnerClasses) a).getInnerClasses()) if (!gone[i.getInnerClassIndex()]) stay.add(i);
                ((InnerClasses) a).setInnerClasses(stay.toArray(new InnerClass[0]));
                if (stay.isEmpty()) continue;
            }
            attributes.add(a);
        }
        for (int i = 1; i < all.length; ++i) if (gone[i]) all[i] = new ConstantInteger(0);
        c.setAttributes(attributes.toArray(new Attribute[0]));
        return c;
    }
}
