// Minimal WebRTC signaling server for DuoControl.
// Relays offer/answer/ICE between the two peers that share a room code.
// No media passes through here; it only brokers the handshake.

const http = require("http");
const crypto = require("crypto");
const { WebSocketServer } = require("ws");

const PORT = process.env.PORT || 8080;

// Optional shared secret. When set (recommended), a client must send a matching
// `token` in its join message or it is rejected. Unset = open (dev only).
const AUTH_TOKEN = process.env.AUTH_TOKEN || "";

function safeEqual(a, b) {
  const ab = Buffer.from(String(a));
  const bb = Buffer.from(String(b));
  if (ab.length !== bb.length) return false;
  return crypto.timingSafeEqual(ab, bb);
}

const server = http.createServer((req, res) => {
  res.writeHead(200, { "Content-Type": "text/plain" });
  res.end("DuoControl signaling server is running.\n");
});

const wss = new WebSocketServer({ server });

// room code -> Set<ws>
const rooms = new Map();

function peersOf(room) {
  return rooms.get(room) || new Set();
}

function send(ws, obj) {
  if (ws.readyState === ws.OPEN) ws.send(JSON.stringify(obj));
}

wss.on("connection", (ws) => {
  ws.room = null;

  ws.on("message", (raw) => {
    let msg;
    try {
      msg = JSON.parse(raw.toString());
    } catch {
      return;
    }

    if (msg.type === "join") {
      if (AUTH_TOKEN && !safeEqual(msg.token || "", AUTH_TOKEN)) {
        send(ws, { type: "unauthorized" });
        ws.close(1008, "unauthorized");
        return;
      }
      const room = String(msg.room || "").trim();
      if (!room) return;
      const set = peersOf(room);
      if (set.size >= 2) {
        send(ws, { type: "full" });
        return;
      }
      ws.room = room;
      ws.role = msg.role || "peer";
      set.add(ws);
      rooms.set(room, set);
      // When two peers are present, tell BOTH so the controller can offer.
      if (set.size === 2) {
        for (const peer of set) send(peer, { type: "peer-joined" });
      }
      return;
    }

    // Relay everything else to the other peer in the same room.
    if (!ws.room) return;
    for (const peer of peersOf(ws.room)) {
      if (peer !== ws) send(peer, msg);
    }
  });

  ws.on("close", () => {
    if (!ws.room) return;
    const set = peersOf(ws.room);
    set.delete(ws);
    for (const peer of set) send(peer, { type: "peer-left" });
    if (set.size === 0) rooms.delete(ws.room);
  });
});

server.listen(PORT, () => {
  console.log(`DuoControl signaling listening on :${PORT}`);
});
