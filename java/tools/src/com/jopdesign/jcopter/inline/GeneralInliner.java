/*
 * This file is part of JOP, the Java Optimized Processor
 *   see <http://www.jopdesign.com/>
 *
 * Copyright (C) 2011, Stefan Hepp (stefan@stefant.org).
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.jopdesign.jcopter.inline;

import com.jopdesign.build.LinkerConfig;
import com.jopdesign.common.AppInfo;
import com.jopdesign.common.ClassInfo;
import com.jopdesign.common.MethodCode;
import com.jopdesign.common.MethodInfo;
import com.jopdesign.common.code.CallString;
import com.jopdesign.common.code.InvokeSite;
import com.jopdesign.common.misc.ClassInfoNotFoundException;
import com.jopdesign.common.type.TypeHelper;
import com.jopdesign.jcopter.analysis.StacksizeAnalysis;
import com.jopdesign.jcopter.optimizer.AbstractOptimizer;
import org.apache.bcel.generic.ASTORE;
import org.apache.bcel.generic.BranchHandle;
import org.apache.bcel.generic.BranchInstruction;
import org.apache.bcel.generic.CodeExceptionGen;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.DUP;
import org.apache.bcel.generic.GOTO;
import org.apache.bcel.generic.IFNONNULL;
import org.apache.bcel.generic.INVOKESTATIC;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.JsrInstruction;
import org.apache.bcel.generic.LocalVariableInstruction;
import org.apache.bcel.generic.POP;
import org.apache.bcel.generic.POP2;
import org.apache.bcel.generic.RET;
import org.apache.bcel.generic.ReturnInstruction;
import org.apache.bcel.generic.Select;
import org.apache.bcel.generic.TargetLostException;
import org.apache.bcel.generic.Type;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * port: the general inliner (status item 179, step 4). jcopter's
 * InlineOptimizer's code transformation -- arguments stored to fresh locals,
 * the callee copied with its locals renumbered, each return a jump to the
 * end, branches retargeted -- with a static selection in place of its greedy
 * one, which was driven by jcopter's WCET, method-cache and
 * execution-frequency analyses, none of which exist here.
 * <p>
 * It runs after SimpleInliner and takes what that leaves: callees with
 * branches, local stores and several calls. A callee is inlined when
 * <ul>
 * <li>every InlineHelper check passes (JOP's refusals included);</li>
 * <li>it is no larger than {@link InlineConfig#generalMaxSize()} bytes, has
 *     no exception handler and no jsr/ret;</li>
 * <li>the caller stays within the linker's limits (jop-linker.properties):
 *     method.max.size bytes and method.max.locals locals past its
 *     arguments.</li>
 * </ul>
 * Inlined code is searched again, so a callee's own calls are inlined in
 * turn, until nothing more fits; the call string stops recursion.
 * <p>
 * THE NULL CHECK (port: status item 179). An instance call on a null
 * reference throws NullPointerException after its arguments are evaluated
 * and before the callee's body runs. A callee that does not dereference this
 * before its first side effect (InlineHelper.needsNullpointerCheck) gets a
 * check in place of the call, after its arguments are stored:
 * <pre>
 *     dup; ifnonnull S; invokestatic JVMHelp.nullPoint()V; S: astore this
 * </pre>
 * or, for a callee that never reads this, {@code ifnonnull B; invokestatic
 * JVMHelp.nullPoint()V; B:} and no store. jcopter's check was {@code dup;
 * ifnonnull S; athrow}, relying on `athrow` of null raising the exception. On
 * JOP it does not: f_athrow matches a handler by f_instanceof, which is 0
 * for null, so only a catch-all handler would catch it. JVMHelp.nullPoint()
 * throws JVMHelp.NPExc, the NullPointerException JOP's microcode raises for a
 * null invoke and its memory controller for a null field access (through
 * JVMHelp.handleException) -- one object, caught by type as theirs is, from
 * the same frame, before anything of the callee has run. If the image has no
 * JVMHelp.nullPoint, such callees are refused as before.
 */
public class GeneralInliner extends AbstractOptimizer {

    private static final Logger logger = Logger.getLogger("jcopter.inline.GeneralInliner");

    /** The method that raises JOP's NullPointerException (JVMHelp.NPExc). */
    static final String NULL_CHECK_CLASS = "com.jopdesign.sys.JVMHelp";
    static final String NULL_CHECK_METHOD = "nullPoint";
    static final String NULL_CHECK_SIGNATURE = "()V";
    /** dup (1), ifnonnull (3), invokestatic (3); the store of this is counted already. */
    private static final int NULL_CHECK_BYTES = 7;

    private final InlineHelper helper;
    private final int maxSize;

    /** JVMHelp.nullPoint, or null when the image has none: then a callee needing a check is refused. */
    private MethodInfo nullPoint;

    private int inlineCounter;
    private int inlinedWithCheck;
    private int countInvokeSites;
    private int refusedSize;
    private int refusedNPCheck;
    private int refusedLimits;
    private int refusedCode;

    public GeneralInliner(InlineConfig inlineConfig) {
        super(true);
        helper = new InlineHelper(inlineConfig);
        maxSize = inlineConfig.generalMaxSize();
    }

    @Override
    public void initialize() {
        inlineCounter = 0;
        inlinedWithCheck = 0;
        countInvokeSites = 0;
        refusedSize = refusedNPCheck = refusedLimits = refusedCode = 0;
        nullPoint = findNullCheck();
        if (nullPoint == null) {
            logger.warn("General: no static " + NULL_CHECK_CLASS + "." + NULL_CHECK_METHOD
                    + NULL_CHECK_SIGNATURE + "; callees that need a null check are refused.");
        }
    }

    private static MethodInfo findNullCheck() {
        ClassInfo cls;
        try {
            cls = AppInfo.getSingleton().getClassInfo(NULL_CHECK_CLASS, false);
        } catch (ClassInfoNotFoundException e) {
            return null;
        }
        if (cls == null) return null;
        MethodInfo m = cls.getMethodInfo(NULL_CHECK_METHOD + NULL_CHECK_SIGNATURE);
        return m != null && m.isStatic() && m.isPublic() && m.hasCode() ? m : null;
    }

    @Override
    public void printStatistics() {
        logger.info("General: inlined " + inlineCounter + " invoke sites (" + inlinedWithCheck
                + " with a null check), of " + countInvokeSites
                + " examined; refused: size " + refusedSize + ", null check " + refusedNPCheck
                + ", caller limits " + refusedLimits + ", code " + refusedCode + ".");
    }

    /** An invoke of the null check: never itself a candidate (com.jopdesign.sys is excluded anyway). */
    private boolean isNullCheck(MethodCode code, InstructionHandle ih) {
        if (nullPoint == null || !(ih.getInstruction() instanceof INVOKESTATIC)) return false;
        INVOKESTATIC inv = (INVOKESTATIC) ih.getInstruction();
        ConstantPoolGen cpg = code.getConstantPoolGen();
        return NULL_CHECK_CLASS.equals(inv.getReferenceType(cpg).toString())
                && NULL_CHECK_METHOD.equals(inv.getMethodName(cpg))
                && NULL_CHECK_SIGNATURE.equals(inv.getSignature(cpg));
    }

    /**
     * What is known about an invoke in code inlined into this method.
     * <p>
     * Its call string ends with the ORIGINAL invoke it was copied from, in the
     * callee, as SimpleInliner's does: InlineHelper's recursion check,
     * CallString.contains, matches the call string's invokers, and the copies'
     * invoker is always this method -- so B and C calling each other, inlined
     * here, would be inlined again and again until the method was full.
     * Devirtualising the original reads the same instruction as the copy.
     */
    private static final class Origin {
        final CallString callString;   // the original invokes leading to it, it included
        final int localFloor;          // first local slot free for code inlined at it
        Origin(CallString cs, int floor) { callString = cs; localFloor = floor; }
    }

    @Override
    public void optimizeMethod(MethodInfo method) {
        MethodCode code = method.getCode();
        // Keyed by handle identity and only ever looked up, never iterated:
        // nothing here depends on hash order.
        Map<InstructionHandle, Origin> origins = new IdentityHashMap<InstructionHandle, Origin>();
        Map<InstructionHandle, Boolean> refused = new IdentityHashMap<InstructionHandle, Boolean>();
        int baseFloor = code.getMaxLocals();

        boolean changed = true;
        while (changed) {
            changed = false;
            List<InvokeSite> sites = new ArrayList<InvokeSite>(code.getInvokeSites());
            Collections.sort(sites, new Comparator<InvokeSite>() {
                @Override
                public int compare(InvokeSite a, InvokeSite b) {
                    return a.getInstructionHandle().getPosition() - b.getInstructionHandle().getPosition();
                }
            });
            for (InvokeSite site : sites) {
                InstructionHandle ih = site.getInstructionHandle();
                if (refused.containsKey(ih)) continue;
                if (isNullCheck(code, ih)) {
                    refused.put(ih, Boolean.TRUE);
                    continue;
                }
                countInvokeSites++;
                Origin o = origins.get(ih);
                CallString cs = o == null ? CallString.EMPTY.push(site) : o.callString;
                int floor = o == null ? baseFloor : o.localFloor;
                if (tryInline(code, site, cs, floor, origins)) {
                    inlineCounter++;
                    changed = true;
                    // Positions moved; take the sites afresh.
                    break;
                }
                // A refusal stands: the caller only grows, so every limit
                // that refused it is at least as tight on the next pass.
                refused.put(ih, Boolean.TRUE);
            }
        }
    }

    private boolean tryInline(MethodCode code, InvokeSite site, CallString cs, int floor,
                              Map<InstructionHandle, Origin> origins) {
        MethodInfo invoker = code.getMethodInfo();
        // The inlined code goes before the instruction after the call; valid
        // code always has one (a method ends in a return, goto or athrow).
        if (site.getInstructionHandle().getNext() == null) { refusedCode++; return false; }
        MethodInfo invokee = helper.devirtualize(cs);
        if (invokee == null || !invokee.hasCode()) return refuse(site, invokee, "not devirtualised or no code");

        MethodCode calleeCode = invokee.getCode();
        if (calleeCode.getNumberOfBytes() > maxSize) { refusedSize++; return refuse(site, invokee, "size"); }
        if (calleeCode.getExceptionHandlers().length > 0 || hasJsr(calleeCode)) {
            refusedCode++; return refuse(site, invokee, "exception handler or jsr");
        }
        if (!helper.canInline(cs, site, invokee)) { refusedCode++; return refuse(site, invokee, "InlineHelper.canInline"); }
        if (helper.needsEmptyStack(site, invokee)) { refusedCode++; return refuse(site, invokee, "needs an empty stack"); }
        // port: a null check that is correct on JOP (see the class comment);
        // without JVMHelp.nullPoint in the image, refused as jcopter's would be.
        boolean npCheck = helper.needsNullpointerCheck(cs, invokee, true);
        if (npCheck && nullPoint == null) {
            refusedNPCheck++; return refuse(site, invokee, "needs a null check");
        }

        // The caller's limits, conservatively: every return may become a
        // GOTO (3 bytes), every argument a store (2), plus a spill.
        Type retType = invokee.getType();
        int calleeLocals = Math.max(calleeCode.getMaxLocals(), retType.getSize());
        int newMaxLocals = Math.max(code.getMaxLocals(), floor + calleeLocals);
        int argSlots = TypeHelper.getNumInvokeSlots(invoker);
        int growth = calleeCode.getNumberOfBytes() + 2 * (TypeHelper.getNumInvokeSlots(invokee) + 1)
                + 3 * countReturns(calleeCode) + 4 + (npCheck ? NULL_CHECK_BYTES : 0);
        if (newMaxLocals - argSlots > LinkerConfig.methodMaxLocals()
                || code.getNumberOfBytes() + growth > LinkerConfig.methodMaxSize()) {
            refusedLimits++;
            return refuse(site, invokee, "caller limits");
        }

        if (logger.isDebugEnabled()) {
            logger.debug("General: inlining at " + site + " using " + invokee
                    + (npCheck ? ", with a null check" : ""));
        }
        helper.prepareInlining(invoker, invokee);
        perform(code, site, invokee, cs, floor, origins, npCheck);
        if (npCheck) inlinedWithCheck++;
        return true;
    }

    /** Does the code read or write local 0? For an instance method, that is this. */
    private static boolean usesLocalZero(MethodCode code) {
        for (InstructionHandle ih : code.getInstructionList(true, false).getInstructionHandles()) {
            Instruction i = ih.getInstruction();
            if (i instanceof LocalVariableInstruction && ((LocalVariableInstruction) i).getIndex() == 0) {
                return true;
            }
        }
        return false;
    }

    private static boolean refuse(InvokeSite site, MethodInfo invokee, String why) {
        if (logger.isDebugEnabled()) {
            logger.debug("General: not inlining " + invokee + " at " + site + ": " + why);
        }
        return false;
    }

    private static boolean hasJsr(MethodCode code) {
        for (InstructionHandle ih : code.getInstructionList(true, false).getInstructionHandles()) {
            Instruction i = ih.getInstruction();
            if (i instanceof JsrInstruction || i instanceof RET) return true;
        }
        return false;
    }

    private static int countReturns(MethodCode code) {
        int n = 0;
        for (InstructionHandle ih : code.getInstructionList(true, false).getInstructionHandles()) {
            if (ih.getInstruction() instanceof ReturnInstruction) n++;
        }
        return n;
    }

    /** jcopter's InlineCandidate.optimize, insertPrologue and insertInvokee. */
    private void perform(MethodCode code, InvokeSite site, MethodInfo invokee, CallString cs, int floor,
                         Map<InstructionHandle, Origin> origins, boolean npCheck) {
        InstructionList il = code.getInstructionList();
        InstructionHandle invoke = site.getInstructionHandle();
        InstructionHandle next = invoke.getNext();

        // port: ranges ending at the call must end at the last instruction that
        // replaces it (MethodCode.getRangesEndingAt); taken before anything moves.
        List<CodeExceptionGen> endingAtInvoke = code.getRangesEndingAt(invoke);

        BranchHandle toBody = insertPrologue(code, il, next, invokee, floor, npCheck);

        MethodCode calleeCode = invokee.getCode();
        InstructionList src = calleeCode.getInstructionList(true, false);
        StacksizeAnalysis stack = new StacksizeAnalysis(invokee);
        stack.analyze();

        int innerFloor = floor + Math.max(calleeCode.getMaxLocals(), invokee.getType().getSize());
        Map<InstructionHandle, InstructionHandle> map = new LinkedHashMap<InstructionHandle, InstructionHandle>();
        for (InstructionHandle s = src.getStart(); s != null; s = s.getNext()) {
            InstructionHandle copy = copyInstruction(code, invokee, stack, il, s, next, floor);
            if (copy == null) continue;
            code.copyCustomValues(invokee, copy, s);
            if (code.isInvokeSite(copy)) {
                // Searched again on the next pass, with what led to it.
                origins.put(copy, new Origin(cs.push(calleeCode.getInvokeSite(s)), innerFloor));
            }
            map.put(s, copy);
        }
        remapTargets(map, next);
        // A check with no store of this after it goes on to the first copied
        // instruction, which now exists -- or to next, when the callee was a
        // bare return.
        if (toBody != null) {
            toBody.setTarget(toBody.getNext().getNext());
        }

        // Remove the invoke; what targeted it now targets the first new instruction.
        InstructionHandle first = invoke.getNext();
        try {
            il.delete(invoke);
        } catch (TargetLostException e) {
            code.retarget(e, first);
        }
        code.endRangesAt(endingAtInvoke, next != null ? next.getPrev() : il.getEnd());
        il.setPositions();
        code.compile();
    }

    /**
     * Stores the arguments, then this, in fresh locals from floor; with
     * npCheck, the null check of this between them (see the class comment).
     *
     * @return the check's branch when it is to go on to the callee's first
     *         instruction, which is not copied yet; otherwise null.
     */
    private BranchHandle insertPrologue(MethodCode code, InstructionList il, InstructionHandle next,
                                        MethodInfo invokee, int floor, boolean npCheck) {
        int offset = invokee.isStatic() ? floor : floor + 1;
        Type[] types = invokee.getArgumentTypes();
        offset += TypeHelper.getNumSlots(types);
        // The arguments are on the stack, the last on top: store them last first.
        for (int i = types.length - 1; i >= 0; i--) {
            offset -= types[i].getSize();
            il.insert(next, TypeHelper.createStoreInstruction(types[i], offset));
        }
        if (invokee.isStatic()) {
            return null;
        }
        if (!npCheck) {
            il.insert(next, new ASTORE(floor));
            return null;
        }
        // The arguments are stored, so the receiver is on top: where the call
        // would have tested it, before any of the callee's code.
        boolean storeThis = usesLocalZero(invokee.getCode());
        if (storeThis) {
            il.insert(next, new DUP());
        }
        BranchHandle check = il.insert(next, new IFNONNULL(null));
        il.insert(next, new INVOKESTATIC(code.getConstantPoolGen().addMethodref(
                NULL_CHECK_CLASS, NULL_CHECK_METHOD, NULL_CHECK_SIGNATURE)));
        if (!storeThis) {
            return check;
        }
        check.setTarget(il.insert(next, new ASTORE(floor)));
        return null;
    }

    private InstructionHandle copyInstruction(MethodCode code, MethodInfo invokee, StacksizeAnalysis stack,
                                              InstructionList il, InstructionHandle src,
                                              InstructionHandle next, int floor) {
        Instruction instr = src.getInstruction();
        Instruction c = code.copyFrom(invokee.getClassInfo(), instr);
        InstructionHandle ih;

        if (instr instanceof LocalVariableInstruction) {
            ((LocalVariableInstruction) c).setIndex(floor + ((LocalVariableInstruction) instr).getIndex());
            ih = il.insert(next, c);
        } else if (instr instanceof ReturnInstruction) {
            // A return becomes a jump to the end; the last one falls through.
            ih = src.getNext() != null ? il.insert(next, new GOTO(next)) : null;
            // Anything left on the stack under the return value is popped:
            // value to a local, pops, value back (javac leaves none).
            Type type = ((ReturnInstruction) instr).getType();
            int left = stack.getStacksizeBefore(src) - type.getSize();
            if (left != 0) {
                InstructionHandle store = il.insert(ih == null ? next : ih,
                        TypeHelper.createStoreInstruction(type, floor));
                il.append(store, TypeHelper.createLoadInstruction(type, floor));
                while (left > 0) {
                    if (left > 1) { il.append(store, new POP2()); left -= 2; }
                    else { il.append(store, new POP()); left--; }
                }
                ih = store;
            }
        } else if (c instanceof BranchInstruction) {
            ih = il.insert(next, (BranchInstruction) c);
        } else {
            ih = il.insert(next, c);
        }
        return ih;
    }

    /** Copied branches point at the copies; a branch to the removed last return goes to next. */
    private static void remapTargets(Map<InstructionHandle, InstructionHandle> map, InstructionHandle next) {
        for (Map.Entry<InstructionHandle, InstructionHandle> e : map.entrySet()) {
            Instruction i = e.getKey().getInstruction();
            Instruction c = e.getValue().getInstruction();
            if (!(i instanceof BranchInstruction) || !(c instanceof BranchInstruction)) continue;
            BranchInstruction bi = (BranchInstruction) i;
            BranchInstruction bc = (BranchInstruction) c;
            if (bi instanceof Select) {
                InstructionHandle[] targets = ((Select) bi).getTargets();
                for (int j = 0; j < targets.length; j++) {
                    InstructionHandle t = map.get(targets[j]);
                    ((Select) bc).setTarget(j, t != null ? t : next);
                }
            }
            InstructionHandle t = map.get(bi.getTarget());
            bc.setTarget(t != null ? t : next);
        }
    }
}
