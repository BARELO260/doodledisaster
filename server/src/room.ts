import { randomBytes } from "node:crypto";
import {
  Chain, Entry, MAX_PLAYERS, MIN_PLAYERS, buildChains, chainForSeat, effectiveSteps,
  kindForStep, sanitizeStrokes, sanitizeText, visibleSource, seatForChainStep,
} from "./engine.js";
import {
  CATEGORIES, Category, DIFFICULTIES, DifficultySetting, getPool, normalizeLang, phraseText,
} from "./phrases/index.js";

export interface Conn {
  send(data: string): void;
  close(): void;
}

export interface Settings {
  maxPlayers: number;
  turnSeconds: number;
  rounds: number;
  difficulty: DifficultySetting;
  categories: Category[];
  /** Pares dibujo+descripción por cadena. 0 = automático (el máximo posible). */
  turnPairs: number;
  /** Idioma de las frases de la sala. */
  lang: string;
}

export interface RoomOptions {
  rng?: () => number;
  /** Margen para reconectar antes de dar a un jugador por ausente. */
  reconnectGraceMs?: number;
  /** Margen extra tras el plazo del turno para absorber latencia de red. */
  submitSlackMs?: number;
  minTurnSeconds?: number;
  /** Tiempo sin ningún jugador conectado antes de cerrar la sala. */
  idleMs?: number;
  onClose?: () => void;
  /** Recibe cada denuncia (por defecto se escribe como una línea JSON en stdout para moderación). */
  onReport?: (report: ReportRecord) => void;
}

export interface ReportRecord {
  type: "report"; ts: string; room: string;
  reporter: { id: string; name: string };
  reported: { id: string; name: string };
  reason: string;
  /** Lo que el denunciado ha escrito/dibujado en la partida actual (texto y nº de trazos), para poder revisarlo. */
  context: { step: number; type: string; text?: string; strokes?: number }[];
}

interface Player {
  id: string;
  token: string;
  name: string;
  avatar: number;
  conn: Conn | null;
  ip: string;
  reports: number;
  connected: boolean;
  /** Abandonó o agotó el margen de reconexión durante la partida. */
  gone: boolean;
  seat: number | null;
  graceTimer?: NodeJS.Timeout;
}

interface Game {
  seats: { id: string; name: string; avatar: number }[];
  chains: Chain[];
  round: number;
  step: number;
  steps: number;
  deadline: number;
  totalMs: number;
  pending: Map<number, Entry>;
  timer?: NodeJS.Timeout;
  revealed: number;
  aborted: boolean;
}

export type Phase = "lobby" | "turn" | "reveal" | "finished";

export class RoomError extends Error {
  constructor(public code: string) { super(code); }
}

export const DEFAULT_SETTINGS = (lang: string): Settings => ({
  maxPlayers: 10, turnSeconds: 60, rounds: 1, difficulty: "mixed",
  categories: [...CATEGORIES], turnPairs: 0, lang: normalizeLang(lang),
});

const clamp = (v: unknown, lo: number, hi: number, fallback: number) =>
  typeof v === "number" && Number.isFinite(v) ? Math.min(hi, Math.max(lo, Math.round(v))) : fallback;

export class Room {
  phase: Phase = "lobby";
  settings: Settings;
  hostId = "";
  private players = new Map<string, Player>();
  private game: Game | null = null;
  private used = new Set<string>();
  private idleTimer?: NodeJS.Timeout;
  /** IPs expulsadas de ESTA sala por el anfitrión (no pueden volver a entrar). */
  private banned = new Set<string>();
  private closed = false;
  private rng: () => number;
  private o: Required<Omit<RoomOptions, "rng" | "onClose" | "onReport">> & Pick<RoomOptions, "onClose" | "onReport">;

  constructor(public readonly code: string, lang: string, opts: RoomOptions = {}) {
    this.rng = opts.rng ?? Math.random;
    this.o = {
      reconnectGraceMs: opts.reconnectGraceMs ?? 30_000,
      submitSlackMs: opts.submitSlackMs ?? 2_000,
      minTurnSeconds: opts.minTurnSeconds ?? 15,
      idleMs: opts.idleMs ?? 5 * 60_000,
      onClose: opts.onClose,
      onReport: opts.onReport,
    };
    this.settings = DEFAULT_SETTINGS(lang);
  }

  // ───────────────────────── Jugadores ─────────────────────────

  get playerCount() { return this.players.size; }

  join(name: string, avatar: number, conn: Conn, ip = "?"): { id: string; token: string } {
    if (ip !== "?" && this.banned.has(ip)) throw new RoomError("banned");
    if (this.phase !== "lobby") throw new RoomError("game_in_progress");
    if (this.players.size >= this.settings.maxPlayers) throw new RoomError("room_full");
    const p: Player = {
      id: randomBytes(6).toString("hex"), token: randomBytes(18).toString("hex"),
      name: this.uniqueName(cleanName(name)), avatar: clamp(avatar, 0, 11, 0),
      conn, ip, reports: 0, connected: true, gone: false, seat: null,
    };
    this.players.set(p.id, p);
    if (!this.hostId) this.hostId = p.id;
    this.cancelIdle();
    // El estado lo emite quien llama (server.ts) tras enviar `joined`, para que el cliente conozca sus credenciales antes.
    return { id: p.id, token: p.token };
  }

  resume(token: string, conn: Conn): { id: string } {
    const p = [...this.players.values()].find((x) => x.token === token);
    if (!p || p.gone) throw new RoomError("expired");
    if (p.conn && p.conn !== conn) { try { p.conn.close(); } catch { /* ya cerrada */ } }
    clearTimeout(p.graceTimer);
    p.conn = conn; p.connected = true;
    this.cancelIdle();
    // El estado lo emite quien llama tras enviar `resumed`.
    return { id: p.id };
  }

  disconnect(playerId: string, conn: Conn) {
    const p = this.players.get(playerId);
    if (!p || p.conn !== conn) return; // conexión antigua, ya sustituida
    p.conn = null; p.connected = false;
    if (this.hostId === p.id) this.transferHost();
    clearTimeout(p.graceTimer);
    p.graceTimer = setTimeout(() => this.drop(p.id), this.o.reconnectGraceMs);
    if (![...this.players.values()].some((x) => x.connected)) this.startIdle();
    this.broadcast();
  }

  /** Abandono voluntario o fin del margen de reconexión. */
  drop(playerId: string) {
    const p = this.players.get(playerId);
    if (!p || this.closed) return;
    clearTimeout(p.graceTimer);
    p.connected = false; p.conn = null;
    if (this.phase === "lobby") this.players.delete(p.id);
    else p.gone = true;
    if (this.hostId === p.id) this.transferHost();
    const alive = [...this.players.values()].filter((x) => !x.gone);
    if (alive.length === 0) return this.close();
    if (this.phase === "turn") {
      if (alive.length < 2) this.abortGame();
      else this.checkStepComplete();
    }
    this.broadcast();
  }

  /** El anfitrión expulsa a un jugador: se le avisa, se cierra su conexión y no puede volver (reanudar ni reentrar desde la misma IP). */
  kick(by: string, targetId: unknown) {
    this.requireHost(by);
    const t = typeof targetId === "string" ? this.players.get(targetId) : undefined;
    if (!t || t.id === by) throw new RoomError("bad_request");
    if (t.ip !== "?") this.banned.add(t.ip);
    const conn = t.conn;
    try { conn?.send(JSON.stringify({ t: "kicked" })); } catch { /* ya desconectado */ }
    this.drop(t.id);
    try { conn?.close(); } catch { /* nada */ }
  }

  /** Denuncia a un jugador. Queda registrada junto con lo que ha escrito/dibujado en la partida actual. */
  report(by: string, targetId: unknown, reason: unknown) {
    const me = this.players.get(by);
    const t = typeof targetId === "string" ? this.players.get(targetId) : undefined;
    if (!me || !t || t.id === by) throw new RoomError("bad_request");
    if (me.reports >= 5) throw new RoomError("rate_limited");
    me.reports++;
    const g = this.game;
    const context: ReportRecord["context"] = [];
    if (g && t.seat !== null) {
      for (const c of g.chains) for (const e of c.entries) {
        if (e.authorSeat === t.seat) context.push({ step: e.step, type: e.type, text: e.text, strokes: e.strokes?.length });
      }
    }
    const rec: ReportRecord = {
      type: "report", ts: new Date().toISOString(), room: this.code,
      reporter: { id: me.id, name: me.name }, reported: { id: t.id, name: t.name },
      reason: typeof reason === "string" ? reason.replace(/\s+/g, " ").trim().slice(0, 200) : "", context,
    };
    (this.o.onReport ?? ((r) => console.log(JSON.stringify(r))))(rec);
    try { me.conn?.send(JSON.stringify({ t: "reported" })); } catch { /* nada */ }
  }

  private transferHost() {
    const all = [...this.players.values()].filter((x) => !x.gone);
    const next = all.find((x) => x.connected) ?? all[0];
    this.hostId = next?.id ?? "";
  }

  private uniqueName(base: string) {
    const taken = new Set([...this.players.values()].map((p) => p.name.toLowerCase()));
    if (!taken.has(base.toLowerCase())) return base;
    for (let i = 2; ; i++) {
      const n = `${base.slice(0, 13)} ${i}`;
      if (!taken.has(n.toLowerCase())) return n;
    }
  }

  // ───────────────────────── Acciones ─────────────────────────

  private requireHost(id: string) { if (id !== this.hostId) throw new RoomError("not_host"); }

  updateSettings(by: string, patch: Record<string, unknown>) {
    this.requireHost(by);
    if (this.phase !== "lobby") throw new RoomError("bad_phase");
    const s = this.settings;
    s.maxPlayers = clamp(patch.maxPlayers ?? s.maxPlayers, Math.max(MIN_PLAYERS, this.players.size), MAX_PLAYERS, s.maxPlayers);
    s.turnSeconds = clamp(patch.turnSeconds ?? s.turnSeconds, this.o.minTurnSeconds, 180, s.turnSeconds);
    s.rounds = clamp(patch.rounds ?? s.rounds, 1, 5, s.rounds);
    s.turnPairs = clamp(patch.turnPairs ?? s.turnPairs, 0, 4, s.turnPairs);
    if (patch.difficulty === "mixed" || (DIFFICULTIES as readonly unknown[]).includes(patch.difficulty)) {
      s.difficulty = patch.difficulty as DifficultySetting;
    }
    if (Array.isArray(patch.categories)) {
      const cats = CATEGORIES.filter((c) => (patch.categories as unknown[]).includes(c));
      if (cats.length > 0) s.categories = cats;
    }
    if (typeof patch.lang === "string") s.lang = normalizeLang(patch.lang);
    this.broadcast();
  }

  start(by: string) {
    this.requireHost(by);
    if (this.phase !== "lobby") throw new RoomError("bad_phase");
    const ready = [...this.players.values()].filter((p) => p.connected && !p.gone);
    if (ready.length < MIN_PLAYERS) throw new RoomError("not_enough_players");
    // Quien no está conectado queda fuera de la partida.
    for (const p of [...this.players.values()]) if (!p.connected) this.players.delete(p.id);
    const order = this.shuffle(ready);
    order.forEach((p, i) => (p.seat = i));
    this.used.clear();
    this.game = {
      seats: order.map((p) => ({ id: p.id, name: p.name, avatar: p.avatar })),
      chains: [], round: 0, step: 0,
      steps: effectiveSteps(order.length, this.settings.turnPairs),
      deadline: 0, totalMs: 0, pending: new Map(), revealed: 0, aborted: false,
    };
    this.startRound();
  }

  private startRound() {
    const g = this.game!;
    const n = g.seats.length;
    g.chains = buildChains(this.dealPhrases(n));
    this.beginStep(1);
  }

  private dealPhrases(n: number) {
    const lang = this.settings.lang;
    const pool = getPool(lang, this.settings.categories, this.settings.difficulty);
    const pick: { id: string; text: string }[] = [];
    const take = (list: typeof pool) => {
      for (const it of this.shuffle(list)) {
        if (pick.length >= n) return;
        if (!pick.some((x) => x.id === it.id)) pick.push({ id: it.id, text: it.text });
      }
    };
    take(pool.filter((x) => !this.used.has(x.id)));
    take(pool);
    take(getPool(lang, CATEGORIES, "mixed"));
    for (const p of pick) this.used.add(p.id);
    return this.shuffle(pick);
  }

  private beginStep(step: number) {
    const g = this.game!;
    g.step = step;
    g.pending = new Map();
    g.totalMs = this.settings.turnSeconds * 1000;
    g.deadline = Date.now() + g.totalMs;
    this.phase = "turn";
    clearTimeout(g.timer);
    g.timer = setTimeout(() => this.finishStep(), g.totalMs + this.o.submitSlackMs);
    // Los ausentes no entregan nada: se contabilizan al cerrar el paso.
    this.checkStepComplete();
    if (this.phase === "turn" && this.game === g && g.step === step) this.broadcast();
  }

  submit(playerId: string, step: unknown, payload: { strokes?: unknown; text?: unknown }) {
    const g = this.game;
    const p = this.players.get(playerId);
    if (!g || !p || this.phase !== "turn" || p.seat === null || p.gone) throw new RoomError("bad_phase");
    if (step !== g.step) throw new RoomError("stale_step");
    if (g.pending.has(p.seat)) throw new RoomError("already_submitted");
    if (Date.now() > g.deadline + this.o.submitSlackMs) throw new RoomError("too_late");
    const kind = kindForStep(g.step);
    const entry: Entry = { step: g.step, type: kind, authorSeat: p.seat };
    if (kind === "draw") {
      const strokes = sanitizeStrokes(payload.strokes);
      if (!strokes) throw new RoomError("bad_request");
      entry.strokes = strokes;
    } else {
      const text = sanitizeText(payload.text);
      if (!text) throw new RoomError("bad_request");
      entry.text = text;
    }
    g.pending.set(p.seat, entry);
    this.checkStepComplete();
    if (this.phase === "turn" && this.game === g && g.step === step) this.broadcast();
  }

  private checkStepComplete() {
    const g = this.game;
    if (!g || this.phase !== "turn") return;
    const waiting = g.seats.some((s, seat) => {
      const p = this.players.get(s.id);
      return p && !p.gone && !g.pending.has(seat);
    });
    if (!waiting) this.finishStep();
  }

  private finishStep() {
    const g = this.game;
    if (!g || this.phase !== "turn") return;
    clearTimeout(g.timer);
    const n = g.seats.length;
    const kind = kindForStep(g.step);
    for (let seat = 0; seat < n; seat++) {
      const entry: Entry = g.pending.get(seat) ?? { step: g.step, type: kind, authorSeat: seat, skipped: true };
      g.chains[chainForSeat(seat, g.step, n)]!.entries.push(entry);
    }
    if (g.step < g.steps) this.beginStep(g.step + 1);
    else this.endRound();
  }

  private abortGame() {
    const g = this.game!;
    clearTimeout(g.timer);
    g.aborted = true;
    // Descarta el paso en curso: solo se muestra lo completado.
    this.endRound();
  }

  private endRound() {
    const g = this.game!;
    clearTimeout(g.timer);
    this.phase = "reveal";
    g.revealed = 0;
    this.broadcast();
  }

  reveal(by: string, action: unknown) {
    this.requireHost(by);
    const g = this.game;
    if (!g || this.phase !== "reveal") throw new RoomError("bad_phase");
    const total = g.chains.reduce((a, c) => a + c.entries.length, 0);
    if (action === "next") g.revealed = Math.min(total, g.revealed + 1);
    else if (action === "all") g.revealed = total;
    else throw new RoomError("bad_request");
    this.broadcast();
  }

  nextRound(by: string) {
    this.requireHost(by);
    const g = this.game;
    if (!g || this.phase !== "reveal") throw new RoomError("bad_phase");
    if (!g.aborted && g.round + 1 < this.settings.rounds) {
      g.round += 1;
      this.startRound();
    } else {
      this.phase = "finished";
      this.broadcast();
    }
  }

  playAgain(by: string) {
    this.requireHost(by);
    if (this.phase !== "finished" && this.phase !== "reveal") throw new RoomError("bad_phase");
    clearTimeout(this.game?.timer);
    this.game = null;
    this.phase = "lobby";
    for (const p of [...this.players.values()]) {
      if (p.gone) this.players.delete(p.id);
      else p.seat = null;
    }
    this.broadcast();
  }

  // ───────────────────────── Vistas ─────────────────────────

  private view(p: Player) {
    const g = this.game;
    const base: Record<string, unknown> = {
      t: "state", code: this.code, phase: this.phase, hostId: this.hostId,
      you: { id: p.id, seat: p.seat, isHost: p.id === this.hostId },
      settings: this.settings,
      players: [...this.players.values()].map((q) => ({
        id: q.id, name: q.name, avatar: q.avatar, connected: q.connected, gone: q.gone,
        isHost: q.id === this.hostId,
        submitted: this.phase === "turn" && g && q.seat !== null ? g.pending.has(q.seat) : false,
      })),
    };
    if (g && this.phase === "turn" && p.seat !== null && !p.gone) {
      // ÚNICO contenido secreto que sale del servidor durante un turno: la entrada previa.
      const src = visibleSource(g.chains, p.seat, g.step);
      base.turn = {
        round: g.round + 1, rounds: this.settings.rounds, step: g.step, steps: g.steps,
        kind: kindForStep(g.step), totalMs: g.totalMs,
        remainingMs: Math.max(0, g.deadline - Date.now()),
        submitted: g.pending.has(p.seat),
        source: { type: src.type, text: src.text, strokes: src.strokes, skipped: src.skipped },
      };
    }
    if (g && (this.phase === "reveal" || this.phase === "finished")) {
      base.game = { round: g.round + 1, rounds: this.settings.rounds, aborted: g.aborted };
    }
    if (g && this.phase === "reveal") {
      base.reveal = {
        revealed: g.revealed,
        isLastRound: g.aborted || g.round + 1 >= this.settings.rounds,
        chains: g.chains.map((c) => ({
          index: c.index,
          entries: c.entries.map((e) => {
            const seat = e.authorSeat === null ? null : g.seats[e.authorSeat];
            return {
              step: e.step, type: e.type, text: e.text, strokes: e.strokes, skipped: e.skipped ?? false,
              author: seat ? { id: seat.id, name: seat.name, avatar: seat.avatar }
                : (() => { const s = g.seats[seatForChainStep(c.index, 0, g.seats.length)]!; return { id: s.id, name: s.name, avatar: s.avatar }; })(),
            };
          }),
        })),
      };
    }
    return base;
  }

  broadcast() {
    if (this.closed) return;
    for (const p of this.players.values()) {
      if (!p.conn) continue;
      try { p.conn.send(JSON.stringify(this.view(p))); } catch { /* se limpiará en close */ }
    }
  }

  /** Para pruebas y para el cierre limpio. */
  get connectedCount() { return [...this.players.values()].filter((p) => p.connected).length; }

  // ───────────────────────── Ciclo de vida ─────────────────────────

  private startIdle() {
    this.cancelIdle();
    this.idleTimer = setTimeout(() => this.close(), this.o.idleMs);
  }
  private cancelIdle() { clearTimeout(this.idleTimer); }

  close() {
    if (this.closed) return;
    this.closed = true;
    this.cancelIdle();
    clearTimeout(this.game?.timer);
    for (const p of this.players.values()) {
      clearTimeout(p.graceTimer);
      try { p.conn?.close(); } catch { /* nada */ }
    }
    this.o.onClose?.();
  }

  private shuffle<T>(arr: readonly T[]): T[] {
    const a = [...arr];
    for (let i = a.length - 1; i > 0; i--) {
      const j = Math.floor(this.rng() * (i + 1));
      [a[i], a[j]] = [a[j]!, a[i]!];
    }
    return a;
  }
}

function cleanName(raw: unknown): string {
  // eslint-disable-next-line no-control-regex
  const s = typeof raw === "string" ? raw.replace(/[\u0000-\u001F\u007F]/g, "").replace(/\s+/g, " ").trim() : "";
  const cut = [...s].slice(0, 16).join("");
  return cut.length > 0 ? cut : "Player";
}

export { phraseText };
