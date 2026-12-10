/**
 * Reglas puras del juego (sin red, sin temporizadores). Fuente de verdad que
 * el cliente Android replica en Kotlin; los vectores de prueba se exportan a
 * ../core/engine-vectors.json para validar ambas implementaciones.
 */
export const MIN_PLAYERS = 3;
export const MAX_PLAYERS = 10;

export type StepKind = "phrase" | "draw" | "guess";

export interface Stroke {
  /** Color "#RRGGBB". El borrador es simplemente blanco "#FFFFFF". */
  c: string;
  /** Grosor como fracción del lado del lienzo (lienzo cuadrado 1:1). */
  w: number;
  /** Puntos aplanados x0,y0,x1,y1,... normalizados a 0..1. */
  p: number[];
}

export interface Entry {
  step: number;
  type: StepKind;
  /** Asiento del autor; null para la frase inicial repartida por el sistema. */
  authorSeat: number | null;
  phraseId?: string;
  text?: string;
  strokes?: Stroke[];
  /** true si el jugador no entregó nada (tiempo agotado o abandono). */
  skipped?: boolean;
}

export interface Chain {
  /** Índice de cadena = asiento del jugador que "recibió" la frase. */
  index: number;
  entries: Entry[];
}

export function kindForStep(step: number): StepKind {
  if (step === 0) return "phrase";
  return step % 2 === 1 ? "draw" : "guess";
}

/** Pasos jugables (sin contar la frase). Siempre par, para terminar en texto. */
export function effectiveSteps(players: number, pairs: number): number {
  if (players < MIN_PLAYERS) throw new Error("not enough players");
  const maxPairs = Math.floor((players - 1) / 2);
  const p = pairs > 0 ? Math.min(pairs, maxPairs) : maxPairs;
  return p * 2;
}

export function maxPairsFor(players: number): number {
  return Math.floor((players - 1) / 2);
}

/** Cadena sobre la que trabaja el asiento `seat` en el paso `step`. */
export function chainForSeat(seat: number, step: number, n: number): number {
  return (((seat - step) % n) + n) % n;
}

/** Asiento que ejecuta el paso `step` de la cadena `chain`. */
export function seatForChainStep(chain: number, step: number, n: number): number {
  return (chain + step) % n;
}

export interface Assignment {
  seat: number;
  chain: number;
  kind: StepKind;
}

export function planStep(n: number, step: number): Assignment[] {
  if (step < 1) throw new Error("step must be >= 1");
  const out: Assignment[] = [];
  for (let seat = 0; seat < n; seat++) {
    out.push({ seat, chain: chainForSeat(seat, step, n), kind: kindForStep(step) });
  }
  return out;
}

export function buildChains(phrases: { id: string; text: string }[]): Chain[] {
  return phrases.map((ph, i) => ({
    index: i,
    entries: [{ step: 0, type: "phrase", authorSeat: null, phraseId: ph.id, text: ph.text }],
  }));
}

/**
 * Lo ÚNICO que un asiento puede ver en un paso: la entrada inmediatamente
 * anterior de su cadena (nunca la frase original salvo en el paso 1).
 */
export function visibleSource(chains: Chain[], seat: number, step: number): Entry {
  const chain = chains[chainForSeat(seat, step, chains.length)];
  const e = chain?.entries[step - 1];
  if (!e) throw new Error("source entry missing");
  return e;
}

/** Puntos de un dibujo: límites defensivos para el servidor. */
export const LIMITS = {
  maxStrokes: 400,
  maxPointsTotal: 20000,
  maxTextLength: 140,
  minStrokeWidth: 0.002,
  maxStrokeWidth: 0.2,
};

export function sanitizeStrokes(input: unknown): Stroke[] | null {
  if (!Array.isArray(input) || input.length > LIMITS.maxStrokes) return null;
  let total = 0;
  const out: Stroke[] = [];
  for (const s of input) {
    if (typeof s !== "object" || s === null) return null;
    const { c, w, p } = s as Record<string, unknown>;
    if (typeof c !== "string" || !/^#[0-9A-Fa-f]{6}$/.test(c)) return null;
    if (typeof w !== "number" || !Number.isFinite(w)) return null;
    if (!Array.isArray(p) || p.length < 2 || p.length % 2 !== 0) return null;
    total += p.length / 2;
    if (total > LIMITS.maxPointsTotal) return null;
    const pts: number[] = [];
    for (const v of p) {
      if (typeof v !== "number" || !Number.isFinite(v)) return null;
      pts.push(Math.min(1, Math.max(0, Math.round(v * 10000) / 10000)));
    }
    out.push({
      c: c.toUpperCase(),
      w: Math.min(LIMITS.maxStrokeWidth, Math.max(LIMITS.minStrokeWidth, w)),
      p: pts,
    });
  }
  return out;
}

export function sanitizeText(input: unknown): string | null {
  if (typeof input !== "string") return null;
  // Elimina caracteres de control; colapsa espacios.
  // eslint-disable-next-line no-control-regex
  const t = input.replace(/[\u0000-\u001F\u007F]/g, " ").replace(/\s+/g, " ").trim();
  if (t.length === 0 || t.length > LIMITS.maxTextLength) return null;
  return t;
}
