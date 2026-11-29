package com.voqii.slayercup.ui;

import com.voqii.slayercup.SlayerCup;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Small toolkit over Paper's dialog API (copied from LoreSmith, minus the backdrop).
 * <p>
 * Every button waits for the server: after its action runs, the dialog is closed unless the action showed another
 * one, so the player never sits on a dead "Waiting for server response" screen.
 */
final class Kit {
    static final int BODY_WIDTH = 300;

    private static final ClickCallback.Options CLICK_OPTIONS = ClickCallback.Options.builder()
            .uses(1).lifetime(Duration.ofMinutes(30)).build();

    /** Players who were shown a new dialog while a click was being handled. */
    private static final Set<UUID> SHOWN = new HashSet<>();

    private Kit() {
    }

    interface Action {
        void run(Player player);
    }

    static DialogBody body(Component text) {
        return DialogBody.plainMessage(text.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE), BODY_WIDTH);
    }

    static ActionButton button(String label, int width, Action action) {
        return ActionButton.builder(Component.text(label)).width(width)
                .action(DialogAction.customClick((response, audience) -> {
                    if (audience instanceof Player player) {
                        sync(() -> handle(player, action));
                    }
                }, CLICK_OPTIONS)).build();
    }

    private static void handle(Player player, Action action) {
        if (!player.isOnline()) {
            return;
        }
        SHOWN.remove(player.getUniqueId());
        try {
            action.run(player);
        } catch (RuntimeException ex) {
            SlayerCup.get().getLogger().warning("Menu action failed for " + player.getName() + ": " + ex);
            close(player);
            throw ex;
        }
        if (!SHOWN.remove(player.getUniqueId())) {
            close(player);
        }
    }

    /** Buttons in a grid with an exit button (also what Esc runs) at the bottom. */
    static Dialog menu(Component title, List<DialogBody> body, List<ActionButton> buttons, int columns, ActionButton exit) {
        DialogBase base = DialogBase.builder(title)
                .canCloseWithEscape(true)
                .pause(false)
                .afterAction(DialogBase.DialogAfterAction.WAIT_FOR_RESPONSE)
                .body(body)
                .build();
        DialogType type = buttons.isEmpty()
                ? DialogType.notice(exit)
                : DialogType.multiAction(buttons).columns(columns).exitAction(exit).build();
        return Dialog.create(f -> f.empty().base(base).type(type));
    }

    static void show(Player player, Dialog dialog) {
        SHOWN.add(player.getUniqueId());
        player.showDialog(dialog);
    }

    /**
     * Closes the menu. After a button click the client shows "Waiting for server response", which closeDialog()
     * alone doesn't clear; a container-close packet closes whatever screen is open. Skipped when a real container
     * is open.
     */
    static void close(Player player) {
        player.closeDialog();
        if (player.getOpenInventory().getType() == InventoryType.CRAFTING) {
            player.closeInventory();
        }
    }

    static void forget(UUID uuid) {
        SHOWN.remove(uuid);
    }

    private static void sync(Runnable r) {
        if (Bukkit.isPrimaryThread()) {
            r.run();
        } else {
            Bukkit.getScheduler().runTask(SlayerCup.get(), r);
        }
    }
}
