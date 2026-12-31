// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

import java.util.ArrayList;
import java.util.List;

import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.support.descriptor.ClassSource;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;

/** The real JUnit's word on test classes: what became of each, tab by tab, as jop test --fields says it. */
public class Oracle {
	public static void main(String[] args) throws Exception {
		List<org.junit.platform.engine.DiscoverySelector> all = new ArrayList<>();
		for (String a : args) all.add(selectClass(a));
		LauncherDiscoveryRequest request = LauncherDiscoveryRequestBuilder.request().selectors(all).build();
		LauncherFactory.create().execute(request, new TestExecutionListener() {
			@Override
			public void executionSkipped(TestIdentifier t, String why) {
				say(t, "skipped", why, null);
			}

			@Override
			public void executionFinished(TestIdentifier t, TestExecutionResult r) {
				Throwable e = r.getThrowable().orElse(null);
				if (!t.isTest() && e == null) return;
				if (r.getStatus() == TestExecutionResult.Status.ABORTED) say(t, "skipped", e.getMessage(), null);
				else if (e == null) say(t, "passed", "", null);
				else say(t, e instanceof AssertionError ? "failed" : "error", e.toString(), e);
			}
		});
	}

	private static void say(TestIdentifier t, String what, String text, Throwable e) {
		String type = "", method = "";
		Object source = t.getSource().orElse(null);
		if (source instanceof MethodSource m) {
			type = m.getClassName();
			method = m.getMethodName();
		} else if (source instanceof ClassSource c) type = c.getClassName();
		// Which class it was run for, and not the one that it is inherited from.
		java.util.regex.Matcher of = java.util.regex.Pattern.compile("\\[(?:class|nested-class):([^\\]]*)\\]").matcher(t.getUniqueId());
		String run = "";
		while (of.find()) run = run.isEmpty() ? of.group(1) : run + "$" + of.group(1);
		StringBuilder at = new StringBuilder();
		// The first line that is the tests' own, or what they test.
		if (e != null) for (StackTraceElement s : e.getStackTrace()) {
			if (s.getClassName().matches("(org\\.junit|org\\.opentest4j|java|jdk|sun)\\..*")) continue;
			at.append(s.getFileName()).append(':').append(s.getLineNumber());
			break;
		}
		System.out.println("result\t" + what + "\t" + (run.isEmpty() ? type : run) + "\t" + method + "\t" + t.getDisplayName() + "\t"
			+ text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t") + "\t" + at);
	}
}
