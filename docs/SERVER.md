# Servidor online (server/)

Servidor de WebSocket autoritativo en Node.js + TypeScript. **No hay claves ni secretos**: el cliente solo
necesita la URL. Todo el estado vive en memoria.

## Qué garantiza
- El servidor reparte las frases y decide quién ve qué: durante un turno cada jugador recibe **solo la entrada
  anterior de su cadena**. Las cadenas completas se envían únicamente en la revelación.
- Valida cada mensaje (tipo, paso, tamaño de trazos y texto), controla los temporizadores y cierra el turno
  aunque nadie entregue.
- Reconexión con token (30 s de margen); si no vuelve, queda como ausente y sus turnos se omiten.
  El anfitrión pasa al siguiente conectado.
- Límites: 512 KB por mensaje, 30 mensajes/s por conexión, 10 intentos fallidos de unirse por minuto y IP.

## Ejecutar en local
```
cd server
npm install
npm test          # 26 pruebas (motor + partidas completas con clientes WebSocket reales)
npm run dev       # escucha en :8080
```
Emulador Android → `ws://10.0.2.2:8080` (valor por defecto en builds de depuración).
Móvil físico en la misma wifi → `-PSERVER_URL=ws://IP_DE_TU_PC:8080` (solo debug).

## Despliegue (Docker)
```
cd server
docker build -t doodle-server .
docker run -p 8080:8080 doodle-server
```
(`Dockerfile` escrito pero **no probado** en este entorno.) Variables: `PORT` (por defecto 8080).
Comprobación de salud: `GET /health`.

El juego **exige TLS en producción** (`wss://`): ponlo detrás de un proxy/plataforma que termine HTTPS
(Fly.io, Railway, Render, Cloud Run, nginx/Caddy). Las plataformas anteriores soportan WebSocket, pero revisa
sus límites de conexión y de duración antes de elegir. Si el proxy añade `x-forwarded-for`, el límite por IP lo
usa (confía en que tu proxy lo sobrescriba; no lo expongas directo a Internet con ese encabezado sin filtrar).

Build de release de la app: `-PSERVER_URL_RELEASE=wss://tu-servidor.ejemplo`. Sin él, el modo online avisa de que
no hay servidor (nunca se publica con localhost).

## Moderación: dónde llegan las denuncias
Cada denuncia se escribe en el log (una línea JSON con `"type":"report"`). Además, por variables de entorno:
- `REPORTS_FILE=/ruta/reports.jsonl`: añade cada denuncia a un archivo (una por línea).
- `REPORT_WEBHOOK_URL=https://...`: envía un POST por denuncia con `{text, content, report}` (valen Slack, Discord o tu endpoint).
Probado con un servidor HTTP local; **no probado con Slack/Discord reales**. Revisar y actuar sobre las denuncias es
trabajo tuyo: no hay panel ni acciones automáticas.

## Limitaciones conocidas (honestas)
- **Una sola instancia**: las salas están en memoria; si el proceso se reinicia, las partidas en curso se pierden
  y varias instancias no comparten salas. Para escalar haría falta Redis o afinidad de sesión.
- Sin cuentas ni moderación: los nombres y descripciones son texto libre de los jugadores (contexto a tener en
  cuenta en la clasificación de contenido y en la política de privacidad: se procesa texto y dibujos que escriben
  los usuarios, y se descartan al cerrar la sala).
- Sin pruebas de carga.

## Protocolo (JSON por WebSocket)
Cliente → servidor: `create{name,avatar,lang}`, `join{code,name,avatar}`, `resume{code,token}`,
`settings{settings}`, `start`, `submit{step,strokes|text}`, `reveal{action:"next"|"all"}`, `next_round`,
`play_again`, `leave`, `ping`.
Servidor → cliente: `joined{code,playerId,token}` / `resumed{code,playerId}` (siempre **antes** del primer
`state`), `state{...}` (personalizado por jugador), `error{code}`, `pong`, `left`.
Códigos de error: `bad_request`, `room_not_found`, `room_full`, `game_in_progress`, `not_host`, `bad_phase`,
`not_enough_players`, `stale_step`, `already_submitted`, `too_late`, `expired`, `rate_limited`, `server_busy`, `internal`.
