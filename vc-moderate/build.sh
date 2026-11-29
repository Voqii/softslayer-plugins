#!/bin/sh
# Compiles against a Paper/Purpur 26.3 libraries/ folder + the Simple Voice Chat jar in a JDK 25 container; output: build/VCModerate-<version>.jar
set -e
cd "$(dirname "$0")"
V=$(sed -n "s/^version: '\(.*\)'/\1/p" resources/plugin.yml)
rm -rf build && mkdir -p build/classes
docker run --rm -u 1000:1000 -v "$PWD":/w -v "${LIBS:-$HOME/minecraft/data/libraries}":/libs:ro -v "${SVC:-$HOME/ss-update/new/voicechat-bukkit-2.6.25.jar}":/svc/voicechat.jar:ro -w /w eclipse-temurin:25-jdk sh -c \
  'javac --release 21 -d build/classes -cp "$(find /libs /svc -name "*.jar" | tr "\n" ":")" $(find src -name "*.java") && cp resources/plugin.yml build/classes/ && cd build/classes && jar cf ../VCModerate-'"$V"'.jar .'
ls -l build/*.jar
