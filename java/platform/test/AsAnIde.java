// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

import java.util.List;
import java.util.Map;

import com.sun.jdi.Bootstrap;
import com.sun.jdi.LocalVariable;
import com.sun.jdi.Location;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.StackFrame;
import com.sun.jdi.ThreadReference;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;
import com.sun.jdi.event.BreakpointEvent;
import com.sun.jdi.event.Event;
import com.sun.jdi.event.EventSet;
import com.sun.jdi.event.ExceptionEvent;
import com.sun.jdi.event.StepEvent;
import com.sun.jdi.event.VMDeathEvent;
import com.sun.jdi.event.VMDisconnectEvent;
import com.sun.jdi.event.VMStartEvent;
import com.sun.jdi.request.BreakpointRequest;
import com.sun.jdi.request.EventRequest;
import com.sun.jdi.request.EventRequestManager;
import com.sun.jdi.request.ExceptionRequest;
import com.sun.jdi.request.StepRequest;

/**
 * Asks demo.Debuggee what an IDE asks and jdb cannot (status item 224, step 5.5): hit
 * counts, class and thread filters, halting and going on by hand, one thread and all.
 * Prints what it hears, so that desktop Java and JOP can be compared.
 *
 *     java AsAnIde.java port line-in-loop line-after-it seconds-to-wait
 */
public class AsAnIde {

	private static VirtualMachine vm;
	/** Seconds to wait for an event. */
	private static int patience;

	/** The next event of this kind; anything else lets the program go on. */
	private static <E extends Event> E next(Class<E> kind) throws InterruptedException {
		for (;;) {
			EventSet set = vm.eventQueue().remove(1000L * patience);
			if (set == null) throw new IllegalStateException("no " + kind.getSimpleName() + " in " + patience + " s");
			for (Event e : set) if (kind.isInstance(e)) return kind.cast(e);
			for (Event e : set) if (e instanceof VMDeathEvent || e instanceof VMDisconnectEvent) throw new IllegalStateException("the program ended first");
			set.resume();
		}
	}

	private static String at(Location l) {
		return l.declaringType().name() + "." + l.method().name() + ":" + l.lineNumber();
	}

	private static Object local(ThreadReference t, String name) throws Exception {
		StackFrame f = t.frame(0);
		LocalVariable v = f.visibleVariableByName(name);
		return v == null ? "no " + name : f.getValue(v);
	}

	public static void main(String[] args) throws Exception {
		AttachingConnector socket = Bootstrap.virtualMachineManager().attachingConnectors().stream()
			.filter(c -> c.name().equals("com.sun.jdi.SocketAttach")).findFirst().get();
		Map<String, Connector.Argument> to = socket.defaultArguments();
		to.get("port").setValue(args[0]);
		to.get("hostname").setValue("127.0.0.1");
		vm = socket.attach(to);
		int line = Integer.parseInt(args[1]);
		patience = Integer.parseInt(args[3]);
		EventRequestManager ask = vm.eventRequestManager();
		ThreadReference main = next(VMStartEvent.class).thread();
		System.out.println("start: " + main.name() + ", suspended " + main.suspendCount());

		// Every class it has, once loaded: a desktop needs the program to be in it first.
		var prepare = ask.createClassPrepareRequest();
		prepare.addClassFilter("demo.Debuggee");
		prepare.enable();
		List<ReferenceType> found = vm.classesByName("demo.Debuggee");
		if (found.isEmpty()) {
			vm.resume();
			next(com.sun.jdi.event.ClassPrepareEvent.class);
			found = vm.classesByName("demo.Debuggee");
		}
		ReferenceType program = found.get(0);
		System.out.println("the program: " + program.name() + " in " + program.sourceName() + ", methods without a line: "
			+ program.methods().stream().filter(m -> m.location() == null || m.location().lineNumber() < 0).count());

		// The third time, and no further.
		BreakpointRequest third = ask.createBreakpointRequest(program.locationsOfLine(line).get(0));
		third.addCountFilter(3);
		third.enable();
		vm.resume();
		ThreadReference t = next(BreakpointEvent.class).thread();
		System.out.println("a hit count of 3: " + at(t.frame(0).location()) + ", i = " + local(t, "i"));

		// One on another thread is not this one's; and the count above was used up.
		BreakpointRequest again = ask.createBreakpointRequest(program.locationsOfLine(line).get(0));
		again.addThreadFilter(t);
		again.enable();
		vm.resume();
		t = next(BreakpointEvent.class).thread();
		System.out.println("the next: i = " + local(t, "i"));
		again.disable();

		// Twice over a line, as one request.
		StepRequest two = ask.createStepRequest(t, StepRequest.STEP_LINE, StepRequest.STEP_OVER);
		two.addCountFilter(2);
		two.enable();
		vm.resume();
		System.out.println("two steps: " + at(next(StepEvent.class).location()) + ", i = " + local(t, "i"));
		ask.deleteEventRequest(two);

		// Exceptions, of a class and in classes of a name only.
		ExceptionRequest elsewhere = ask.createExceptionRequest(null, true, true);
		elsewhere.addClassFilter("no.such.*");
		elsewhere.enable();
		ExceptionRequest thrown = ask.createExceptionRequest(null, true, false);
		thrown.addClassFilter("demo.*");
		thrown.setSuspendPolicy(EventRequest.SUSPEND_EVENT_THREAD);
		thrown.enable();

		// One that stops nothing.
		BreakpointRequest quiet = ask.createBreakpointRequest(program.locationsOfLine(Integer.parseInt(args[2])).get(0));
		quiet.setSuspendPolicy(EventRequest.SUSPEND_NONE);
		quiet.enable();
		vm.resume();
		System.out.println("without stopping: " + at(next(BreakpointEvent.class).location()));

		for (int i = 0; i < 2; ++i) {
			ExceptionEvent e = next(ExceptionEvent.class);
			t = e.thread();
			System.out.println("exception " + e.exception().type().name() + " at " + at(e.location()) + ", caught at " + at(e.catchLocation())
				+ (e.request() == thrown ? "" : ", for the wrong request") + ", suspended " + t.suspendCount());
			if (i == 0) t.resume();
		}

		// By hand, all of it, while one thread is halted by an event: they add up.
		vm.suspend();
		System.out.println("by hand: suspended " + t.suspendCount());
		vm.suspend();
		vm.resume();
		System.out.println("twice, and once back: suspended " + t.suspendCount());
		vm.resume();
		System.out.println("the event's own is left: suspended " + t.suspendCount());
		t.resume();
		next(VMDeathEvent.class);
		System.out.println("the end");
	}
}
