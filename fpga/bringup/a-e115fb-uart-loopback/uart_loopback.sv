// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

`timescale 1ns/1ps

module uart_loopback(
	input wire rx,
	output wire tx
);

assign tx = rx;

endmodule
