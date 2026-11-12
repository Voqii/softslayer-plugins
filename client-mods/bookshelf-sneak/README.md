# Bookshelf Sneak 1.0.0 (Fabric client mod, MC 26.3)

BetterBookshelfs opens its storage menu when you right-click a bookshelf without sneaking, and has no permission check at
all. Sneak-clicking skips it. This mod holds sneak for you while your crosshair is on a bookshelf, so ordinary clicks
place or break normally. One mixin on `KeyboardInput.tick`. Ours; not tested in game by the author.

Build (needs the Gradle wrapper jar, which is committed): `docker run --rm -v "$PWD":/src -v ~/.cache/gradle:/gradle -e GRADLE_USER_HOME=/gradle -w /src maven:3-eclipse-temurin-25 ./gradlew build`.
The jar is in `build/libs/`.
