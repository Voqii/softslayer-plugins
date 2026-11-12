package me.refracdevelopment.simplestaffchat.utilities;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Makes InteractiveChat's [item]/[inv]/[ender] work in a channel that cancels the chat event before IC sees it.
 * IC looks for a tag it adds to the message at chat priority HIGH, so a line we send ourselves needs the same two
 * steps: {@link #check} runs IC's own checks (cooldowns, placeholder limit, empty hand), {@link #mark} adds the tag.
 * The tag belongs only in what players receive, not Discord or the console, because only IC's packet handler
 * removes it. Reflection keeps IC optional and off the build path; if its internals change we fall back to plain text.
 */
@SuppressWarnings("deprecation")
public final class InteractiveChatBridge {

    private static Plugin resolvedFor;
    private static Method checkChatMessage;
    private static Method markSender;
    private static Method sanitizeSenderTags;
    private static boolean broken;

    private InteractiveChatBridge() {
    }

    /**
     * Call once per message, before it goes anywhere: strips forged sender tags and runs IC's checks.
     *
     * @return the text to send everywhere, or null if IC refused it and already told the player why.
     */
    public static String check(Player player, String message) {
        if (!ready()) {
            return message;
        }
        try {
            String clean = (String) sanitizeSenderTags.invoke(null, message);
            // Only carries the message and player into IC; it is never fired.
            AsyncPlayerChatEvent carrier = new AsyncPlayerChatEvent(true, player, clean, Collections.emptySet());
            checkChatMessage.invoke(null, carrier);
            return carrier.isCancelled() ? null : clean;
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return message;
        }
    }

    /** @return text from {@link #check} with IC's sender tag, or unchanged if it has no placeholder. */
    public static String mark(Player player, String message) {
        if (!ready()) {
            return message;
        }
        try {
            return (String) markSender.invoke(null, message, player.getUniqueId());
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return message;
        }
    }

    private static synchronized boolean ready() {
        Plugin plugin = Bukkit.getPluginManager().getPlugin("InteractiveChat");
        if (plugin == null || !plugin.isEnabled() || broken) {
            return false;
        }
        if (plugin != resolvedFor) {
            try {
                ClassLoader loader = plugin.getClass().getClassLoader();
                checkChatMessage = loader.loadClass("com.loohp.interactivechat.listeners.ChatEvents")
                        .getMethod("checkChatMessage", AsyncPlayerChatEvent.class);
                markSender = loader.loadClass("com.loohp.interactivechat.api.InteractiveChatAPI")
                        .getMethod("markSender", String.class, UUID.class);
                sanitizeSenderTags = loader.loadClass("com.loohp.interactivechat.registry.Registry")
                        .getMethod("sanitizeSenderTags", String.class);
                resolvedFor = plugin;
            } catch (ReflectiveOperationException e) {
                fail(e);
                return false;
            }
        }
        return true;
    }

    private static synchronized void fail(Exception e) {
        broken = true;
        Throwable cause = e instanceof InvocationTargetException ? e.getCause() : e;
        Bukkit.getLogger().log(Level.WARNING,
                "InteractiveChat placeholders are off in this chat channel until restart", cause);
    }
}
