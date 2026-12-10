import { createGameServer } from "./server.js";
import { createReportSink } from "./reports.js";

const port = Number(process.env.PORT ?? 8080);
// Moderación: REPORTS_FILE (JSONL) y/o REPORT_WEBHOOK_URL (Discord/Slack/propio). Sin ellos, las denuncias solo van al log.
const onReport = createReportSink({ file: process.env.REPORTS_FILE, webhookUrl: process.env.REPORT_WEBHOOK_URL });
const server = createGameServer({ port, room: { onReport } });
server.listen(port).then((p) => console.log(`Doodle Disaster server listening on :${p}`));

for (const sig of ["SIGINT", "SIGTERM"] as const) {
  process.on(sig, () => { server.close().finally(() => process.exit(0)); });
}
