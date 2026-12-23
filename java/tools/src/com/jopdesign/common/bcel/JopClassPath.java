// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.
package com.jopdesign.common.bcel;

import org.apache.bcel.util.ClassPath;

import java.io.IOException;
import java.io.InputStream;

/**
 * A {@link ClassPath} that finds files only on its own path.
 *
 * <p>BCEL's {@code getInputStream} asks the host JVM's class loader first, so
 * {@code java.lang.Object} would come from the host JDK instead of from JOP's
 * runtime. JOP used to carry a modified copy of BCEL's {@code ClassPath} for
 * this ("MS FIXED: don't lookup first in current JVM class loader"), which
 * shadowed the jar's class; this subclass does the same without shadowing
 * anything (status item 213).
 */
public class JopClassPath extends ClassPath {

    /** @param path the class path, separated by {@link java.io.File#pathSeparator} */
    public JopClassPath(String path) {
        super(path);
    }

    @Override
    public InputStream getInputStream(String name) throws IOException {
        return getInputStream(name.replace('.', '/'), ".class");
    }

    @Override
    public InputStream getInputStream(String name, String suffix) throws IOException {
        return getClassFile(name, suffix).getInputStream();
    }

    /** Equal only to another JopClassPath: BCEL caches repositories by class path. */
    @Override
    public boolean equals(Object o) {
        return o instanceof JopClassPath && super.equals(o);
    }

    @Override
    public int hashCode() {
        return super.hashCode() * 31 + 1;
    }
}
