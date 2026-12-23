// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

// Bank-voltage jig for a Colorlight i9+ module (XC7A50T-FGG484) on the
// fpga-db-colorlight-i5 (Atari 800) base board. See README.md.
//
// Every SODIMM pin of banks 14, 15, 16, 34 and 35 that is free on the base
// board, or reaches only the SRAM (CE# excepted) or a joystick socket, is driven
// HIGH for ~2.7 s, then released for ~2.7 s with its PULLDOWN. A multimeter on
// one of them reads the bank's VCCO, then 0 V: the alternation proves the probe
// is on that pin and nothing else holds it. All of them move together, so a
// probe bridging two of them is harmless. The base board's LEDs and the module
// LED (A18) light while the pins are high.
//
// Generated once from fpga/cluster-carrier-mesh/plan/pads.csv and the base
// board's netlist (2026-10-10); hand-maintained since.
module BankVoltage (
    input  wire clk25,     // K4, the module's oscillator
    output wire s41,  // SODIMM 41 (odd), R2, bank 34
    output wire s43,  // SODIMM 43 (odd), P6, bank 35
    output wire s45,  // SODIMM 45 (odd), R6, bank 34
    output wire s47,  // SODIMM 47 (odd), T1, bank 34
    output wire s57,  // SODIMM 57 (odd), U2, bank 34
    output wire s59,  // SODIMM 59 (odd), U3, bank 34
    output wire s61,  // SODIMM 61 (odd), V2, bank 34
    output wire s63,  // SODIMM 63 (odd), V3, bank 34
    output wire s65,  // SODIMM 65 (odd), W1, bank 34
    output wire s67,  // SODIMM 67 (odd), Y1, bank 34
    output wire s68,  // SODIMM 68 (even), J2, bank 35
    output wire s70,  // SODIMM 70 (even), K2, bank 35, JS2_POT1 -> J7.5 C23.1
    output wire s72,  // SODIMM 72 (even), K3, bank 35, JS2_POT0 -> J7.9 C22.1
    output wire s73,  // SODIMM 73 (odd), W2, bank 34
    output wire s74,  // SODIMM 74 (even), G3, bank 35, JS2_RIGHT -> J7.4
    output wire s75,  // SODIMM 75 (odd), Y2, bank 34
    output wire s76,  // SODIMM 76 (even), J4, bank 35, JS2_LEFT -> J7.3
    output wire s77,  // SODIMM 77 (odd), AB2, bank 34
    output wire s78,  // SODIMM 78 (even), G4, bank 35, JS2_DOWN -> J7.2
    output wire s80,  // SODIMM 80 (even), F4, bank 35, JS2_TRIG -> J7.6
    output wire s81,  // SODIMM 81 (odd), AB3, bank 34
    output wire s82,  // SODIMM 82 (even), L4, bank 35, JS2_UP -> J7.1
    output wire s84,  // SODIMM 84 (even), R3, bank 34, JS1_POT1 -> J6.5 C21.1
    output wire s85,  // SODIMM 85 (odd), W4, bank 34
    output wire s86,  // SODIMM 86 (even), M3, bank 35, JS1_POT0 -> J6.9 C20.1
    output wire s87,  // SODIMM 87 (odd), AA4, bank 34
    output wire s88,  // SODIMM 88 (even), V4, bank 34, JS1_RIGHT -> J6.4
    output wire s89,  // SODIMM 89 (odd), Y4, bank 34
    output wire s90,  // SODIMM 90 (even), R4, bank 34, JS1_LEFT -> J6.3
    output wire s91,  // SODIMM 91 (odd), AB5, bank 34
    output wire s92,  // SODIMM 92 (even), T5, bank 34, JS1_DOWN -> J6.2
    output wire s93,  // SODIMM 93 (odd), AA5, bank 34
    output wire s94,  // SODIMM 94 (even), J5, bank 35, JS1_TRIG -> J6.6
    output wire s96,  // SODIMM 96 (even), J6, bank 35, JS1_UP -> J6.1
    output wire s97,  // SODIMM 97 (odd), AB6, bank 34
    output wire s98,  // SODIMM 98 (even), W5, bank 34, SRAM_A0 -> U3.1
    output wire s100, // SODIMM 100 (even), L5, bank 35, SRAM_A16 -> U3.32
    output wire s101, // SODIMM 101 (odd), Y7, bank 34
    output wire s102, // SODIMM 102 (even), L6, bank 35, SRAM_A1 -> U3.2
    output wire s103, // SODIMM 103 (odd), AB7, bank 34
    output wire s104, // SODIMM 104 (even), W6, bank 34, SRAM_A15 -> U3.31
    output wire s110, // SODIMM 110 (even), V7, bank 34, SRAM_A2 -> U3.3
    output wire s112, // SODIMM 112 (even), N13, bank 14, SRAM_A14 -> U3.30
    output wire s113, // SODIMM 113 (odd), Y8, bank 34
    output wire s114, // SODIMM 114 (even), N14, bank 14, SRAM_A3 -> U3.4
    output wire s116, // SODIMM 116 (even), P15, bank 14, SRAM_A13 -> U3.29
    output wire s119, // SODIMM 119 (odd), V8, bank 34
    output wire s120, // SODIMM 120 (even), R16, bank 14, SRAM_OE# -> U3.28
    output wire s121, // SODIMM 121 (odd), W9, bank 34
    output wire s122, // SODIMM 122 (even), N17, bank 14, SRAM_D0 -> U3.6
    output wire s123, // SODIMM 123 (odd), V9, bank 34
    output wire s124, // SODIMM 124 (even), V17, bank 14, SRAM_D7 -> U3.27
    output wire s126, // SODIMM 126 (even), P17, bank 14, SRAM_D1 -> U3.7
    output wire s128, // SODIMM 128 (even), U17, bank 14, SRAM_D6 -> U3.26
    output wire s130, // SODIMM 130 (even), T18, bank 14, SRAM_D5 -> U3.23
    output wire s132, // SODIMM 132 (even), R17, bank 14, SRAM_D2 -> U3.10
    output wire s134, // SODIMM 134 (even), U18, bank 14, SRAM_D4 -> U3.22
    output wire s136, // SODIMM 136 (even), R18, bank 14, SRAM_D3 -> U3.11
    output wire s138, // SODIMM 138 (even), N18, bank 15, SRAM_A12 -> U3.21
    output wire s140, // SODIMM 140 (even), R19, bank 14, SRAM_WE# -> U3.12
    output wire s142, // SODIMM 142 (even), N19, bank 15, SRAM_A11 -> U3.20
    output wire s144, // SODIMM 144 (even), N15, bank 14, SRAM_A4 -> U3.13
    output wire s146, // SODIMM 146 (even), M16, bank 15, SRAM_A10 -> U3.19
    output wire s148, // SODIMM 148 (even), M15, bank 15, SRAM_A5 -> U3.14
    output wire s150, // SODIMM 150 (even), L15, bank 15, SRAM_A9 -> U3.18
    output wire s152, // SODIMM 152 (even), L16, bank 15, SRAM_A6 -> U3.15
    output wire s154, // SODIMM 154 (even), K14, bank 15, SRAM_A8 -> U3.17
    output wire s156, // SODIMM 156 (even), N22, bank 15, SRAM_A7 -> U3.16
    output wire s159, // SODIMM 159 (odd), AB22, bank 14
    output wire s160, // SODIMM 160 (even), J14, bank 15
    output wire s161, // SODIMM 161 (odd), W20, bank 14
    output wire s162, // SODIMM 162 (even), J15, bank 15
    output wire s163, // SODIMM 163 (odd), Y22, bank 14
    output wire s164, // SODIMM 164 (even), J19, bank 15
    output wire s165, // SODIMM 165 (odd), W21, bank 14
    output wire s166, // SODIMM 166 (even), H13, bank 15
    output wire s167, // SODIMM 167 (odd), W22, bank 14
    output wire s168, // SODIMM 168 (even), H14, bank 15
    output wire s169, // SODIMM 169 (odd), V20, bank 14
    output wire s170, // SODIMM 170 (even), H17, bank 15
    output wire s171, // SODIMM 171 (odd), V22, bank 14
    output wire s172, // SODIMM 172 (even), H15, bank 15
    output wire s173, // SODIMM 173 (odd), U21, bank 14
    output wire s174, // SODIMM 174 (even), G18, bank 15
    output wire s175, // SODIMM 175 (odd), U20, bank 14
    output wire s176, // SODIMM 176 (even), G17, bank 15
    output wire s177, // SODIMM 177 (odd), T20, bank 14
    output wire s178, // SODIMM 178 (even), G16, bank 15
    output wire s179, // SODIMM 179 (odd), P19, bank 14
    output wire s180, // SODIMM 180 (even), F16, bank 16
    output wire s181, // SODIMM 181 (odd), P20, bank 14
    output wire s182, // SODIMM 182 (even), F15, bank 16
    output wire s183, // SODIMM 183 (odd), M18, bank 15
    output wire s184, // SODIMM 184 (even), E17, bank 16
    output wire s185, // SODIMM 185 (odd), L19, bank 15
    output wire s186, // SODIMM 186 (even), E16, bank 16
    output wire s187, // SODIMM 187 (odd), J17, bank 15
    output wire s188, // SODIMM 188 (even), D16, bank 16
    output wire s189, // SODIMM 189 (odd), K18, bank 15
    output wire s190, // SODIMM 190 (even), D15, bank 16
    output wire s191, // SODIMM 191 (odd), K19, bank 15
    output wire s192, // SODIMM 192 (even), C18, bank 16
    output wire s193, // SODIMM 193 (odd), K16, bank 15
    output wire s194, // SODIMM 194 (even), C17, bank 16
    output wire s195, // SODIMM 195 (odd), H18, bank 15
    output wire s196, // SODIMM 196 (even), B20, bank 16
    output wire s197, // SODIMM 197 (odd), H19, bank 15
    output wire s198, // SODIMM 198 (even), B17, bank 16
    output wire s50,  // SODIMM 50, U5, bank 34, LED7 (indicator)
    output wire s52,  // SODIMM 52, V5, bank 34, LED6 (indicator)
    output wire s54,  // SODIMM 54, U1, bank 34, LED5 (indicator)
    output wire s58,  // SODIMM 58, H3, bank 35, LED4 (indicator)
    output wire s60,  // SODIMM 60, J1, bank 35, LED3 (indicator)
    output wire s62,  // SODIMM 62, K1, bank 35, LED2 (indicator)
    output wire s64,  // SODIMM 64, L1, bank 35, LED1 (indicator)
    output wire s66,  // SODIMM 66, M1, bank 35, LED0 (indicator)
    output wire led_mod    // A18, module LED D2
);
    reg [26:0] tick = 0;
    always @(posedge clk25) tick <= tick + 27'd1;
    wire high = tick[26];  // ~2.7 s high, ~2.7 s released

    assign s41 = high ? 1'b1 : 1'bz;
    assign s43 = high ? 1'b1 : 1'bz;
    assign s45 = high ? 1'b1 : 1'bz;
    assign s47 = high ? 1'b1 : 1'bz;
    assign s57 = high ? 1'b1 : 1'bz;
    assign s59 = high ? 1'b1 : 1'bz;
    assign s61 = high ? 1'b1 : 1'bz;
    assign s63 = high ? 1'b1 : 1'bz;
    assign s65 = high ? 1'b1 : 1'bz;
    assign s67 = high ? 1'b1 : 1'bz;
    assign s68 = high ? 1'b1 : 1'bz;
    assign s70 = high ? 1'b1 : 1'bz;
    assign s72 = high ? 1'b1 : 1'bz;
    assign s73 = high ? 1'b1 : 1'bz;
    assign s74 = high ? 1'b1 : 1'bz;
    assign s75 = high ? 1'b1 : 1'bz;
    assign s76 = high ? 1'b1 : 1'bz;
    assign s77 = high ? 1'b1 : 1'bz;
    assign s78 = high ? 1'b1 : 1'bz;
    assign s80 = high ? 1'b1 : 1'bz;
    assign s81 = high ? 1'b1 : 1'bz;
    assign s82 = high ? 1'b1 : 1'bz;
    assign s84 = high ? 1'b1 : 1'bz;
    assign s85 = high ? 1'b1 : 1'bz;
    assign s86 = high ? 1'b1 : 1'bz;
    assign s87 = high ? 1'b1 : 1'bz;
    assign s88 = high ? 1'b1 : 1'bz;
    assign s89 = high ? 1'b1 : 1'bz;
    assign s90 = high ? 1'b1 : 1'bz;
    assign s91 = high ? 1'b1 : 1'bz;
    assign s92 = high ? 1'b1 : 1'bz;
    assign s93 = high ? 1'b1 : 1'bz;
    assign s94 = high ? 1'b1 : 1'bz;
    assign s96 = high ? 1'b1 : 1'bz;
    assign s97 = high ? 1'b1 : 1'bz;
    assign s98 = high ? 1'b1 : 1'bz;
    assign s100 = high ? 1'b1 : 1'bz;
    assign s101 = high ? 1'b1 : 1'bz;
    assign s102 = high ? 1'b1 : 1'bz;
    assign s103 = high ? 1'b1 : 1'bz;
    assign s104 = high ? 1'b1 : 1'bz;
    assign s110 = high ? 1'b1 : 1'bz;
    assign s112 = high ? 1'b1 : 1'bz;
    assign s113 = high ? 1'b1 : 1'bz;
    assign s114 = high ? 1'b1 : 1'bz;
    assign s116 = high ? 1'b1 : 1'bz;
    assign s119 = high ? 1'b1 : 1'bz;
    assign s120 = high ? 1'b1 : 1'bz;
    assign s121 = high ? 1'b1 : 1'bz;
    assign s122 = high ? 1'b1 : 1'bz;
    assign s123 = high ? 1'b1 : 1'bz;
    assign s124 = high ? 1'b1 : 1'bz;
    assign s126 = high ? 1'b1 : 1'bz;
    assign s128 = high ? 1'b1 : 1'bz;
    assign s130 = high ? 1'b1 : 1'bz;
    assign s132 = high ? 1'b1 : 1'bz;
    assign s134 = high ? 1'b1 : 1'bz;
    assign s136 = high ? 1'b1 : 1'bz;
    assign s138 = high ? 1'b1 : 1'bz;
    assign s140 = high ? 1'b1 : 1'bz;
    assign s142 = high ? 1'b1 : 1'bz;
    assign s144 = high ? 1'b1 : 1'bz;
    assign s146 = high ? 1'b1 : 1'bz;
    assign s148 = high ? 1'b1 : 1'bz;
    assign s150 = high ? 1'b1 : 1'bz;
    assign s152 = high ? 1'b1 : 1'bz;
    assign s154 = high ? 1'b1 : 1'bz;
    assign s156 = high ? 1'b1 : 1'bz;
    assign s159 = high ? 1'b1 : 1'bz;
    assign s160 = high ? 1'b1 : 1'bz;
    assign s161 = high ? 1'b1 : 1'bz;
    assign s162 = high ? 1'b1 : 1'bz;
    assign s163 = high ? 1'b1 : 1'bz;
    assign s164 = high ? 1'b1 : 1'bz;
    assign s165 = high ? 1'b1 : 1'bz;
    assign s166 = high ? 1'b1 : 1'bz;
    assign s167 = high ? 1'b1 : 1'bz;
    assign s168 = high ? 1'b1 : 1'bz;
    assign s169 = high ? 1'b1 : 1'bz;
    assign s170 = high ? 1'b1 : 1'bz;
    assign s171 = high ? 1'b1 : 1'bz;
    assign s172 = high ? 1'b1 : 1'bz;
    assign s173 = high ? 1'b1 : 1'bz;
    assign s174 = high ? 1'b1 : 1'bz;
    assign s175 = high ? 1'b1 : 1'bz;
    assign s176 = high ? 1'b1 : 1'bz;
    assign s177 = high ? 1'b1 : 1'bz;
    assign s178 = high ? 1'b1 : 1'bz;
    assign s179 = high ? 1'b1 : 1'bz;
    assign s180 = high ? 1'b1 : 1'bz;
    assign s181 = high ? 1'b1 : 1'bz;
    assign s182 = high ? 1'b1 : 1'bz;
    assign s183 = high ? 1'b1 : 1'bz;
    assign s184 = high ? 1'b1 : 1'bz;
    assign s185 = high ? 1'b1 : 1'bz;
    assign s186 = high ? 1'b1 : 1'bz;
    assign s187 = high ? 1'b1 : 1'bz;
    assign s188 = high ? 1'b1 : 1'bz;
    assign s189 = high ? 1'b1 : 1'bz;
    assign s190 = high ? 1'b1 : 1'bz;
    assign s191 = high ? 1'b1 : 1'bz;
    assign s192 = high ? 1'b1 : 1'bz;
    assign s193 = high ? 1'b1 : 1'bz;
    assign s194 = high ? 1'b1 : 1'bz;
    assign s195 = high ? 1'b1 : 1'bz;
    assign s196 = high ? 1'b1 : 1'bz;
    assign s197 = high ? 1'b1 : 1'bz;
    assign s198 = high ? 1'b1 : 1'bz;
    assign s50 = high;
    assign s52 = high;
    assign s54 = high;
    assign s58 = high;
    assign s60 = high;
    assign s62 = high;
    assign s64 = high;
    assign s66 = high;
    assign led_mod = high;
endmodule
