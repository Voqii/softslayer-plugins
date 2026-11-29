#!/usr/bin/env bash
# Build TabTidy in a JDK 25 container against the lp-audit server's library cache. Output: dist/TabTidy-1.2.1.jar
set -euo pipefail
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LIBS="${LIBS:?set LIBS to a Paper/Purpur 26.3 server libraries/ folder}"
rm -rf "$HERE/build" && mkdir -p "$HERE/build/classes" "$HERE/dist"
docker run --rm --memory 1g -v "$HERE":/src -v "$LIBS":/libs:ro -u 1000:1000 -w /src eclipse-temurin:25-jdk bash -c '
  CP=$(find /libs -name "*.jar" | tr "\n" ":")
  javac --release 21 -cp "$CP" -d build/classes $(find src/main/java -name "*.java")
  cp src/main/resources/plugin.yml src/main/resources/rules.yml build/classes/
  cd build/classes && jar cf /src/dist/TabTidy-1.2.1.jar .'
ls -l "$HERE/dist"
