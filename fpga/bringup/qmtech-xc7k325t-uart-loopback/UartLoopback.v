// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

// Both serial channels of the Pico on J11 of the QMTECH XC7K325T development
// board, wired straight back: what the host sends on a port must return on the
// same port, at any rate. `loop_check.py` sends on both at once.
//
//   j11_1 -> j11_2    Pico UART1, GP4 -> GP5
//   j11_3 -> j11_4    Pico UART0, GP12 -> GP13
//
// Odd pins are what the Pico drives. Which pin is which was found by
// ../qmtech-xc7k325t-uart-probe, which cannot drive against another chip; run
// that first if the wiring is in doubt, for this one drives 2 and 4 always.
module UartLoopback (
    input  wire       j11_1,
    output wire       j11_2,
    input  wire       j11_3,
    output wire       j11_4,
    output wire [2:0] led
);
    assign j11_2 = j11_1;
    assign j11_4 = j11_3;
    assign led   = 3'b010;        // LED2 and LED4 lit (a 0 lights), LED3 dark
endmodule
