#!/bin/sh
# Java 21, no Gradle/dependency downloads needed.
set -eu
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -d "$classes" src/main/java/dev/ellderly/venom/core/SwingPhysics.java tools/physics/SwingPhysicsCheck.java
java -cp "$classes" SwingPhysicsCheck
