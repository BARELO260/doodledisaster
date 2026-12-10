import { describe, it, expect } from "vitest";
import { writeFileSync, mkdirSync } from "node:fs";
import {
  chainForSeat, seatForChainStep, effectiveSteps, planStep, kindForStep, buildChains,
  visibleSource, sanitizeStrokes, sanitizeText, Entry,
} from "./engine.js";
import { getPool, CATEGORIES, SUPPORTED_LANGS, phraseText } from "./phrases/index.js";

describe("engine", () => {
  for (const n of [3, 4, 5, 6, 7, 8, 9, 10]) {
    it(`N=${n}: cada paso es una permutación y nadie repite cadena`, () => {
      const steps = effectiveSteps(n, 0);
      expect(steps % 2).toBe(0);
      expect(steps).toBeGreaterThanOrEqual(2);
      const seen = Array.from({ length: n }, () => new Set<number>());
      for (let step = 1; step <= steps; step++) {
        const plan = planStep(n, step);
        expect(new Set(plan.map((a) => a.chain)).size).toBe(n);
        for (const a of plan) {
          expect(seen[a.seat]!.has(a.chain)).toBe(false);
          seen[a.seat]!.add(a.chain);
          expect(seatForChainStep(a.chain, step, n)).toBe(a.seat);
          // Nadie trabaja sobre su propia cadena (la que recibió la frase).
          expect(a.chain).not.toBe(a.seat);
        }
      }
    });
  }

  it("alterna dibujo/descripción y termina siempre en descripción", () => {
    expect(kindForStep(0)).toBe("phrase");
    expect(kindForStep(1)).toBe("draw");
    expect(kindForStep(2)).toBe("guess");
    for (let n = 3; n <= 10; n++) expect(kindForStep(effectiveSteps(n, 0))).toBe("guess");
  });

  it("turnPairs limita los pasos", () => {
    expect(effectiveSteps(10, 1)).toBe(2);
    expect(effectiveSteps(10, 3)).toBe(6);
    expect(effectiveSteps(10, 99)).toBe(8);
    expect(effectiveSteps(3, 4)).toBe(2);
  });

  it("visibleSource solo devuelve la entrada inmediatamente anterior", () => {
    const n = 4;
    const chains = buildChains([0, 1, 2, 3].map((i) => ({ id: `p${i}`, text: `frase ${i}` })));
    const steps = effectiveSteps(n, 0);
    for (let step = 1; step <= steps; step++) {
      for (let seat = 0; seat < n; seat++) {
        const src = visibleSource(chains, seat, step);
        expect(src.step).toBe(step - 1);
      }
      for (const a of planStep(n, step)) {
        const e: Entry = { step, type: a.kind, authorSeat: a.seat, text: `s${step}c${a.chain}` };
        chains[a.chain]!.entries.push(e);
      }
    }
    // En el paso 2 nadie ve texto de frase original.
    const c = chainForSeat(0, 2, n);
    expect(chains[c]!.entries[1]!.type).toBe("draw");
  });

  it("sanitiza trazos y texto", () => {
    expect(sanitizeStrokes([{ c: "#ff0000", w: 0.01, p: [0, 0, 2, -1] }])![0]!.p).toEqual([0, 0, 1, 0]);
    expect(sanitizeStrokes([{ c: "red", w: 0.01, p: [0, 0] }])).toBeNull();
    expect(sanitizeStrokes([{ c: "#000000", w: 0.01, p: [0] }])).toBeNull();
    expect(sanitizeStrokes("x")).toBeNull();
    expect(sanitizeText("  hola \n\n mundo ")).toBe("hola mundo");
    expect(sanitizeText("")).toBeNull();
    expect(sanitizeText("x".repeat(141))).toBeNull();
  });

  it("todos los idiomas tienen 42 frases no vacías y alineadas", () => {
    for (const lang of SUPPORTED_LANGS) {
      const pool = getPool(lang, CATEGORIES, "mixed");
      expect(pool.length).toBe(42);
      for (const p of pool) {
        expect(p.text.trim().length).toBeGreaterThan(3);
        expect(phraseText(lang, p.id)).toBe(p.text);
      }
    }
    expect(SUPPORTED_LANGS.sort()).toEqual(["de", "en", "es", "fr", "pt"]);
  });

  it("exporta vectores para validar la implementación Kotlin", () => {
    const vectors: Record<string, { steps: number; plan: number[][] }> = {};
    for (let n = 3; n <= 10; n++) {
      const steps = effectiveSteps(n, 0);
      const plan: number[][] = [];
      for (let s = 1; s <= steps; s++) plan.push(planStep(n, s).map((a) => a.chain));
      vectors[String(n)] = { steps, plan };
    }
    mkdirSync("../core-vectors", { recursive: true });
    writeFileSync("../core-vectors/engine-vectors.json", JSON.stringify(vectors, null, 1));
  });
});
