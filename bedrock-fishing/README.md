# Bedrock fishing (BedrockFishing 1.2.0 + the SlayerShoals Bedrock pack)

Makes the CustomFishing minigames and the custom fish/rod/bait items work for Bedrock players joining through
Geyser + Floodgate. Ours (our own take on the idea of the paid "CustomFishing X GeyserMC" add-on; no code from it).

Two problems on Bedrock:

1. **Items:** the Java pack's fish, rods and bait are vanilla items with custom model data. Bedrock needs its own resource
   pack plus a Geyser mapping. `items.py` reads the Java pack's item definitions (cod / fishing_rod / paper / shears,
   `range_dispatch` on custom model data) and writes the Bedrock textures + `item_texture.json` and Geyser's
   `custom_mappings/slayershoals.json` (format v2, "legacy" entries; every custom model data value needs its own Bedrock id,
   textures can be shared).
2. **Minigame bars:** CustomFishing draws its bars with Java font tricks (negative-space characters that move the cursor
   back). Bedrock text can't move backwards, so the bars came out as junk. `glyphs.py` cuts every bar into 4-pixel columns
   and pre-draws each column with each overlay piece (pointer, judgment marks, fish, snapped to the grid) into glyph pages
   (`U+E5xx` to `U+F2xx`, plus a fixed sprite page `U+E4xx` for our DDR and Dino games), and writes `table.json`. The
   **BedrockFishing** plugin (`plugin/`) hooks Floodgate players' network pipeline and rewrites title, subtitle and action
   bar: bars become rows of tiles, the icon font becomes glyphs, offset characters are dropped and keybinds are spelled out.
   Java players are never touched. DDR/Dino 1.1.0 (`../customfishing-minigames`) have their own Bedrock mode on the `E4` page.

Measured on an iPad (Bedrock 26.62): Bedrock adds exactly one sheet pixel of gap after each glyph, which the tile layout
accounts for, and pack manifest version parts must stay under 65536 (so the pack version is `[yy, mmdd, hhmm]`).
Bedrock shows a subtitle together with the *next* title, so subtitles are sent first; long titles move to the action bar
when the subtitle is a bar.

Plugin config: `max-frames-per-second` (20; Bedrock can't keep up with accurate-click's ~150 updates a second, so frames
are dropped, newest wins) and `treat-as-bedrock: [names]` (Java test accounts that get the Bedrock rendering).
CustomFishing's own `skip-game-requirements` must not contain `is-bedrock-player`, or Bedrock players skip the games
entirely; the Brimstone Bay release config (`../brimstone-bay`) has that fixed. Geyser needs
`gameplay.enable-custom-content: true` (the default).

## Build

    JAVA_PACK=$HOME/path/to/ResourcePackSlayer.zip LIBS=/path/to/server/libraries ./build.sh

Inputs:

- the Java server pack (`ResourcePackSlayer.zip`, the one in the Brimstone Bay release; not in git, ~9 MB);
- `src/minigame/*.yml`: CustomFishing's minigame configs as on production (the bar layouts are read from them; re-run
  after changing any minigame config or the Java pack);
- `src/unifont_all_no_pua-17.0.01.hex` (not in git, ~7 MB): GNU Unifont 17.0.01, from the Minecraft client's
  `assets/minecraft/font/unifont.zip` or unifoundry.com. It supplies the DDR/Dino sprites.

Output in `build/`: `SlayerShoals-Bedrock.mcpack` (goes in `plugins/Geyser-Spigot/packs/`), `custom_mappings/slayershoals.json`
(`plugins/Geyser-Spigot/custom_mappings/`), `table.json`, and `plugin/build/BedrockFishing-1.2.0.jar`. `py.sh` runs the Python
steps in a `python:3.12-slim` container with Pillow and PyYAML.

To rebuild only the plugin without the pack: `mkdir -p build && cp plugin/table.json build/ && LIBS=... plugin/build.sh`.
`plugin/table.json` is the table that shipped in the 1.2.0 jar.

## Status (2026-11-29)

On production since the Brimstone Bay release (BedrockFishing 1.2.0, seen 2026-11-23). Bars were verified with recorded real
CustomFishing games and a Bedrock bot client, and on an iPad: bars render and textures load.
