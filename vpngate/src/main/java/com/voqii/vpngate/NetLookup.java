package com.voqii.vpngate;

import com.maxmind.db.CHMCache;
import com.maxmind.db.Reader;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Offline IP -> network owner lookup (DB-IP Lite ASN database) and VPN/hosting classification. */
public final class NetLookup implements AutoCloseable {

    public record Verdict(boolean vpn, String asn, String org, String reason) {
        public String network() { return org.isEmpty() ? "unknown network" : org + (asn.isEmpty() ? "" : " (AS" + asn + ")"); }
    }

    private record Cidr(BigInteger net, BigInteger mask, int bits) {
        boolean contains(InetAddress a) {
            byte[] b = a.getAddress();
            if (b.length * 8 != bits) return false;
            return new BigInteger(1, b).and(mask).equals(net);
        }
    }

    private final Reader reader;
    private final Pattern keywords;
    private final Set<String> vpnAsns, allowAsns;
    private final List<Cidr> extraVpn = new ArrayList<>(), allowCidrs = new ArrayList<>();

    public NetLookup(File db, Pattern keywords, Set<String> vpnAsns, Set<String> allowAsns,
                     List<String> extraVpnCidrs, List<String> allowCidrList) throws IOException {
        this.reader = db.isFile() ? new Reader(db, new CHMCache()) : null;
        this.keywords = keywords; this.vpnAsns = vpnAsns; this.allowAsns = allowAsns;
        for (String c : extraVpnCidrs) parse(c, extraVpn);
        for (String c : allowCidrList) parse(c, allowCidrs);
    }

    public boolean hasDatabase() { return reader != null; }

    private static void parse(String s, List<Cidr> out) {
        try {
            String[] p = s.trim().split("/");
            InetAddress a = InetAddress.getByName(p[0]);
            int bits = a.getAddress().length * 8;
            int len = p.length > 1 ? Integer.parseInt(p[1]) : bits;
            BigInteger mask = BigInteger.ONE.shiftLeft(bits).subtract(BigInteger.ONE)
                    .xor(BigInteger.ONE.shiftLeft(bits - len).subtract(BigInteger.ONE));
            out.add(new Cidr(new BigInteger(1, a.getAddress()).and(mask), mask, bits));
        } catch (Exception ignored) { }
    }

    @SuppressWarnings("unchecked")
    public Verdict classify(InetAddress addr) {
        for (Cidr c : allowCidrs) if (c.contains(addr)) return new Verdict(false, "", "", "allow-cidr");
        for (Cidr c : extraVpn) if (c.contains(addr)) return new Verdict(true, "", "listed range", "extra-vpn-cidrs");
        if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress() || addr.isAnyLocalAddress())
            return new Verdict(false, "", "local network", "local");
        String asn = "", org = "";
        if (reader != null) {
            try {
                Map<String, Object> m = reader.get(addr, Map.class);
                if (m != null) {
                    Object n = m.get("autonomous_system_number"), o = m.get("autonomous_system_organization");
                    if (n != null) asn = String.valueOf(n);
                    if (o != null) org = String.valueOf(o);
                }
            } catch (IOException ignored) { }
        }
        if (!asn.isEmpty() && allowAsns.contains(asn)) return new Verdict(false, asn, org, "allow-asns");
        if (!asn.isEmpty() && vpnAsns.contains(asn)) return new Verdict(true, asn, org, "vpn-asns");
        if (!org.isEmpty() && keywords.matcher(org).find()) return new Verdict(true, asn, org, "network name");
        return new Verdict(false, asn, org, org.isEmpty() ? "not in database" : "residential/mobile");
    }

    @Override public void close() throws IOException { if (reader != null) reader.close(); }

    static boolean isV4(InetAddress a) { return a instanceof Inet4Address; }
}
