#!/bin/bash
# usage: MC_LIBS=<Paper/Purpur 26.3 server>/libraries ./build.sh <out.jar>   (Java 21 bytecode, needs docker)
set -e; cd "$(dirname "$0")"; OUT=$(realpath -m "${1:?usage: MC_LIBS=... ./build.sh out.jar}")
LIB=$(realpath "${MC_LIBS:?set MC_LIBS to the libraries folder of a Paper/Purpur 26.3 server}")
rm -rf build && mkdir -p build/classes
docker run --rm -u "$(id -u):$(id -g)" --memory 1g --memory-swap 1g -v "$PWD/src":/src:ro -v "$PWD/build":/b -v "$LIB":/mclib:ro eclipse-temurin:25-jdk sh -c 'set -e
 CP=$(find /mclib -name "*.jar" | tr "\n" ":"); javac -nowarn -Xlint:-deprecation --release 21 -cp "$CP" -d /b/classes $(find /src -name "*.java"); cp /src/plugin.yml /b/classes/; cd /b/classes; jar --create --file /b/out.jar .'
mkdir -p "$(dirname "$OUT")"; cp build/out.jar "$OUT"; echo "built $OUT"
