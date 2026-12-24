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

import com.jopdesign.common.MethodInfo;
import com.jopdesign.common.config.Config;

import java.util.List;

/**
 * The inliner's settings.
 * <p>
 * Ported from the original JOP's jcopter (status item 179, 2026-12-23). There
 * the settings were jcopter command-line options in an OptionGroup, with WCA
 * targets from JCopter's own configuration. jop-spinalhdl runs the inliner
 * inside PreLinker, which has neither, so the settings are plain values, read
 * from system properties by {@link #fromSystemProperties()} as the linker's
 * own settings are (-Djop.linker.config). There is no WCA here, so the WCA
 * target options are gone, and the application is closed (all classes loaded
 * at link time, none at run time).
 * </p>
 */
public class InlineConfig {

    public enum JVMInline { NONE, SAFE, ALL }

    /**
     * -Djop.inline=simple turns the inliner on; =general adds the general
     * inliner after it (step 4); anything else leaves both off.
     */
    public static final String PROP_ENABLE = "jop.inline";
    /** The largest callee, in bytes, the general inliner copies (default 48). */
    public static final String PROP_MAXSIZE = "jop.inline.maxsize";
    /** Comma-separated classes, packages and methods never inlined, nor inlined into. */
    public static final String PROP_EXCLUDE = "jop.inline.exclude";
    /** Bytes a caller may grow by per inlined site (default 0, jcopter's rule). */
    public static final String PROP_SLACK = "jop.inline.slack";

    /**
     * Never inlined, and never inlined into, whatever jop.inline.exclude adds:
     * the runtime's internals. JVM and JVMHelp implement bytecodes and are
     * reached from microcode; GC, the scheduler and Startup depend on stack
     * layout; Native is the native-method class.
     */
    public static final String DEFAULT_EXCLUDE = "com.jopdesign.sys";

    private final boolean enabled;
    private final List<String> ignorePrefix;
    private final boolean allowChangeAccess;
    private final boolean skipNullpointerChecks;
    private final JVMInline inlineJVMCalls;
    private final boolean inlineLibraries;
    private final int growthSlack;
    private boolean general;
    private int generalMaxSize = 48;

    public InlineConfig(boolean enabled, String exclude, boolean allowChangeAccess,
                        boolean skipNullpointerChecks, JVMInline inlineJVMCalls, boolean inlineLibraries,
                        int growthSlack) {
        this.enabled = enabled;
        this.ignorePrefix = Config.splitStringList(exclude);
        this.allowChangeAccess = allowChangeAccess;
        this.skipNullpointerChecks = skipNullpointerChecks;
        this.inlineJVMCalls = inlineJVMCalls;
        this.inlineLibraries = inlineLibraries;
        this.growthSlack = growthSlack;
    }

    /**
     * The settings PreLinker uses. jcopter's defaults, except that JVM calls
     * (bytecodes implemented in Java) are never inlined: jcopter's SAFE
     * allowed some, but those invoke sites are bytecodes, not invokes, here.
     */
    public static InlineConfig fromSystemProperties() {
        String mode = System.getProperty(PROP_ENABLE, "");
        boolean general = "general".equals(mode);
        boolean on = general || "simple".equals(mode);
        String extra = System.getProperty(PROP_EXCLUDE, "").trim();
        String exclude = extra.isEmpty() ? DEFAULT_EXCLUDE : DEFAULT_EXCLUDE + "," + extra;
        int slack = Integer.parseInt(System.getProperty(PROP_SLACK, "0").trim());
        InlineConfig c = new InlineConfig(on, exclude, true, false, JVMInline.NONE, false, slack);
        c.general = general;
        c.generalMaxSize = Integer.parseInt(System.getProperty(PROP_MAXSIZE, "48").trim());
        return c;
    }

    /** port: the general inliner (GeneralInliner, item 179 step 4) runs after SimpleInliner. */
    public boolean isGeneral() {
        return general;
    }

    /** The largest callee, in bytes, the general inliner copies. */
    public int generalMaxSize() {
        return generalMaxSize;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean allowChangeAccess() {
        return allowChangeAccess;
    }

    public boolean allowRename() {
        // TODO currently not supported by InlineHelper.prepareInvoke
        return false;
    }

    public boolean doExcludeInvoker(MethodInfo invoker) {
        return checkExclude(invoker, ignorePrefix);
    }

    public boolean doExcludeInvokee(MethodInfo invokee) {
        return checkExclude(invokee, ignorePrefix);
    }

    private boolean checkExclude(MethodInfo method, List<String> exclude) {
        String className = method.getClassName();
        for (String prefix : exclude) {
            // TODO check method signature,..
            if ( className.startsWith(prefix+".") || className.equals(prefix)
                 || prefix.equals(className+"."+method.getShortName())
                 || prefix.equals(className + "#" +method.getShortName())
                 || prefix.equals(method.getShortName())
                 || prefix.equals("#"+method.getShortName()))
            {
                return true;
            }
        }
        return false;
    }

    public boolean skipNullpointerChecks() {
        return skipNullpointerChecks;
    }

    public JVMInline doInlineJVMCalls() {
        return inlineJVMCalls;
    }

    public boolean doInlineLibraries() {
        return inlineLibraries;
    }

    /**
     * Bytes a caller may grow by at one inlined site. jcopter allowed none
     * ("TODO we could allow for some slack"), which refuses even a one-byte
     * growth that saves a ~119-cycle call on JOP (item 179).
     */
    public int growthSlack() {
        return growthSlack;
    }
}
