package com.sinmai.touch;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/** Finds the PC: probes "MT?" over the local network, maibridge.py answers "MT!". */
final class Discovery {
    interface Callback {
        void done(String ip); // null when nothing answered; called on a background thread
    }

    static void find(final int port, final Callback cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<InetAddress> bc = new ArrayList<>(), hosts = new ArrayList<>();
                collect(bc, hosts);
                cb.done(findBlocking(port, bc, hosts));
            }
        }, "discover").start();
    }

    static String findBlocking(int port, List<InetAddress> broadcasts, List<InetAddress> hosts) {
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            s.setSoTimeout(200);
            byte[] probe = {'M', 'T', '?'};
            byte[] buf = new byte[16];
            long end = System.currentTimeMillis() + 3000;
            int round = 0;
            while (System.currentTimeMillis() < end) {
                // broadcasts every round; the per-host sweep only twice, to keep the burst small
                send(s, probe, broadcasts, port);
                if (round == 0 || round == 3) send(s, probe, hosts, port);
                round++;
                long until = System.currentTimeMillis() + 500;
                while (System.currentTimeMillis() < until) {
                    try {
                        DatagramPacket r = new DatagramPacket(buf, buf.length);
                        s.receive(r);
                        if (r.getLength() >= 3 && buf[0] == 'M' && buf[1] == 'T' && buf[2] == '!') {
                            return r.getAddress().getHostAddress();
                        }
                    } catch (SocketTimeoutException e) {
                        // keep waiting until the next round
                    }
                }
            }
        } catch (Exception e) {
            android.util.Log.e("SinmaiTouch", "discovery failed", e);
        }
        return null;
    }

    private static void send(DatagramSocket s, byte[] probe, List<InetAddress> to, int port) {
        for (InetAddress a : to) {
            try {
                s.send(new DatagramPacket(probe, probe.length, a, port));
            } catch (Exception ignored) {
                // unreachable target, skip
            }
        }
    }

    /** Broadcast addresses, plus each host of small IPv4 subnets (in case broadcast is dropped). */
    static void collect(List<InetAddress> out, List<InetAddress> hosts) {
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    if (!(ia.getAddress() instanceof Inet4Address)) continue;
                    InetAddress b = ia.getBroadcast();
                    if (b != null && !out.contains(b)) out.add(b);
                    int prefix = ia.getNetworkPrefixLength();
                    if (prefix >= 22 && prefix <= 30) {
                        byte[] ab = ia.getAddress().getAddress();
                        int me = ((ab[0] & 255) << 24) | ((ab[1] & 255) << 16) | ((ab[2] & 255) << 8) | (ab[3] & 255);
                        int mask = -1 << (32 - prefix);
                        int net = me & mask;
                        int last = net | ~mask;
                        for (int ip = net + 1; ip < last; ip++) {
                            if (ip == me) continue;
                            byte[] hb = {(byte) (ip >>> 24), (byte) (ip >>> 16), (byte) (ip >>> 8), (byte) ip};
                            hosts.add(InetAddress.getByAddress(hb));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // fall back to the global broadcast below
        }
        try {
            out.add(InetAddress.getByName("255.255.255.255"));
        } catch (Exception ignored) {
            // cannot happen for a literal address
        }
    }
}
