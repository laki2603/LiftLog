#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
if command -v javac >/dev/null; then COMPILER=(javac --release 17); else COMPILER=(java -m jdk.compiler/com.sun.tools.javac.Main -source 17 -target 17); fi
mapfile -t SRC < <(find core-domain/src/main/java -name '*.java' | sort)
"${COMPILER[@]}" -d "$OUT" "${SRC[@]}" scripts/CoreSmoke.java
java -cp "$OUT" CoreSmoke
