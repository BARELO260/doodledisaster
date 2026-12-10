import { randomInt } from "node:crypto";
import { createServer, Server as HttpServer } from "node:http";
import { WebSocketServer, WebSocket } from "ws";
import { Room, RoomError, RoomOptions, Conn } from "./room.js";
import { normalizeLang, SUPPORTED_LANGS } from "./phrases/index.js";

const CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; // sin I, O, 0, 1

export interface ServerOptions {
  port?: number;
  room?: RoomOptions;
  maxRooms?: number;
}

interface Session { room: Room | null; playerId: string | null; msgTimes: number[] }

export function createGameServer(opts: ServerOptions = {}) {
  const rooms = new Map<string, Room>();
  const failedJoins = new Map<string, number[]>();
  const maxRooms = opts.maxRooms ?? 5000;

  const http: HttpServer = createServer((req, res) => {
    if (req.url === "/health") {
      res.writeHead(200, { "content-type": "application/json" });
      res.end(JSON.stringify({ ok: true, rooms: rooms.size, langs: SUPPORTED_LANGS }));
    } else { res.writeHead(404); res.end(); }
  });
  const wss = new WebSocketServer({ server: http, maxPayload: 512 * 1024 });

  const newCode = () => {
    for (let i = 0; i < 50; i++) {
      let c = "";
      for (let k = 0; k < 5; k++) c += CODE_ALPHABET[randomInt(CODE_ALPHABET.length)];
      if (!rooms.has(c)) return c;
    }
    throw new RoomError("server_busy");
  };

  const tooManyFails = (ip: string) => {
    const now = Date.now();
    const arr = (failedJoins.get(ip) ?? []).filter((t) => now - t < 60_000);
    failedJoins.set(ip, arr);
    return arr.length >= 10;
  };
  const noteFail = (ip: string) => failedJoins.set(ip, [...(failedJoins.get(ip) ?? []), Date.now()]);

  wss.on("connection", (ws: WebSocket, req) => {
    const ip = String(req.headers["x-forwarded-for"] ?? req.socket.remoteAddress ?? "?").split(",")[0]!.trim();
    const s: Session = { room: null, playerId: null, msgTimes: [] };
    const conn: Conn = { send: (d) => { if (ws.readyState === ws.OPEN) ws.send(d); }, close: () => ws.close() };
    let alive = true;
    ws.on("pong", () => (alive = true));
    const hb = setInterval(() => { if (!alive) return ws.terminate(); alive = false; ws.ping(); }, 20_000);

    const err = (code: string) => conn.send(JSON.stringify({ t: "error", code }));
    const roomOpts = (code: string): RoomOptions => ({ ...opts.room, onClose: () => rooms.delete(code) });

    ws.on("message", (raw) => {
      const now = Date.now();
      s.msgTimes = s.msgTimes.filter((t) => now - t < 1000);
      if (s.msgTimes.length >= 30) return err("rate_limited");
      s.msgTimes.push(now);

      let m: Record<string, unknown>;
      try { m = JSON.parse(raw.toString()); if (typeof m !== "object" || m === null) throw 0; } catch { return err("bad_request"); }

      try {
        switch (m.t) {
          case "ping": return conn.send('{"t":"pong"}');
          case "create": {
            if (s.room) return err("already_in_room");
            if (rooms.size >= maxRooms) return err("server_busy");
            const code = newCode();
            const room = new Room(code, normalizeLang(String(m.lang ?? "en")), roomOpts(code));
            rooms.set(code, room);
            const j = room.join(String(m.name ?? ""), Number(m.avatar ?? 0), conn, ip);
            s.room = room; s.playerId = j.id;
            conn.send(JSON.stringify({ t: "joined", code, playerId: j.id, token: j.token }));
            return room.broadcast();
          }
          case "join": {
            if (s.room) return err("already_in_room");
            if (tooManyFails(ip)) return err("rate_limited");
            const room = rooms.get(String(m.code ?? "").toUpperCase().trim());
            if (!room) { noteFail(ip); return err("room_not_found"); }
            const j = room.join(String(m.name ?? ""), Number(m.avatar ?? 0), conn, ip);
            s.room = room; s.playerId = j.id;
            conn.send(JSON.stringify({ t: "joined", code: room.code, playerId: j.id, token: j.token }));
            return room.broadcast();
          }
          case "resume": {
            if (s.room) return err("already_in_room");
            if (tooManyFails(ip)) return err("rate_limited");
            const room = rooms.get(String(m.code ?? "").toUpperCase().trim());
            if (!room) { noteFail(ip); return err("room_not_found"); }
            const r = room.resume(String(m.token ?? ""), conn);
            s.room = room; s.playerId = r.id;
            conn.send(JSON.stringify({ t: "resumed", code: room.code, playerId: r.id }));
            return room.broadcast();
          }
        }
        const room = s.room, id = s.playerId;
        if (!room || !id) return err("not_in_room");
        switch (m.t) {
          case "settings": return room.updateSettings(id, (m.settings ?? {}) as Record<string, unknown>);
          case "start": return room.start(id);
          case "submit": return room.submit(id, m.step, { strokes: m.strokes, text: m.text });
          case "reveal": return room.reveal(id, m.action);
          case "next_round": return room.nextRound(id);
          case "play_again": return room.playAgain(id);
          case "kick": return room.kick(id, m.playerId);
          case "report": return room.report(id, m.playerId, m.reason);
          case "leave": { room.drop(id); s.room = null; s.playerId = null; return conn.send('{"t":"left"}'); }
          default: return err("bad_request");
        }
      } catch (e) {
        if (e instanceof RoomError) return err(e.code);
        console.error("unexpected", e);
        err("internal");
      }
    });

    ws.on("close", () => {
      clearInterval(hb);
      if (s.room && s.playerId) s.room.disconnect(s.playerId, conn);
    });
    ws.on("error", () => ws.terminate());
  });

  return {
    http, rooms,
    listen: (port = opts.port ?? 8080) => new Promise<number>((resolve) => http.listen(port, () => resolve((http.address() as { port: number }).port))),
    close: async () => {
      for (const r of [...rooms.values()]) r.close();
      for (const c of wss.clients) c.terminate();
      await new Promise<void>((r) => wss.close(() => r()));
      await new Promise<void>((r) => http.close(() => r()));
    },
  };
}
