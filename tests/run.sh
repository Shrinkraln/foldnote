#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p build/check
src=app/src/main/java/io/qyh/wxbook
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d build/check "$src/Ledger.java" "$src/WeChatFile.java" tests/Check.java
java -cp build/check io.qyh.wxbook.Check tests/{inline,shared}.xlsx
