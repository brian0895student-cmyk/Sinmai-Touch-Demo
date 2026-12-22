#!/usr/bin/env python3
"""Sinmai Touch bridge: phone (UDP) -> virtual COM port, speaking the maimai touch-panel serial protocol.

The game opens COM3. Pair COM3 with COM23 using com0com and run this on COM23.
  python maibridge.py            # real run
  python maibridge.py --dry      # no serial, just print the zones the phone touches
  python maibridge.py --selftest # protocol self-check
"""
import argparse
import socket
import threading
import time

NAMES = ([f"A{i}" for i in range(1, 9)] + [f"B{i}" for i in range(1, 9)] + ["C1", "C2"]
         + [f"D{i}" for i in range(1, 9)] + [f"E{i}" for i in range(1, 9)])


def encode_report(mask: int) -> bytes:
    """'(' + 7 bytes (5 low bits each, A1..E8 low->high) + ')'."""
    b = [0] * 7
    for i in range(34):
        if mask >> i & 1:
            b[i // 5] |= 1 << (i % 5)
    return b"(" + bytes(b) + b")"


class Protocol:
    """Pretends to be the touch sensor board. feed() takes host bytes, returns reply bytes."""

    def __init__(self, echo_all=False):
        self.buf = b""
        self.streaming = False
        self.echo_all = echo_all

    def feed(self, data: bytes) -> bytes:
        out = b""
        self.buf += data
        while True:
            s = self.buf.find(b"{")
            if s < 0:
                self.buf = b""
                break
            e = self.buf.find(b"}", s)
            if e < 0:
                self.buf = self.buf[s:][-256:]
                break
            cmd = self.buf[s + 1:e]
            self.buf = self.buf[e + 1:]
            out += self.handle(cmd)
        return out

    def handle(self, cmd: bytes) -> bytes:
        if cmd == b"STAT":  # leave conditioning mode, start reporting; no reply
            self.streaming = True
            return b""
        if cmd in (b"RSET", b"HALT"):  # stop reporting
            self.streaming = False
            return b"(" + cmd + b")" if self.echo_all else b""
        if len(cmd) >= 2 and cmd[:1] in (b"L", b"R"):  # ratio / sensitivity setting: echo back
            return b"(" + cmd + b")"
        return b""


class State:
    def __init__(self):
        self._lock = threading.Lock()
        self._mask = 0
        self._t = 0.0

    def set(self, m):
        with self._lock:
            self._mask, self._t = m, time.time()

    def get(self):
        with self._lock:
            if self._mask and time.time() - self._t > 1.0:  # phone went silent: release everything
                self._mask = 0
            return self._mask


def udp_loop(port, st):
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.bind(("0.0.0.0", port))
    while True:
        d, addr = s.recvfrom(64)
        if d == b"MT?":  # the phone is looking for us
            s.sendto(b"MT!", addr)
        elif len(d) == 7 and d[:2] == b"MT":
            st.set(int.from_bytes(d[2:7], "little") & ((1 << 34) - 1))


def tcp_client(conn, st):
    """One phone connection: 7-byte frames 'MT' + 5 mask bytes. Silence or a drop releases all touches."""
    conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    conn.settimeout(3.0)  # the phone sends a heartbeat every 250 ms
    buf = b""
    try:
        while True:
            d = conn.recv(256)
            if not d:
                break
            buf += d
            while True:
                i = buf.find(b"MT")
                if i < 0:
                    buf = buf[-1:]
                    break
                if len(buf) - i < 7:
                    buf = buf[i:]
                    break
                st.set(int.from_bytes(buf[i + 2:i + 7], "little") & ((1 << 34) - 1))
                buf = buf[i + 7:]
    except OSError:
        pass
    finally:
        st.set(0)
        conn.close()


def tcp_loop(port, st):
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", port))
    srv.listen(4)
    while True:
        conn, _ = srv.accept()
        threading.Thread(target=tcp_client, args=(conn, st), daemon=True).start()


def zone_names(mask):
    return [NAMES[i] for i in range(34) if mask >> i & 1]


def run_dry(st):
    last = -1
    while True:
        m = st.get()
        if m != last:
            print(" ".join(zone_names(m)) or "-")
            last = m
        time.sleep(0.005)


def run_serial(st, com, baud, echo_all):
    import serial  # pip install pyserial
    ser = serial.Serial(com, baud, timeout=0.004, write_timeout=0.1)
    p = Protocol(echo_all)
    nxt = 0.0
    print(f"serial {com} open; waiting for the game")
    was = False
    while True:
        d = ser.read(max(1, ser.in_waiting))
        try:
            if d:
                r = p.feed(d)
                if r:
                    ser.write(r)
            now = time.time()
            if p.streaming and now >= nxt:
                ser.write(encode_report(st.get()))
                nxt = now + 0.008
        except serial.SerialTimeoutException:
            pass
        if p.streaming != was:
            was = p.streaming
            print("game started reading touch" if was else "game stopped reading touch")


def selftest():
    assert encode_report(1) == b"(\x01\x00\x00\x00\x00\x00\x00)"
    assert encode_report(1 << 5) == b"(\x00\x01\x00\x00\x00\x00\x00)"
    assert encode_report(1 << 33) == b"(\x00\x00\x00\x00\x00\x00\x08)"
    assert encode_report((1 << 34) - 1) == b"(" + b"\x1f" * 6 + b"\x0f" + b")"
    p = Protocol()
    assert p.feed(b"{RSET}{LAr2}") == b"(LAr2)"
    assert p.feed(b"{R") == b"" and p.feed(b"Bk\x1e}") == b"(RBk\x1e)"
    assert not p.streaming
    assert p.feed(b"junk{STAT}") == b"" and p.streaming
    assert p.feed(b"{HALT}") == b"" and not p.streaming
    assert Protocol(echo_all=True).feed(b"{RSET}") == b"(RSET)"
    st = State()
    st.set(0b101)
    assert st.get() == 0b101
    assert zone_names(0b101) == ["A1", "A3"]
    # TCP path: connect, send two frames split across reads, then drop the connection
    port = 39777
    threading.Thread(target=tcp_loop, args=(port, st), daemon=True).start()
    time.sleep(0.3)
    c = socket.create_connection(("127.0.0.1", port))
    frame = b"MT" + (1 << 8 | 1).to_bytes(5, "little")
    c.sendall(frame[:3]); time.sleep(0.05); c.sendall(frame[3:]); time.sleep(0.2)
    assert st.get() == (1 << 8 | 1), st.get()
    c.close(); time.sleep(0.3)
    assert st.get() == 0
    print("selftest ok")


def main():
    ap = argparse.ArgumentParser(description="Sinmai Touch bridge")
    ap.add_argument("--port", type=int, default=39001, help="UDP port the phone sends to")
    ap.add_argument("--com", default="COM23", help="the virtual COM port paired with the game's COM3")
    ap.add_argument("--baud", type=int, default=9600)
    ap.add_argument("--dry", action="store_true", help="no serial port, just print touched zones")
    ap.add_argument("--echo-all", action="store_true", help="fallback: also echo RSET/HALT")
    ap.add_argument("--selftest", action="store_true")
    a = ap.parse_args()
    if a.selftest:
        selftest()
        return
    st = State()
    threading.Thread(target=udp_loop, args=(a.port, st), daemon=True).start()
    threading.Thread(target=tcp_loop, args=(a.port, st), daemon=True).start()
    print(f"listening on UDP+TCP {a.port}")
    try:
        print("this PC:", ", ".join(sorted({i[4][0] for i in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET)})))
    except OSError:
        pass
    try:
        run_dry(st) if a.dry else run_serial(st, a.com, a.baud, a.echo_all)
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
