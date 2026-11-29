package dev.voqii.bedrockfishing;

import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

/**
 * Netty handler on Bedrock players' connections that rewrites title / subtitle / actionbar packets (also inside
 * bundles). Reflection only, against the Mojang-mapped Paper runtime, so no server jar is needed to build.
 */
final class PacketHook {
    private static final String NAME = "bedrockfishing";
    private static final String[] TEXT_PACKETS = {"ClientboundSetSubtitleTextPacket", "ClientboundSetTitleTextPacket",
            "ClientboundSetActionBarTextPacket"};

    private final BedrockFishing plugin;
    private final Rewriter rewriter;
    private final Map<Class<?>, Accessor> accessors = new ConcurrentHashMap<>();
    private volatile Method asAdventure, asVanilla;
    private volatile boolean warned;
    /** Minimum time between two minigame frames to one Bedrock player; 0 = no limit. */
    volatile long minGapNanos = TimeUnit.MILLISECONDS.toNanos(50);

    PacketHook(BedrockFishing plugin, Rewriter rewriter) {
        this.plugin = plugin;
        this.rewriter = rewriter;
    }

    private record Accessor(Method text, Constructor<?> ctor) {
    }

    void inject(Player p) {
        try {
            Channel ch = channel(p);
            if (ch == null || ch.pipeline().get(NAME) != null) return;
            Handler h = new Handler();
            if (ch.pipeline().get("packet_handler") != null) ch.pipeline().addBefore("packet_handler", NAME, h);
            else ch.pipeline().addLast(NAME, h);
        } catch (Throwable t) {
            plugin.getLogger().log(Level.WARNING, "Could not hook " + p.getName() + "'s connection", t);
        }
    }

    void remove(Player p) {
        try {
            Channel ch = channel(p);
            if (ch != null && ch.pipeline().get(NAME) != null) ch.eventLoop().execute(() -> {
                if (ch.pipeline().get(NAME) != null) ch.pipeline().remove(NAME);
            });
        } catch (Throwable ignored) {
        }
    }

    private static Channel channel(Player p) throws ReflectiveOperationException {
        Object handle = p.getClass().getMethod("getHandle").invoke(p);
        Object listener = fieldOfType(handle, "ServerGamePacketListenerImpl");
        Object connection = fieldOfType(listener, "Connection");
        Object ch = fieldOfType(connection, "Channel");
        return (Channel) ch;
    }

    private static Object fieldOfType(Object o, String simpleName) throws IllegalAccessException {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType().getSimpleName().equals(simpleName)) {
                    f.setAccessible(true);
                    Object v = f.get(o);
                    if (v != null) return v;
                }
            }
        }
        return null;
    }

    /**
     * Netty handler, one per Bedrock connection; runs on that channel's event loop only.
     * <p>
     * Besides rewriting, it rate-limits minigame frames: accurate_click sends up to 150 title updates a second, which
     * Java draws as they come but Bedrock can't keep up with (the pointer looked slow and behind, so games were
     * easier on Bedrock). At most one frame per {@code minGapNanos} goes out, always the newest; the ones in between
     * are dropped.
     */
    private final class Handler extends ChannelDuplexHandler {
        private long lastFrame;
        private Object pending;
        private ChannelPromise pendingPromise;
        private boolean scheduled;

        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            Object out = msg;
            try {
                out = transform(msg);
            } catch (Throwable t) {
                if (!warned) {
                    warned = true;
                    plugin.getLogger().log(Level.WARNING, "Packet rewrite failed (further errors hidden)", t);
                }
            }
            long gap = minGapNanos;
            if (gap > 0 && out != msg && isBundle(out)) {
                long now = System.nanoTime();
                if (pending == null && now - lastFrame >= gap) {
                    lastFrame = now;
                    super.write(ctx, out, promise);
                    return;
                }
                if (pending != null) pendingPromise.trySuccess();  // superseded by this newer frame
                pending = out;
                pendingPromise = promise;
                if (!scheduled) {
                    scheduled = true;
                    long wait = Math.max(0, lastFrame + gap - now);
                    ctx.executor().schedule(() -> flushPending(ctx), wait, TimeUnit.NANOSECONDS);
                }
                return;
            }
            if (pending != null && touchesTitle(msg)) dropPending();  // e.g. the game ended and cleared the title
            super.write(ctx, out, promise);
        }

        private void flushPending(ChannelHandlerContext ctx) {
            scheduled = false;
            if (pending == null) return;
            Object p = pending;
            ChannelPromise pr = pendingPromise;
            pending = null;
            pendingPromise = null;
            lastFrame = System.nanoTime();
            ctx.writeAndFlush(p, pr);
        }

        private void dropPending() {
            pendingPromise.trySuccess();
            pending = null;
            pendingPromise = null;
        }

        @Override
        public void close(ChannelHandlerContext ctx, ChannelPromise promise) throws Exception {
            if (pending != null) dropPending();
            super.close(ctx, promise);
        }
    }

    private static boolean isBundle(Object o) {
        return o.getClass().getSimpleName().equals("ClientboundBundlePacket");
    }

    /** Any packet that changes what the title area shows (sent unrewritten, so it isn't one of our frames). */
    private static boolean touchesTitle(Object o) {
        String n = o.getClass().getSimpleName();
        return n.contains("Title") || n.equals("ClientboundSetActionBarTextPacket") || isBundle(o);
    }

    private Object transform(Object msg) throws Exception {
        String n = msg.getClass().getSimpleName();
        if (n.equals("ClientboundBundlePacket")) {
            Iterable<?> subs = (Iterable<?>) msg.getClass().getMethod("subPackets").invoke(msg);
            List<Object> list = new ArrayList<>();
            boolean changed = false;
            for (Object s : subs) {
                Object t = transform(s);
                changed |= t != s;
                list.add(t);
            }
            if (!changed) return msg;
            // Bedrock only shows a subtitle together with the next title: send the subtitle first so the bar
            // isn't a frame behind
            int ti = -1, si = -1;
            for (int i = 0; i < list.size(); i++) {
                String sn = list.get(i).getClass().getSimpleName();
                if (sn.equals("ClientboundSetTitleTextPacket") && ti < 0) ti = i;
                if (sn.equals("ClientboundSetSubtitleTextPacket")) si = i;
            }
            if (ti >= 0 && si > ti) {
                list.add(ti, list.remove(si));  // subtitle now at ti, title right after it
                si = ti++;
            }
            if (ti >= 0 && si >= 0) moveLongTitle(list, ti, si);
            return msg.getClass().getConstructor(Iterable.class).newInstance(list);
        }
        boolean text = false;
        for (String t : TEXT_PACKETS) if (t.equals(n)) text = true;
        if (!text) return msg;
        Accessor a = accessors.computeIfAbsent(msg.getClass(), PacketHook::accessor);
        Object vanilla = a.text.invoke(msg);
        if (vanilla == null) return msg;
        bindAdventure(vanilla.getClass());
        Component adv = (Component) asAdventure.invoke(null, vanilla);
        Component re = rewriter.rewrite(adv);
        if (re == null) return msg;
        return a.ctor.newInstance(asVanilla.invoke(null, re));
    }

    /** Longest title (visible chars) Bedrock still fits on screen above a bar; Bedrock draws titles very large. */
    private static final int MAX_TITLE = 12;

    /**
     * When the subtitle is one of our bars and the title is a sentence ("The fish is hooked, focus on it!"), Bedrock
     * runs it off the screen: show it in the actionbar (normal text size) and keep a blank title, which Bedrock needs
     * before it shows a subtitle at all.
     */
    private void moveLongTitle(List<Object> list, int ti, int si) throws Exception {
        Object sub = list.get(si), title = list.get(ti);
        Accessor sa = accessors.computeIfAbsent(sub.getClass(), PacketHook::accessor);
        Accessor ta = accessors.computeIfAbsent(title.getClass(), PacketHook::accessor);
        Object sv = sa.text.invoke(sub), tv = ta.text.invoke(title);
        if (sv == null || tv == null) return;
        bindAdventure(sv.getClass());
        String bar = PlainTextComponentSerializer.plainText().serialize((Component) asAdventure.invoke(null, sv));
        if (bar.isEmpty() || !bar.codePoints().allMatch(c -> c >= 0xE400 && c < 0xF800)) return;
        Component tc = (Component) asAdventure.invoke(null, tv);
        String plain = PlainTextComponentSerializer.plainText().serialize(tc);
        if (plain.codePointCount(0, plain.length()) <= MAX_TITLE) return;
        Class<?> abClass = Class.forName(title.getClass().getPackageName() + ".ClientboundSetActionBarTextPacket");
        Accessor aa = accessors.computeIfAbsent(abClass, PacketHook::accessor);
        list.set(ti, ta.ctor.newInstance(asVanilla.invoke(null, Component.text(" "))));
        list.add(aa.ctor.newInstance(asVanilla.invoke(null, tc)));
    }

    private static Accessor accessor(Class<?> c) {
        try {
            Method text = c.getMethod("text");
            return new Accessor(text, c.getConstructor(text.getReturnType()));
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    private void bindAdventure(Class<?> vanillaComponent) throws ClassNotFoundException {
        if (asAdventure != null) return;
        Class<?> pa = Class.forName("io.papermc.paper.adventure.PaperAdventure");
        Method in = null, out = null;
        for (Method m : pa.getMethods()) {
            if (m.getParameterCount() != 1) continue;
            Class<?> p = m.getParameterTypes()[0];
            if (m.getName().equals("asAdventure") && p.isAssignableFrom(vanillaComponent)
                    && m.getReturnType() == Component.class) in = m;
            if (m.getName().equals("asVanilla") && p == Component.class
                    && m.getReturnType().isAssignableFrom(vanillaComponent)) out = m;
        }
        if (in == null || out == null) throw new IllegalStateException("PaperAdventure converters not found");
        asVanilla = out;
        asAdventure = in;
    }
}
