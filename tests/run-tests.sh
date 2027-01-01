#!/usr/bin/env bash
# Lance les tests JVM (aucune dependance Android). Necessite un JDK 17+ (javac).
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=$(mktemp -d)
JAVAC="javac"
command -v javac >/dev/null || JAVAC="java -m jdk.compiler/com.sun.tools.javac.Main"
SRC=app/src/main/java/mg/afreebot
$JAVAC -encoding UTF-8 -d "$OUT" "$SRC/TextRules.java" "$SRC/LikeLearner.java" "$SRC/LicenseCodec.java" "$SRC/LicenseLogic.java" "$SRC/NetTime.java" "$SRC/Health.java" "$SRC/RulesJson.java" "$SRC/ReportBuilder.java" "$SRC/UpdateLogic.java" \
      tests/mg/afreebot/RulesTest.java tests/mg/afreebot/LicenseCodecTest.java tests/mg/afreebot/LearnerSimTest.java tests/mg/afreebot/LicenseLogicTest.java tests/mg/afreebot/ReliabilityTest.java tests/mg/afreebot/UpdateLogicTest.java
java -cp "$OUT" mg.afreebot.RulesTest
java -cp "$OUT" mg.afreebot.LicenseCodecTest
java -cp "$OUT" mg.afreebot.LearnerSimTest
java -cp "$OUT" mg.afreebot.LicenseLogicTest
java -cp "$OUT" mg.afreebot.ReliabilityTest
java -cp "$OUT" mg.afreebot.UpdateLogicTest
