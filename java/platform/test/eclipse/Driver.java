// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package driver;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.eclipse.core.resources.*;
import org.eclipse.core.runtime.*;
import org.eclipse.core.runtime.preferences.*;
import org.eclipse.debug.core.*;
import org.eclipse.debug.core.model.*;
import org.eclipse.debug.ui.IDebugUIConstants;
import org.eclipse.jdt.core.*;
import org.eclipse.jdt.debug.core.*;
import org.eclipse.swt.widgets.*;
import org.eclipse.ui.*;
import org.eclipse.ui.console.*;

/**
 * Someone at Eclipse, for .github/scripts/check-eclipse.py (status item 224, step 5.7).
 * It runs inside the workbench, reads what to do from the file $JOP_DRIVER names, a line
 * for each act, and writes what it finds to that name with .out. It looks only at what
 * Eclipse has in its model and in its windows, and asks JOP's own tools nothing.
 */
public class Driver implements IStartup {
	private static final long PATIENCE = Long.getLong("jop.driver.seconds", 60) * 1000;
	private final IProgressMonitor none = new NullProgressMonitor();
	private final ILaunchManager launches = DebugPlugin.getDefault().getLaunchManager();
	private PrintStream out;
	private IProject project;
	private ILaunch launch;
	private IJavaThread thread;
	private final java.util.concurrent.ConcurrentLinkedQueue<IJavaThread> halted = new java.util.concurrent.ConcurrentLinkedQueue<>();

	@Override
	public void earlyStartup() {
		String script = System.getenv("JOP_DRIVER");
		if (script == null) return;
		Thread t = new Thread(() -> drive(Paths.get(script)), "driver");
		t.setDaemon(true);
		t.start();
	}

	private void drive(Path script) {
		try {
			out = new PrintStream(new java.io.FileOutputStream(script + ".out"), true, "UTF-8");
			DebugPlugin.getDefault().addDebugEventListener(events -> {
				for (DebugEvent e : events) {
					if (e.getKind() == DebugEvent.SUSPEND && !e.isEvaluation() && e.getSource() instanceof IJavaThread) halted.add((IJavaThread) e.getSource());
				}
			});
			// Eclipse asks whether to show the debugger's windows; a person says yes once.
			IEclipsePreferences ui = InstanceScope.INSTANCE.getNode("org.eclipse.debug.ui");
			ui.put("org.eclipse.debug.ui.switch_perspective_on_suspend", "always");
			for (String line : Files.readAllLines(script)) {
				if (line.isEmpty()) continue;
				out.println("> " + line);
				String[] w = line.split(" ", 2);
				act(w[0], w.length > 1 ? w[1] : "");
				windows();
			}
		} catch (Throwable e) {
			out.println("FAILED " + e);
			e.printStackTrace(out);
			try {
				windows();
			} catch (Throwable more) {
				out.println(more);
			}
		}
		out.println("OVER");
		out.close();
		Display.getDefault().asyncExec(() -> {
			PlatformUI.getWorkbench().close();
		});
	}

	private void act(String act, String with) throws Exception {
		IWorkspace w = ResourcesPlugin.getWorkspace();
		switch (act) {
		case "import": {		// what File > Import > Existing Projects does with one left where it is
			IProjectDescription d = w.loadProjectDescription(new org.eclipse.core.runtime.Path(with).append(".project"));
			project = w.getRoot().getProject(d.getName());
			project.create(d, none);
			project.open(none);
			break;
		}
		case "compile":
			w.getRoot().refreshLocal(IResource.DEPTH_INFINITE, none);
			w.build(IncrementalProjectBuilder.FULL_BUILD, none);
			org.eclipse.core.runtime.jobs.Job.getJobManager().join(ResourcesPlugin.FAMILY_AUTO_BUILD, none);
			for (IMarker m : project.findMarkers(IMarker.PROBLEM, true, IResource.DEPTH_INFINITE)) {
				int s = m.getAttribute(IMarker.SEVERITY, 0);
				out.println((s == IMarker.SEVERITY_ERROR ? "error " : "warning ") + m.getResource().getName() + ":" + m.getAttribute(IMarker.LINE_NUMBER, 0) + " " + m.getAttribute(IMarker.MESSAGE, ""));
			}
			break;
		case "launches":		// those a person sees
			for (ILaunchConfiguration c : launches.getLaunchConfigurations()) {
				if (!c.getAttribute(IDebugUIConstants.ATTR_PRIVATE, false)) out.println(c.getName() + " [" + c.getType().getName() + "]");
			}
			break;
		case "context":			// Run As, or Debug As, of the menu on a file
			String[] m = with.split(" ", 2);
			ui(() -> {
				try {
					IViewPart explorer = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage().showView("org.eclipse.jdt.ui.PackageExplorer");
					((org.eclipse.ui.part.ISetSelectionTarget) explorer).selectReveal(new org.eclipse.jface.viewers.StructuredSelection(project.getFile(m[1])));
				} catch (PartInitException e) {
					throw new IllegalStateException(e);
				}
				org.eclipse.debug.ui.actions.ContextualLaunchAction a = m[0].equals("debug")
					? new org.eclipse.debug.internal.ui.actions.DebugContextualLaunchAction() : new org.eclipse.debug.internal.ui.actions.RunContextualLaunchAction();
				a.selectionChanged(new org.eclipse.jface.action.Action() { }, PlatformUI.getWorkbench().getWorkbenchWindows()[0].getSelectionService().getSelection());
				Menu menu = a.getMenu(new Menu(PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell()));
				menu.notifyListeners(org.eclipse.swt.SWT.Show, new Event());
				for (MenuItem i : menu.getItems()) if (!i.getText().isEmpty()) out.println(i.getText());
				menu.dispose();
			});
			break;
		case "menu":			// the Debug button's, or the External Tools one's. Eclipse notes the
			// launches that come after this was first opened, and none before: so the guide
			// has them started from their files.
			ui(() -> {
				for (ILaunchConfiguration c : org.eclipse.debug.internal.ui.DebugUIPlugin.getDefault().getLaunchConfigurationManager().getLaunchHistory(with).getFavorites()) out.println(c.getName());
			});
			break;
		case "run": case "debug":
			halted.clear();
			launch = named(with).launch(act, none, false, true);
			break;
		case "ended": {
			until("the launch has ended", () -> launch.isTerminated());
			said();
			break;
		}
		case "says":
			until("it says " + with, () -> text().contains(with));
			break;
		case "newest":			// a workspace set to a Java far from JOP's, as it often is
			java.util.Hashtable<String, String> options = JavaCore.getOptions();
			JavaCore.setComplianceOptions(JavaCore.VERSION_17, options);
			JavaCore.setOptions(options);
			break;
		case "source":			// what the editor shows of a class of the library
			// Empty when Eclipse closes the text between finding it and reading it, as it
			// does while it still indexes the project, and null when it has not found it
			// yet: ask again. (Once in nine runs on GitHub, 2026-12-29; null, 2026-12-31.)
			// Without a source it stays null, and is none after ten seconds.
			String text = JavaCore.create(project).findType(with).getSource();
			for (int i = 0; i < 100 && (text == null || text.isEmpty()); i++) {
				Thread.sleep(100);
				text = JavaCore.create(project).findType(with).getSource();
			}
			out.println(text == null ? "none" : text.contains("class " + with.substring(with.lastIndexOf('.') + 1)) ? "there" : text);
			break;
		case "kill":			// the red button with the program selected, and not what started it
			target().terminate();
			break;
		case "terminate":
			launch.terminate();
			until("the launch has ended", launch::isTerminated);
			break;
		case "break": {			// class line
			String[] p = with.split(" ");
			JDIDebugModel.createLineBreakpoint(resource(p[0]), p[0], Integer.parseInt(p[1]), -1, -1, 0, true, null);
			break;
		}
		case "condition": {		// class line condition
			String[] p = with.split(" ", 3);
			IJavaLineBreakpoint b = JDIDebugModel.createLineBreakpoint(resource(p[0]), p[0], Integer.parseInt(p[1]), -1, -1, 0, true, null);
			b.setCondition(p[2]);
			b.setConditionEnabled(true);
			break;
		}
		case "catch":
			JDIDebugModel.createExceptionBreakpoint(project, with, true, true, true, true, null);
			break;
		case "nobreaks":
			for (IBreakpoint b : DebugPlugin.getDefault().getBreakpointManager().getBreakpoints()) b.delete();
			break;
		case "stopped":
			stopped();
			break;
		case "frames":
			for (IStackFrame f : thread.getStackFrames()) {
				IJavaStackFrame j = (IJavaStackFrame) f;
				Object source = j.getLaunch().getSourceLocator().getSourceElement(f);
				out.println(j.getDeclaringTypeName() + "." + j.getMethodName() + ":" + j.getLineNumber() + " " + (source == null ? "no source" : source.getClass().getSimpleName()));
			}
			break;
		case "variables":
			for (IVariable v : thread.getTopStackFrame().getVariables()) {
				out.println(v.getReferenceTypeName() + " " + v.getName() + " = " + plain(v.getValue().getValueString()));
				if (with.equals("deep")) {
					for (IVariable i : v.getValue().getVariables()) out.println("  " + i.getName() + " = " + plain(i.getValue().getValueString()));
				}
			}
			break;
		case "set": {
			String[] p = with.split(" ", 2);
			for (IVariable v : thread.getTopStackFrame().getVariables()) if (v.getName().equals(p[0])) v.setValue(p[1]);
			break;
		}
		case "into": case "over": case "return": case "go":
			IJavaThread was = thread;
			if (act.equals("into")) was.stepInto();
			else if (act.equals("over")) was.stepOver();
			else if (act.equals("return")) was.stepReturn();
			else was.resume();
			if (!act.equals("go")) stopped();
			break;
		case "suspend":
			for (IThread t : target().getThreads()) if (t.getName().equals("main")) t.suspend();
			stopped();
			break;
		case "editor":			// what is before the person's eyes, once Eclipse has shown the line
			String[] seen = { "" };
			until("an editor is open on " + with, () -> {
				ui(() -> {
					IWorkbenchPage p = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage();
					seen[0] = p.getActiveEditor() == null ? "none" : p.getActiveEditor().getTitle();
				});
				return seen[0].equals(with);
			});
			out.println(seen[0]);
			break;
		case "forget":
			launches.removeLaunches(launches.getLaunches());
			break;
		case "picture":			// for whoever looks into a failure
			ui(() -> {
				Shell s = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
				org.eclipse.swt.graphics.Image i = new org.eclipse.swt.graphics.Image(s.getDisplay(), s.getBounds().width, s.getBounds().height);
				org.eclipse.swt.graphics.GC g = new org.eclipse.swt.graphics.GC(s);
				g.copyArea(i, 0, 0);
				org.eclipse.swt.graphics.ImageLoader l = new org.eclipse.swt.graphics.ImageLoader();
				l.data = new org.eclipse.swt.graphics.ImageData[] { i.getImageData() };
				l.save(with, org.eclipse.swt.SWT.IMAGE_PNG);
				g.dispose();
				i.dispose();
			});
			break;
		default:
			throw new IllegalArgumentException(act);
		}
	}

	private IResource resource(String type) throws CoreException {
		IType t = JavaCore.create(project).findType(type);
		return t == null || t.getResource() == null ? project : t.getResource();
	}

	private ILaunchConfiguration named(String name) throws CoreException {
		for (ILaunchConfiguration c : launches.getLaunchConfigurations()) if (c.getName().equals(name)) return c;
		throw new IllegalArgumentException("no launch " + name);
	}

	private List<IProcess> processes() {
		return Arrays.asList(launch.getProcesses());
	}

	/** Every console's text: Eclipse keeps what a process says there and nowhere else. */
	private String text() {
		StringBuilder all = new StringBuilder();
		ui(() -> {
			for (IConsole c : ConsolePlugin.getDefault().getConsoleManager().getConsoles()) {
				if (c instanceof TextConsole) all.append(((TextConsole) c).getDocument().get());
			}
		});
		return all.toString();
	}

	private void said() throws DebugException {
		// The console gets the last of it after the process has ended.
		String[] last = { null };
		until("the console is still", () -> {
			String now = text();
			boolean same = now.equals(last[0]);
			last[0] = now;
			try {
				Thread.sleep(300);
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
			return same;
		});
		out.println(last[0].trim());
		for (IProcess p : processes()) if (p.isTerminated()) out.println("exit " + p.getExitValue());
		launches.removeLaunches(launches.getLaunches());		// and with them their consoles
	}

	private IDebugTarget target() {
		IDebugTarget[] at = new IDebugTarget[1];
		until("the debugger is attached", () -> {
			for (IDebugTarget t : launches.getDebugTargets()) if (!t.isTerminated()) at[0] = t;
			return at[0] != null;
		});
		return at[0];
	}

	/** Waits until Eclipse says a thread has stopped. That a thread is stopped is not enough:
	 *  it is as well while Eclipse works out a breakpoint's condition. */
	private void stopped() throws DebugException {
		IDebugTarget target = target();
		until("a thread has stopped", () -> !halted.isEmpty() || target.isTerminated());
		thread = halted.poll();
		if (thread == null) {
			out.println("the program has ended");
			return;
		}
		IJavaStackFrame f = (IJavaStackFrame) thread.getTopStackFrame();
		out.println("at " + f.getDeclaringTypeName() + "." + f.getMethodName() + ":" + f.getLineNumber() + " in " + thread.getName());
	}

	private static String plain(String value) {
		return value.replaceAll("\\(id=\\d+\\)", "(id)");
	}

	private void until(String what, BooleanSupplier done) {
		long end = System.currentTimeMillis() + PATIENCE;
		while (!done.getAsBoolean()) {
			if (System.currentTimeMillis() > end) throw new IllegalStateException("waited in vain until " + what + "; said: " + text());
			try {
				Thread.sleep(50);
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
		}
	}

	/** In the thread of the windows, which would keep to itself what goes wrong there. */
	private static void ui(Runnable what) {
		Throwable[] wrong = { null };
		Display.getDefault().syncExec(() -> {
			try {
				what.run();
			} catch (Throwable e) {
				wrong[0] = e;
			}
		});
		if (wrong[0] != null) throw new IllegalStateException(wrong[0]);
	}

	/** A dialog nobody expected is a finding: said, and closed. */
	private void windows() {
		ui(() -> {
			Shell main = PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell();
			for (Shell s : Display.getDefault().getShells()) {
				if (s == main || !s.isVisible()) continue;
				List<String> all = new ArrayList<>();
				texts(s, all);
				out.println("WINDOW " + s.getText() + ": " + String.join(" | ", all));
				s.close();
			}
		});
	}

	private static void texts(Composite c, List<String> all) {
		for (Control k : c.getChildren()) {
			if (k instanceof Label && !((Label) k).getText().isEmpty()) all.add(((Label) k).getText());
			if (k instanceof Text) all.add(((Text) k).getText());
			if (k instanceof Composite) texts((Composite) k, all);
		}
	}
}
