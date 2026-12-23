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

package com.jopdesign.jcopter.analysis;

import com.jopdesign.common.MethodInfo;
import com.jopdesign.common.misc.AppInfoError;
import com.jopdesign.common.type.ConstantDoubleInfo;
import com.jopdesign.common.type.ConstantFieldInfo;
import com.jopdesign.common.type.ConstantFloatInfo;
import com.jopdesign.common.type.ConstantIntegerInfo;
import com.jopdesign.common.type.ConstantLongInfo;
import com.jopdesign.common.type.TypeHelper;
import com.jopdesign.common.type.ValueInfo;
import com.jopdesign.common.type.ValueTable;
import org.apache.bcel.Const;
import org.apache.bcel.generic.ANEWARRAY;
import org.apache.bcel.generic.ArrayInstruction;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.CPInstruction;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.ConstantPushInstruction;
import org.apache.bcel.generic.ConversionInstruction;
import org.apache.bcel.generic.FieldInstruction;
import org.apache.bcel.generic.IINC;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InvokeInstruction;
import org.apache.bcel.generic.LoadInstruction;
import org.apache.bcel.generic.MULTIANEWARRAY;
import org.apache.bcel.generic.NEW;
import org.apache.bcel.generic.NEWARRAY;
import org.apache.bcel.generic.StoreInstruction;
import org.apache.bcel.generic.Type;

/**
 * This is a helper class to analyse value mappings of stack and local slots.
 *
 * TODO currently just a bunch of code, needs cleanup and more generic implementation. Maybe use DFA code?
 *      - make DFA to construct FlowGraph on the fly (in Interpreter, use "GraphProvider" instead of DFATool)
 *      - add bottom/top/.. elements to type system
 *      - implement as dfa analysis, no callstrings, no following of invokes, track copies
 *
 * @author Stefan Hepp (stefan@stefant.org)
 */
public class ValueMapAnalysis {
    private final MethodInfo methodInfo;
    private final ConstantPoolGen cpg;

    private ValueTable values;

    public ValueMapAnalysis(MethodInfo methodInfo) {
        this.methodInfo = methodInfo;
        this.cpg = methodInfo.getConstantPoolGen();

        values = new ValueTable();
    }

    public void loadParameters() {
        values.clear();
        if (!methodInfo.isStatic()) {
            values.addLocalValue(new ValueInfo(methodInfo));
        }
        int i = 0;
        for (Type type : methodInfo.getArgumentTypes()) {
            values.addLocalValue(new ValueInfo(type, i++));
        }
    }

    public void transfer(Instruction instruction) {

        switch (instruction.getOpcode()) {
            case Const.NOP:
                break;

            case Const.ACONST_NULL:
                values.push(new ValueInfo(Type.NULL));
                break;

            case Const.ICONST_M1:
            case Const.ICONST_0:
            case Const.ICONST_1:
            case Const.ICONST_2:
            case Const.ICONST_3:
            case Const.ICONST_4:
            case Const.ICONST_5:
            case Const.BIPUSH:
            case Const.SIPUSH: {
                ConstantPushInstruction instr = (ConstantPushInstruction) instruction;
                int value = instr.getValue().intValue();
                values.push(new ValueInfo(instr.getType(cpg), new ConstantIntegerInfo(value)));
                break;
            }
            case Const.LCONST_0:
            case Const.LCONST_1: {
                ConstantPushInstruction instr = (ConstantPushInstruction) instruction;
                long value = instr.getValue().longValue();
                values.push(new ValueInfo(instr.getType(cpg), new ConstantLongInfo(value)));
                break;
            }

            case Const.FCONST_0:
            case Const.FCONST_1:
            case Const.FCONST_2: {
                ConstantPushInstruction instr = (ConstantPushInstruction) instruction;
                float value = instr.getValue().floatValue();
                values.push(new ValueInfo(instr.getType(cpg), new ConstantFloatInfo(value)));
                break;
            }
            case Const.DCONST_0:
            case Const.DCONST_1: {
                ConstantPushInstruction instr = (ConstantPushInstruction) instruction;
                double value = instr.getValue().doubleValue();
                values.push(new ValueInfo(instr.getType(cpg), new ConstantDoubleInfo(value)));
                break;
            }

            case Const.LDC:
            case Const.LDC_W:
            case Const.LDC2_W: {
                CPInstruction instr = (CPInstruction) instruction;
                values.push(new ValueInfo(methodInfo.getClassInfo().getConstantInfo(instr.getIndex())));
                break;
            }

            case Const.ISTORE_0:
            case Const.ISTORE_1:
            case Const.ISTORE_2:
            case Const.ISTORE_3:
            case Const.ISTORE:
            case Const.ASTORE_0:
            case Const.ASTORE_1:
            case Const.ASTORE_2:
            case Const.ASTORE_3:
            case Const.ASTORE:
            case Const.LSTORE_0:
            case Const.LSTORE_1:
            case Const.LSTORE_2:
            case Const.LSTORE_3:
            case Const.LSTORE:
            case Const.DSTORE_0:
            case Const.DSTORE_1:
            case Const.DSTORE_2:
            case Const.DSTORE_3:
            case Const.DSTORE: 
            case Const.FSTORE_0:
            case Const.FSTORE_1:
            case Const.FSTORE_2:
            case Const.FSTORE_3:
            case Const.FSTORE: {
                StoreInstruction instr = (StoreInstruction) instruction;
                int index = instr.getIndex();
                values.setLocalValue(index, values.popValue());
                break;
            }
            
            case Const.ILOAD_0:
            case Const.ILOAD_1:
            case Const.ILOAD_2:
            case Const.ILOAD_3:
            case Const.ILOAD:
            case Const.LLOAD_0:
            case Const.LLOAD_1:
            case Const.LLOAD_2:
            case Const.LLOAD_3:
            case Const.LLOAD:
            case Const.FLOAD_0:
            case Const.FLOAD_1:
            case Const.FLOAD_2:
            case Const.FLOAD_3:
            case Const.FLOAD:
            case Const.DLOAD_0:
            case Const.DLOAD_1:
            case Const.DLOAD_2:
            case Const.DLOAD_3:
            case Const.DLOAD:
            case Const.ALOAD_0:
            case Const.ALOAD_1:
            case Const.ALOAD_2:
            case Const.ALOAD_3:
            case Const.ALOAD: {
                LoadInstruction instr = (LoadInstruction) instruction;
                int index = instr.getIndex();
                values.push(values.getLocalValue(index));
                break;
            }

            case Const.DUP:
                values.push(values.top());
                break;
            case Const.DUP_X1:
                values.insert(2, values.top());
                break;
            case Const.DUP_X2:
                values.insert(3, values.top());
            case Const.DUP2:
                values.push(values.top(1), false);
                values.push(values.top(1), false);
                break;
            case Const.DUP2_X1:
                values.insert(3, values.top(1));
                values.insert(3, values.top(0));
                break;
            case Const.DUP2_X2:
                values.insert(4, values.top(1));
                values.insert(4, values.top(0));
                break;
            case Const.POP:
                values.pop();
                break;
            case Const.POP2:
                values.pop();
                values.pop();
                break;

            case Const.SWAP:
                values.insert(1, values.pop());
                break;

            case Const.IASTORE:
            case Const.LASTORE:
            case Const.FASTORE:
            case Const.DASTORE:
            case Const.CASTORE:
            case Const.SASTORE:
            case Const.BASTORE:
            case Const.AASTORE:
                values.popValue();
                values.pop();
                values.pop();
                break;

            case Const.IALOAD:
            case Const.LALOAD:
            case Const.FALOAD:
            case Const.DALOAD:
            case Const.CALOAD:
            case Const.SALOAD:
            case Const.BALOAD:
            case Const.AALOAD: {
                values.pop();
                values.pop();
                Type t = ((ArrayInstruction)instruction).getType(cpg);
                values.push(new ValueInfo(t));
                break;
            }

            case Const.IINC: {
                int i = ((IINC)instruction).getIndex();
                ValueInfo old = values.getLocalValue(i);
                if (old.isConstantValue() && old.getConstantValue() instanceof ConstantIntegerInfo) {
                    ConstantIntegerInfo value = (ConstantIntegerInfo) old.getConstantValue();
                    int newval = value.getValue() + ((IINC)instruction).getIncrement();
                    values.setLocalValue(i, new ValueInfo(new ConstantIntegerInfo(newval)));
                } else {
                    values.setLocalValue(i, new ValueInfo(Type.INT));
                }
                break;
            }

            case Const.IADD:
            case Const.ISUB:
            case Const.IMUL:
            case Const.IDIV:
            case Const.IREM:
            case Const.IAND:
            case Const.IOR:
            case Const.IXOR:
            case Const.ISHL:
            case Const.ISHR:
            case Const.IUSHR:
                values.pop();
            case Const.INEG:
                values.pop();
                values.push(new ValueInfo(Type.INT));
                break;
            case Const.FADD:
            case Const.FSUB:
            case Const.FMUL:
            case Const.FDIV:
            case Const.FREM:
                values.pop();
            case Const.FNEG:
                values.pop();
                values.push(new ValueInfo(Type.FLOAT));
                break;
            case Const.LADD:
            case Const.LSUB:
            case Const.LMUL:
            case Const.LDIV:
            case Const.LREM:
            case Const.LAND:
            case Const.LOR:
            case Const.LXOR:
                values.pop();
                values.pop();
            case Const.LNEG:
                values.pop();
                values.pop();
                values.push(new ValueInfo(Type.LONG));
                break;
            case Const.DADD:
            case Const.DSUB:
            case Const.DMUL:
            case Const.DDIV:
            case Const.DREM:
                values.pop();
                values.pop();
            case Const.DNEG:
                values.pop();
                values.pop();
                values.push(new ValueInfo(Type.DOUBLE));
                break;
            case Const.LSHL:
            case Const.LSHR:
            case Const.LUSHR:
                values.pop();
                values.pop();
                values.pop();
                values.push(new ValueInfo(Type.LONG));
                break;

            case Const.I2B:
            case Const.I2C:
            case Const.I2S:
            case Const.I2L:
            case Const.I2F:
            case Const.I2D:
            case Const.L2I:
            case Const.L2F:
            case Const.L2D:
            case Const.F2I:
            case Const.F2L:
            case Const.F2D:
            case Const.D2I:
            case Const.D2L:
            case Const.D2F: {
                values.popValue();
                values.push(new ValueInfo( ((ConversionInstruction)instruction).getType(cpg) ));
                break;
            }

            case Const.LCMP:
            case Const.DCMPL:
            case Const.DCMPG:
                values.pop();
                values.pop();
            case Const.FCMPL:
            case Const.FCMPG:
                values.pop();
                values.pop();
                values.push( new ValueInfo(Type.INT) );
                break;

            case Const.IF_ICMPEQ:
            case Const.IF_ICMPNE:
            case Const.IF_ICMPLT:
            case Const.IF_ICMPGE:
            case Const.IF_ICMPGT:
            case Const.IF_ICMPLE:
            case Const.IF_ACMPEQ:
            case Const.IF_ACMPNE:
                values.pop();
            case Const.IFEQ:
            case Const.IFNE:
            case Const.IFLT:
            case Const.IFGE:
            case Const.IFLE:
            case Const.IFGT:
            case Const.IFNULL:
            case Const.IFNONNULL:
                values.pop();
                break;

            case Const.GOTO:
            case Const.RET:
                break;
            case Const.JSR:
                // This is of type 'returnAddress'
                values.push( new ValueInfo(Type.INT));
                break;

            case Const.ARETURN:
            case Const.IRETURN:
            case Const.LRETURN:
            case Const.FRETURN:
            case Const.DRETURN:
            case Const.RETURN:
                values.clearStack();
                break;

            case Const.LOOKUPSWITCH:
            case Const.TABLESWITCH:
                values.pop();
                break;

            case Const.GETFIELD:
                values.pop();
            case Const.GETSTATIC: {
                FieldInstruction f = (FieldInstruction)instruction;
                ConstantFieldInfo field = (ConstantFieldInfo) methodInfo.getClassInfo().getConstantInfo(f.getIndex());
                values.push(new ValueInfo(f.getFieldType(cpg), field.getValue()));
                break;
            }
            case Const.PUTFIELD:
                values.pop();
            case Const.PUTSTATIC: {
                FieldInstruction f = (FieldInstruction)instruction;
                values.pop(f.getFieldType(cpg).getSize());
                break;
            }

            case Const.INVOKEVIRTUAL:
            case Const.INVOKEINTERFACE:
            case Const.INVOKESPECIAL:
                values.pop();
            case Const.INVOKESTATIC: {
                InvokeInstruction invoke = (InvokeInstruction)instruction;
                values.pop(TypeHelper.getNumSlots(invoke.getArgumentTypes(cpg)));
                values.push(new ValueInfo(invoke.getReturnType(cpg)));
                break;
            }

            case Const.MONITORENTER:
            case Const.MONITOREXIT:
                values.pop();
                break;

            case Const.ATHROW:
                ValueInfo ref = values.pop();
                values.clearStack();
                values.push(ref);
                break;
            case Const.CHECKCAST:
                break;
            case Const.INSTANCEOF:
                values.pop();
                values.push( new ValueInfo(Type.INT) );
                break;

            case Const.NEW:
                values.push(new ValueInfo( ((NEW)instruction).getType(cpg) ));
                break;
            case Const.NEWARRAY: {
                Type t = ((NEWARRAY)instruction).getType();
                values.push(new ValueInfo( new ArrayType(t, 1)));
                break;
            }
            case Const.ANEWARRAY: {
                Type t = ((ANEWARRAY)instruction).getType(cpg);
                values.push(new ValueInfo( new ArrayType(t, 1)));
                break;
            }
            case Const.MULTIANEWARRAY: {
                MULTIANEWARRAY instr = (MULTIANEWARRAY) instruction;
                values.pop(instr.getDimensions());
                values.push(new ValueInfo( new ArrayType(instr.getType(cpg), instr.getDimensions()) ));
                break;
            }

            case Const.ARRAYLENGTH:
                values.pop();
                values.push(new ValueInfo(Type.INT));
                break;

            default:
                throw new AppInfoError("Instruction not supported: "+instruction);
        }

    }

    public ValueTable getValueTable() {
        return values;
    }

}
