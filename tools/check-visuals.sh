#!/bin/sh
# Compile and exercise the production renderer math (no Gradle, assets downloads, game or GPU).
set -eu
cd "$(dirname "$0")/.."
dir=$(mktemp -d)
trap 'rm -rf "$dir"' EXIT
base=src/main/java/dev/ellderly/venom/client/render
java -m jdk.compiler/com.sun.tools.javac.Main -source 21 -target 21 -d "$dir" "$base/TendrilMesh.java" "$base/TraversalBeat.java" tools/visual-tests/TraversalVisualChecks.java
java -cp "$dir" dev.ellderly.venom.client.render.TraversalVisualChecks
