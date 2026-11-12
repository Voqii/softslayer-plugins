package dev.voqii.hotbarreload.mixin;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.HotbarManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.inventory.Hotbar;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla reads hotbar.nbt once (lazily, on first get) and never again. Before each get we check the
 * file's modification time (at most twice a second); if something else rewrote it since we last read or
 * saved it, clear the cached hotbars and let vanilla's lazy load read the file again.
 */
@Mixin(HotbarManager.class)
public abstract class HotbarManagerMixin {
    @Shadow @Final private Path optionsFile;
    @Shadow @Final private Hotbar[] hotbars;
    @Shadow private boolean loaded;

    @Unique private long hotbarReload$seen = Long.MIN_VALUE;
    @Unique private long hotbarReload$lastCheck;

    @Unique
    private long hotbarReload$mtime() {
        try {
            return Files.exists(optionsFile) ? Files.getLastModifiedTime(optionsFile).toMillis() : -1L;
        } catch (Exception e) {
            return -1L;
        }
    }

    @Inject(method = "get", at = @At("HEAD"))
    private void hotbarReload$checkFile(int index, CallbackInfoReturnable<Hotbar> cir) {
        long now = System.currentTimeMillis();
        if (now - hotbarReload$lastCheck < 500L) return;
        hotbarReload$lastCheck = now;
        long m = hotbarReload$mtime();
        if (!loaded) { hotbarReload$seen = m; return; }        // vanilla is about to read it anyway
        if (m == hotbarReload$seen) return;
        hotbarReload$seen = m;
        for (int i = 0; i < hotbars.length; i++) hotbars[i] = new Hotbar();
        loaded = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal("Saved hotbars reloaded"));
    }

    @Inject(method = "save", at = @At("TAIL"))
    private void hotbarReload$afterSave(CallbackInfo ci) {
        hotbarReload$seen = hotbarReload$mtime();               // our own write isn't an outside change
    }
}
