# Hotbar Reload 1.0.0 (Fabric client mod, MC 26.3)

Saved hotbars (`hotbar.nbt`) are only read when the game starts. This mod re-reads the file when it changes on disk (checked
at most twice a second) and shows "Saved hotbars reloaded" in the action bar, so a script can push a hotbar of spawn eggs or
blueprint items without restarting the client. The mod's own saves don't trigger a reload. One mixin on
`net.minecraft.client.HotbarManager`. Ours; not tested in game by the author.

Build: same command as [`../bookshelf-sneak`](../bookshelf-sneak). The jar is in `build/libs/`.
