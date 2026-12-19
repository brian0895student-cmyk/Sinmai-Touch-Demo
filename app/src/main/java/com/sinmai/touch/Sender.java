package com.sinmai.touch;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/** Sends the current touch mask to the PC over UDP: on change (repeated a few times), plus heartbeats. */
final class Sender extends Thread {
    private final String host;
    private final int port;
    private final Object lock = new Object();
    private long state;
    private boolean dirty;
    private volatile boolean running = true;

    Sender(String host, int port) {
        super("touch-sender");
        this.host = host;
        this.port = port;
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

    @Override
    public void run() {
        try (DatagramSocket socket = new DatagramSocket()) {
            InetAddress addr = InetAddress.getByName(host);
            byte[] buf = new byte[7];
            buf[0] = 'M';
            buf[1] = 'T';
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
                for (int i = 0; i < 5; i++) buf[2 + i] = (byte) (m >> (8 * i));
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
