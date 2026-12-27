// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).

package com.jopdesign.platform;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * The Java Debug Wire Protocol's packets (status item 224, step 5.5): what they are made
 * of, and nothing of what they mean, which is Debugger's. Every number of an object, a
 * class, a method, a field or a frame has 8 bytes here.
 */
final class Jdwp {

	static final int INVALID_THREAD = 10, THREAD_NOT_SUSPENDED = 13, INVALID_OBJECT = 20, INVALID_CLASS = 21, INVALID_METHODID = 23,
		INVALID_LOCATION = 24, INVALID_FIELDID = 25, INVALID_FRAMEID = 30, INVALID_SLOT = 35, NOT_IMPLEMENTED = 99,
		ABSENT_INFORMATION = 101, INVALID_INDEX = 503, INVALID_LENGTH = 504, INVALID_STRING = 506, INVALID_ARRAY = 508, VM_DEAD = 112, INTERNAL = 113;

	/** An answer that is an error. */
	static final class Error extends Exception {
		private static final long serialVersionUID = 1;
		final int code;

		Error(int code) {
			super("JDWP error " + code, null, false, false);
			this.code = code;
		}
	}

	/** A request, and its data to be taken from the front. */
	static final class Request {
		final int id, set, command;
		private final ByteBuffer data;

		private Request(int id, int set, int command, byte[] data) {
			this.id = id;
			this.set = set;
			this.command = command;
			this.data = ByteBuffer.wrap(data);
		}

		int u1() {
			return data.get() & 0xff;
		}

		int i4() {
			return data.getInt();
		}

		long id() {
			return data.getLong();
		}

		String string() {
			byte[] b = new byte[data.getInt()];
			data.get(b);
			return new String(b, StandardCharsets.UTF_8);
		}

		/** A value of this type, in one or two of JOP's words, the first the high one. */
		int[] value(char type) {
			switch (type) {
			case 'Z': case 'B':
				return new int[] { data.get() };
			case 'C':
				return new int[] { data.getChar() };
			case 'S':
				return new int[] { data.getShort() };
			case 'I': case 'F':
				return new int[] { data.getInt() };
			case 'J': case 'D':
				return new int[] { data.getInt(), data.getInt() };
			default:
				return new int[] { (int) data.getLong() };
			}
		}
	}

	/** What an answer or an event carries. */
	static final class Data {
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		private final DataOutputStream out = new DataOutputStream(bytes);

		Data u1(int v) throws IOException {
			out.writeByte(v);
			return this;
		}

		Data yes(boolean v) throws IOException {
			return u1(v ? 1 : 0);
		}

		Data i4(int v) throws IOException {
			out.writeInt(v);
			return this;
		}

		Data id(long v) throws IOException {
			out.writeLong(v);
			return this;
		}

		Data string(String s) throws IOException {
			byte[] b = s.getBytes(StandardCharsets.UTF_8);
			out.writeInt(b.length);
			out.write(b);
			return this;
		}

		/** A value without its tag, from the words it has in JOP. */
		Data value(char type, int high, int low) throws IOException {
			switch (type) {
			case 'Z':
				out.writeByte(high == 0 ? 0 : 1);
				break;
			case 'B':
				out.writeByte(high);
				break;
			case 'C': case 'S':
				out.writeShort(high);
				break;
			case 'I': case 'F':
				out.writeInt(high);
				break;
			case 'J': case 'D':
				out.writeInt(high);
				out.writeInt(low);
				break;
			default:
				out.writeLong(high);
			}
			return this;
		}

		Data add(Data more) throws IOException {
			more.bytes.writeTo(out);
			return this;
		}
	}

	private static final byte[] HELLO = "JDWP-Handshake".getBytes(StandardCharsets.US_ASCII);

	private final DataInputStream in;
	private final DataOutputStream out;
	private int events;

	Jdwp(Socket socket) throws IOException {
		in = new DataInputStream(socket.getInputStream());
		out = new DataOutputStream(socket.getOutputStream());
		byte[] hello = in.readNBytes(HELLO.length);
		if (!java.util.Arrays.equals(hello, HELLO)) throw new IOException("what has connected is no Java debugger");
		out.write(HELLO);
		out.flush();
	}

	Request request() throws IOException {
		int length = in.readInt(), id = in.readInt();
		in.readByte();
		int set = in.readUnsignedByte(), command = in.readUnsignedByte();
		return new Request(id, set, command, in.readNBytes(length - 11));
	}

	void answer(Request to, int error, Data data) throws IOException {
		byte[] b = error == 0 ? data.bytes.toByteArray() : new byte[0];
		out.writeInt(11 + b.length);
		out.writeInt(to.id);
		out.writeByte(0x80);
		out.writeShort(error);
		out.write(b);
		out.flush();
	}

	/** An Event.Composite. */
	void event(Data data) throws IOException {
		byte[] b = data.bytes.toByteArray();
		out.writeInt(11 + b.length);
		out.writeInt(++events);
		out.writeByte(0);
		out.writeByte(64);
		out.writeByte(100);
		out.write(b);
		out.flush();
	}
}
