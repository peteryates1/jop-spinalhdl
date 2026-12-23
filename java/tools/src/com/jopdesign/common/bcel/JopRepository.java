// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.
package com.jopdesign.common.bcel;

import org.apache.bcel.classfile.JavaClass;
import org.apache.bcel.util.ClassPath;
import org.apache.bcel.util.MemorySensitiveClassPathRepository;

import java.util.HashMap;
import java.util.Map;

/**
 * BCEL's {@code SyntheticRepository}, with every class it loads passed through
 * {@link Bcel5Attributes#downgrade(JavaClass)} before anything reads it (status
 * item 213). Like {@code SyntheticRepository}, it keeps one instance per class
 * path, and holds its classes by soft reference.
 */
public final class JopRepository extends MemorySensitiveClassPathRepository {

    private static final Map<ClassPath, JopRepository> INSTANCES =
            new HashMap<ClassPath, JopRepository>();

    private JopRepository(ClassPath path) {
        super(path);
    }

    public static synchronized JopRepository getInstance(ClassPath path) {
        JopRepository r = INSTANCES.get(path);
        if (r == null) {
            r = new JopRepository(path);
            INSTANCES.put(path, r);
        }
        return r;
    }

    @Override
    public void storeClass(JavaClass clazz) {
        Bcel5Attributes.downgrade(clazz);
        super.storeClass(clazz);
    }
}
