package com.sinmai.touch;

import java.io.IOException;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

/** Sends the current touch mask to the PC, over TCP (one long connection) or UDP. 7-byte frames: "MT" + 5 mask bytes. */
final class Sender extends Thread {
    private final String host;
    private final int port;
    private final boolean tcp;
    private final Object lock = new Object();
    private long state;
    private boolean dirty;
    private volatile boolean running = true;

    Sender(String host, int port, boolean tcp) {
        super("touch-sender");
        this.host = host;
        this.port = port;
        this.tcp = tcp;
    }

    void post(long mask) {
        synchronized (lock) {
            state = mask;
            dirty = true;
            lock.notifyAll();
        }
    }

    void shutdown() {
        running = false;
        synchronized (lock) {
            lock.notifyAll();
        }
    }

    private static void fill(byte[] buf, long m) {
        buf[0] = 'M';
        buf[1] = 'T';
        for (int i = 0; i < 5; i++) buf[2 + i] = (byte) (m >> (8 * i));
    }

    @Override
    public void run() {
        if (tcp) runTcp(); else runUdp();
    }

    // TCP: send on every change plus a 250 ms heartbeat; reconnect forever if the link drops.
    private void runTcp() {
        byte[] buf = new byte[7];
        while (running) {
            try (Socket s = new Socket()) {
                s.setTcpNoDelay(true);
                s.setKeepAlive(true);
                s.connect(new InetSocketAddress(host, port), 2000);
                OutputStream out = s.getOutputStream();
                synchronized (lock) {
                    dirty = true; // push the current state right after (re)connecting
                }
                while (running) {
                    long m;
                    synchronized (lock) {
                        if (!dirty) {
                            try {
                                lock.wait(250);
                            } catch (InterruptedException e) {
                                return;
                            }
                        }
                        dirty = false;
                        m = state;
                    }
                    if (!running) return;
                    fill(buf, m);
                    out.write(buf);
                    out.flush();
                }
            } catch (Exception e) {
                if (!running) return;
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    // UDP: on change (repeated a few times), plus heartbeats.
    private void runUdp() {
        try (DatagramSocket socket = new DatagramSocket()) {
            InetAddress addr = InetAddress.getByName(host);
            byte[] buf = new byte[7];
            DatagramPacket pkt = new DatagramPacket(buf, buf.length, addr, port);
            int repeat = 0;
            while (running) {
                long m;
                synchronized (lock) {
                    if (!dirty) {
                        long wait = repeat > 0 ? 8 : (state != 0 ? 30 : 250);
                        try {
                            lock.wait(wait);
                        } catch (InterruptedException e) {
                            return;
                        }
                    }
                    if (dirty) {
                        repeat = 2;
                        dirty = false;
                    } else if (repeat > 0) {
                        repeat--;
                    }
                    m = state;
                }
                if (!running) break;
                fill(buf, m);
                try {
                    socket.send(pkt);
                } catch (IOException ignored) {
                    // network briefly down; next loop retries
                }
            }
        } catch (Exception e) {
            android.util.Log.e("SinmaiTouch", "sender stopped", e);
        }
    }
}
