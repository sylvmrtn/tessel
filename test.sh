#!/bin/bash
# Checks the calculator on the JDK.
set -euo pipefail
cd "$(dirname "$0")"
if [ -z "${JAVA_HOME:-}" ] && [ -d /opt/homebrew/opt/openjdk@17 ]; then export JAVA_HOME=/opt/homebrew/opt/openjdk@17; fi
rm -rf build/test && mkdir -p build/test
"$JAVA_HOME/bin/javac" -d build/test src/app/tessel/Calc.java test/CalcTest.java
"$JAVA_HOME/bin/java" -ea -cp build/test app.tessel.CalcTest
