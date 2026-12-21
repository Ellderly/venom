#!/bin/sh
# Java 21; no dependency download required.
set -eu
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -d "$classes" \
  src/main/java/dev/ellderly/venom/core/CombatProfile.java \
  src/main/java/dev/ellderly/venom/client/render/CombatBeat.java tools/combat-tests/CombatChecks.java
java -cp "$classes" CombatChecks
