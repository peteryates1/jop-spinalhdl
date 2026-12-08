// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
//
// The object handle's layout for the microcode -- a COPY of
// jop.memory.HandleLayout, which is the definition (status item 119).
// HandleLayoutTest fails if this file differs from HandleLayout.asmInclude.
// Word 0, the data pointer, is read as the handle itself and has no name.
#define HANDLE_MTAB_ALEN 1
#define HANDLE_SPACE 2
#define HANDLE_TYPE 3
#define HANDLE_NEXT 4
#define HANDLE_GREY 5
#define HANDLE_ELEM 6
#define HANDLE_MEM 7
#define HANDLE_SIZE 8
