# Dónde poner tus gráficos, fuentes y sonidos

Todo el arte está enlazado por **nombre de recurso**. Para cambiarlo basta con **reemplazar el archivo
manteniendo el mismo nombre**; no hay que tocar código. Si cambias de formato (p. ej. de `.xml` a `.png`),
**borra el archivo anterior**: dos archivos con el mismo nombre de recurso dan error de compilación.

Los nombres: solo minúsculas, números y `_`.

## Imágenes (`app/src/main/res/drawable/`)

| Archivo (sin extensión) | Dónde se usa | Tamaño sugerido | Formato |
|---|---|---|---|
| `art_logo` | Pantalla de inicio y menú | ancho 1200 px, proporción ≈ 8:3, fondo transparente | PNG/WebP o vector |
| `art_mascot_home` | Menú principal y créditos | 600×600 px, fondo transparente | PNG/WebP o vector |
| `art_mascot_handoff` | Pantalla "Pasa el teléfono" | 600×600 px | PNG/WebP o vector |
| `art_mascot_reveal` | Pantalla final de la partida | 600×600 px | PNG/WebP o vector |
| `art_empty_history` | Historial vacío | 500×500 px | PNG/WebP o vector |

Si tu PNG tiene mucha resolución, ponlo en `drawable-xxhdpi/` (o `drawable-nodpi/` si es una sola versión).

## Icono de la app

- **Android 8+ (adaptativo)**: `res/drawable/ic_launcher_foreground.xml` (o `.png` 432×432 px con la parte
  importante dentro de los 264 px centrales) y el color `launcher_background` en `res/values/colors.xml`.
  También se usa como icono monocromo (Android 13+): conviene una versión de una sola tinta.
- **Android 7 (API 24–25)**: PNG en `res/mipmap-mdpi … xxxhdpi/ic_launcher.png` y `ic_launcher_round.png`
  (48, 72, 96, 144 y 192 px).
- **Ficha de Play Store**: PNG 512×512 (hoy hay un placeholder en `docs/store/`). Android Studio →
  *New → Image Asset* genera todo lo anterior a partir de un solo archivo.

## Fuentes

Pon los `.ttf`/`.otf` en `app/src/main/res/font/` (nombres en minúsculas, p. ej. `titulo_bold.ttf`) y en
`ui/theme/Theme.kt` cambia:

```kotlin
val DisplayFont = FontFamily(Font(R.font.titulo_bold, FontWeight.Bold))
val BodyFont = FontFamily(Font(R.font.cuerpo_regular))
```

Comprueba que la fuente incluya acentos y `ñ ç ß` (el juego está en español, inglés, portugués, francés y alemán).

## Colores

`ui/theme/Theme.kt` → objeto `DD`. Cambiar ahí un color cambia toda la app.

## Sonido y animaciones

Todavía **no hay sonido** ni opción de silenciar: se añadirán cuando existan los archivos (`res/raw/*.ogg`
o `.wav`), para no dejar un ajuste que no hace nada. Las animaciones actuales (rebote al revelar, pulsación de
botones, transiciones) están en código y no necesitan assets; si quieres Lottie u otras animaciones de arte,
dime los archivos y se integran.

## Textos

Los textos están en `i18n/strings.mjs` (5 idiomas). Tras editarlos: `node i18n/generate.mjs`. El script falla
si falta un idioma o si los marcadores `%1$s` no coinciden. Las frases del juego salen de
`server/src/phrases/*.ts` con `cd server && npx tsx scripts-gen-phrases.ts`.
