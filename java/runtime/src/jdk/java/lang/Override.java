// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The method overrides or implements a supertype's method; javac checks it.
 *
 * Source retention: nothing reaches a class file or the image. Before item 213
 * stage 4 the target code compiled against JDK 8's rt.jar, which supplied this
 * type; it now compiles with an empty boot class path, so JOP declares it.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.SOURCE)
public @interface Override {
}
