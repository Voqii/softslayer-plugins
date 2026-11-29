# CustomFishing-DDR

A Dance-Dance-Revolution style minigame (`game-type: ddr`) for XiaoMoMi's CustomFishing,
built as a minigame expansion — no CustomFishing fork.

Controls (default `controls: wasd`): W ↑ · A ← · S ↓ · D →, walking frozen during the game. `controls: mouse` = left click ← · sneak ↓ · F ↑ · right click →; `both` = either.

- `./build.sh` → `build/CustomFishing-DDR-1.1.0.jar` and `build/CustomFishing-Dino-1.1.0.jar` (JDK 25 container; compiles against
  a CustomFishing 2.3.28 jar, `CF_JAR=`, and a 26.3 server's libraries, `LIBS=`).
- Install: jar → `plugins/CustomFishing/expansions/minigame/`, `config/ddr.yml` →
  `plugins/CustomFishing/contents/minigame/`, append `config/game-conditions-ddr.yml` to
  `game-conditions.yml`, then `/cfishing reload` (or restart).
- Visuals use vanilla font glyphs only (12px cells so the track doesn't jitter); override
  `cells.*` in config to switch to resource-pack glyphs later.

Requires CustomFishing 2.3.28+ on MC 26.3 (2.3.26 lacks the 26.3 NMS adapter).

## CustomFishing-Dino (`game-type: dino`)

Chrome offline-T-Rex style runner, built from `src-dino/` into its own jar (CustomFishing loads one
GameExpansion per jar). A TextDisplay board floats over the water in front of the player (only they
see it): 🌵 jump, 🐦 jump or duck, 🦅 don't jump. W/space/right-click jump, S/sneak duck (fast-fall in
the air). Install like DDR with `config/dino.yml` + `config/game-conditions-dino.yml`
(`game-conditions-dino-test.yml` is an ops-only test boost for mc-dev — don't ship it).

## Bedrock mode (DDR 1.1.0 / Dino 1.1.0)

For Bedrock players (asks BedrockFishing first, see [`../bedrock-fishing`](../bedrock-fishing), then Floodgate, then the
Floodgate UUID shape)
both games draw with fixed-width glyphs from the SoftSlayer Bedrock pack (`U+E4xx` sprite page: DDR slots 0-17, Dino 32-65)
instead of vanilla font spacing tricks, which Bedrock can't do. Geyser shows the Dino board's TextDisplay as an armor-stand
name tag (several lines work; no scale, background or transform).
The glyphs only exist in the SlayerShoals Bedrock pack that BedrockFishing's build makes, so ship that pack with them.

The Brimstone Bay release ([`../brimstone-bay`](../brimstone-bay)) uses DDR for Brimstone saltwater and Dino for lava; its
`ddr.yml`/`dino.yml` and game conditions replace the ones in `config/` for production.
