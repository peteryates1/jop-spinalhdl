/*
  This file is part of JOP, the Java Optimized Processor
    see <http://www.jopdesign.com/>

  Copyright (C) 2005-2008, Martin Schoeberl (martin@jopdesign.com)

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU General Public License as published by
  the Free Software Foundation, either version 3 of the License, or
  (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/

/*
 * Created on 04.06.2005
 *
 */
package com.jopdesign.build;


import java.util.Iterator;

import org.apache.bcel.Const;
import org.apache.bcel.classfile.Constant;
import org.apache.bcel.classfile.ConstantClass;
import org.apache.bcel.classfile.ConstantInterfaceMethodref;
import org.apache.bcel.classfile.ConstantString;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.CPInstruction;
import org.apache.bcel.generic.CodeExceptionGen;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.INVOKESPECIAL;
import org.apache.bcel.generic.INVOKESTATIC;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.LDC;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.generic.ObjectType;
import org.apache.bcel.util.InstructionFinder;

/**
 * Create a usefull constant pool mapping and change the index in the
 * instructions.
 * 
 * @author Flavius, Martin
 *
 *
 */
public class FindUsedConstants extends JOPizerVisitor {

	private ConstantPoolGen cpool;
	
	public FindUsedConstants(OldAppInfo jz) {
		super(jz);
	}
	
	public void visitJavaClass(JavaClass clazz) {

		super.visitJavaClass(clazz);
		
		cpool = new ConstantPoolGen(clazz.getConstantPool());

		Method[] methods = clazz.getMethods();
		boolean changed = false;
		
		for(int i=0; i < methods.length; i++) {
			if(!(methods[i].isAbstract() || methods[i].isNative())) {
				Method m = find(methods[i]);
				if (m != methods[i]) {
					getCli().getMethodInfo(m.getName()+m.getSignature()).setMethod(m);
					methods[i] = m;
					changed = true;
				}
			}
		}
		if (changed) clazz.setConstantPool(cpool.getFinalConstantPool());
//		clazz.setConstantPool(cpoolNew.getConstantPool());
//System.out.println(clazz.getConstantPool());
		
	}


	/** Notes that this class, or an array type's element class, must have a Class object. */
	private boolean needObject(String name) {
		if (name.startsWith("[")) {
			if (!name.endsWith(";")) return false;
			name = name.substring(name.indexOf('L') + 1, name.length() - 1);
		}
		JopClassInfo cli = (JopClassInfo) ai.cliMap.get(name);
		if (cli == null) return false;
		cli.needObject();
		return true;
	}

	/** A getClass(), called or already inlined. Object's leads to ArrayCalls', and that to
	 *  JVMHelp's; those are in every image and ask for nothing by themselves. */
	private boolean asksForClass(INVOKESTATIC call) {
		String in = clazz.getClassName(), of = call.getReferenceType(cpool).toString();
		if (in.equals("java.lang.ArrayCalls") || in.equals("java.lang.Object")) return false;
		String name = call.getMethodName(cpool);
		return of.equals("java.lang.ArrayCalls") && name.equals("getClass")
			|| of.equals("com.jopdesign.sys.JVMHelp") && name.equals("classOf");
	}

	/** Not a constructor's call, nor a private method's: those have the address already. */
	private boolean isSuperCall(INVOKESPECIAL call) {
		String name = call.getMethodName(cpool);
		OldClassInfo of = (OldClassInfo) ai.cliMap.get(call.getReferenceType(cpool).toString());
		if (name.equals("<init>") || of == null) return false;
		OldMethodInfo m = of.lookup(name + call.getSignature(cpool));
		return m != null && !m.getMethod().isPrivate();
	}

	/** Collects what the method uses. The method itself, or a new one if an instruction
	 *  of it had to refer to another constant. */
	private Method find(Method method) {
		boolean changed = false;
		
		MethodGen mg  = new MethodGen(method, clazz.getClassName(), cpool);
		InstructionList il  = mg.getInstructionList();
		InstructionFinder f = new InstructionFinder(il);
		
		// find instructions that access the constant pool
		// collect all indices to constants in ClassInfo
		String cpInstr = "CPInstruction";		
		for(Iterator it = f.search(cpInstr); it.hasNext(); ) {
			InstructionHandle[] match = (InstructionHandle[])it.next();
			InstructionHandle   first = match[0];
			
			CPInstruction ii = (CPInstruction)first.getInstruction();
			int idx = ii.getIndex();
			Constant co = cpool.getConstant(idx);
			if (ii instanceof INVOKESPECIAL && co instanceof ConstantInterfaceMethodref) {
				// X.super.m() calls an interface's method itself, and needs its address. An
				// invokeinterface needs its number in the interface table, and can be of the
				// same constant. So this gets one of its own, a Methodref that names an
				// interface, which JopClassInfo knows by that (status item 224).
				INVOKESPECIAL is = (INVOKESPECIAL) ii;
				idx = cpool.addMethodref(is.getReferenceType(cpool).toString(), is.getMethodName(cpool), is.getSignature(cpool));
				is.setIndex(idx);
				co = cpool.getConstant(idx);
				changed = true;
			} else if (ii instanceof INVOKESPECIAL && isSuperCall((INVOKESPECIAL) ii)) {
				// super.m() needs the method's address as well, and the other way round: one
				// of its own is an InterfaceMethodref that names a class. JOP had an instruction for
				// it, invokesuper, that found the method through the superclass's table, but on the
				// hardware it took the first argument for the object when it looked for null
				// (InvokeSuper, status items 224 and 225).
				INVOKESPECIAL is = (INVOKESPECIAL) ii;
				idx = cpool.addInterfaceMethodref(is.getReferenceType(cpool).toString(), is.getMethodName(cpool), is.getSignature(cpool));
				is.setIndex(idx);
				co = cpool.getConstant(idx);
				changed = true;
			}
			if (ii instanceof LDC && co instanceof ConstantClass) {
				// Foo.class is an object, and new, instanceof and a cast need the class's
				// structure: so this gets a constant of its own, which JopClassInfo gives
				// the object's address (status item 224). An array's stays: ArrayReceiver.
				String name = ((ConstantClass) co).getBytes(cpool.getConstantPool()).replace('/', '.');
				if (needObject(name) && !name.startsWith("[")) {
					idx = cpool.addFieldref(name, JopClassInfo.CLASS_LITERAL, "Ljava/lang/Class;");
					ii.setIndex(idx);
					getCli().addUsedConst(idx, 1);
					changed = true;
					continue;
				}
			}
			if (ii instanceof INVOKESTATIC && asksForClass((INVOKESTATIC) ii)) JopClassInfo.everyObject = true;
			// Only the strings that code uses go into the image.
			if (co instanceof ConstantString) StringInfo.addString(((ConstantString) co).getBytes(cpool.getConstantPool()));
			int len = 1;
			switch(co.getTag()) {
				case Const.CONSTANT_Long:
				case Const.CONSTANT_Double:
					len = 2;
					break;
			}
// System.out.println(co+" "+idx+" "+len);
			// we don't need the field references in the cpool anymore
			if (co.getTag()!=Const.CONSTANT_Fieldref) {
				getCli().addUsedConst(idx, len);				
			}
			
			// also modify the index!
//			Constant cnst = cpool.getConstant(ii.getIndex());
//			int newIndex = addConstant(cnst);
//System.out.println(ii+" -> "+newIndex);
//			ii.setIndex(newIndex);			
			
		}
		
		Method found = changed ? mg.getMethod() : method;
		il.dispose();

		CodeExceptionGen[] et = mg.getExceptionHandlers();
		for (int i = 0; i < et.length; i++) {
			ObjectType ctype = et[i].getCatchType();
			if (ctype != null) {
				getCli().addUsedConst(cpool.lookupClass(ctype.getClassName()), 1);
			}
		}
		return found;
	}
	
	
}
