// SPDX-License-Identifier: GPL-3.0-or-later
// This file is part of jop-spinalhdl, derived from JOP, the Java Optimized
// Processor (Martin Schoeberl et al.). Authorship: see the git history.

package java.lang;

import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.Serializable;

import com.jopdesign.sys.JVMHelp;
import com.jopdesign.sys.LangAccess;

/**
 * As in Java 8, but for the stack trace: JOP's image has no names of methods, so there
 * is never a frame in it, as Java allows of a virtual machine. The frames of an
 * exception that nothing catches are printed as addresses, by JVMHelp.
 */
public class Throwable implements Serializable {

	private static final long serialVersionUID = -3042686055658047285L;
	private static final StackTraceElement[] NO_TRACE = new StackTraceElement[0];

	private String detailMessage;
	/** This one itself, as long as none is given. */
	private Throwable cause = this;
	private Throwable[] suppressed;
	private boolean suppression = true;

	public Throwable() {
	}

	public Throwable(String message) {
		detailMessage = message;
	}

	public Throwable(String message, Throwable cause) {
		detailMessage = message;
		this.cause = cause;
	}

	public Throwable(Throwable cause) {
		detailMessage = cause == null ? null : cause.toString();
		this.cause = cause;
	}

	protected Throwable(String message, Throwable cause, boolean enableSuppression, boolean writableStackTrace) {
		this(message, cause);
		suppression = enableSuppression;
	}

	public String getMessage() {
		return detailMessage;
	}

	public String getLocalizedMessage() {
		return getMessage();
	}

	public synchronized Throwable getCause() {
		return cause == this ? null : cause;
	}

	public synchronized Throwable initCause(Throwable cause) {
		if (this.cause != this) {
			throw new IllegalStateException("Can't overwrite cause with " + (cause == null ? "a null" : cause.toString()), this);
		}
		if (cause == this) throw new IllegalArgumentException("Self-causation not permitted", this);
		this.cause = cause;
		return this;
	}

	public final synchronized void addSuppressed(Throwable exception) {
		if (exception == this) throw new IllegalArgumentException("Self-suppression not permitted", exception);
		if (exception == null) throw new NullPointerException("Cannot suppress a null exception.");
		if (!suppression) return;
		int n = suppressed == null ? 0 : suppressed.length;
		Throwable[] more = new Throwable[n + 1];
		for (int i = 0; i < n; ++i) more[i] = suppressed[i];
		more[n] = exception;
		suppressed = more;
	}

	public final synchronized Throwable[] getSuppressed() {
		return suppressed == null ? new Throwable[0] : suppressed.clone();
	}

	static {
		LangAccess.access = new LangAccess() {
			public void renew(Throwable t) {
				t.cause = t;
				t.suppressed = null;
			}

			public int descriptor(Class<?> c) {
				return c.struct;
			}
		};
	}

	public String toString() {
		String name = ((Class<?>) JVMHelp.classOfThrowable(this)).getName(), message = getLocalizedMessage();
		return message == null ? name : name + ": " + message;
	}

	public synchronized Throwable fillInStackTrace() {
		return this;
	}

	public StackTraceElement[] getStackTrace() {
		return NO_TRACE.clone();
	}

	public void setStackTrace(StackTraceElement[] stackTrace) {
		for (StackTraceElement e : stackTrace) if (e == null) throw new NullPointerException();
	}

	public void printStackTrace() {
		printStackTrace(System.err);
	}

	public void printStackTrace(PrintStream s) {
		synchronized (s) {
			print(s, null, "", "", 0);
		}
	}

	public void printStackTrace(PrintWriter s) {
		print(null, s, "", "", 0);
	}

	/** To one of the two. */
	private void print(PrintStream s, PrintWriter w, String indent, String caption, int depth) {
		String line = indent + caption + this;
		if (s != null) s.println(line); else w.println(line);
		if (depth == 20) return;			// a circle of causes, more likely than so long a chain
		if (suppressed != null) for (Throwable t : suppressed) t.print(s, w, indent + "\t", "Suppressed: ", depth + 1);
		if (getCause() != null) getCause().print(s, w, indent, "Caused by: ", depth + 1);
	}
}
