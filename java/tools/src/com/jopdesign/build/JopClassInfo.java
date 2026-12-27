/*
  This file is part of JOP, the Java Optimized Processor
    see <http://www.jopdesign.com/>

  Copyright (C) 2004,2005, Flavius Gruian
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
 * Created on 05.06.2005
 *
 */
package com.jopdesign.build;

import java.io.PrintWriter;
import java.io.Serializable;
import java.util.*;
import java.util.Map.Entry;


import com.jopdesign.sys.Const;
import org.apache.bcel.classfile.*;

/**
 * Class Struct
 * <ul>
 * <li/> 0: instance size (class reference)
 * <li/> 1: pointer to static primitiv fields (if any)
 * <li/> 2: GC info field (one bit per field)
 * <li/> 3: pointer to super class
 * <li/> 4: pointer to interface table
 * <li/> 5+: method table, two words per entry,
 *           class reference (pointer back to class info),
 *           constant pool (cp),
 *           optional interface table
 * </ul>
 * <p>class variables are collected in one area for easier GC access of the
 * reference types</p>
 *
 * @author Flavius, Martin
 */

public class JopClassInfo extends OldClassInfo implements Serializable {

    public class JopCliVisitor extends CliVisitor implements Serializable {

        private static final long serialVersionUID = 1L;

        private ConstantPool cpool;

        public JopCliVisitor(Map<String, OldClassInfo> map) {
            super(map);
        }

        public void visitJavaClass(JavaClass clazz) {

            super.visitJavaClass(clazz);
            JopClassInfo cli = (JopClassInfo) this.cli;

            cpool = clazz.getConstantPool();

            if (clazz.isInterface()) {
                cli.interfaceID = ++cli.interfaceCnt;
                cli.interfaceList.add(cli.interfaceID - 1, clazz.getClassName());
            }
        }

        public void visitMethod(Method method) {

            super.visitMethod(method);
            // now get the MethodInfo back from the ClassInfo for
            // additional work.
            String methodId = method.getName() + method.getSignature();
            OldMethodInfo mi = getITMethodInfo(methodId);
            if (JOPizer.dumpMgci) {
                // GCRT
                new GCRTMethodInfo(mi, method);
            }
        }

    }

    private static final long serialVersionUID = 1L;

    static class IT implements Serializable {
        private static final long serialVersionUID = 1L;

        int nr;
        String key;
        JopMethodInfo meth;
    }

    // 'global' interface table
    static LinkedList listIT = new LinkedList();

    // list of all interfaces
    static ArrayList<String> interfaceList = new ArrayList<String>();

    static int nrObjMethods;
    static int bootAddress;
    static int jvmAddress;
    static int jvmHelpAddress;
    static int mainAddress;
    static int interfaceCnt;

    // virtual method table
    class ClVT implements Serializable {
        private static final long serialVersionUID = 1L;

        int len;
        // Method name plus signature is the key
        String[] key;
        JopMethodInfo mi[];
    }

    /**
     * Field table
     *
     * @author Martin
     *
     */
    class ClFT implements Serializable {
        private static final long serialVersionUID = 1L;
        int len;
        int instSize;
        // fieldname and signature
        String[] key;
        // index in the object
        int[] idx;
        int[] size;
        boolean[] isStatic;
        boolean[] isReference;

        public String toString() {
            StringBuffer sb = new StringBuffer();

            for (int i = 0; i < len; ++i) {
                sb.append(key[i] + " ");
            }

            return sb.toString();
        }
    }

    static int cntValueStatic = 0;
    static int cntRefStatic = 0;
    static int addrValueStatic = 0;
    static int addrRefStatic = 0;

    public int interfaceID;

    public ClVT clvt;

    public ClFT clft;
    private int instSize;
    private int instGCinfo;

    public List<Integer> cpoolUsed;
    public int cpoolArry[];
    public String cpoolComments[];

    public int staticValueVarAddress;
    public int staticRefVarAddress;
    public int classRefAddress;
    /**
     * Link-time addresses of the two interfaces every array implements.
     * Emitted into the special-pointer block so the runtime can answer
     * `(Cloneable) someArray` — arrays have no class struct and therefore no
     * interface table of their own.
     */
    public static int cloneableAddress;
    public static int serializableAddress;
    public int methodsAddress;
    public int cpoolAddress;
    public int iftableAddress;

    /** Mapping from original constant pool indices to constant pool indices used in the binary */

    private Map<Integer, Integer> cpoolMap = new TreeMap<Integer,Integer>();

    @Override
    public OldClassInfo newClassInfo(JavaClass jc, OldAppInfo ai) {
        return new JopClassInfo(jc, ai);
    }

    @Override
    public CliVisitor newCliVisitor(Map<String, OldClassInfo> map) {
        return new JopCliVisitor(map);
    }

    @Override
    public OldMethodInfo newMethodInfo(String mid) {
        return new JopMethodInfo(this, mid);
    }

    /**
     * A template of the cli type for the factory.
     *
     * @return
     */
    public static OldClassInfo getTemplate() {
        return new JopClassInfo(null, null);
    }

    /**
     * Constructor is only used by following two factory methods: getTemplate
     * for the dispatch of the creation with newClassInfo
     *
     * @param clazz
     * @param ai
     */
    private JopClassInfo(JavaClass clazz, OldAppInfo ai) {
        super(clazz, ai);
        methodsAddress = 0;
        cpoolAddress = 0;
        instSize = 0;
        instGCinfo = 0;
        cpoolUsed = new LinkedList<Integer>();

        // the template class info is created with a null pointer
        if (clazz != null) {
            if (clazz.getClassName().equals(JOPizer.stringClass)) {
                StringInfo.cli = this;
            }
            if (clazz.getClassName().equals(JOPizer.objectClass)) {
                nrObjMethods = clazz.getMethods().length;
            }
        }
    }

    /** Numbers the interfaces, and counts Object's methods, again: UnusedCode has left
     *  some out. */
    static void recount(OldAppInfo ai) {
        interfaceCnt = 0;
        interfaceList.clear();
        for (OldClassInfo c : ai.cliMap.values()) {
            if (c.clazz.isInterface()) {
                ((JopClassInfo) c).interfaceID = ++interfaceCnt;
                interfaceList.add(c.clazz.getClassName());
            }
        }
        nrObjMethods = ai.cliMap.get(JOPizer.objectClass).clazz.getMethods().length;
    }

    public JopMethodInfo getVTMethodInfo(String mid) {
        for (int i = 0; i < clvt.len; ++i) {
            if (clvt.key[i].equals(mid)) {
                return clvt.mi[i];
            }
        }
        return null;
    }

    /** Where this class's method table has the method, or -1. */
    private int vtIndex(String mid) {
        for (int i = 0; i < clvt.len; ++i) {
            if (clvt.key[i].equals(mid)) return i;
        }
        return -1;
    }

    public JopMethodInfo getITMethodInfo(String mid) {
        for (int j = 0; j < listIT.size(); ++j) {
            IT it = (IT) listIT.get(j);
            if (it.key.equals(mid)) {
                return it.meth;
            }
        }
        return null;
    }

    public ClVT getClVT() {

        if (clvt == null) {
            clvt = new ClVT();
        }
        return clvt;
    }

    public ClFT getClFT() {

        if (clft == null) {
            clft = new ClFT();
        }
        return clft;
    }

    public void setInstanceSize(int size) {
        instSize = size;
    }

    /**
     * Get an IT object.
     *
     * @return
     */
    public static IT getITObject() {
        return new IT();
    }

    void cntStaticFields() {

        int i;
        for (i = 0; i < clft.len; ++i) {
            if (clft.isStatic[i]) {
                if (clft.isReference[i]) {
                    cntRefStatic += clft.size[i];
                } else {
                    cntValueStatic += clft.size[i];
                }
            }
        }
    }

    public void setStaticAddresses() {

        // the class variables (the static fields) are in a special area
        staticRefVarAddress = addrRefStatic;
        staticValueVarAddress = addrValueStatic;
        for (int i = 0; i < clft.len; ++i) {
            if (clft.isStatic[i]) {
                // resolve the address
                // idx is now the static address
                if (clft.isReference[i]) {
                    clft.idx[i] = addrRefStatic;
                    addrRefStatic += clft.size[i];
                } else {
                    clft.idx[i] = addrValueStatic;
                    addrValueStatic += clft.size[i];
                }
            }
        }

    }
    /**
     * Calculate the size of the class info table, adjust the addresses and
     * return the next available address. Calculate GC info for the instance.
     *
     * @param addr
     * @return
     */
    public int setAddress(OldAppInfo ai, int addr) {

        int i;
        instGCinfo = getGCInfo();
        if (needsObject()) {
            textAddress = addr;
            addr += 1 + (clazz.getClassName().length() + 1) / 2 - Const.CLASS_OBJECT;
        }
        classRefAddress = addr;
        String cn = clazz.getClassName();
        if (cn.equals("java.lang.Cloneable")) {
            cloneableAddress = addr;
        } else if (cn.equals("java.io.Serializable")) {
            serializableAddress = addr;
        }
        // class head contains the instance size and
        // a pointer to the interface table
        // class references point to the instance size
        addr += ClassStructConstants.CLS_HEAD;
        // start of the method table, objects contain a pointer
        // to the start of this table (at ref-1)
        if (!clazz.isInterface()) {
            methodsAddress = addr;
            for (i = 0; i < clvt.len; ++i) {
                JopMethodInfo m = clvt.mi[i];
                m.structAddress = addr;
                if (clazz.getClassName().equals(JOPizer.startupClass)) {
                    if (m.methodId.equals(JOPizer.bootMethod)) {
                        bootAddress = addr;
                    }
                }
                if (clazz.getClassName().equals(ai.mainClass)) {
                    if (m.methodId.equals(JOPizer.mainMethod)) {
                        mainAddress = addr;
                    }
                }
                addr += ClassStructConstants.METH_STR;
            }
        } else if (!bodies().isEmpty()) {
            // An interface's methods with a body: static ones, defaults, its <clinit>.
            // Each needs a method struct of its own, because it can be called by its
            // address. Until 2026-12-26 one had a struct only in the table of a class that
            // implements the interface, if there was one and it had no method of that name:
            // an interface with an array constant, implemented by nobody, stopped the
            // machine at its <clinit> (status item 224).
            methodsAddress = addr;
            for (JopMethodInfo m : bodies()) {
                m.structAddress = addr;
                addr += ClassStructConstants.METH_STR;
            }
        }
        // back reference from cp-1 to class struct
        addr += 1;
        // constant pool
        cpoolAddress = addr;

        // System.out.println(clazz.getClassName()+"
        // cplen="+clazz.getConstantPool().getLength());
        // the final size of the cp plus the length field
        addr += cpoolUsed.size() + 1;

        // the optional interface table
        iftableAddress = 0;

        boolean needsInterfaceTable = false;
        for (i = 0; i < listIT.size(); i++) {
            IT it = (IT) listIT.get(i);
            boolean matchMethod = methods.containsKey(it.meth.methodId);

            boolean matchInterface = implementsInterface(it.meth.getCli().clazz.getClassName());
            if (matchMethod && matchInterface) {
                needsInterfaceTable = true;
            }
        }

        if (superClass != null) {
            String[] interfaceNames = clazz.getInterfaceNames();
            for (i = 0; i < interfaceNames.length; i++) {
                if (!((JopClassInfo) superClass).implementsInterface(interfaceNames[i])) {
                    needsInterfaceTable = true;
                }
            }
        } else {
            needsInterfaceTable = clazz.getInterfaceNames().length > 0;
        }

        if (needsInterfaceTable) {
            addr += (interfaceCnt + 31) / 32;
            iftableAddress = addr;
            if (!clazz.isInterface()) {
                addr += listIT.size();
            }
        }

        // add method count of class Object !
        if (clazz.getClassName().equals(JOPizer.jvmClass)) {
            jvmAddress = methodsAddress + nrObjMethods
                    * ClassStructConstants.METH_STR;
        }
        if (clazz.getClassName().equals(JOPizer.helpClass)) {
            jvmHelpAddress = methodsAddress + nrObjMethods
                    * ClassStructConstants.METH_STR;
        }
        return addr;
    }

    /** The field name of a constant that is a class's object: no field can have it. */
    static final String CLASS_LITERAL = "class";
    /** The program calls getClass(): every class has a Class object that an object there
     *  can be of, or an array's elements. */
    static boolean everyObject;
    /** Not one of those, UnusedCode knows. */
    boolean neverMade;
    /** This one has, for a literal names it or a subclass of it. */
    private boolean hasObject;
    private int textAddress;

    private boolean needsObject() {
        if (hasObject || everyObject && !neverMade) return true;
        // JVMHelp names every exception that nothing catches.
        return !neverMade && isA(appInfo.cliMap.get("java.lang.Throwable"));
    }

    /** The program can ask for this class's object, and then for its superclass's. */
    void needObject() {
        for (JopClassInfo c = this; c != null; c = (JopClassInfo) c.superClass) c.hasObject = true;
    }

    /**
     * Its java.lang.Class object (status item 224), which ends where the class struct
     * begins: the name; a handle as StringInfo's strings have it; and the object's
     * fields, by their names.
     */
    private void dumpObject(PrintWriter out) {
        if (!needsObject()) return;
        String name = clazz.getClassName();
        JopClassInfo cls = (JopClassInfo) appInfo.cliMap.get("java.lang.Class");
        int at = classRefAddress + Const.CLASS_OBJECT;
        if (cls.instSize != -Const.CLASS_OBJECT - 4) {
            throw new Error("java.lang.Class has " + cls.instSize + " words of fields, and Const.CLASS_OBJECT leaves room for "
                    + (-Const.CLASS_OBJECT - 4));
        }
        out.println("//\t" + at + ": " + name + "'s Class object, after its name");
        out.print("\t\t" + name.length() + ",");
        for (int i = 0; i < name.length(); i += 2) {
            out.print(" " + (name.charAt(i) | (i + 1 < name.length() ? name.charAt(i + 1) << 16 : 0)) + ",");
        }
        out.println();
        out.println("\t\t" + (at + 4) + ", " + cls.methodsAddress + ", 0, 0,\t//\thandle");
        if (cls.clft.idx[Arrays.asList(cls.clft.key).indexOf("textI")] != Const.CLASS_TEXT - Const.CLASS_OBJECT - 4) {
            throw new Error("java.lang.Class.text is not where Const.CLASS_TEXT says");
        }
        int[] fields = new int[cls.instSize];
        for (int i = 0; i < cls.clft.len; ++i) {
            if (cls.clft.isStatic[i]) continue;
            String field = cls.clft.key[i];
            fields[cls.clft.idx[i]] = field.equals("structI") ? classRefAddress : field.equals("textI") ? textAddress
                    : field.equals("valuesI") ? enumValues() : 0;
        }
        for (int v : fields) out.print("\t\t" + v + ",");
        out.println("\t//\tfields");
    }

    /** Where an enum has its constants: the static array javac names $VALUES; or 0. */
    private int enumValues() {
        for (int i = 0; i < clft.len; ++i) {
            if (clft.isStatic[i] && clft.key[i].startsWith("$VALUES[")) return clft.idx[i];
        }
        return 0;
    }

    /** This interface's own methods that have a body, in its class file's order. */
    private List<JopMethodInfo> bodies() {
        List<JopMethodInfo> all = new ArrayList<JopMethodInfo>();
        for (int i = 0; i < clvt.len; ++i) {
            JopMethodInfo m = clvt.mi[i];
            if (m.getCli() == this && !m.getMethod().isAbstract() && !m.getMethod().isNative()) all.add(m);
        }
        return all;
    }

    private boolean implementsInterface(String ifname) {
        OldClassInfo cli = this;
        do {
            String[] interfaces = cli.clazz.getInterfaceNames();
            for (int i = 0; i < interfaces.length; i++) {
                if (ifname.equals(interfaces[i])) {
                    return true;
                } else {
                    // an interface may have a super-interface
                    JopClassInfo superCli = (JopClassInfo) appInfo.cliMap.get(interfaces[i]);
                    boolean match = superCli.implementsInterface(ifname);
                    if (match) {
                        return true;
                    }
                }
            }
            cli = (OldClassInfo) cli.superClass;
        } while (cli != null);
        return false;
    }

    /**
     * generate GC info for the instance
     */
    private int getGCInfo() {

        int gcInfo = 0;
        for (JopClassInfo clinf = this; clinf != null; clinf = (JopClassInfo) clinf.superClass) {
            ClFT ft = clinf.clft;
            for (int i = 0; i < ft.len; ++i) {
                if (!ft.isStatic[i] & ft.isReference[i]) {
                    gcInfo |= (1 << ft.idx[i]);
                }
            }
        }

        return gcInfo;
    }

    public void addUsedConst(int idx, int len) {

        Integer ii = Integer.valueOf(idx);

        if (cpoolUsed.contains(ii))
            return;
        cpoolUsed.add(ii);
        if (len > 1) {
            // add a dummy entry for a long or double constant
            cpoolUsed.add(null);
        }
        cpoolMap.put(idx,cpoolUsed.indexOf(ii));
    }

    /**
     * @param cp
     */
    public void resolveCPool(ConstantPool cp) {

        Constant[] ca = cp.getConstantPool();
        cpoolArry = new int[cpoolUsed.size()];
        cpoolComments = new String[ca.length];

        // System.out.println(clazz.getClassName()+" cpool "+cpoolUsed);

        for (int i = 0; i < ca.length; ++i) {
            Constant co = ca[i];
            Integer idx = Integer.valueOf(i);
            // pos is the new position in the reduced constant pool
            // idx is the position in the 'original' unresolved cpool
            int pos = cpoolUsed.indexOf(idx);
            if (pos != -1) {
                boolean isInterface = false;
                // System.out.println("cpool@"+pos+" = orig_cp@"+i+" "+co);
                switch (co.getTag()) {
                case org.apache.bcel.Const.CONSTANT_Integer:
                    cpoolArry[pos] = ((ConstantInteger) co).getBytes();
                    cpoolComments[pos] = "Integer";
                    break;
                case org.apache.bcel.Const.CONSTANT_Long:
                    long lval = ((ConstantLong) co).getBytes();
                    // store LOW, HIGH words in this order
                    int loW = (int)(0xFFFFFFFF & lval);
                    int hiW = (int)(lval >>> 32);
                    cpoolArry[pos] = hiW;
                    cpoolArry[pos + 1] = loW;
                    cpoolComments[pos] = "Long: " + lval;
                    cpoolComments[pos + 1] = "";
                    break;
                case org.apache.bcel.Const.CONSTANT_Float:
                    float fval = ((ConstantFloat) co).getBytes();
                    cpoolArry[pos] = Float.floatToRawIntBits(fval);
                    cpoolComments[pos] = "Float: " + fval;
                    break;
                case org.apache.bcel.Const.CONSTANT_Double:
                    double dval = ((ConstantDouble) co).getBytes();
                    long d_lval = Double.doubleToRawLongBits(dval);
                    // store LOW, HIGH words in this order
                    int d_loW = (int)(0xFFFFFFFF & d_lval);
                    int d_hiW = (int)(d_lval >>> 32);
                    cpoolArry[pos] = d_hiW;
                    cpoolArry[pos + 1] = d_loW;
                    cpoolComments[pos] = "Double: " + dval;
                    cpoolComments[pos + 1] = "";
                    break;
                case org.apache.bcel.Const.CONSTANT_String:
                    String str = ((ConstantString) co).getBytes(cp);
                    StringInfo si = StringInfo.getStringInfo(str);
                    cpoolArry[pos] = StringInfo.stringTableAddress
                            + si.getAddress();
                    cpoolComments[pos] = "String: " + si.getSaveString();
                    break;
                case org.apache.bcel.Const.CONSTANT_Class:
                    String clname = ((ConstantClass) co).getBytes(cp).replace(
                            '/', '.');
                    JopClassInfo clinfo = (JopClassInfo) appInfo.cliMap
                            .get(clname);
                    if (clinfo == null) {
                        // An array type. There is no class struct for one, so
                        // emit an ARRAY DESCRIPTOR instead:
                        //
                        //     (dim << 24) | elem
                        //
                        // elem is the INNERMOST element: a primitive type code
                        // 4..11, or the class-struct address of the element
                        // class (always >= 16, so the two never collide).
                        //
                        // This replaces a scheme that took the last two
                        // characters of the name, which yielded only the
                        // innermost primitive code and left "[I" and "[[I"
                        // indistinguishable — and wrote 0 for every reference
                        // array, so `(Foo[]) x` could not be checked at all.
                        // The dim field is what separates them now, and it also
                        // makes anewarray uniform at run time: `desc + (1<<24)`
                        // promotes either a plain class address (dim 0) or an
                        // existing descriptor by exactly one dimension.
                        int dim = 0;
                        while (dim < clname.length() && clname.charAt(dim) == '[') {
                            ++dim;
                        }
                        int elem = 0;
                        String rest = clname.substring(dim);
                        if (dim == 0) {
                            // Until 2026-12-26 this left a 0 (status item 224).
                            throw new Error(clazz.getClassName() + " uses " + clname + ", which is not in the image");
                        }
                        if (rest.length() == 1) {
                            switch (rest.charAt(0)) {
                            case 'Z': elem = 4;  break;
                            case 'C': elem = 5;  break;
                            case 'F': elem = 6;  break;
                            case 'D': elem = 7;  break;
                            case 'B': elem = 8;  break;
                            case 'S': elem = 9;  break;
                            case 'I': elem = 10; break;
                            case 'J': elem = 11; break;
                            default: break;      // unknown primitive: leave 0
                            }
                        } else if (rest.startsWith("L") && rest.endsWith(";")) {
                            // Reference element: resolve the element class so
                            // that checkcast/instanceof/aastore can compare it.
                            String elname = rest.substring(1, rest.length() - 1);
                            JopClassInfo eli = (JopClassInfo) appInfo.cliMap.get(elname);
                            if (eli != null) {
                                elem = eli.classRefAddress;
                                if (elem < 16) {
                                    throw new Error("class " + elname + " at address "
                                        + elem + " collides with the primitive type"
                                        + " codes 4..11 used in array descriptors");
                                }
                            }
                            // eli == null means the element class was not linked
                            // into the image (it is unreachable), so no instance
                            // of it can exist and elem 0 is correct.
                        }
                        cpoolArry[pos] = (dim << 24) | elem;
                        cpoolComments[pos] = "Array: " + clname
                                + " dim=" + dim + " elem=" + elem;
                        continue;
                    }
                    cpoolArry[pos] = clinfo.classRefAddress;
                    cpoolComments[pos] = "Class: " + clname;
                    break;
                case org.apache.bcel.Const.CONSTANT_Fieldref:
                    // Only a class literal's is left by now (FindUsedConstants).
                    String of = ((ConstantFieldref) co).getClass(cp);
                    cpoolArry[pos] = ((JopClassInfo) appInfo.cliMap.get(of)).classRefAddress + Const.CLASS_OBJECT;
                    cpoolComments[pos] = "Class object: " + of;
                    break;
                case org.apache.bcel.Const.CONSTANT_InterfaceMethodref:
                    isInterface = true;
                case org.apache.bcel.Const.CONSTANT_Methodref:
                    // find the class for this method
                    int mclidx;
                    if (isInterface) {
                        mclidx = ((ConstantInterfaceMethodref) co).getClassIndex();
                    } else {
                        mclidx = ((ConstantMethodref) co).getClassIndex();
                    }
                    ConstantClass mcl = (ConstantClass) cp.getConstant(mclidx);
                    // the method has "/" instead of ".", fix that
                    // now get the signature too...
                    String mclname = mcl.getBytes(cp).replace('/', '.');
                    int sigidx;
                    if (isInterface) {
                        sigidx = ((ConstantInterfaceMethodref) co).getNameAndTypeIndex();
                    } else {
                        sigidx = ((ConstantMethodref) co).getNameAndTypeIndex();
                    }
                    ConstantNameAndType signt = (ConstantNameAndType) cp.getConstant(sigidx);
                    String sigstr = signt.getName(cp) + signt.getSignature(cp);
                    // now find the address of the method struct!
                    JopClassInfo clinf = (JopClassInfo) appInfo.cliMap.get(mclname);
                    if (clinf == null) {
                        // Native is not in the application: its methods are
                        // instructions. Any other class has to be, and a 0 here
                        // was a call to a wild address (status item 224).
                        if (!mclname.equals(JOPizer.nativeClass)) {
                            throw new Error(clazz.getClassName() + " calls " + mclname + "." + sigstr
                                    + ", and that class is not in the image");
                        }
                        cpoolArry[pos] = 0;
                        cpoolComments[pos] = "static " + mclname + "." + sigstr;
                        break;
                    }
                    // A class named by an InterfaceMethodref is super.m()'s, made so by
                    // FindUsedConstants: the method itself, not its place in a table.
                    boolean superCall = isInterface && !clinf.clazz.isInterface();
                    JopMethodInfo minf;
                    if (isInterface && !superCall) {
                        // The interface table knows a method by its name alone, which is
                        // enough for one that an object is asked for. A static one is its
                        // interface's (status item 224).
                        minf = clinf.getVTMethodInfo(sigstr);
                        if (minf == null || !minf.getMethod().isStatic()) minf = clinf.getITMethodInfo(sigstr);
                    } else {
                        minf = clinf.getVTMethodInfo(sigstr);
                    }
                    if (minf == null) {
                        System.out.println("Error: Method "
                                + clinf.clazz.getClassName() + '.' + sigstr
                                + " not found.");
                        System.out.println("Invoked by " + clazz.getClassName());
                        for (int xxx = 0; xxx < clinf.clvt.len; ++xxx) {
                            System.out.println(clinf.clvt.key[xxx]);
                        }
                        System.exit(1);
                    }
                    // An interface named by an ordinary Methodref is X.super.m()'s, made so by
                    // FindUsedConstants: the default method itself (status item 224).
                    boolean superDefault = !isInterface && clinf.clazz.isInterface();
                    if (superDefault && minf.getMethod().isAbstract()) {
                        throw new Error(clazz.getClassName() + " calls the abstract "
                                + clinf.clazz.getClassName() + ".super." + sigstr);
                    }
                    if (superDefault || superCall || minf.getMethod().isStatic() ||
                    // <init> and privat methods are called with invokespecial
                            // which mapps in jvm.asm to invokestatic
                            minf.getMethod().isPrivate() || sigstr.charAt(0) == '<') {
                        // for static methods a direct pointer to the
                        // method struct
                        cpoolArry[pos] = minf.structAddress;
                        cpoolComments[pos] = "static, special or private "
                                + clinf.clazz.getClassName() + "."
                                + minf.methodId;
                    } else {
                        // as Flavius correctly comments:
                        // TODO: CHANGE THIS TO A MORE CONSISTENT FORMAT...
                        // extract the objref! for some reason the microcode
                        // needs -1 here...weird

                        // that's for simple virtual methods
                        // By the called class's own table: a default method is one record in
                        // the tables of all the classes that inherit it, at a place of its own
                        // in each (status item 224).
                        int vpos = clinf.vtIndex(sigstr);
                        String comment = "virtual";

                        // TODO: is kind of redundant search as we've already
                        // searched the IT table with getVTMethodInfo()
                        // TODO: do we handle different interfaces with same
                        // method id correct? (see buildIT)
                        if (isInterface) {
                            comment = "interface";
                            for (int j = 0; j < listIT.size(); ++j) {
                                IT it = (IT) listIT.get(j);
                                if (it.key.equals(minf.methodId)) {
                                    vpos = j;
                                    break;
                                }
                            }
                            // offest in interface table
                            // index plus number of arguments (without this!)
                            cpoolArry[pos] = (vpos << 8) + (minf.margs - 1);
                        } else {
                            // offest in method table
                            // (index*2) plus number of arguments (without
                            // this!)
                            cpoolArry[pos] = (vpos
                                    * ClassStructConstants.METH_STR << 8)
                                    + (minf.margs - 1);

                        }
                        cpoolComments[pos] = comment + " index: " + vpos
                                + " args: " + minf.margs + " "
                                + clinf.clazz.getClassName() + "."
                                + minf.methodId;
                    }
                    break;
                default:
                    System.out.println("TODO: cpool@" + pos + " = orig_cp@" + i
                            + " " + co);
                    cpoolComments[pos] = "Problem with: " + co;
                }
            }

        }
    }

    public void dumpStaticFields(PrintWriter out, PrintWriter outLinkInfo, boolean ref) {

        int i, addr;
        if (ref) {
            addr = staticRefVarAddress;
        } else {
            addr = staticValueVarAddress;
        }
        out.println("//");
        out.println("//\t" + addr + ": " + clazz.getClassName() + " static "
                + (ref ? "reference " : "") + "fields");
        out.println("//");

        for (i = 0; i < clft.len; ++i) {
            if (clft.isStatic[i]) {
                if (clft.isReference[i] == ref) {
                    outLinkInfo.println("static "+clazz.getClassName()+"."+clft.key[i]+" "+clft.idx[i]);
                    if (clft.size[i] == 1) {
                        out.print("\t\t0,");
                    } else {
                        out.print("\t\t0, 0,");
                    }
                    out.println("\t//\t" + clft.idx[i] + ": " + clft.key[i]);
                }
            }
        }
    }

    /** One class header word, placed by name; two fields on one word is an error. */
    private void putHeader(int[] hdr, String[] what, int word, int value, String note) {
        if (what[word] != null) {
            throw new Error("class header word " + word + " of " + clazz.getClassName()
                    + " is both '" + what[word] + "' and '" + note + "' -- two CLASS_* fields share it");
        }
        hdr[word] = value;
        what[word] = note;
    }

    public void dump(PrintWriter out, PrintWriter outLinkInfo) {

        int i;


        dumpObject(out);
        out.println("//");
        out.println("//\t" + classRefAddress + ": " + clazz.getClassName()+" class info");
        out.println("//");
        // The header is filled BY NAME and then printed in word order, so the
        // words land where Const (jop.memory.ClassLayout, status item 138)
        // says -- the microcode, the runtime and JopSim read them from there.
        int[] hdr = new int[Const.CLASS_HEADR];
        String[] what = new String[Const.CLASS_HEADR];

        // link info: class addresses
        outLinkInfo.println("class "+clazz.getClassName()+" "+methodsAddress+" "+cpoolAddress);
        outLinkInfo.println(" -instSize "+instSize);
        
        for (i = 0; i < clft.len; ++i) {
            if (!clft.isStatic[i]) {
                out.println("\t\t\t\t//\t" + clft.idx[i] + " " + clft.key[i]);
                /* link info: field offset */
                outLinkInfo.println(" -field " + clft.key[i] + " " +clft.idx[i]);
            }
        }

        if (instSize > 31) {
            System.err.println("Error: Object of " + clazz.getClassName()
                    + " to big! Size=" + instSize);
            System.exit(-1);
        }
        putHeader(hdr, what, Const.CLASS_SIZE, instSize, "instance size");
        putHeader(hdr, what, Const.CLASS_STATICS, staticValueVarAddress, "pointer to static primitive fields");
        putHeader(hdr, what, Const.CLASS_GCINFO, instGCinfo, "instance GC info");

        String supname = "null";
        int superAddr = 0;
        if (superClass != null) {
            supname = superClass.clazz.getClassName();
            superAddr = ((JopClassInfo) appInfo.cliMap.get(supname)).classRefAddress;
        }
        if (!clazz.isInterface()) {
            putHeader(hdr, what, Const.CLASS_SUPER, superAddr, "pointer to super class - " + supname);
            // link info: super address
            outLinkInfo.println(" -super "+superAddr);
        } else {
            putHeader(hdr, what, Const.CLASS_SUPER, -interfaceID, "interface ID");
        }

        boolean useSuperInterfaceTable = false;
        if ((iftableAddress == 0) && (superClass != null)) {
            // The nearest table above, not the superclass's: that one may have none of its
            // own either, and not be written yet (InterfaceMethodTest, status item 224).
            JopClassInfo of = (JopClassInfo) superClass;
            while (of.iftableAddress == 0 && of.superClass != null) of = (JopClassInfo) of.superClass;
            iftableAddress = of.iftableAddress;
            useSuperInterfaceTable = true;
        }
        putHeader(hdr, what, Const.CLASS_IFTAB, iftableAddress, "pointer to interface table");

        for (i = 0; i < Const.CLASS_HEADR; ++i) {
            if (what[i] == null) {
                throw new Error("class header word " + i + " of " + clazz.getClassName()
                        + " is filled by nothing: Const.CLASS_HEADR is " + Const.CLASS_HEADR
                        + " but the CLASS_* fields do not cover it");
            }
            out.println("\t\t" + hdr[i] + ",\t//\t" + what[i]);
        }

        if (!clazz.isInterface()) {
            out.println("//");
            out.println("//\t" + methodsAddress + ": " + clazz.getClassName()
                    + " method table");
            out.println("//");

            int addr = methodsAddress;
            for (i = 0; i < clvt.len; i++) {
                clvt.mi[i].dumpMethodStruct(out, addr);
                outLinkInfo.println(" -mtab "+clvt.mi[i].getFQMethodName()+" "+addr);
                addr += ClassStructConstants.METH_STR;
            }
        } else {
            out.println("//");
            out.println(bodies().isEmpty() ? "//\tno method table for interfaces"
                    : "//\t" + methodsAddress + ": " + clazz.getClassName() + " methods with a body");
            out.println("//");
            int addr = methodsAddress;
            for (JopMethodInfo m : bodies()) {
                m.dumpMethodStruct(out, addr);
                outLinkInfo.println(" -mtab "+m.getFQMethodName()+" "+addr);
                addr += ClassStructConstants.METH_STR;
            }
        }

        out.println();
        out.println("\t\t" + classRefAddress
                + ",\t//\tpointer back to class struct (cp-1)");
        out.println();

        out.println("//");
        out.println("//\t" + cpoolAddress + ": " + clazz.getClassName()
                + " constants");
        out.println("//");

        // link info: constant pool mapping
        for(Entry<Integer, Integer> entry : cpoolMap.entrySet()) {
            outLinkInfo.println(" -constmap "+entry.getKey()+" "+entry.getValue());
        }

        // constant pool length includes the length field
        // same is true for the index in the bytecodes:
        // The lowest constant has index 1.
        out.println("\t\t" + (cpoolArry.length + 1)
                + ",\t//\tconst pool length");
        out.println();
        for (i = 0; i < cpoolArry.length; ++i) {
            out.println("\t\t" + cpoolArry[i] + ",\t//\t" + cpoolComments[i]);
        }

        if (iftableAddress != 0 && !useSuperInterfaceTable) {

            out.println("//");
            out.println("//\t" + (iftableAddress - (interfaceCnt + 31) / 32)
                    + ": " + clazz.getClassName() + " implements table");
            out.println("//");
            for (i = (interfaceCnt + 31) / 32 - 1; i >= 0; i--) {
                String comment = "";
                int word = 0;
                int j;
                for (j = 31; j >= 0; j--) {
                    word <<= 1;
                    if ((i * 32 + j) < interfaceCnt) {
                        if (implementsInterface(interfaceList.get(i * 32 + j))) {
                            word |= 1;
                            comment += interfaceList.get(i * 32 + j) + ", ";
                        }
                        ;
                    }
                }
                out.println("\t\t" + word + ",\t//\t" + comment);
            }

            out.println("//");
            out.println("//\t" + iftableAddress + ": " + clazz.getClassName()
                    + " interface table");
            out.println("//");
            if (!clazz.isInterface()) {
                out.println("//\tTODO: is it enough to use methodId as key???");
                out.println("//");
                for (i = 0; i < listIT.size(); ++i) {
                    IT it = (IT) listIT.get(i);
                    int j;
                    for (j = 0; j < clvt.len; j++) {
                        if (clvt.key[j].equals(it.key)) {
                            break;
                        }
                    }
                    if (j != clvt.len) {
                        out.print("\t\t"
                                + (methodsAddress + j
                                        * ClassStructConstants.METH_STR) + ",");
                    } else {
                        out.print("\t\t" + 0 + ",\t");
                    }
                    out.println("\t//\t" + it.meth.methodId);
                }
            }
        }

    }

    /**
     * @param className
     * @return
     */
    //	public static JopClassInfo getClassInfo(String className) {
    //		return (JopClassInfo) appInfo.cliMap.get(className);
    //	}

}
