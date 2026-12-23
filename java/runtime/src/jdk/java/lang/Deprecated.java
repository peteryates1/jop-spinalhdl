// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The element should no longer be used.
 *
 * Runtime retention, as in the JDK, so a class file says the same as it did
 * when JDK 8's rt.jar supplied this type (until item 213 stage 4; see
 * {@link Override}). The annotation is named in the class file only as a
 * descriptor string, not as a class constant, so the linker never loads this
 * type and it does not reach the image.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.CONSTRUCTOR, ElementType.FIELD,
         ElementType.LOCAL_VARIABLE, ElementType.METHOD, ElementType.PACKAGE,
         ElementType.PARAMETER, ElementType.TYPE})
public @interface Deprecated {
}
