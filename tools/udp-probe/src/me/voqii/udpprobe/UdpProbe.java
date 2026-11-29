package me.voqii.udpprobe;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Diagnostic: can this server get UDP replies from the internet? Sends a STUN binding request (what voice and video
 * calls use to find their public address) to public STUN servers, once from a random local port and once from each
 * port given (default: the server's own port, which is free for UDP since Minecraft uses TCP). A host-level DDoS
 * filter that only lets UDP in on assigned ports shows up as: random port times out, assigned port answers.
 */
public final class UdpProbe extends JavaPlugin {
    private static final String[][] TARGETS = {{"stun.l.google.com", "19302"}, {"stun.cloudflare.com", "3478"}};
    private static final int MAGIC = 0x2112A442;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        List<Integer> ports = new ArrayList<>();
        ports.add(0);
        if (args.length == 0) {
            ports.add(Bukkit.getPort());
        }
        for (String a : args) {
            try {
                ports.add(Integer.parseInt(a));
            } catch (NumberFormatException e) {
                sender.sendMessage("Not a port: " + a);
                return true;
            }
        }
        sender.sendMessage("UDP probe running (about " + ports.size() * TARGETS.length * 3 + "s at most)...");
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            List<String> lines = new ArrayList<>();
            for (int port : ports) {
                for (String[] t : TARGETS) {
                    lines.add(probe(port, t[0], Integer.parseInt(t[1])));
                }
            }
            Bukkit.getScheduler().runTask(this, () -> lines.forEach(l -> {
                sender.sendMessage(l);
                getLogger().info(l);
            }));
        });
        return true;
    }

    private static String probe(int localPort, String host, int port) {
        String from = localPort == 0 ? "random port" : "port " + localPort;
        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(localPort))) {
            socket.setSoTimeout(3000);
            InetAddress addr = InetAddress.getByName(host);
            byte[] txn = new byte[12];
            new SecureRandom().nextBytes(txn);
            ByteBuffer req = ByteBuffer.allocate(20).putShort((short) 0x0001).putShort((short) 0).putInt(MAGIC).put(txn);
            long start = System.nanoTime();
            socket.send(new DatagramPacket(req.array(), 20, addr, port));
            byte[] buf = new byte[512];
            DatagramPacket resp = new DatagramPacket(buf, buf.length);
            socket.receive(resp);
            long ms = (System.nanoTime() - start) / 1_000_000;
            return "OK   " + from + " (" + socket.getLocalPort() + ") -> " + host + ": reply in " + ms + " ms, seen from outside as "
                    + mapped(buf, resp.getLength());
        } catch (SocketTimeoutException e) {
            return "FAIL " + from + " -> " + host + ": no reply in 3 s";
        } catch (Exception e) {
            return "FAIL " + from + " -> " + host + ": " + e;
        }
    }

    /** XOR-MAPPED-ADDRESS from a STUN response, as ip:port, or "?" */
    private static String mapped(byte[] b, int len) {
        ByteBuffer bb = ByteBuffer.wrap(b, 0, len);
        bb.position(20);
        while (bb.remaining() >= 4) {
            int type = bb.getShort() & 0xffff, alen = bb.getShort() & 0xffff;
            if (type == 0x0020 && alen >= 8) {
                bb.get();
                int family = bb.get();
                int p = (bb.getShort() & 0xffff) ^ (MAGIC >>> 16);
                if (family == 1) {
                    int ip = bb.getInt() ^ MAGIC;
                    return ((ip >>> 24) & 255) + "." + ((ip >>> 16) & 255) + "." + ((ip >>> 8) & 255) + "." + (ip & 255) + ":" + p;
                }
                return "(ipv6):" + p;
            }
            bb.position(bb.position() + ((alen + 3) & ~3));
        }
        return "?";
    }
}
