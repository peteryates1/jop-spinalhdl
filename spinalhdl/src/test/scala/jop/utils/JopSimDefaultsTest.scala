// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Peter Yates
package jop.utils

import java.io.File
import java.nio.file.Files

import org.scalatest.funsuite.AnyFunSuite

class JopSimDefaultsTest extends AnyFunSuite {
  test("a built model's precompiled headers go, and one in the making keeps them") {
    val workspace = Files.createTempDirectory("simdefaults").toFile
    def file(path: String, second: Long): File = {
      val f = new File(workspace, path)
      f.getParentFile.mkdirs(); Files.write(f.toPath, Array[Byte](1)); f.setLastModified(second * 1000); f
    }
    val built = Seq("fast", "slow").map(s => file(s"Built/verilator/VBuilt__pch.h.$s.gch", 100))
    val library = file("Built/verilator/verilator_1.so", 101)
    val header = file("Built/verilator/VBuilt__pch.h", 100)
    // The first build of one, and another in the place of an earlier run's.
    val first = file("First/verilator/VFirst__pch.h.fast.gch", 100)
    val again = file("Again/verilator/VAgain__pch.h.fast.gch", 100)
    file("Again/verilator/verilator_1.so", 50)
    file("tmp/job_1/Built.v", 100)

    assert(JopSimDefaults.dropPrecompiledHeaders(workspace) == 2)
    assert(built.forall(!_.exists) && library.exists && header.exists)
    assert(first.exists && again.exists, "a header went that a compiler may be reading")
    assert(JopSimDefaults.dropPrecompiledHeaders(new File(workspace, "none")) == 0)
  }
}
