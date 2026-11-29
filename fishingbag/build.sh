#!/bin/sh
# Builds FishingBag in a JDK 25 container against CustomFishing 2.3.28 and the 26.3 server libraries.
set -e
cd "$(dirname "$0")"
V=$(grep "^version" resources/plugin.yml | tr -d "' " | cut -d: -f2)
CF_JAR=${CF_JAR:-$HOME/cf-ddr/cf-src/target/CustomFishing-2.3.28.jar}
LIBS=${LIBS:-$HOME/minecraft/data/libraries}
rm -rf build && mkdir -p build/classes
docker run --rm --memory 2g -u "$(id -u):$(id -g)" -v "$PWD":/src -v "$CF_JAR":/deps/cf.jar:ro -v "$LIBS":/deps/libs:ro -w /src eclipse-temurin:25-jdk sh -c "
  CP=/deps/cf.jar:\$(find /deps/libs -name '*.jar' | tr '\n' ':')
  javac --release 21 -Xlint:-options -encoding UTF-8 -cp \"\$CP\" -d build/classes \$(find src -name '*.java') &&
  cp resources/* build/classes/ && jar cf build/FishingBag-$V.jar -C build/classes ."
ls -la build/FishingBag-$V.jar
