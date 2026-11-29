#!/bin/sh
# Builds CustomFishing-NotRegion-1.0.0.jar (a CustomFishing requirement expansion). No host JDK: JDK 25 container.
set -e
cd "$(dirname "$0")"
CF_JAR=${CF_JAR:-$HOME/cf-ddr/cf-src/target/CustomFishing-2.3.28.jar}
LIBS=${LIBS:-$HOME/minecraft/data/libraries}
WG=${WG:-$HOME/minecraft/data/plugins/worldguard-bukkit-7.0.17.jar}
WE=${WE:-$HOME/minecraft/data/plugins/worldedit-bukkit-7.4.6.jar}
rm -rf build && mkdir -p build/classes
docker run --rm -u "$(id -u):$(id -g)" -v "$PWD":/src -v "$CF_JAR":/deps/cf.jar:ro -v "$LIBS":/deps/libs:ro -v "$WG":/deps/wg.jar:ro -v "$WE":/deps/we.jar:ro -w /src \
  eclipse-temurin:25-jdk sh -c '
    CP=/deps/cf.jar:/deps/wg.jar:/deps/we.jar:$(find /deps/libs -name "*.jar" | tr "\n" ":")
    javac --release 21 -Xlint:-options -encoding UTF-8 -cp "$CP" -d build/classes $(find src -name "*.java") &&
    jar cf build/CustomFishing-NotRegion-1.0.0.jar -C build/classes .'
ls -la build/*.jar
