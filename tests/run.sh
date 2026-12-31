#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p build/check
src=app/src/main/java/io/qyh/wxbook
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d build/check "$src/Vault.java" "$src/Agenda.java" "$src/Budget.java" "$src/Pace.java" "$src/QuietHours.java" "$src/PollStats.java" "$src/Terminal.java" "$src/ConsoleSession.java" "$src/Cli.java" "$src/Types.java" "$src/Ledger.java" "$src/WeChatFile.java" tests/Check.java tests/CliCheck.java tests/ConsoleCheck.java tests/BudgetCheck.java tests/AgendaCheck.java tests/VaultCheck.java
java -cp build/check io.qyh.wxbook.Check tests/{inline,shared}.xlsx
java -cp build/check io.qyh.wxbook.CliCheck
java -cp build/check io.qyh.wxbook.ConsoleCheck
java -cp build/check io.qyh.wxbook.BudgetCheck
java -cp build/check io.qyh.wxbook.AgendaCheck
java -cp build/check io.qyh.wxbook.VaultCheck
