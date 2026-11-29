#!/bin/sh
# Full build: Bedrock pack (items + minigame glyphs) + Geyser mappings + BedrockFishing plugin jar.
# Inputs: the Java release pack and CustomFishing's minigame configs (src/minigame, copy of prod's contents/minigame).
set -e
cd "$(dirname "$0")"
JAVA_PACK=${JAVA_PACK:-$HOME/fish-pack/release/ResourcePackSlayer.zip}
rm -rf build
./py.sh items.py "$JAVA_PACK" build
./py.sh glyphs.py "$JAVA_PACK" src/minigame build
./py.sh pack.py build
plugin/build.sh
