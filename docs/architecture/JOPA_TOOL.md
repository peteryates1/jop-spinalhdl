# Jopa - JOP Microcode Assembler

## Overview

Jopa is the microcode assembler for the Java Optimized Processor (JOP). It translates microcode assembly into various formats needed for FPGA synthesis and simulation.

## Location

**Source**: `java/tools/src/com/jopdesign/tools/Jopa.java`

**Build System**: `asm/Makefile`

## What Jopa Does

```
+------------------+
| asm/src/jvm.asm  |  Microcode assembly source
|                  |  (human-written with C preprocessor macros)
+--------+---------+
         |
         v
+------------------+
|  gcc -E -C -P    |  C preprocessor
|                  |  - Expands #define macros
|                  |  - Processes #ifdef directives
|                  |  - Removes C comments
+--------+---------+
         |
         v
+------------------+
| build/microcode/ |  Preprocessed assembly
|   jvm.asm        |  (expanded, ready for assembly)
+--------+---------+
         |
         v
+------------------+
|  Jopa Tool       |  Microcode assembler (Java)
|                  |  - Parses assembly
|                  |  - Assigns addresses
|                  |  - Creates jump table
|                  |  - Generates multiple formats
+--------+---------+
         |
         v
+------------------+
| JumpTableData    |  Jump table (Scala)
|   .scala         |
| mem_rom.dat      |  ROM data
| mem_ram.dat      |  RAM data
| rom.mif, ram.mif |  The same, for Altera
| jvm.map          |  Addresses, for the debugger
+------------------+
```

## Input Files

### Primary Input: jvm.asm

**Location**: `asm/src/jvm.asm`

**Format**: Microcode assembly language with C preprocessor macros

**Variants**: Preprocessor defines select boot mode:
- Serial boot: the program comes over the UART (what the boards use)
- Flash boot: it comes from the configuration flash
- Simulation: it is in memory already

### Build Targets

```bash
cd asm && make serial   # Serial-boot microcode (FPGA)
cd asm && make simulation   # For simulations
cd asm && make all          # Every variant
```

## Output Files

All outputs generated to: `build/microcode/<variant>/` — one directory per
variant (`simulation`, `serial`, `flash`). It was `asm/generated/` until the
build-tree port; `asm/Makefile` sets `OUT ?= ../build/microcode`.

### 1. JumpTableData.scala - Jump Table (Scala)

**Purpose**: Maps Java bytecode to microcode ROM addresses

**Format**: Scala object with `Seq[BigInt]` initialization data

**Usage**: Loaded by SpinalHDL at elaboration time via `JumpTableInitData`

### 2. mem_rom.dat - Microcode ROM Data

**Purpose**: Microcode ROM initialization

**Format**: One decimal value per line

**Usage**: Loaded by SpinalHDL at elaboration time

### 3. mem_ram.dat - Stack RAM Data

**Purpose**: Stack buffer initialization (variables + constants)

**Format**: One decimal value per line

**Layout**:
- Lines 0-31: Variables
- Lines 32-63: Constants
- Lines 64+: Stack (SP starts at 64)

### 4. rom.mif / ram.mif - Altera MIF Format

**Purpose**: Altera Memory Initialization File. The designs for Altera FPGAs whose memories
are LPM blocks read these; the others hold the `.dat` data in their Verilog

### 5. jvm.map - Addresses

**Purpose**: Each microcode address with its label and source line. `jop microcode` shows the
source by it.

## Running Jopa

### Standard Build

```bash
# Build serial-boot microcode (used by FPGA targets)
cd asm && make serial

# Build the microcode simulations use
cd asm && make simulation

# Full Java build (tools + runtime + apps, includes Jopa)
cd java && make all
```

The FPGA flows make the microcode themselves when it is not there or out of date.

### Jopa Source

```bash
# Jopa assembler source
java/tools/src/com/jopdesign/tools/Jopa.java

# Jopa build
cd java/tools && make jopa      # build/java/tools/jopa.jar
```

## Microcode Instruction Format

A ROM word has 12 bits: the instruction's 10, and two more above them, which end a
bytecode's microcode (`nxt`) and fetch its operand (`opd`). The instructions and their
encodings are in [microcode.md](microcode.md); the assembler's table is
`Instruction.java`.

## See Also

- [microcode.md](microcode.md) - Microcode architecture details
- [STACK_ARCHITECTURE.md](STACK_ARCHITECTURE.md) - Stack buffer architecture
