# Doodle Disaster

Juego party de dibujo y teléfono descompuesto para Android (Kotlin + Jetpack Compose) con servidor online (Node + TypeScript).

## Estructura
| Carpeta | Contenido | ¿Verificado? |
|---|---|---|
| `server/` | Servidor WebSocket autoritativo, reglas, frases en 5 idiomas, moderación | Sí: 31 pruebas |
| `core/` | Kotlin puro: motor, partida local, lienzo, historial, cliente online, cosméticos, política de anuncios | Sí: 1198 + 77 comprobaciones |
| `core-vectors/` | Vectores de reparto de turnos generados por el servidor y comprobados por el núcleo Kotlin | Sí |
| `app/` | App Android (Compose): pantallas, tema, anuncios, compras | **No compilada nunca** |
| `i18n/` | Fuente única de textos de la interfaz (5 idiomas) y generador de `strings.xml` | Sí |
| `docs/` | Primer build, assets, servidor, monetización, checklist de Play, plantilla de privacidad | — |

## Ejecutar las pruebas
**Servidor** (Node 20+):
```
cd server && npm install
npm test                 # 31 pruebas (incluye partidas completas con clientes WebSocket reales)
npm run build && PORT=8123 node dist/index.js     # servidor para las pruebas del cliente Kotlin
```
**Núcleo Kotlin** (necesita `kotlinc` + Java 17+; las pruebas son un `main` sin framework):
```
kotlinc core/src/main/kotlin core/src/test/kotlin -include-runtime -d core.jar
java -cp core.jar com.doodledisaster.core.CoreChecksKt core-vectors/engine-vectors.json
java -cp core.jar com.doodledisaster.core.OnlineChecksKt ws://127.0.0.1:8123    # con el servidor arriba
```
(`core-vectors/engine-vectors.json` se regenera al ejecutar `npm test` en `server/`.)

**Textos y frases**:
```
node i18n/generate.mjs                            # strings.xml de los 5 idiomas (valida claves y %1$s)
cd server && npx tsx scripts-gen-phrases.ts       # phrases.xml desde server/src/phrases/*.ts
```

## App Android
Abre esta carpeta en Android Studio y sigue `docs/PRIMER_BUILD.md`. El código de `app/` no se ha compilado nunca:
espera errores pequeños y pásalos tal cual para corregirlos.

## Lo no implementado
Sonido, panel para revisar denuncias, y todo lo manual de Play Console (`docs/PLAY_CHECKLIST.md`).
