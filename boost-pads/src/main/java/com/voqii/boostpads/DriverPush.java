package com.voqii.boostpads;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.logging.Logger;

import org.bukkit.entity.Boat;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * Sends the boost straight to the driver's client as a SetEntityMotion packet for the boat, without
 * touching the server-side boat.
 *
 * Why not boat.setVelocity(): a player-driven boat is simulated by the client, so every server tick
 * vanilla resets the server copy's velocity to zero. After setVelocity the entity tracker sees
 * "boost -> zero" and, on its next update, sends the driver a velocity of 0 - the boat stops dead
 * 1-3 ticks after the boost. Whether that hits depends on tick timing (and on how often the boat's
 * data changes, e.g. paddle state while steering), so it looked random / angle dependent.
 *
 * Paper runs Mojang-mapped, so the NMS names below are stable; on any failure we fall back to
 * setVelocity so the plugin still works (with the old stop bug).
 */
final class DriverPush {

    private static Method getHandle;      // CraftPlayer#getHandle / CraftEntity#getHandle
    private static Field connection;      // ServerPlayer#connection
    private static Method send;           // ServerGamePacketListenerImpl#send(Packet)
    private static Method entityId;       // Entity#getId
    private static Constructor<?> packet; // ClientboundSetEntityMotionPacket(int, Vec3)
    private static Constructor<?> vec3;   // Vec3(double, double, double)
    private static boolean ready;

    private DriverPush() {}

    static void init(Logger log) {
        try {
            ClassLoader cl = org.bukkit.Bukkit.getServer().getClass().getClassLoader();
            Class<?> packetClass = Class.forName("net.minecraft.network.protocol.Packet", false, cl);
            Class<?> vec3Class = Class.forName("net.minecraft.world.phys.Vec3", false, cl);
            Class<?> motion = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket", false, cl);
            Class<?> nmsEntity = Class.forName("net.minecraft.world.entity.Entity", false, cl);
            Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer", false, cl);
            Class<?> craftEntity = Class.forName("org.bukkit.craftbukkit.entity.CraftEntity", false, cl);

            getHandle = craftEntity.getMethod("getHandle");
            connection = serverPlayer.getField("connection");
            send = connection.getType().getMethod("send", packetClass);
            entityId = nmsEntity.getMethod("getId");
            packet = motion.getConstructor(int.class, vec3Class);
            vec3 = vec3Class.getConstructor(double.class, double.class, double.class);
            ready = true;
        } catch (Throwable t) {
            ready = false;
            log.warning("Direct driver push unavailable, falling back to setVelocity (boats may stop after a boost): " + t);
        }
    }

    static boolean ready() {
        return ready;
    }

    /** Push the boat by telling only its driver's client the new velocity. */
    static void push(Boat boat, Player driver, Vector vel) {
        if (ready) {
            try {
                Object nmsBoat = getHandle.invoke(boat);
                Object nmsPlayer = getHandle.invoke(driver);
                int id = (int) entityId.invoke(nmsBoat);
                Object pkt = packet.newInstance(id, vec3.newInstance(vel.getX(), vel.getY(), vel.getZ()));
                send.invoke(connection.get(nmsPlayer), pkt);
                return;
            } catch (Throwable t) {
                ready = false;
                org.bukkit.Bukkit.getLogger().warning("[BoostPads] direct push failed, falling back to setVelocity: " + t);
            }
        }
        boat.setVelocity(vel);
    }
}
