import { es } from "./es.js";
import { en } from "./en.js";
import { pt } from "./pt.js";
import { fr } from "./fr.js";
import { de } from "./de.js";

export const CATEGORIES = ["animals", "absurd", "movies", "food", "objects", "characters", "everyday"] as const;
export type Category = (typeof CATEGORIES)[number];
export const DIFFICULTIES = ["easy", "medium", "hard"] as const;
export type Difficulty = (typeof DIFFICULTIES)[number];
export type DifficultySetting = Difficulty | "mixed";

/** Por categoría: [easy1, easy2, medium1, medium2, hard1, hard2]. Mismo orden en todos los idiomas. */
export type LangPack = readonly (readonly [string, string, string, string, string, string])[];

const PACKS: Record<string, LangPack> = { es, en, pt, fr, de };
export const SUPPORTED_LANGS = Object.keys(PACKS);

export interface PhraseItem {
  id: string;
  text: string;
  category: Category;
  difficulty: Difficulty;
}

export function normalizeLang(lang: string | undefined): string {
  const base = (lang ?? "en").toLowerCase().split(/[-_]/)[0] ?? "en";
  return PACKS[base] ? base : "en";
}

export function getPool(lang: string, categories: readonly Category[], difficulty: DifficultySetting): PhraseItem[] {
  const pack = PACKS[normalizeLang(lang)]!;
  const out: PhraseItem[] = [];
  CATEGORIES.forEach((cat, ci) => {
    if (!categories.includes(cat)) return;
    DIFFICULTIES.forEach((diff, di) => {
      if (difficulty !== "mixed" && difficulty !== diff) return;
      for (let k = 0; k < 2; k++) {
        out.push({ id: `${cat}.${diff}.${k}`, text: pack[ci]![di * 2 + k]!, category: cat, difficulty: diff });
      }
    });
  });
  return out;
}

/** Texto de una frase por id en un idioma (para repartir frases en el idioma de la sala). */
export function phraseText(lang: string, id: string): string | undefined {
  const [cat, diff, k] = id.split(".");
  const ci = CATEGORIES.indexOf(cat as Category);
  const di = DIFFICULTIES.indexOf(diff as Difficulty);
  if (ci < 0 || di < 0 || (k !== "0" && k !== "1")) return undefined;
  return PACKS[normalizeLang(lang)]![ci]![di * 2 + Number(k)];
}
