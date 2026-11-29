#!/bin/sh
# Builds BedrockFishing in a JDK 25 container against the 26.3 server libraries. Needs ../build/table.json (glyphs.py).
set -e
cd "$(dirname "$0")"
V=$(grep "^version" resources/plugin.yml | tr -d "' " | cut -d: -f2)
LIBS=${LIBS:?set LIBS to a Paper/Purpur 26.3 server libraries/ folder}
rm -rf build && mkdir -p build/classes
cp ../build/table.json build/classes/
docker run --rm --memory 2g -u "$(id -u):$(id -g)" -v "$PWD":/src -v "$LIBS":/deps/libs:ro -w /src eclipse-temurin:25-jdk sh -c "
  CP=\$(find /deps/libs -name '*.jar' | tr '\n' ':')
  javac --release 21 -Xlint:-options -encoding UTF-8 -cp \"\$CP\" -d build/classes \$(find src -name '*.java') &&
  cp resources/* build/classes/ && jar cf build/BedrockFishing-$V.jar -C build/classes ."
ls -la build/BedrockFishing-$V.jar
