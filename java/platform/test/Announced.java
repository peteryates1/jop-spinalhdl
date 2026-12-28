// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

import java.util.Map;

import com.sun.jdi.Bootstrap;
import com.sun.jdi.ReferenceType;
import com.sun.jdi.VirtualMachine;
import com.sun.jdi.connect.AttachingConnector;
import com.sun.jdi.connect.Connector;
import com.sun.jdi.event.BreakpointEvent;
import com.sun.jdi.event.Event;
import com.sun.jdi.event.EventSet;
import com.sun.jdi.event.ThreadStartEvent;
import com.sun.jdi.request.EventRequest;

/**
 * A core that has been started since the last halt is announced before what the program
 * halted for. A debugger that keeps its own list of threads, as jdb does, else answers a
 * question asked at once without it.
 *
 *     java Announced.java port class line
 */
public class Announced {

	public static void main(String[] args) throws Exception {
		AttachingConnector socket = Bootstrap.virtualMachineManager().attachingConnectors().stream()
			.filter(c -> c.name().equals("com.sun.jdi.SocketAttach")).findFirst().get();
		Map<String, Connector.Argument> to = socket.defaultArguments();
		to.get("port").setValue(args[0]);
		to.get("hostname").setValue("127.0.0.1");
		VirtualMachine vm = socket.attach(to);
		vm.eventQueue().remove();
		EventRequest starts = vm.eventRequestManager().createThreadStartRequest();
		starts.setSuspendPolicy(EventRequest.SUSPEND_NONE);
		starts.enable();
		ReferenceType type = vm.classesByName(args[1]).get(0);
		vm.eventRequestManager().createBreakpointRequest(type.locationsOfLine(Integer.parseInt(args[2])).get(0)).enable();
		vm.resume();
		String said = "";
		for (boolean halted = false; !halted; ) {
			EventSet events = vm.eventQueue().remove();
			for (Event e : events) {
				if (e instanceof ThreadStartEvent) said += ((ThreadStartEvent) e).thread().name() + " started, ";
				if (e instanceof BreakpointEvent) { said += "halted"; halted = true; }
			}
		}
		System.out.println(said);
		vm.dispose();
	}
}
