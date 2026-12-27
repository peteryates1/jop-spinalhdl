// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import com.sun.jdi.Bootstrap;
import com.sun.jdi.ClassType;
import com.sun.jdi.StackFrame;
import com.sun.jdi.ThreadReference;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;

/**
 * Halts demo.Busy by hand again and again (status item 224, step 5.6): its cores wait for a
 * lock, collect, or are held by the other's collection. Each time both have to stop, and
 * each stack has to go down to main: a core that is halted in the middle of a call has none.
 *
 *     java Halts.java port times
 */
public class Halts {

	public static void main(String[] args) throws Exception {
		AttachingConnector socket = Bootstrap.virtualMachineManager().attachingConnectors().stream()
			.filter(c -> c.name().equals("com.sun.jdi.SocketAttach")).findFirst().get();
		Map<String, Connector.Argument> to = socket.defaultArguments();
		to.get("port").setValue(args[0]);
		to.get("hostname").setValue("127.0.0.1");
		VirtualMachine vm = socket.attach(to);
		vm.eventQueue().remove();
		vm.resume();
		Random random = new Random(224);
		Map<String, Integer> found = new TreeMap<>();
		Set<ThreadReference> begun = new HashSet<>();
		int both = 0, times = Integer.parseInt(args[1]);
		while (both < times) {
			Thread.sleep(random.nextInt(20));
			vm.suspend();
			List<ThreadReference> threads = vm.allThreads();
			for (ThreadReference t : threads) {
				List<StackFrame> f = t.frames();
				String bottom = f.isEmpty() ? "nothing" : f.get(f.size() - 1).location().method().toString();
				boolean main = bottom.startsWith("demo.Busy.main(");
				// JOP starts up before main, and prints on its way.
				if (!main && !begun.contains(t)) continue;
				begun.add(t);
				if (!main) throw new IllegalStateException(t.name() + " stands on " + bottom + ": " + f);
				int depth = 0;
				for (StackFrame s : f) if (s.location().method().name().equals("work")) ++depth;
				if (depth > 6) throw new IllegalStateException(t.name() + " is in work " + depth + " times: " + f);
				found.merge(f.get(0).location().method().name(), 1, Integer::sum);
			}
			if (begun.size() > 1) ++both;
			vm.resume();
		}
		System.err.println("Halts: " + found);
		vm.suspend();
		ClassType busy = (ClassType) vm.classesByName("demo.Busy").get(0);
		busy.setValue(busy.fieldByName("over"), vm.mirrorOf(true));
		vm.dispose();
		System.out.println("halted both " + both + " times");
	}
}
