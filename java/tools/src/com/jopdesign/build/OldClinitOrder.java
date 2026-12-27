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


import org.apache.bcel.Const;
import org.apache.bcel.classfile.ConstantCP;
import org.apache.bcel.classfile.Constant;
import org.apache.bcel.classfile.ConstantClass;
import org.apache.bcel.classfile.ConstantFieldref;
import org.apache.bcel.classfile.ConstantInterfaceMethodref;
import org.apache.bcel.classfile.ConstantNameAndType;
import org.apache.bcel.classfile.ConstantPool;
import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.classfile.Method;
import org.apache.bcel.generic.CPInstruction;
import org.apache.bcel.generic.ConstantPoolGen;
import org.apache.bcel.generic.InstructionHandle;
import org.apache.bcel.generic.InstructionList;
import org.apache.bcel.generic.LDC;
import org.apache.bcel.generic.MethodGen;
import org.apache.bcel.util.InstructionFinder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Find a correct order of static class initializers (<clinit>)
 * @author martin
 * <p>Part of JOPizer's class model, the only one the linker has. It was marked
 * deprecated in favour of {@code com.jopdesign.common}, but JOPizer was never
 * ported, so the mark came off in status item 213, where the tools build
 * started refusing deprecated calls. The mark said: use ClinitOrder from
 * common.tools with the new *Info classes instead.
 */
public class OldClinitOrder extends AppVisitor {


	Map clinit = new HashMap();
	
	public OldClinitOrder(OldAppInfo jz) {
		super(jz);
	}
		
	public void visitJavaClass(JavaClass clazz) {
		super.visitJavaClass(clazz);
		OldMethodInfo mi = getCli().getMethodInfo(OldAppInfo.clinitSig);
		if (mi!=null) {
			visited.clear();
			// A trap for a method nothing calls (UnusedCode) is no use of what it prints with.
			visited.add(ai.cliMap.get(JOPizer.helpClass).getMethodInfo(UnusedCode.TRAP + "()V"));
			Set depends = findDependencies(getCli(), mi);
			// A SUPERCLASS IS INITIALISED FIRST (JLS 12.4.2, step 7). The
			// analysis above sees only what the <clinit> itself references,
			// and a subclass initialiser need not mention its superclass at
			// all -- so this ordering, which every JVM guarantees, was left
			// to chance (status item 142).
			for (OldClassInfo sup = getCli().superClass; sup != null; sup = sup.superClass) {
				if (sup != getCli() && sup.getMethodInfo(OldAppInfo.clinitSig) != null) {
					depends.add(sup);
				}
			}
			clinit.put(getCli(), depends);
		}
	}	
	
	
	/** The methods looked into for this <clinit>. Once is enough, for what each needs is
	 *  added to its caller's; and until 2026-12-26 two methods that call each other were
	 *  followed until the linker's own stack was gone (status item 224). */
	private final Set<OldMethodInfo> visited = new HashSet<OldMethodInfo>();

	private Set findDependencies(OldClassInfo cli, OldMethodInfo mi) {

//		System.out.println("find dep. in "+cli.clazz.getClassName()+":"+mi.getMethod().getName());
		Method method = mi.getMethod();
		Set depends = new HashSet();
		if (method.isNative() || method.isAbstract() || !visited.add(mi)) {
			// nothing to do
			// or should we look for all possible subclasses on
			// abstract.... or in general also all possible
			// subclasses???? :-(
			return depends;
		}

		ConstantPool cpool = cli.clazz.getConstantPool();
		ConstantPoolGen cpoolgen = new ConstantPoolGen(cpool);
		
		MethodGen mg  = new MethodGen(method, cli.clazz.getClassName(), cpoolgen);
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
			ConstantClass cocl = null;
			Set addDepends = null;
			String clname;
			OldClassInfo clinfo;
			OldMethodInfo minfo;
			switch(co.getTag()) {
			case Const.CONSTANT_Class:
				cocl = (ConstantClass) co;
				clname = cocl.getBytes(cpool).replace('/','.');
				clinfo = (OldClassInfo) ai.cliMap.get(clname);
				
				if (clinfo!=null) {
					minfo = clinfo.getMethodInfo("<init>()V");
					if (minfo!=null) {
						addDepends = findDependencies(clinfo, minfo);
					}
				}
				// check for all sub classes when no going up the hierarchy
//				if (!inRec) {
//					Object[] y = clinfo.getSubClasses().toArray();
//					for (int i=0; i<y.length; ++i) {
//						clinfo = (ClassInfo) y[i];
//						minfo = clinfo.getMethodInfo("<init>()V");
//						if (minfo!=null) {
//							System.out.println("known sub classes with this method");
//							System.out.println(((ClassInfo) y[i]).clazz.getClassName());						
//						}
//					}					
//				}

				break;
			case Const.CONSTANT_InterfaceMethodref:
				cocl = (ConstantClass) cpool.getConstant(((ConstantInterfaceMethodref) co).getClassIndex());
				clinfo = (OldClassInfo) ai.cliMap.get(cocl.getBytes(cpool).replace('/','.'));
				// One that names a class is a super call's (FindUsedConstants), and goes on.
				if (clinfo==null || clinfo.clazz.isInterface()) break;
			case Const.CONSTANT_Methodref:
				cocl = (ConstantClass) cpool.getConstant(((ConstantCP) co).getClassIndex());
				clname = cocl.getBytes(cpool).replace('/','.');
				clinfo = (OldClassInfo) ai.cliMap.get(clname);
				int sigidx = ((ConstantCP) co).getNameAndTypeIndex();
				ConstantNameAndType signt = (ConstantNameAndType) cpool.getConstant(sigidx);
				String sigstr = signt.getName(cpool)+signt.getSignature(cpool);
				if (clinfo!=null) {
					// also one that the class inherits (status item 224)
					minfo = clinfo.lookup(sigstr);
					if (minfo!=null) {
						addDepends = findDependencies(minfo.getCli(), minfo);
						if (minfo.getCli()!=clinfo && minfo.getMethod().isStatic()
								&& minfo.getCli().getMethodInfo(OldAppInfo.clinitSig)!=null) addDepends.add(minfo.getCli());
					}
				}
				// check for all sub classes when no going up the hierarchy
//				if (!inRec) {
//					Object[] x = clinfo.getSubClasses().toArray();
//					for (int i=0; i<x.length; ++i) {
//						clinfo = (ClassInfo) x[i];
//						minfo = clinfo.getMethodInfo(sigstr);
//						if (minfo!=null) {
//							System.out.println("known sub classes with this method");
//							System.out.println(((ClassInfo) x[i]).clazz.getClassName());						
//						}
//					}					
//				}
				
				break;
			case Const.CONSTANT_Fieldref:
				// A class literal's: naming a class does not initialise it.
				if (ii instanceof LDC) break;
				cocl = (ConstantClass) cpool.getConstant(((ConstantFieldref) co).getClassIndex());
				// The field can be an interface's or a superclass's (status item 224).
				clinfo = (OldClassInfo) ai.cliMap.get(cocl.getBytes(cpool).replace('/','.'));
				if (clinfo!=null) {
					ConstantNameAndType fnt = (ConstantNameAndType) cpool.getConstant(((ConstantFieldref) co).getNameAndTypeIndex());
					clinfo = clinfo.withField(fnt.getName(cpool), fnt.getSignature(cpool));
					if (clinfo!=null && clinfo!=cli && clinfo.getMethodInfo(OldAppInfo.clinitSig)!=null) depends.add(clinfo);
				}
				break;
			}
			if (cocl!=null) {
				clname = cocl.getBytes(cpool).replace('/','.');
				OldClassInfo clinf = (OldClassInfo) ai.cliMap.get(clname);
				if (clinf!=null) {
					if (clinf.getMethodInfo(OldAppInfo.clinitSig)!=null) {
						// don't add myself as dependency
						if (clinf!=cli) {
							depends.add(clinf);
						}
					}					
				}
			}
			
			if (addDepends!=null) {
				Iterator itAddDep = addDepends.iterator();
				while (itAddDep.hasNext()) {
					OldClassInfo addCli = (OldClassInfo) itAddDep.next();
					// Itself, by way of another: an initialiser that makes one of the
					// class's own subclasses, as an enum's does for a constant with a
					// body. Java lets it, for the class is being initialised already
					// (status item 224). A cycle of two classes is found below.
					if (addCli==cli) continue;
					depends.add(addCli);
				}
			}
			
			
		}
		
		il.dispose();
		
		return depends;
	}
	/**
	 * The classes with a <clinit>, by name: the one order in this class that
	 * does not depend on hashing.
	 */
	private TreeMap byName() {
		TreeMap m = new TreeMap();
		Iterator it = clinit.keySet().iterator();
		while (it.hasNext()) {
			OldClassInfo c = (OldClassInfo) it.next();
			m.put(c.clazz.getClassName(), c);
		}
		return m;
	}

	/**
	 * Print the dependencies, sorted by name so a build log is reproducible
	 * too.
	 */
	private void printDependency() {

		Iterator itCliSet = byName().values().iterator();
		while (itCliSet.hasNext()) {
		
			OldClassInfo clinf = (OldClassInfo) itCliSet.next();
			System.out.println("Class "+clinf.clazz.getClassName());
			TreeMap deps = new TreeMap();
			Iterator it = ((Set) clinit.get(clinf)).iterator();
			while (it.hasNext()) {
				OldClassInfo clf = (OldClassInfo) it.next();
				deps.put(clf.clazz.getClassName(), clf);
			}
			it = deps.keySet().iterator();
			while(it.hasNext()) {
				System.out.println("\tdepends "+it.next());
			}
		}
	}
	
	/**
	 * Find a 'correct' order for the static <clinit>.
	 * Throws an error on cyclic dependencies.
	 *
	 * THE ORDER IS A FUNCTION OF THE CLASS NAMES AND THEIR DEPENDENCIES ONLY
	 * (status item 142). It used to append ready classes in the iteration order
	 * of a HashMap keyed by OldClassInfo, which hashes by identity, so a change
	 * to the tool's own classpath (d31ee3b) reordered every image's <clinit>
	 * table. Now: repeatedly take the ready class -- every dependency already
	 * placed -- whose name sorts first. That is the lexicographically least
	 * topological order, the same for any JVM, classpath or hash.
	 *
	 * -Djop.clinit.tiebreak=reverse takes the name that sorts LAST instead.
	 * Both are valid orders for the dependencies the analysis FOUND; an app
	 * that passes under one and fails under the other has a dependency the
	 * analysis missed. .github/scripts/check-clinit-order.sh uses it so that a
	 * dependency it checks cannot be satisfied by the name order alone.
	 *
	 * @return the ordered list of classes
	 */
	public List findOrder() {

		printDependency();

		String tiebreak = System.getProperty("jop.clinit.tiebreak", "name");
		boolean reverse;
		if (tiebreak.equals("name")) {
			reverse = false;
		} else if (tiebreak.equals("reverse")) {
			reverse = true;
		} else {
			throw new Error("-Djop.clinit.tiebreak=" + tiebreak
					+ ": expected name or reverse");
		}

		List pending = new ArrayList(byName().values());
		if (reverse) {
			java.util.Collections.reverse(pending);
		}
		Set placed = new HashSet();
		List order = new LinkedList();

		while (!pending.isEmpty()) {
			OldClassInfo next = null;
			Iterator it = pending.iterator();
			while (it.hasNext()) {
				OldClassInfo c = (OldClassInfo) it.next();
				if (placed.containsAll((Set) clinit.get(c))) {
					next = c;
					it.remove();
					break;
				}
			}
			if (next == null) {
				printDependency();
				StringBuffer names = new StringBuffer();
				it = pending.iterator();
				while (it.hasNext()) {
					names.append(' ').append(((OldClassInfo) it.next()).clazz.getClassName());
				}
				throw new Error("Cyclic dependency in <clinit> among:" + names);
			}
			order.add(next);
			placed.add(next);
		}

		return order;
	}

}
