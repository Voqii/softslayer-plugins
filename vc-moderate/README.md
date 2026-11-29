# VCModerate 1.0.0

Lets staff list every Simple Voice Chat group and join any of them, password-locked ones included. Simple Voice Chat 2.6.25
has no password-bypass permission (`voicechat.admin` only gates `/voicechat test`), so locked calls couldn't be moderated.
Ours, no upstream. Treat it like social spy: vanish already hides moderators in SVC.

- `/vcmod list` | `/vcmod join <group>` | `/vcmod leave` (permission `voicechat.moderate`, default op).
- Joins go through SVC's API (`VoicechatConnection.setGroup`, which joins with the group's own password). Every join is
  logged to console with the group's member list.
- No config.

## Build

    LIBS=/path/to/server/libraries SVC=/path/to/voicechat-bukkit-2.6.25.jar ./build.sh

Compiles in an `eclipse-temurin:25-jdk` container against a Paper/Purpur 26.3 `libraries/` folder and the Simple Voice Chat
Bukkit jar. Output: `build/VCModerate-1.0.0.jar`.

Test: `test/server.sh start && node test/e2e.test.js && test/server.sh stop`. It runs a throwaway offline Purpur 26.3 with SVC
and drives three headless SVC clients from the voicechat-discord e2e kit (`../voicechat-discord/ss-build/e2e/svc-client.js`,
with its `node_modules`); the paths at the top of `server.sh` and `e2e.test.js` point at a local checkout, adjust them.

## Status (2026-11-29)

End-to-end test 9/9 on 26.3 (no-permission refusal, list with members, joining a locked group without its password, hearing the group, outsiders hearing nothing, leave, console log). Not on production. How it
interacts with vanish wasn't tested.
