// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).
//
//     jop-model <image.jop> [<port>] [--console <link>] [--cycles <most>]
//     jop-model --board --console <link> [--debug-line <link>]
//
// JOP itself as a program: Verilator's C++ of the preset's hardware (JopModel in
// ModelMain.scala). Nothing here knows what JOP does; it turns the clock and stands in for
// what is at the pins.
//
// THE FIRST FORM runs an image, which is in the memory when it starts, and ends at "JVM
// exit!" as JopSim does. With a port it connects to the `jop debug` that listens there,
// which takes it for its simulator (JOP_SIMULATOR). As JopSim it is then halted when it
// starts: until the debugger has asked for that, the clock runs only while a command is
// being answered, and then until core 0 is at its first bytecode. While every core is halted
// the clock stands still.
//
// THE SECOND is a board: its boot loader waits for a program on its console, `jop run --port
// <link>` sends one, and it runs until this is stopped.
//
// A <link> is a serial port: a pseudo-terminal, to which a symbolic link of that name is
// made. A terminal opens it as it opens a board's, and an image begins when one has.
// As on a board, what nobody has read is
// lost once the line's buffer is full, and a break and an R reset the machine
// (jop.system.UartResetEscape). A pseudo-terminal carries no break; `jop` sends one as a zero
// at a sixteenth of the line's speed, and the speed it set can be seen here.
#include "VJopModel.h"
#include "VJopModel___024root.h"
#include "verilated.h"
#include "JopLook.h"
#include <arpa/inet.h>
#include <chrono>
#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <deque>
#include <fcntl.h>
#include <fstream>
#include <netinet/tcp.h>
#include <poll.h>
#include <sstream>
#include <string>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <termios.h>
#include <unistd.h>
#include <vector>

// JopModel.CyclesPerBit.
static const int BIT = 10;

static void refuse(const std::string &why) {
	fprintf(stderr, "jop-model: %s\n", why.c_str());
	exit(2);
}

// The words of an image, as the linker writes it: numbers, with comments. The first is their number.
static std::vector<uint32_t> image(const char *file) {
	std::ifstream in(file);
	if (!in) refuse(std::string("cannot read ") + file);
	std::stringstream all;
	all << in.rdbuf();
	std::string t = all.str();
	std::vector<uint32_t> words;
	for (size_t i = 0; i < t.size();) {
		if (t.compare(i, 2, "//") == 0) i = std::min(t.find('\n', i), t.size());
		else if (t.compare(i, 2, "/*") == 0) { i = t.find("*/", i); i = i == std::string::npos ? t.size() : i + 2; }
		else if (t[i] == '-' || isdigit((unsigned char) t[i])) {
			char *end;
			words.push_back((uint32_t) strtoll(t.c_str() + i, &end, 10));
			i = end - t.c_str();
		} else if (isspace((unsigned char) t[i]) || t[i] == ',') ++i;
		else refuse(std::string(file) + " is not an image");
	}
	if (words.empty() || words[0] != words.size()) refuse(std::string(file) + " is not a whole image");
	return words;
}

static std::vector<std::string> links;
static volatile sig_atomic_t stopped = 0;

// A serial port. Its other end is not kept open here: jop refuses a port that another
// program has open.
struct Port {
	int here = -1;
	std::string name;

	// Has a program the other end open?
	bool open() const {
		pollfd p = { here, POLLIN, 0 };
		return poll(&p, 1, 0) <= 0 || !(p.revents & POLLHUP);
	}
	// Until the other end has read what was sent, or two seconds no more of it: what is
	// not read when this end closes is lost.
	void drain() const {
		int there = ::open(name.c_str(), O_RDONLY | O_NOCTTY | O_NONBLOCK), left = 0, before = -1;
		for (int same = 0; same < 100; before = left) {
			usleep(20000);
			if (ioctl(there, FIONREAD, &left) || left == 0 && before == 0) break;
			same = left == before ? same + 1 : 0;
		}
		close(there);
	}

	void make(std::string link) {
		if (link[0] != '/') {
			char cwd[4096];
			if (!getcwd(cwd, sizeof cwd)) refuse("where am I?");
			link = std::string(cwd) + "/" + link;
		}
		here = posix_openpt(O_RDWR | O_NOCTTY | O_NONBLOCK);
		if (here < 0 || grantpt(here) || unlockpt(here)) refuse("no pseudo-terminal is to be had");
		name = ptsname(here);
		int there = ::open(name.c_str(), O_RDWR | O_NOCTTY);
		termios t;
		tcgetattr(there, &t);
		cfmakeraw(&t);
		cfsetspeed(&t, B2000000);
		tcsetattr(there, TCSANOW, &t);
		close(there);
		struct stat s;
		if (!lstat(link.c_str(), &s)) {
			if (!S_ISLNK(s.st_mode)) refuse(link + " is there already, and is no link");
			unlink(link.c_str());
		}
		if (symlink(name.c_str(), link.c_str())) refuse("cannot make " + link);
		links.push_back(link);
		fprintf(stderr, "jop-model: %s is %s\n", link.c_str(), name.c_str());
	}
	// Is it set to a tenth of a usual speed or less? What is sent then is a break.
	bool slow() {
		termios t;
		if (tcgetattr(here, &t)) return false;
		switch (cfgetospeed(&t)) {
		case B115200: case B230400: case B460800: case B500000: case B576000: case B921600: case B1000000:
		case B1152000: case B1500000: case B2000000: case B2500000: case B3000000: case B3500000: case B4000000: return false;
		default: return true;
		}
	}
};

// ---- between two microinstructions (status item 243) ----
//
// The clock stands still when somebody wants to look: nothing in the design stops a core, so
// it is the design as it is, and from its first microinstruction on.
//
// WHERE A CORE IS is the microinstruction in the last stage of its pipeline, the one that is
// about to change A and B, the stack, VP and AR; those are as the ones before it have left
// them. It has changed SP a stage earlier, and the bytecode's position two, so those are kept
// from before that. A `wait` can be there for many cycles, and is one all the same; so is
// anything while the stack cache moves a page, which has its effect in the first of them.
struct Track {
	struct At { uint32_t pc = 0, jpc = 0, sp = 0, operand = 0; long number = -1; };
	At rom, decode, now;  // it is read from the ROM; decoded; executed
	Look l;
	long next = 0;

	void begin(Look first) {
		l = first;
		decode = now = At();
		next = 0;
		rom = At{ l.pc, l.jpc, 0, 0, next++ };
	}
	// The clock has ticked. Is another one executed now?
	bool ticked(Look after) {
		long was = now.number;
		now = decode;
		if (!l.frozen) {
			decode = rom;
			decode.sp = after.sp;
			decode.operand = l.operand;
			rom = At{ after.pc, after.jpc, 0, 0, next++ };
		}
		l = after;
		return now.number != was;
	}
};

// Whoever steps it connects by a line for each command and each answer, numbers in hex:
//   core <n>        which core the others are about; 0 at first
//   step <n>        n microinstructions of that core
//   trace <n>       the same, with a line `t ...` before each
//   next            to the first microinstruction of the next bytecode
//   go              until a breakpoint, or `halt`
//   break <address>, clear <address>
//   state           `s <why> <core> <pc> <a> <b> <sp> <vp> <ar> <jpc> <operand> <cycles>`
//   stack <from> <count>, memory <from> <count>    `w <word>...`
// It tells of every stop by itself, as `state` does: begin, step, break, halt; and `end`.
struct Steps {
	int line = -1, core = 0;
	bool paused = false, going = false, next = false;
	std::vector<bool> ends;  // those that end a bytecode: `nxt`
	long left = 0;
	bool tracing = false;
	std::vector<bool> breaks = std::vector<bool>(4096);
	std::vector<Track> tracks = std::vector<Track>(CORES);
	std::string in, out;

	bool on() const { return line >= 0; }
	void say(const std::string &s) { out += s + "\n"; }
	void flush() {
		for (size_t at = 0; at < out.size();) {
			ssize_t n = write(line, out.data() + at, out.size() - at);
			if (n <= 0) { stopped = 1; break; }
			at += n;
		}
		out.clear();
	}
	std::string state(const char *kind, const char *why, long cycles) const {
		const Track &t = tracks[core];
		char s[200];
		snprintf(s, sizeof s, "%s %s %x %x %x %x %x %x %x %x %x %lx", kind, why, core, t.now.pc, t.l.a, t.l.b, t.now.sp, t.l.vp, t.l.ar, t.now.jpc, t.now.operand, cycles);
		return s;
	}
	void pause(const char *why, long cycles) {
		paused = true;
		going = next = false;
		left = 0;
		say(state("s", why, cycles));
		flush();
	}
};

static int connected(const char *port, const char *who) {
	int s = socket(AF_INET, SOCK_STREAM, 0);
	sockaddr_in to{};
	to.sin_family = AF_INET;
	to.sin_port = htons((uint16_t) atoi(port));
	to.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
	if (connect(s, (sockaddr *) &to, sizeof to)) refuse(std::string("no ") + who + " listens on port " + port);
	int on = 1;
	setsockopt(s, IPPROTO_TCP, TCP_NODELAY, &on, sizeof on);
	return s;
}

int main(int argc, char **argv) {
	const char *file = nullptr, *port = nullptr, *console = nullptr, *line = nullptr, *stepped = nullptr;
	bool board = false, usage = false;
	long most = 0;
	for (int i = 1; i < argc; ++i) {
		auto option = [&](const char *name) { return !strcmp(argv[i], name) && i + 1 < argc; };
		if (option("--cycles")) most = atol(argv[++i]);
		else if (option("--console")) console = argv[++i];
		else if (option("--debug-line")) line = argv[++i];
		else if (option("--steps")) stepped = argv[++i];
		else if (!strcmp(argv[i], "--board")) board = true;
		else if (argv[i][0] == '-') usage = true;
		else if (!file) file = argv[i];
		else if (!port) port = argv[i];
		else usage = true;
	}
	if (usage || board == (file != nullptr) || board && !console || line && !board)
		refuse("usage: jop-model <image.jop> [<port of jop debug>] [--console <link>] [--cycles <most>] [--steps <port>]\n"
			"       jop-model --board --console <link> [--debug-line <link>] [--steps <port>]");

	Verilated::commandArgs(1, argv);
	std::vector<uint32_t> words;
	if (file) words = image(file);
	Port terminal, debug;
	if (console) terminal.make(console);
	if (line) debug.make(line);
	// The design reads its microcode from files that are beside this program.
	char self[4096];
	ssize_t length = readlink("/proc/self/exe", self, sizeof self - 1);
	if (length <= 0) refuse("cannot find itself");
	self[length] = 0;
	*strrchr(self, '/') = 0;
	if (chdir(self)) refuse(std::string("cannot enter ") + self);
	if (access("JopModel.v_toplevel_cluster_cores_0_pipeline_fetch__zz_1.bin", R_OK)) refuse(std::string("its microcode is not in ") + self);

	VJopModel jop;
	auto &m = *jop.rootp;
	const size_t size = sizeof(m.JopModel__DOT__memory__DOT__ram_symbol0) / sizeof(m.JopModel__DOT__memory__DOT__ram_symbol0[0]);
	if (words.size() > size) refuse("the image is larger than the memory");
	jop.eval();  // the design's own first values, before the program's
	for (size_t i = 0; i < size; ++i) {
		uint32_t w = i < words.size() ? words[i] : 0;
		m.JopModel__DOT__memory__DOT__ram_symbol0[i] = w;
		m.JopModel__DOT__memory__DOT__ram_symbol1[i] = w >> 8;
		m.JopModel__DOT__memory__DOT__ram_symbol2[i] = w >> 16;
		m.JopModel__DOT__memory__DOT__ram_symbol3[i] = w >> 24;
	}

	int debugger = debug.here;
	if (port) {
		debugger = connected(port, "jop debug");
	}
	signal(SIGPIPE, SIG_IGN);
	for (int s : { SIGINT, SIGTERM, SIGHUP }) signal(s, [](int) { stopped = 1; });

	long cycles = 0;
	Steps steps;
	if (stepped) {
		steps.line = connected(stepped, "jop microcode");
		std::ifstream rom("JopModel.v_toplevel_cluster_cores_0_pipeline_fetch__zz_1.bin");
		for (std::string bits; rom >> bits;) steps.ends.push_back(bits[0] == '1');
		if (steps.ends.size() != steps.breaks.size()) refuse("the microcode's ROM is not of " + std::to_string(steps.breaks.size()) + " words");
	}
	auto tick = [&] {
		jop.clk = 0;
		jop.eval();
		jop.clk = 1;
		jop.eval();
		++cycles;
	};
	auto reset = [&] {
		jop.reset = 1;
		for (int i = 0; i < 20; ++i) tick();
		jop.reset = 0;
		jop.eval();
		for (int c = 0; c < CORES; ++c) steps.tracks[c].begin(look(m, c));
	};
	jop.io_rxValid = 0;
	jop.io_rxd = 1;
	reset();
	cycles = 0;

	bool over = false;
	// ---- the debugger ----
	std::deque<uint8_t> asks;
	std::string answers;
	auto answer = [&] {
		for (size_t at = 0; at < answers.size();) {
			ssize_t n = write(debugger, answers.data() + at, answers.size() - at);
			if (n > 0) at += n;
			else if (port) { over = true; break; }
			else break;  // a serial port nobody reads
		}
		answers.clear();
	};
	// ---- the console: a byte is ten bits, the lowest first ----
	std::deque<int> typed;           // a break is -1
	std::string printed, said;
	int sending = 0, sent = 0, hearing = -1, heard = 0;
	bool broken = false;
	auto print = [&](char c) {
		if (console) printed.push_back(c); else putchar(c);
		if (c == '\n') { said.clear(); if (!console) fflush(stdout); }
		else if (said.size() < 80) said.push_back(c);
		if (said == "JVM exit!" && !board) {
			if (console) printed += "\r\n"; else putchar('\n');
			over = true;
		}
	};
	auto show = [&] {
		if (printed.empty()) return;
		ssize_t n = write(terminal.here, printed.data(), printed.size());
		// Nobody reads, and the pseudo-terminal is full: as on a board, it is lost.
		if (n > 0) printed.erase(0, n); else if (printed.size() > 65536) printed.clear();
	};

	// ---- who steps it ----
	auto word = [&](uint32_t at) -> uint32_t {
		return at >= size ? 0 : m.JopModel__DOT__memory__DOT__ram_symbol0[at] | m.JopModel__DOT__memory__DOT__ram_symbol1[at] << 8
			| m.JopModel__DOT__memory__DOT__ram_symbol2[at] << 16 | (uint32_t) m.JopModel__DOT__memory__DOT__ram_symbol3[at] << 24;
	};
	auto command = [&](const std::string &s) {
		std::istringstream i(s);
		std::string what;
		uint32_t x = 0, n = 0;
		i >> what >> std::hex >> x >> n;
		if (what == "core" && x < (uint32_t) CORES) steps.core = x;
		else if ((what == "step" || what == "trace") && x > 0) {
			steps.left = x;
			steps.tracing = what == "trace";
			steps.paused = false;
			steps.say("ok");
			if (steps.tracing) steps.say(steps.state("t", "-", cycles));
			return;
		} else if (what == "go" || what == "next") {
			steps.going = true;
			steps.next = what == "next";
			steps.paused = false;
		} else if (what == "halt") {
			steps.say("ok");
			if (!steps.paused) steps.pause("halt", cycles);
			return;
		} else if ((what == "break" || what == "clear") && x < steps.breaks.size()) steps.breaks[x] = what == "break";
		else if (what == "state") {
			steps.say(steps.state("s", steps.paused ? "-" : "runs", cycles));
			return;
		} else if ((what == "stack" || what == "memory") && n > 0 && n <= 1024) {
			std::string all = "w";
			for (uint32_t k = x; k < x + n; ++k) {
				uint32_t w = 0, place = 0;
				if (what == "memory") w = word(k);
				else if (k < STACK_WORDS && !stackWord(m, steps.core, k, w, place)) w = word(place);
				char hex[12];
				snprintf(hex, sizeof hex, " %x", w);
				all += hex;
			}
			steps.say(all);
			return;
		} else {
			steps.say("no " + s);
			return;
		}
		steps.say("ok");
	};
	// Its commands, waiting for one if there is nothing else to do.
	auto listen = [&](bool wait) {
		pollfd p = { steps.line, POLLIN, 0 };
		if (poll(&p, 1, wait ? 100 : 0) <= 0) return;
		char some[4096];
		ssize_t n = read(steps.line, some, sizeof some);
		if (n <= 0) { stopped = 1; return; }
		steps.in.append(some, n);
		for (size_t e; (e = steps.in.find('\n')) != std::string::npos;) {
			command(steps.in.substr(0, e));
			steps.in.erase(0, e + 1);
		}
		steps.flush();
	};

	bool begun = false;
	int quiet = 0;
	// A program can be over before there is a terminal to see it. A debugger has it wait by itself.
	if (console && file && !port && !terminal.open()) {
		fprintf(stderr, "jop-model: the program begins when a terminal opens it\n");
		while (!stopped && !terminal.open()) usleep(50000);
		usleep(300000);  // for it to set the port up, which may throw away what is there
	}
	auto began = std::chrono::steady_clock::now();
	while (!over && !stopped && !(most && cycles >= most)) {
		if (steps.on()) {
			if (steps.paused || cycles % 256 == 0 || quiet > 400) {
				if (steps.paused) { fflush(stdout); show(); }
				listen(steps.paused);
			}
			if (steps.paused) continue;
		}
		if (cycles % 256 == 0 || quiet > 400) {
			if (!answers.empty()) answer();
			show();
			bool still = port && quiet > 400 && asks.empty();
			if (still) fflush(stdout);
			pollfd p[3] = { { debugger, POLLIN, 0 }, { terminal.here, POLLIN, 0 }, { steps.line, POLLIN, 0 } };
			// Without a terminal at the other end the port is always "ready", and has nothing.
			if (still && terminal.here >= 0 && poll(p + 1, 1, 0) > 0 && !(p[1].revents & POLLIN)) p[1].fd = -1;
			if (poll(p, 3, still ? -1 : 0) > 0) {
				uint8_t in[4096];
				if (p[0].revents) {
					ssize_t n = read(debugger, in, sizeof in);
					if (n > 0) asks.insert(asks.end(), in, in + n);
					else if (port) break;
				}
				if (p[1].revents && typed.size() < 65536) {
					bool slow = terminal.slow();
					ssize_t n = read(terminal.here, in, sizeof in);
					for (ssize_t i = 0; i < n; ++i) typed.push_back(slow && in[i] == 0 ? -1 : in[i]);
				}
			}
		}
		// To the debugger's part of JOP, a byte in a cycle.
		bool given = !asks.empty();
		jop.io_rxValid = given;
		if (given) { jop.io_rxData = asks.front(); asks.pop_front(); }
		// To the console.
		if (sending == 0 && !typed.empty()) {
			int b = typed.front();
			typed.pop_front();
			if (b < 0) broken = true;
			else {
				if (broken && b == 'R') { reset(); begun = false; hearing = -1; }
				broken = false;
				sent = b << 1 | 0x200;
				sending = 10 * BIT;
			}
		}
		if (sending > 0) {
			jop.io_rxd = sent >> (10 * BIT - sending) / BIT & 1;
			--sending;
		} else jop.io_rxd = 1;
		tick();
		if (steps.on()) for (int c = 0; c < CORES; ++c) {
			const uint32_t was = steps.tracks[c].now.pc;
			if (!steps.tracks[c].ticked(look(m, c)) || c != steps.core) continue;
			const Track::At &at = steps.tracks[c].now;
			if (at.number == 0) steps.pause("begin", cycles);
			else if (steps.breaks[at.pc]) steps.pause("break", cycles);
			else if (steps.next && steps.ends[was]) steps.pause("step", cycles);
			else if (steps.left > 0 && --steps.left == 0) steps.pause("step", cycles);
			else if (steps.left > 0 && steps.tracing) {
				steps.say(steps.state("t", "-", cycles));
				if (steps.out.size() > 60000) steps.flush();
			}
		}
		begun |= jop.io_asked;
		if (jop.io_txValid) {
			answers.push_back((char) jop.io_txData);
			if (answers.size() >= 64) answer();
		}
		// From it.
		if (hearing < 0) {
			if (!jop.io_txd) { hearing = 0; heard = 0; }
		} else if (++hearing % BIT == BIT / 2) {
			int bit = hearing / BIT;
			if (bit >= 1 && bit <= 8) heard |= jop.io_txd << (bit - 1);
			if (bit == 9) {
				if (jop.io_txd) print((char) heard);
				hearing = -1;
			}
		}
		// Since when there is nothing to do: no core runs, and nothing is said on either line.
		bool runs = begun && !(jop.io_started && jop.io_halted);
		quiet = given || runs || jop.io_txValid || hearing >= 0 || sending > 0 ? 0 : quiet + 1;
	}
	fflush(stdout);
	if (!answers.empty()) answer();
	show();
	for (int i = 0; i < 100 && !printed.empty() && terminal.open(); ++i) {
		usleep(20000);
		show();
	}
	if (console && terminal.open()) terminal.drain();
	if (port) close(debugger);
	if (steps.on() && !stopped) { steps.say("end"); steps.flush(); }
	double s = std::chrono::duration<double>(std::chrono::steady_clock::now() - began).count();
	if (getenv("JOP_MODEL_SPEED")) fprintf(stderr, "jop-model: %ld cycles in %.1f s, %.2f million a second\n", cycles, s, cycles / s / 1e6);
	jop.final();
	for (const std::string &l : links) unlink(l.c_str());
	return over || port || board ? 0 : 1;
}
