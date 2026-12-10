import { describe, it, expect } from "vitest";
import { createServer } from "node:http";
import { mkdtempSync, readFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { createReportSink, summarize } from "./reports.js";
import type { ReportRecord } from "./room.js";

const rec: ReportRecord = {
  type: "report", ts: "2026-12-08T10:00:00.000Z", room: "ABCDE",
  reporter: { id: "r1", name: "Ana" }, reported: { id: "t1", name: "Bob" }, reason: "offensive_text",
  context: [{ step: 2, type: "guess", text: "algo feo" }, { step: 1, type: "draw", strokes: 3 }],
};
const waitFor = async (cond: () => boolean, ms = 3000) => { const end = Date.now() + ms; while (Date.now() < end && !cond()) await new Promise((r) => setTimeout(r, 20)); return cond(); };

describe("sumidero de denuncias", () => {
  it("resumen legible con lo escrito y los dibujos", () => {
    const t = summarize(rec);
    expect(t).toContain("sala ABCDE");
    expect(t).toContain("Ana denunció a Bob");
    expect(t).toContain("algo feo");
    expect(t).toContain("1 dibujo(s)");
  });

  it("escribe en log, archivo JSONL y webhook (Slack y Discord)", async () => {
    const received: any[] = [];
    const http = createServer((req, res) => {
      let b = ""; req.on("data", (d) => (b += d)); req.on("end", () => { received.push({ ct: req.headers["content-type"], body: JSON.parse(b) }); res.end("ok"); });
    });
    await new Promise<void>((r) => http.listen(0, r));
    const port = (http.address() as any).port;
    const dir = mkdtempSync(join(tmpdir(), "dd-"));
    const file = join(dir, "reports.jsonl");
    const logged: string[] = [];
    const sink = createReportSink({ file, webhookUrl: `http://127.0.0.1:${port}/hook`, log: (l) => logged.push(l) });
    sink(rec); sink({ ...rec, room: "ZZZZZ" });
    expect(await waitFor(() => received.length === 2)).toBe(true);
    await waitFor(() => { try { return readFileSync(file, "utf8").trim().split("\n").length === 2; } catch { return false; } });
    http.close();
    expect(logged.length).toBe(2);
    expect(JSON.parse(logged[0]!).reported.name).toBe("Bob");
    const lines = readFileSync(file, "utf8").trim().split("\n").map((l) => JSON.parse(l));
    expect(lines.map((l) => l.room).sort()).toEqual(["ABCDE", "ZZZZZ"]);
    expect(received[0].ct).toBe("application/json");
    expect(received[0].body.text).toBe(received[0].body.content);
    expect(received[0].body.report.reported.id).toBe("t1");
  });

  it("un webhook caído no rompe el servidor ni pierde el log", async () => {
    const logged: string[] = [];
    const sink = createReportSink({ webhookUrl: "http://127.0.0.1:1/x", log: (l) => logged.push(l), timeoutMs: 500 });
    expect(() => sink(rec)).not.toThrow();
    expect(logged.length).toBe(1);
    await new Promise((r) => setTimeout(r, 300));
  });
});
