@rem SPDX-License-Identifier: GPL-3.0-or-later
@rem Copyright (C) 2026 Peter Yates
@echo off
set "JOP_JAVA=java"
if defined JAVA_HOME set "JOP_JAVA=%JAVA_HOME%\bin\java"
set "JOP_HOME=%~dp0."
"%JOP_JAVA%" "-Djop.home=%JOP_HOME%" -cp "%JOP_HOME%\tools\jop.jar" com.jopdesign.platform.Jop %*
