import { appendFile } from "node:fs/promises";
import type { ReportRecord } from "./room.js";

export interface ReportSinkOptions {
  /** Archivo JSONL donde se acumulan las denuncias (una por línea). */
  file?: string;
  /** URL de un webhook (Discord, Slack o tu propio endpoint) que recibe un POST por denuncia. */
  webhookUrl?: string;
  fetchImpl?: typeof fetch;
  log?: (line: string) => void;
  timeoutMs?: number;
}

/** Resumen legible; `text` (Slack) y `content` (Discord) llevan lo mismo para que valga cualquiera de los dos. */
export function summarize(r: ReportRecord): string {
  const said = r.context.filter((c) => c.text).map((c) => `“${c.text}”`).join(" · ");
  const drew = r.context.filter((c) => c.strokes !== undefined).length;
  return `🚩 Doodle Disaster · sala ${r.room} · ${r.reporter.name} denunció a ${r.reported.name} (${r.reason || "sin motivo"})` +
    (said ? ` · escribió: ${said.slice(0, 600)}` : "") + (drew ? ` · ${drew} dibujo(s)` : "");
}

export function createReportSink(opts: ReportSinkOptions = {}): (r: ReportRecord) => void {
  const log = opts.log ?? ((l: string) => console.log(l));
  const doFetch = opts.fetchImpl ?? fetch;
  return (r) => {
    log(JSON.stringify(r)); // siempre queda en el log del servidor
    if (opts.file) appendFile(opts.file, JSON.stringify(r) + "\n").catch((e) => console.error("report file error", e));
    if (opts.webhookUrl) {
      const text = summarize(r);
      const ctl = new AbortController();
      const t = setTimeout(() => ctl.abort(), opts.timeoutMs ?? 5000);
      doFetch(opts.webhookUrl, {
        method: "POST", headers: { "content-type": "application/json" }, signal: ctl.signal,
        body: JSON.stringify({ text, content: text.slice(0, 1900), report: r }),
      }).catch((e) => console.error("report webhook error", String(e))).finally(() => clearTimeout(t));
    }
  };
}
