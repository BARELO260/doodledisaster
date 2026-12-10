import { mkdirSync, writeFileSync } from "node:fs";
import strings, { LANGS } from "./strings.mjs";

const esc = (s) => s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;")
  .replace(/\\/g, "\\\\").replace(/'/g, "\\'").replace(/"/g, '\\"').replace(/^([@?])/, "\\$1");
const ph = (s) => (s.match(/%\d\$[sd]/g) ?? []).sort().join(",");

let errors = 0;
for (const [key, vals] of Object.entries(strings)) {
  if (!/^[a-z][a-z0-9_]*$/.test(key)) { console.error(`bad key ${key}`); errors++; }
  if (vals.length !== LANGS.length) { console.error(`${key}: expected ${LANGS.length} translations, got ${vals.length}`); errors++; continue; }
  vals.forEach((v, i) => { if (typeof v !== "string" || v.trim() === "") { console.error(`${key}[${LANGS[i]}] empty`); errors++; } });
  const base = ph(vals[0]);
  vals.forEach((v, i) => { if (ph(v) !== base) { console.error(`${key}[${LANGS[i]}] placeholders differ: "${ph(v)}" vs "${base}"`); errors++; } });
}
if (errors) { console.error(`${errors} error(s)`); process.exit(1); }

LANGS.forEach((lang, i) => {
  const dir = `app/src/main/res/${lang === "en" ? "values" : `values-${lang}`}`;
  mkdirSync(dir, { recursive: true });
  let xml = `<?xml version="1.0" encoding="utf-8"?>\n<!-- GENERADO por i18n/generate.mjs. No editar a mano: edita i18n/strings.mjs -->\n<resources>\n`;
  for (const [key, vals] of Object.entries(strings)) {
    const translatable = key === "app_name" ? "" : "";
    xml += `    <string name="${key}"${translatable}>${esc(vals[i])}</string>\n`;
  }
  writeFileSync(`${dir}/strings.xml`, xml + `</resources>\n`);
});
console.log(`ok: ${Object.keys(strings).length} strings x ${LANGS.length} languages`);
