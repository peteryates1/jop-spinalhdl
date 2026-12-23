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

package com.jopdesign.common.type;

import com.jopdesign.common.misc.AppInfoError;
import com.jopdesign.common.misc.MiscUtils;
import org.apache.bcel.Const;
import org.apache.bcel.generic.ANEWARRAY;
import org.apache.bcel.generic.ArithmeticInstruction;
import org.apache.bcel.generic.ArrayInstruction;
import org.apache.bcel.generic.ArrayType;
import org.apache.bcel.generic.CHECKCAST;
import org.apache.bcel.generic.CPInstruction;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.ConstantPushInstruction;
import org.apache.bcel.generic.ConversionInstruction;
import org.apache.bcel.generic.FieldInstruction;
import org.apache.bcel.generic.GETFIELD;
import org.apache.bcel.generic.Instruction;
import org.apache.bcel.generic.InvokeInstruction;
import org.apache.bcel.generic.LoadInstruction;
import org.apache.bcel.generic.MULTIANEWARRAY;
import org.apache.bcel.generic.NEW;
import org.apache.bcel.generic.NEWARRAY;
import org.apache.bcel.generic.PUTFIELD;
import org.apache.bcel.generic.PUTSTATIC;
import org.apache.bcel.generic.ReturnInstruction;
import org.apache.bcel.generic.StoreInstruction;
import org.apache.bcel.generic.Type;
import org.apache.bcel.generic.TypedInstruction;

import java.util.Arrays;

/**
 * Just a container of various helper methods to work with types
 * @author Stefan Hepp (stefan@stefant.org)
 */
public class StackHelper {

    public static Type[] consumeStack(ConstantPoolGen cpg, Instruction instruction) {

        // TODO any better (BCEL) way to do this?

        switch (instruction.getOpcode()) {
            case Const.NOP:
            case Const.ACONST_NULL:
            case Const.ICONST_M1:
            case Const.ICONST_0:
            case Const.ICONST_1:
            case Const.ICONST_2:
            case Const.ICONST_3:
            case Const.ICONST_4:
            case Const.ICONST_5:
            case Const.BIPUSH:
            case Const.SIPUSH:
            case Const.LCONST_0:
            case Const.LCONST_1:
            case Const.FCONST_0:
            case Const.FCONST_1:
            case Const.FCONST_2:
            case Const.DCONST_0:
            case Const.DCONST_1:
            case Const.LDC:
            case Const.LDC_W:
            case Const.LDC2_W:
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
            case Const.ALOAD:
                return Type.NO_ARGS;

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
                return new Type[] { instr.getType(cpg) };
            }

            case Const.DUP:
                return new Type[] {Type.UNKNOWN};
            case Const.DUP_X1:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP_X2:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP2:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP2_X1:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP2_X2:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};
            case Const.POP:
                return new Type[] {Type.UNKNOWN};
            case Const.POP2:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN};
            case Const.SWAP:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN};

            case Const.IASTORE:
            case Const.FASTORE:
            case Const.LASTORE:
            case Const.DASTORE:
            case Const.CASTORE:
            case Const.SASTORE:
            case Const.BASTORE:
            case Const.AASTORE: {
                Type t = ((ArrayInstruction)instruction).getType(cpg);
                return new Type[] { new ArrayType(t, 1), Type.INT, t };
            }

            case Const.IALOAD:
            case Const.LALOAD:
            case Const.FALOAD:
            case Const.DALOAD:
            case Const.CALOAD:
            case Const.SALOAD:
            case Const.BALOAD:
            case Const.AALOAD: {
                Type t = ((ArrayInstruction)instruction).getType(cpg);
                return new Type[] { new ArrayType(t, 1), Type.INT };
            }

            case Const.IINC:
                return Type.NO_ARGS;

            case Const.IADD:
            case Const.ISUB:
            case Const.IMUL:
            case Const.IDIV:
            case Const.IREM:
            case Const.ISHL:
            case Const.ISHR:
            case Const.IUSHR:
            case Const.IAND:
            case Const.IOR:
            case Const.IXOR:
                return new Type[] {Type.INT, Type.INT};
            case Const.INEG:
                return new Type[] {Type.INT};
            case Const.LADD:
            case Const.LSUB:
            case Const.LMUL:
            case Const.LDIV:
            case Const.LREM:
            case Const.LAND:
            case Const.LOR:
            case Const.LXOR:
                return new Type[] {Type.LONG, Type.LONG};
            case Const.LSHL:
            case Const.LSHR:
            case Const.LUSHR:
                return new Type[] {Type.LONG, Type.INT};
            case Const.LNEG:
                return new Type[] {Type.LONG};
            case Const.FADD:
            case Const.FSUB:
            case Const.FMUL:
            case Const.FDIV:
            case Const.FREM:
                return new Type[] {Type.FLOAT, Type.FLOAT};
            case Const.FNEG:
                return new Type[] {Type.FLOAT};
            case Const.DADD:
            case Const.DSUB:
            case Const.DMUL:
            case Const.DDIV:
            case Const.DREM:
                return new Type[] {Type.DOUBLE, Type.DOUBLE};
            case Const.DNEG:
                return new Type[] {Type.DOUBLE};

            case Const.I2B:
            case Const.I2C:
            case Const.I2S:
            case Const.I2L:
            case Const.I2F:
            case Const.I2D:
                return new Type[] {Type.INT};
            case Const.L2I:
            case Const.L2F:
            case Const.L2D:
                return new Type[] {Type.LONG};
            case Const.F2I:
            case Const.F2L:
            case Const.F2D:
                return new Type[] {Type.FLOAT};
            case Const.D2I:
            case Const.D2L:
            case Const.D2F:
                return new Type[] {Type.FLOAT};

            case Const.LCMP:
            case Const.FCMPL:
            case Const.FCMPG:
            case Const.DCMPL:
            case Const.DCMPG: {
                Type t = ((TypedInstruction)instruction).getType(cpg);
                return new Type[] {t, t};
            }

            case Const.IFNULL:
            case Const.IFNONNULL:
                return new Type[] {Type.OBJECT};
            case Const.IFEQ:
            case Const.IFNE:
            case Const.IFLT:
            case Const.IFGE:
            case Const.IFLE:
            case Const.IFGT:
                return new Type[] {Type.INT};
            case Const.IF_ICMPEQ:
            case Const.IF_ICMPNE:
            case Const.IF_ICMPLT:
            case Const.IF_ICMPGE:
            case Const.IF_ICMPGT:
            case Const.IF_ICMPLE:
                return new Type[] {Type.INT, Type.INT};
            case Const.IF_ACMPEQ:
            case Const.IF_ACMPNE:
                return new Type[] {Type.OBJECT, Type.OBJECT};

            case Const.GOTO:
            case Const.JSR:
            case Const.RET:
                return Type.NO_ARGS;

            case Const.RETURN:
                return Type.NO_ARGS;
            case Const.ARETURN:
            case Const.IRETURN:
            case Const.LRETURN:
            case Const.FRETURN:
            case Const.DRETURN: {
                Type t = ((ReturnInstruction)instruction).getType();
                return new Type[] {t};
            }

            case Const.LOOKUPSWITCH:
            case Const.TABLESWITCH:
                return new Type[] {Type.INT};

            case Const.PUTFIELD: {
                PUTFIELD p = (PUTFIELD)instruction;
                return new Type[] {p.getReferenceType(cpg), p.getFieldType(cpg)};
            }
            case Const.PUTSTATIC: {
                PUTSTATIC p = (PUTSTATIC)instruction;
                return new Type[] {p.getFieldType(cpg)};
            }
            case Const.GETFIELD: {
                GETFIELD g = (GETFIELD)instruction;
                return new Type[] {g.getReferenceType(cpg)};
            }
            case Const.GETSTATIC:
                return Type.NO_ARGS;

            case Const.INVOKESTATIC: {
                InvokeInstruction invoke = (InvokeInstruction)instruction;
                return invoke.getArgumentTypes(cpg); 
            }
            case Const.INVOKEVIRTUAL:
            case Const.INVOKEINTERFACE:
            case Const.INVOKESPECIAL: {
                InvokeInstruction invoke = (InvokeInstruction)instruction;
                return MiscUtils.concat(invoke.getReferenceType(cpg), invoke.getArgumentTypes(cpg));
            }

            case Const.MONITORENTER:
            case Const.MONITOREXIT:
                return new Type[] {Type.OBJECT};

            case Const.ATHROW:
                return new Type[] {Type.OBJECT};
                
            case Const.CHECKCAST:
            case Const.INSTANCEOF:
                return new Type[] {Type.OBJECT};

            case Const.NEW:
                return Type.NO_ARGS;

            case Const.NEWARRAY:
            case Const.ANEWARRAY:
                return new Type[] {Type.INT};
            case Const.MULTIANEWARRAY: {
                Type[] t = new Type[((MULTIANEWARRAY)instruction).getDimensions()];
                Arrays.fill(t, Type.INT);
                return t;
            }
            case Const.ARRAYLENGTH:
                return new Type[] {new ArrayType(Type.UNKNOWN, 1)};

            default:
                throw new AppInfoError("Instruction not supported: "+instruction);
        }

    }

    public static Type[] produceStack(ConstantPoolGen cpg, Instruction instruction) {

        switch (instruction.getOpcode()) {
            case Const.NOP:
                return Type.NO_ARGS;

            case Const.ACONST_NULL:
                return new Type[] {Type.NULL};

            case Const.ICONST_M1:
            case Const.ICONST_0:
            case Const.ICONST_1:
            case Const.ICONST_2:
            case Const.ICONST_3:
            case Const.ICONST_4:
            case Const.ICONST_5:
            case Const.BIPUSH:
            case Const.SIPUSH:
            case Const.LCONST_0:
            case Const.LCONST_1:
            case Const.FCONST_0:
            case Const.FCONST_1:
            case Const.FCONST_2:
            case Const.DCONST_0:
            case Const.DCONST_1: {
                ConstantPushInstruction instr = (ConstantPushInstruction)instruction;
                return new Type[] {instr.getType(cpg)};
            }

            case Const.LDC:
            case Const.LDC_W:
            case Const.LDC2_W: {
                CPInstruction instr = (CPInstruction) instruction;
                return new Type[] {instr.getType(cpg)};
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
            case Const.FSTORE:
                return Type.NO_ARGS;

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
                return new Type[] {instr.getType(cpg)};
            }

            case Const.DUP:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP_X1:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP_X2:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP2:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP2_X1:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};
            case Const.DUP2_X2:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN,
                                   Type.UNKNOWN, Type.UNKNOWN, Type.UNKNOWN};

            case Const.POP:
            case Const.POP2:
                return Type.NO_ARGS;

            case Const.SWAP:
                return new Type[] {Type.UNKNOWN, Type.UNKNOWN};

            case Const.IASTORE:
            case Const.LASTORE:
            case Const.FASTORE:
            case Const.DASTORE:
            case Const.CASTORE:
            case Const.SASTORE:
            case Const.BASTORE:
            case Const.AASTORE:
                return Type.NO_ARGS;

            case Const.IALOAD:
            case Const.LALOAD:
            case Const.FALOAD:
            case Const.DALOAD:
            case Const.CALOAD:
            case Const.SALOAD:
            case Const.BALOAD:
            case Const.AALOAD:
                return new Type[] { ((ArrayInstruction)instruction).getType(cpg) };

            case Const.IINC:
                return Type.NO_ARGS;

            case Const.IADD:
            case Const.ISUB:
            case Const.IMUL:
            case Const.IDIV:
            case Const.INEG:
            case Const.IREM:
            case Const.LADD:
            case Const.LSUB:
            case Const.LMUL:
            case Const.LDIV:
            case Const.LNEG:
            case Const.LREM:
            case Const.FADD:
            case Const.FSUB:
            case Const.FMUL:
            case Const.FDIV:
            case Const.FNEG:
            case Const.FREM:
            case Const.DADD:
            case Const.DSUB:
            case Const.DMUL:
            case Const.DDIV:
            case Const.DNEG:
            case Const.DREM:
            case Const.ISHL:
            case Const.ISHR:
            case Const.IUSHR:
            case Const.LSHL:
            case Const.LSHR:
            case Const.LUSHR:
            case Const.IAND:
            case Const.IOR:
            case Const.IXOR:
            case Const.LAND:
            case Const.LOR:
            case Const.LXOR:
                return new Type[] { ((ArithmeticInstruction)instruction).getType(cpg) };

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
            case Const.D2F:
                return new Type[] { ((ConversionInstruction)instruction).getType(cpg) };

            case Const.LCMP:
            case Const.FCMPL:
            case Const.FCMPG:
            case Const.DCMPL:
            case Const.DCMPG:
                return new Type[] {Type.INT};

            case Const.IFNULL:
            case Const.IFNONNULL:
            case Const.IFEQ:
            case Const.IFNE:
            case Const.IFLT:
            case Const.IFGE:
            case Const.IFLE:
            case Const.IFGT:
            case Const.IF_ICMPEQ:
            case Const.IF_ICMPNE:
            case Const.IF_ICMPLT:
            case Const.IF_ICMPGE:
            case Const.IF_ICMPGT:
            case Const.IF_ICMPLE:
            case Const.IF_ACMPEQ:
            case Const.IF_ACMPNE:
            case Const.GOTO:
            case Const.ARETURN:
            case Const.RETURN:
            case Const.IRETURN:
            case Const.LRETURN:
            case Const.FRETURN:
            case Const.DRETURN:
            case Const.LOOKUPSWITCH:
            case Const.TABLESWITCH:
                return Type.NO_ARGS;

            case Const.PUTFIELD:
            case Const.PUTSTATIC:
                return Type.NO_ARGS;

            case Const.GETFIELD:
            case Const.GETSTATIC: {
                FieldInstruction instr = (FieldInstruction)instruction;
                return new Type[] {instr.getFieldType(cpg)};
            }

            case Const.INVOKEVIRTUAL:
            case Const.INVOKEINTERFACE:
            case Const.INVOKESTATIC:
            case Const.INVOKESPECIAL: {
                InvokeInstruction invoke = (InvokeInstruction)instruction;
                Type t = invoke.getReturnType(cpg);
                if (Type.VOID.equals(t)) {
                    return Type.NO_ARGS;
                } else {
                    return new Type[] {t};
                }
            }

            case Const.MONITORENTER:
            case Const.MONITOREXIT:
            case Const.ATHROW:
                return Type.NO_ARGS;

            case Const.CHECKCAST:
                return new Type[] { ((CHECKCAST)instruction).getType(cpg) };
            case Const.INSTANCEOF:
                return new Type[] { Type.INT };

            case Const.NEW:
                return new Type[] { ((NEW)instruction).getType(cpg) };
            case Const.NEWARRAY: {
                Type t = ((NEWARRAY)instruction).getType();
                return new Type[] { new ArrayType(t, 1) };
            }
            case Const.ANEWARRAY: {
                Type t = ((ANEWARRAY)instruction).getType(cpg);
                return new Type[] { new ArrayType(t, 1) };
            }
            case Const.MULTIANEWARRAY: {
                MULTIANEWARRAY instr = (MULTIANEWARRAY) instruction;
                return new Type[] { new ArrayType(instr.getType(cpg), instr.getDimensions()) };
            }

            case Const.ARRAYLENGTH:
                return new Type[] {Type.INT};

            default:
                throw new AppInfoError("Instruction not supported: "+instruction);
        }
    }

}
