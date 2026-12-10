import { mkdirSync, writeFileSync } from "node:fs";
import { getPool, CATEGORIES, SUPPORTED_LANGS } from "./src/phrases/index.js";

const esc = (s: string) =>
  s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/'/g, "\\'").replace(/"/g, '\\"').replace(/^([@?])/, "\\$1");

for (const lang of SUPPORTED_LANGS) {
  const dir = `../app/src/main/res/${lang === "en" ? "values" : `values-${lang}`}`;
  mkdirSync(dir, { recursive: true });
  const pool = getPool(lang, CATEGORIES, "mixed");
  let xml = `<?xml version="1.0" encoding="utf-8"?>\n<!-- GENERADO por server/scripts-gen-phrases.ts. No editar a mano. -->\n<resources>\n`;
  for (const cat of CATEGORIES) {
    xml += `    <string-array name="phrases_${cat}">\n`;
    for (const p of pool.filter((x) => x.category === cat)) xml += `        <item>${esc(p.text)}</item>\n`;
    xml += `    </string-array>\n`;
  }
  xml += `</resources>\n`;
  writeFileSync(`${dir}/phrases.xml`, xml);
}
console.log("ok", SUPPORTED_LANGS.join(","));
