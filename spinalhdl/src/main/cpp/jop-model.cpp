// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
// Part of jop-spinalhdl, derived from JOP, the Java Optimized Processor
// (Martin Schoeberl et al.).
//
//     jop-model <image.jop> [<port>] [--cycles <most>]
//
// Runs a program on JOP itself: Verilator's C++ of the preset's hardware (JopModel in
// ModelMain.scala). Nothing here knows what JOP does; it turns the clock, puts the image
// in the memory, prints what the program prints, and ends at "JVM exit!" as JopSim does.
//
// With a port it connects to the `jop debug` that listens there, which takes it for its
// simulator (JOP_SIMULATOR). As JopSim it is then halted when it starts: until the debugger
// has asked for that, the clock runs only while a command is being answered, and then until
// core 0 is at its first bytecode. While every core is halted the clock stands still.
#include "VJopModel.h"
#include "VJopModel___024root.h"
#include "verilated.h"
#include <arpa/inet.h>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <csignal>
#include <cstring>
#include <fcntl.h>
#include <fstream>
#include <netinet/tcp.h>
#include <poll.h>
#include <sstream>
#include <string>
#include <sys/socket.h>
#include <unistd.h>
#include <vector>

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

int main(int argc, char **argv) {
	const char *file = nullptr, *port = nullptr;
	long most = 0;
	for (int i = 1; i < argc; ++i) {
		if (!strcmp(argv[i], "--cycles") && i + 1 < argc) most = atol(argv[++i]);
		else if (!file) file = argv[i];
		else if (!port) port = argv[i];
		else file = nullptr, i = argc;
	}
	if (!file) refuse("usage: jop-model <image.jop> [<port of jop debug>] [--cycles <most>]");

	Verilated::commandArgs(1, argv);
	std::vector<uint32_t> words = image(file);
	// The design reads its microcode from files that are beside this program.
	char self[4096];
	ssize_t n = readlink("/proc/self/exe", self, sizeof self - 1);
	if (n <= 0) refuse("cannot find itself");
	self[n] = 0;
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

	int debugger = -1;
	if (port) {
		debugger = socket(AF_INET, SOCK_STREAM, 0);
		sockaddr_in to{};
		to.sin_family = AF_INET;
		to.sin_port = htons((uint16_t) atoi(port));
		to.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
		if (connect(debugger, (sockaddr *) &to, sizeof to)) refuse(std::string("no jop debug listens on port ") + port);
		int on = 1;
		setsockopt(debugger, IPPROTO_TCP, TCP_NODELAY, &on, sizeof on);
	}

	long cycles = 0;
	auto tick = [&] {
		jop.clk = 0;
		jop.eval();
		jop.clk = 1;
		jop.eval();
		++cycles;
	};
	jop.io_rxValid = 0;
	jop.reset = 1;
	for (int i = 0; i < 20; ++i) tick();
	jop.reset = 0;
	cycles = 0;

	uint8_t in[4096];
	ssize_t have = 0, next = 0;
	std::string out, line;
	bool begun = false, over = false;
	int quiet = 0;
	long looked = 0;
	auto began = std::chrono::steady_clock::now();
	auto send = [&] {
		for (size_t at = 0; at < out.size();) {
			ssize_t n = write(debugger, out.data() + at, out.size() - at);
			if (n <= 0) { over = true; break; }
			at += n;
		}
		out.clear();
	};
	signal(SIGPIPE, SIG_IGN);
	while (!over && !(most && cycles >= most)) {
		if (port && next == have && (quiet > 80 || cycles - looked >= 200)) {
			// Nothing to do: wait for the debugger. Else only see whether it has said something.
			looked = cycles;
			if (!out.empty()) send();
			pollfd p{debugger, POLLIN, 0};
			if (quiet > 80) fflush(stdout);
			if (poll(&p, 1, quiet > 80 ? -1 : 0) > 0) {
				have = read(debugger, in, sizeof in);
				next = 0;
				if (have <= 0) break;
			}
		}
		bool given = next < have;
		jop.io_rxValid = given;
		if (given) jop.io_rxData = in[next++];
		tick();
		begun |= jop.io_asked;
		// Since when there is nothing to do: no core runs, and nothing is said.
		bool runs = begun && !(jop.io_started && jop.io_halted);
		quiet = given || runs || jop.io_txValid ? 0 : quiet + 1;
		if (jop.io_txValid) {
			out.push_back((char) jop.io_txData);
			if (out.size() >= 64) send();
		}
		if (jop.io_printed) {
			char c = (char) jop.io_character;
			putchar(c);
			if (c == '\n') { fflush(stdout); line.clear(); } else if (line.size() < 80) line.push_back(c);
			if (line == "JVM exit!") { putchar('\n'); over = true; }
		}
	}
	fflush(stdout);
	if (port) close(debugger);
	double s = std::chrono::duration<double>(std::chrono::steady_clock::now() - began).count();
	if (getenv("JOP_MODEL_SPEED")) fprintf(stderr, "jop-model: %ld cycles in %.1f s, %.2f million a second\n", cycles, s, cycles / s / 1e6);
	jop.final();
	return over || port ? 0 : 1;
}
