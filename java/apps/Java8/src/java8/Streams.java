// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package java8;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Readers, writers and streams of bytes, all in memory (status item 224, step 5.4). */
public class Streams {

	private static void p(String what, Object value) {
		System.out.println(what + ": " + value);
	}

	private static String hex(byte[] b) {
		StringBuilder s = new StringBuilder();
		for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
		return s.toString();
	}

	/** Each call that can end in an exception. */
	interface Act {
		Object run() throws IOException;
	}

	private static String caught(Act a) {
		try {
			return "nothing: " + a.run();
		} catch (IOException e) {
			return e.toString();
		} catch (RuntimeException e) {
			return e.getClass().getSimpleName();
		}
	}

	/** Gives its bytes one at a time, as a console does. */
	static class Slow extends InputStream {
		private final byte[] b;
		private int at;

		Slow(byte[] b) {
			this.b = b;
		}

		public int read() {
			return at < b.length ? b[at++] & 0xff : -1;
		}
	}

	private static void characters() throws IOException {
		StringWriter w = new StringWriter();
		try (PrintWriter out = new PrintWriter(w)) {
			out.println("first");
			out.printf("%05.1f|%s%n", 2.5, "x");
			out.append("ch").append('!').print(3);
		}
		p("written", w.toString().replace('\n', '/'));
		BufferedReader r = new BufferedReader(new StringReader("one\ntwo\r\nthree\r\rend"));
		StringBuilder s = new StringBuilder();
		for (String line; (line = r.readLine()) != null;) s.append('<').append(line).append('>');
		p("lines", s + " " + r.read());
		r = new BufferedReader(new StringReader("abcdef"), 2);
		r.read();
		r.mark(10);
		s = new StringBuilder().append(r.skip(2)).append((char) r.read());
		r.reset();
		p("marked", s + " " + (char) r.read() + r.ready());
		LineNumberReader n = new LineNumberReader(new StringReader("a\nb\nc"));
		while (n.readLine() != null) ;
		p("counted", n.getLineNumber());
		PushbackReader back = new PushbackReader(new StringReader("xy"), 2);
		int c = back.read();
		back.unread(c);
		back.unread('z');
		p("pushed back", "" + (char) back.read() + (char) back.read() + (char) back.read() + back.read());
		CharArrayWriter ca = new CharArrayWriter();
		ca.write("chars", 1, 3);
		p("an array of them", ca + " " + ca.size() + " " + new CharArrayReader(ca.toCharArray()).skip(1));
		StreamTokenizer t = new StreamTokenizer(new StringReader("x = 3.5 + 'a b' // no\n y2"));
		t.slashSlashComments(true);
		s = new StringBuilder();
		while (t.nextToken() != StreamTokenizer.TT_EOF) s.append(t.ttype == StreamTokenizer.TT_NUMBER ? "#" + t.nval : t.ttype == StreamTokenizer.TT_WORD ? "w" + t.sval : t.ttype == '\'' ? "q" + t.sval : "" + (char) t.ttype).append(' ');
		p("tokens", s + "in line " + t.lineno());
		p("closed", caught(() -> {
			Reader x = new StringReader("x");
			x.close();
			return x.read();
		}));
	}

	private static void encoded() throws IOException {
		String text = "aé€😀z";
		for (String name : new String[] { "UTF-8", "UTF-16", "UTF-16LE", "ISO-8859-1", "US-ASCII" }) {
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			Writer w = new OutputStreamWriter(b, name);
			for (char c : text.toCharArray()) w.write(c);
			w.close();
			Reader r = new InputStreamReader(new Slow(b.toByteArray()), name);
			char[] in = new char[20];
			int n = 0;
			for (int k; (k = r.read(in, n, 3)) > 0;) n += k;
			p(name, hex(b.toByteArray()) + " " + new String(in, 0, n).equals(text) + " " + n + " " + ((InputStreamReader) r).getEncoding());
		}
		Reader bad = new InputStreamReader(new Slow(new byte[] { 'a', (byte) 0xe2, (byte) 0x82, 'b', (byte) 0xff, (byte) 0xf0, (byte) 0x9f }), StandardCharsets.UTF_8);
		StringBuilder s = new StringBuilder();
		for (int c; (c = bad.read()) >= 0;) s.append(Integer.toHexString(c)).append(' ');
		p("malformed", s);
		p("no such charset", caught(() -> new InputStreamReader(new Slow(new byte[0]), "nonsense")));
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		PrintStream out = new PrintStream(b, true, "UTF-8");
		out.print("ü");
		out.println(1);
		out.printf("%d%%", 50).append('.').write(7);
		p("a PrintStream", hex(b.toByteArray()) + " " + out.checkError() + " " + b.size() + " " + b.toString("ISO-8859-1").length());
	}

	private static void bytes() throws IOException {
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		DataOutputStream d = new DataOutputStream(new BufferedOutputStream(b, 5));
		d.writeInt(-2);
		d.writeLong(1L << 40);
		d.writeShort(-3);
		d.writeByte(200);
		d.writeBoolean(true);
		d.writeChar('€');
		d.writeFloat(1.5f);
		d.writeDouble(-0.1);
		d.writeUTF("nï€\0");
		p("before a flush", b.size() + " of " + d.size());
		d.flush();
		p("data", hex(b.toByteArray()));
		DataInputStream in = new DataInputStream(new BufferedInputStream(new ByteArrayInputStream(b.toByteArray()), 4));
		p("read again", in.readInt() + " " + in.readLong() + " " + in.readShort() + " " + in.readUnsignedByte() + " " + in.readBoolean() + " " + (int) in.readChar() + " " + in.readFloat() + " " + in.readDouble()
			+ " " + in.readUTF().length() + " " + caught(in::readInt));
		InputStream m = new BufferedInputStream(new ByteArrayInputStream(new byte[] { 1, 2, 3, 4, 5, 6 }), 2);
		m.read();
		m.mark(4);
		long skipped = m.skip(2);
		int next = m.read();
		m.reset();
		p("marked", skipped + " " + next + " " + m.read() + " " + m.available() + " " + m.markSupported());
		SequenceInputStream two = new SequenceInputStream(new ByteArrayInputStream(new byte[] { 1 }), new ByteArrayInputStream(new byte[] { 2, 3 }));
		p("in sequence", "" + two.read() + two.read() + two.read() + two.read());
		PushbackInputStream back = new PushbackInputStream(new ByteArrayInputStream(new byte[] { 9 }));
		back.unread(back.read());
		p("pushed back", back.read() + " " + back.read() + " " + caught(() -> {
			back.unread(new byte[3]);
			return 0;
		}));
		FilterOutputStream upper = new FilterOutputStream(b) {
			public void write(int c) throws IOException {
				super.write(Character.toUpperCase(c));
			}
		};
		b.reset();
		upper.write("filtered".getBytes());
		p("filtered", b);
	}

	private static void failed() {
		StringWriter w = new StringWriter();
		Exception e = new IllegalStateException("top", new IOException("below"));
		e.addSuppressed(new RuntimeException("beside"));
		e.printStackTrace(new PrintWriter(w, true));
		StringBuilder s = new StringBuilder();
		for (String line : w.toString().split("\n")) if (!line.contains("\tat ") && !line.contains("... ")) s.append(line.replace("\t", "TAB")).append('/');
		p("a trace", s);
		p("an unchecked one", caught(() -> { throw new UncheckedIOException(new IOException("x")); }) + " " + new UncheckedIOException(new IOException("x")).getCause());
		PrintStream broken = new PrintStream(new OutputStream() {
			public void write(int b) throws IOException {
				throw new IOException("full");
			}
		});
		broken.print("x");
		p("trouble", broken.checkError());
	}

	public static void main(String[] args) throws IOException {
		characters();
		encoded();
		bytes();
		failed();
		System.out.write("bytes\n".getBytes(), 0, 6);
		System.out.println(new char[] { 'o', 'k' });
	}
}
