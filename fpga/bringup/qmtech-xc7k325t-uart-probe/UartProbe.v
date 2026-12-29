// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates

// Which J11 pins is the serial cable on, and which way round? For the QMTECH
// XC7K325T development board, whose console is a Pico wired to PMOD header J11.
// 115200 baud, 8N1. Pins are named '1'..'4', '7'..'9' and 'A' for 10.
//
// Every J11 signal pin starts as an input with a pull-down, so a pin another
// chip drives idles high and an unconnected one reads low. Then:
//
//  - 'U' heard on pin 1, 3, 4 or 7-10: pin 2 sends the name of the pin that
//    heard it, and then that pin's neighbour (3-4, 7-8, 9-10) sends its own.
//  - 'V' heard on pin 1: pin 2 sends the level of all eight pins, pin 1's
//    first, and then every other pin that read low sends its own name.
//
// A pin is driven only if it read low, so never against a chip that drives,
// and only while it sends; pin 2 stays an output once it has been used. That
// 1 hears and 2 answers was established first, by a version in which every
// pin only ever answered its neighbour (2026-12-29).
module UartProbe (
    input  wire       clk_in,     // 50 MHz
    inout  wire [7:0] j11,        // J11.1 .2 .3 .4 .7 .8 .9 .10
    output wire [2:0] led
);
    localparam integer DIV = 434; // 50 MHz / 115200

    wire clk;
    BUFG bufg (.I(clk_in), .O(clk));

    reg [25:0] beat = 0;
    always @(posedge clk) beat <= beat + 1'b1;

    function [7:0] name(input integer k);
        name = k < 4 ? "1" + k : k < 7 ? "7" + (k - 4) : "A";
    endfunction

    reg [7:0] s0 = 0, level = 0;
    always @(posedge clk) begin s0 <= j11; level <= s0; end

    // ---- receivers
    wire [7:0] heardU, heardV;
    genvar i;
    generate
        for (i = 0; i < 8; i = i + 1) begin : rx
            reg [8:0] cnt = 0;
            reg [3:0] n = 0;
            reg [7:0] sh = 0;
            reg       got = 0;
            always @(posedge clk) begin
                got <= 0;
                if (n == 0) begin
                    if (!level[i]) begin n <= 1; cnt <= DIV / 2; end
                end else if (cnt != 0) cnt <= cnt - 1'b1;
                else begin
                    cnt <= DIV - 1;
                    if (n == 1) n <= level[i] ? 4'd0 : 4'd2;          // start bit
                    else if (n <= 9) begin sh <= {level[i], sh[7:1]}; n <= n + 1'b1; end
                    else begin got <= level[i]; n <= 0; end           // stop bit
                end
            end
            assign heardU[i] = got && sh == "U";
            assign heardV[i] = got && sh == "V";
        end
    endgenerate

    // ---- one report at a time: `text` on pin 2, then `names` on the others
    reg [7:0]  seen = 0;          // pin levels when the report started
    reg [7:0]  names = 0;         // which pins send their name after the text
    reg [71:0] text = 0;          // up to nine characters, first in the top byte
    reg [3:0]  chars = 0;
    reg [3:0]  bits = 0;
    reg [8:0]  div = 0;
    reg [9:0]  tx = 10'h3ff;
    reg        phase = 0;         // 0 text, 1 names
    reg        own2 = 0;          // pin 2 has been used, so it now idles high
    integer k;
    always @(posedge clk) begin
        if (div != 0) div <= div - 1'b1;
        else begin
            div <= DIV - 1;
            tx <= {1'b1, tx[9:1]};
            if (bits != 0) bits <= bits - 1'b1;
            else if (chars != 0) begin
                tx <= {1'b1, text[71:64], 1'b0};
                text <= text << 8; chars <= chars - 1'b1; bits <= 10; phase <= 0; own2 <= 1;
            end else if (names != 0 && !phase) begin bits <= 10; phase <= 1; end
            else begin names <= 0; phase <= 0; end
        end
        if (chars == 0 && bits == 0 && names == 0) begin
            seen <= level;
            if (heardV[0]) begin
                for (k = 0; k < 8; k = k + 1) text[71 - 8*k -: 8] <= level[k] ? "1" : "0";
                chars <= 8; names <= ~level & 8'hfc;
            end else for (k = 0; k < 8; k = k + 1) if (heardU[k] && k != 1) begin
                text[71:64] <= name(k); chars <= 1;
                names <= k < 2 ? 8'h00 : (~level & (8'h01 << (k ^ 1)));
            end
        end
    end

    generate
        for (i = 0; i < 8; i = i + 1) begin : out
            wire [9:0] frame = {1'b1, name(i), 1'b0};
            wire       mine  = phase && names[i] && bits != 0;
            wire       say   = i == 1 && own2;
            assign j11[i] = say ? tx[0] : mine ? frame[10 - bits] : 1'bz;
        end
    endgenerate

    reg any = 0;
    always @(posedge clk) if (|heardU || |heardV) any <= 1;
    assign led = {any, 1'b0, beat[25]};
endmodule
