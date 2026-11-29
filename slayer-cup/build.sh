#!/bin/bash
# Builds target/SlayerCup-<version>.jar in a JDK 25 Maven container (no host JDK on the build machine). Unit tests run as part
# of the build; any failure fails it. `./build.sh probe` also builds the test-only CupProbe plugin.
set -e
cd "$(dirname "$0")"
M2="${M2:-$HOME/.m2-slayercup}"
run() { docker run --rm -u 1000:1000 -e MAVEN_CONFIG=/m2 -v "$PWD":/src -v "$M2":/m2 -w "/src/$1" \
  maven:3.9-eclipse-temurin-25 mvn -B -Dmaven.repo.local=/m2 ${MVN_FLAGS:--q} package; }
run .
if [ "$1" = "probe" ]; then run test-harness/cupprobe; ls -la test-harness/cupprobe/target/*.jar; fi
ls -la target/*.jar
