import { describe, it, expect, afterEach } from "vitest";
import WebSocket from "ws";
import { createGameServer } from "./server.js";
import { getPool, CATEGORIES, phraseText } from "./phrases/index.js";

type Msg = Record<string, any>;

class Client {
  ws!: WebSocket;
  raw: string[] = [];
  last: Msg | null = null;
  playerId = ""; token = ""; code = "";
  errors: string[] = [];
  private waiters: { pred: (m: Msg) => boolean; res: (m: Msg) => void }[] = [];
  autoplay = false;
  constructor(public name: string, private port: number) {}

  async connect() {
    this.ws = new WebSocket(`ws://127.0.0.1:${this.port}`);
    this.ws.on("message", (d) => {
      const s = d.toString();
      this.raw.push(s);
      const m = JSON.parse(s) as Msg;
      if (m.t === "joined") { this.playerId = m.playerId; this.token = m.token; this.code = m.code; }
      if (m.t === "error") this.errors.push(m.code);
      if (m.t === "state") { this.last = m; if (this.autoplay) this.play(m); }
      this.waiters = this.waiters.filter((w) => !(w.pred(m) && (w.res(m), true)));
    });
    await new Promise<void>((r, j) => { this.ws.once("open", () => r()); this.ws.once("error", j); });
    return this;
  }
  send(o: Msg) { this.ws.send(JSON.stringify(o)); }
  wait(pred: (m: Msg) => boolean, ms = 8000): Promise<Msg> {
    if (this.last && pred(this.last)) return Promise.resolve(this.last);
    return new Promise((res, rej) => {
      const t = setTimeout(() => rej(new Error(`${this.name}: timeout; last=${JSON.stringify(this.last)?.slice(0, 300)} errors=${this.errors}`)), ms);
      this.waiters.push({ pred, res: (m) => { clearTimeout(t); res(m); } });
    });
  }
  waitPhase(phase: string, ms?: number) { return this.wait((m) => m.t === "state" && m.phase === phase, ms); }
  async waitNext(pred: (m: Msg) => boolean, ms = 8000) {
    return new Promise<Msg>((res, rej) => {
      const t = setTimeout(() => rej(new Error(`${this.name}: waitNext timeout`)), ms);
      this.waiters.push({ pred, res: (m) => { clearTimeout(t); res(m); } });
    });
  }
  private sentSteps = new Set<string>();
  play(m: Msg) {
    if (m.phase !== "turn" || !m.turn || m.turn.submitted) return;
    const key = `${m.turn.round}:${m.turn.step}`;
    if (this.sentSteps.has(key)) return;
    this.sentSteps.add(key);
    const step = m.turn.step;
    if (m.turn.kind === "draw") {
      this.send({ t: "submit", step, strokes: [{ c: "#FF0000", w: 0.02, p: [0.1, 0.1, 0.9, 0.9] }] });
    } else {
      this.send({ t: "submit", step, text: `T${step}-${this.name}` });
    }
  }
  close() { this.ws.terminate(); }
}

let servers: ReturnType<typeof createGameServer>[] = [];
let clients: Client[] = [];
afterEach(async () => {
  clients.forEach((c) => c.close()); clients = [];
  await Promise.all(servers.map((s) => s.close())); servers = [];
});

async function boot(room = {}) {
  const s = createGameServer({ room: { minTurnSeconds: 1, submitSlackMs: 0, reconnectGraceMs: 300, ...room } });
  servers.push(s);
  const port = await s.listen(0);
  return { s, port };
}
async function lobby(port: number, n: number, lang = "es") {
  const host = await new Client("P0", port).connect(); clients.push(host);
  host.send({ t: "create", name: "P0", lang });
  await host.waitPhase("lobby");
  const all = [host];
  for (let i = 1; i < n; i++) {
    const c = await new Client(`P${i}`, port).connect(); clients.push(c);
    c.send({ t: "join", code: host.code, name: `P${i}` });
    await c.waitPhase("lobby");
    all.push(c);
  }
  await host.wait((m) => m.t === "state" && m.players.length === n);
  return all;
}

describe("partida online con clientes WebSocket reales", () => {
  for (const n of [3, 4, 5, 10]) {
    it(`completa una partida con ${n} jugadores, cadenas correctas y sin fugas`, async () => {
      const { port } = await boot();
      const all = await lobby(port, n);
      all.forEach((c) => (c.autoplay = true));
      all[0]!.send({ t: "settings", settings: { turnSeconds: 30, rounds: 1 } });
      await all[0]!.wait((m) => m.settings.turnSeconds === 30);
      all[0]!.send({ t: "start" });

      const rev = await all[0]!.waitPhase("reveal");
      const steps = rev.reveal.chains[0].entries.length - 1;
      expect(steps).toBe(2 * Math.floor((n - 1) / 2));
      expect(rev.reveal.chains.length).toBe(n);

      const phraseTexts = rev.reveal.chains.map((c: Msg) => c.entries[0].text as string);
      expect(new Set(phraseTexts).size).toBe(n);
      for (const t of phraseTexts) expect(getPool("es", CATEGORIES, "mixed").map((p) => p.text)).toContain(t);

      for (const ch of rev.reveal.chains) {
        const authors = new Set<string>();
        ch.entries.forEach((e: Msg, i: number) => {
          expect(e.step).toBe(i);
          expect(e.skipped).toBe(false);
          expect(e.type).toBe(i === 0 ? "phrase" : i % 2 === 1 ? "draw" : "guess");
          if (i > 0) {
            expect(authors.has(e.author.id)).toBe(false); // nadie repite en la misma cadena
            authors.add(e.author.id);
          }
          if (e.type === "draw") expect(e.strokes.length).toBe(1);
          if (e.type === "guess") expect(e.text).toBe(`T${i}-${e.author.name}`);
        });
        // el primer autor (quien recibió la frase) es el titular de la cadena y no juega en ella
        expect(authors.has(ch.entries[0].author.id)).toBe(false);
      }

      // SECRETO: durante los turnos cada cliente solo recibió la entrada previa.
      for (const c of all) {
        for (const r of c.raw) {
          const m = JSON.parse(r) as Msg;
          if (m.t !== "state" || m.phase !== "turn" || !m.turn) continue;
          const step = m.turn.step as number;
          if (step >= 2) for (const ph of phraseTexts) expect(r.includes(ph)).toBe(false);
          const tokens = new Set(r.match(/T\d+-P\d+/g) ?? []);
          expect(tokens.size).toBeLessThanOrEqual(1);
          for (const tk of tokens) expect(Number(/T(\d+)-/.exec(tk)![1])).toBe(step - 1);
          expect(m.turn.source.type).toBe(step === 1 ? "phrase" : step % 2 === 0 ? "draw" : "guess");
        }
      }
      // En el paso 1 cada jugador recibe solo UNA frase.
      for (const c of all) {
        const step1 = c.raw.map((r) => JSON.parse(r) as Msg).filter((m) => m.phase === "turn" && m.turn?.step === 1);
        expect(new Set(step1.map((m) => m.turn.source.text)).size).toBe(1);
      }
      // El anfitrión puede terminar y volver a jugar.
      all[0]!.send({ t: "reveal", action: "all" });
      all[0]!.send({ t: "next_round" });
      await all[1]!.waitPhase("finished");
      all[0]!.send({ t: "play_again" });
      await all[2]!.waitPhase("lobby");
    }, 30000);
  }

  it("las frases se reparten en el idioma de la sala (fr)", async () => {
    const { port } = await boot();
    const all = await lobby(port, 3, "fr");
    all.forEach((c) => (c.autoplay = true));
    all[0]!.send({ t: "start" });
    const rev = await all[0]!.waitPhase("reveal");
    const fr = getPool("fr", CATEGORIES, "mixed").map((p) => p.text);
    for (const ch of rev.reveal.chains) expect(fr).toContain(ch.entries[0].text);
    expect(phraseText("fr", "animals.easy.0")).toBe("Un chien avec des lunettes de soleil");
  }, 15000);

  it("varias rondas reparten frases nuevas", async () => {
    const { port } = await boot();
    const all = await lobby(port, 3);
    all.forEach((c) => (c.autoplay = true));
    all[0]!.send({ t: "settings", settings: { rounds: 2 } });
    await all[0]!.wait((m) => m.settings.rounds === 2);
    all[0]!.send({ t: "start" });
    const r1 = await all[0]!.waitPhase("reveal");
    expect(r1.reveal.isLastRound).toBe(false);
    const p1 = r1.reveal.chains.map((c: Msg) => c.entries[0].text);
    all[0]!.send({ t: "next_round" });
    const r2 = await all[0]!.wait((m) => m.phase === "reveal" && m.game.round === 2);
    expect(r2.reveal.isLastRound).toBe(true);
    for (const ph of r2.reveal.chains.map((c: Msg) => c.entries[0].text)) expect(p1).not.toContain(ph);
  }, 20000);

  it("reconexión con token durante el turno conserva su turno", async () => {
    const { port } = await boot({ reconnectGraceMs: 3000 });
    const all = await lobby(port, 3);
    all[0]!.send({ t: "start" });
    const t1 = await all[1]!.wait((m) => m.phase === "turn");
    const before = JSON.stringify(t1.turn.source);
    all[1]!.close();
    await new Promise((r) => setTimeout(r, 100));
    const back = await new Client("P1", port).connect(); clients.push(back);
    back.send({ t: "resume", code: all[0]!.code, token: all[1]!.token });
    const st = await back.wait((m) => m.t === "state" && m.phase === "turn");
    expect(JSON.stringify(st.turn.source)).toBe(before);
    expect(st.you.id).toBe(all[1]!.playerId);
    const p = await all[0]!.wait((m) => m.players.find((x: Msg) => x.id === all[1]!.playerId)?.connected === true);
    expect(p).toBeTruthy();
  });

  it("jugador que no vuelve queda omitido y la partida continúa", async () => {
    const { port } = await boot({ reconnectGraceMs: 200 });
    const all = await lobby(port, 4);
    all[0]!.send({ t: "start" });
    await all[3]!.wait((m) => m.phase === "turn");
    all[3]!.close();
    for (const c of all.slice(0, 3)) c.autoplay = true, c.play(c.last!);
    const rev = await all[0]!.waitPhase("reveal", 10000);
    const skipped = rev.reveal.chains.flatMap((c: Msg) => c.entries).filter((e: Msg) => e.skipped);
    expect(skipped.length).toBeGreaterThan(0);
    for (const e of skipped) expect(e.author.name).toBe("P3");
    const me = rev.players.find((p: Msg) => p.name === "P3");
    expect(me.gone).toBe(true);
  }, 15000);

  it("si nadie entrega, el temporizador del servidor cierra el turno", async () => {
    const { port } = await boot();
    const all = await lobby(port, 3);
    all[0]!.send({ t: "settings", settings: { turnSeconds: 1 } });
    await all[0]!.wait((m) => m.settings.turnSeconds === 1);
    all[0]!.send({ t: "start" });
    const rev = await all[0]!.waitPhase("reveal", 8000);
    expect(rev.reveal.chains.flatMap((c: Msg) => c.entries).filter((e: Msg) => e.step > 0).every((e: Msg) => e.skipped)).toBe(true);
  }, 12000);

  it("reglas de sala: solo el anfitrión inicia, mínimo 3, sala llena, código inválido, traspaso de anfitrión", async () => {
    const { port } = await boot();
    const two = await lobby(port, 2);
    two[0]!.send({ t: "start" });
    await new Promise((r) => setTimeout(r, 100));
    expect(two[0]!.errors).toContain("not_enough_players");
    two[1]!.send({ t: "start" });
    await new Promise((r) => setTimeout(r, 100));
    expect(two[1]!.errors).toContain("not_host");

    const bad = await new Client("X", port).connect(); clients.push(bad);
    bad.send({ t: "join", code: "ZZZZZ", name: "X" });
    await new Promise((r) => setTimeout(r, 100));
    expect(bad.errors).toContain("room_not_found");

    // anfitrión se va → pasa al siguiente
    two[0]!.send({ t: "leave" });
    const st = await two[1]!.wait((m) => m.t === "state" && m.hostId === two[1]!.playerId);
    expect(st.players.length).toBe(1);

    // sala llena
    const full = await lobby(port, 3);
    full[0]!.send({ t: "settings", settings: { maxPlayers: 3 } });
    await full[0]!.wait((m) => m.settings.maxPlayers === 3);
    const extra = await new Client("E", port).connect(); clients.push(extra);
    extra.send({ t: "join", code: full[0]!.code, name: "E" });
    await new Promise((r) => setTimeout(r, 100));
    expect(extra.errors).toContain("room_full");

    // unirse con la partida en curso
    full[0]!.send({ t: "start" });
    await full[0]!.waitPhase("turn");
    const late = await new Client("L", port).connect(); clients.push(late);
    late.send({ t: "join", code: full[0]!.code, name: "L" });
    await new Promise((r) => setTimeout(r, 100));
    expect(late.errors).toContain("game_in_progress");
  }, 15000);

  it("el primer mensaje a quien crea, se une o reanuda es joined/resumed (antes que el estado)", async () => {
    const { port } = await boot();
    const host = await new Client("H", port).connect(); clients.push(host);
    host.send({ t: "create", name: "H", lang: "en" });
    await host.waitPhase("lobby");
    expect(JSON.parse(host.raw[0]!).t).toBe("joined");
    const g = await new Client("G", port).connect(); clients.push(g);
    g.send({ t: "join", code: host.code, name: "G" });
    await g.waitPhase("lobby");
    expect(JSON.parse(g.raw[0]!).t).toBe("joined");
    const back = await new Client("H2", port).connect(); clients.push(back);
    back.send({ t: "resume", code: host.code, token: host.token });
    await back.waitPhase("lobby");
    expect(JSON.parse(back.raw[0]!).t).toBe("resumed");
  });

  it("moderación: el anfitrión expulsa (aviso, sin reanudar, sin reentrar) y solo él puede", async () => {
    const { port } = await boot();
    const all = await lobby(port, 3);
    const [host, a, b] = all as [Client, Client, Client];
    a.send({ t: "kick", playerId: b.playerId });
    await new Promise((r) => setTimeout(r, 100));
    expect(a.errors).toContain("not_host");
    host.send({ t: "kick", playerId: host.playerId });          // no puede expulsarse a sí mismo
    host.send({ t: "kick", playerId: "no-existe" });
    await new Promise((r) => setTimeout(r, 100));
    expect(host.errors).toEqual(["bad_request", "bad_request"]);

    host.send({ t: "kick", playerId: b.playerId });
    await host.wait((m) => m.t === "state" && m.players.length === 2);
    await new Promise((r) => setTimeout(r, 100));
    expect(b.raw.some((r) => JSON.parse(r).t === "kicked")).toBe(true);
    // no puede reanudar con su token ni volver a entrar (misma IP)
    const back = await new Client("B2", port).connect(); clients.push(back);
    back.send({ t: "resume", code: host.code, token: b.token });
    const again = await new Client("B3", port).connect(); clients.push(again);
    again.send({ t: "join", code: host.code, name: "B3" });
    await new Promise((r) => setTimeout(r, 150));
    expect(back.errors).toContain("expired");
    expect(again.errors).toContain("banned");
  });

  it("moderación: las denuncias quedan registradas con lo que escribió el denunciado", async () => {
    const reports: any[] = [];
    const { port } = await boot({ onReport: (r: any) => reports.push(r) });
    const all = await lobby(port, 3);
    all.forEach((c) => (c.autoplay = true));
    all[0]!.send({ t: "start" });
    const rev = await all[0]!.waitPhase("reveal");
    const target = all[2]!;
    all[1]!.send({ t: "report", playerId: target.playerId, reason: "offensive_text" });
    await all[1]!.wait(() => all[1]!.raw.some((r) => JSON.parse(r).t === "reported"));
    expect(reports.length).toBe(1);
    const r = reports[0];
    expect(r.reporter.name).toBe("P1");
    expect(r.reported.name).toBe("P2");
    expect(r.reason).toBe("offensive_text");
    expect(r.context.length).toBe(2);
    expect(r.context.some((c: any) => c.type === "guess" && c.text === "T2-P2")).toBe(true);
    expect(rev.reveal.chains.flatMap((c: any) => c.entries).filter((e: any) => e.author.id === target.playerId).length).toBeGreaterThan(0);
    // sin auto-denuncia ni objetivos inexistentes; límite de 5 por jugador
    all[1]!.send({ t: "report", playerId: all[1]!.playerId });
    all[1]!.send({ t: "report", playerId: "x" });
    for (let i = 0; i < 6; i++) all[1]!.send({ t: "report", playerId: target.playerId, reason: "x" });
    await new Promise((r) => setTimeout(r, 200));
    expect(all[1]!.errors.filter((e) => e === "bad_request").length).toBe(2);
    expect(all[1]!.errors).toContain("rate_limited");
    expect(reports.length).toBe(5);
  }, 15000);

  it("rechaza entregas inválidas, duplicadas y de pasos antiguos", async () => {
    const { port } = await boot();
    const all = await lobby(port, 3);
    all[0]!.send({ t: "start" });
    const t = await all[0]!.wait((m) => m.phase === "turn");
    expect(t.turn.kind).toBe("draw");
    all[0]!.send({ t: "submit", step: 1, strokes: [{ c: "nope", w: 1, p: [0, 0] }] });
    all[0]!.send({ t: "submit", step: 99, strokes: [] });
    all[0]!.send({ t: "submit", step: 1, strokes: [] });
    all[0]!.send({ t: "submit", step: 1, strokes: [] });
    await new Promise((r) => setTimeout(r, 150));
    expect(all[0]!.errors).toEqual(["bad_request", "stale_step", "already_submitted"]);
  });
});
