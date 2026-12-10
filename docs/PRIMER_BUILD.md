# Primer build en Android Studio (lista de comprobación)

El código de `app/` (Compose) **no se ha compilado nunca**: se escribió sin acceso a Android SDK ni a los
repositorios de Google. Lo que sí está verificado con un compilador real está en `core/` (motor, partida local,
lienzo, historial) y `server/`. Es normal que el primer build muestre algún error pequeño de API o de import.

1. Abre la carpeta `doodle-disaster/` con Android Studio (versión estable reciente) y deja que haga *Gradle Sync*.
   Si pide actualizar AGP/Kotlin/Compose, acepta: `gradle/libs.versions.toml` trae versiones sin verificar.
2. Si falta el *Gradle wrapper*, Android Studio lo crea al sincronizar (o `gradle wrapper` desde terminal).
3. Compila: *Build → Make Project*. Pásame los errores tal cual y los corrijo.
4. Prueba en un móvil real o emulador (API 24 y API 34+ si puedes), y comprueba:
   - [ ] El lienzo responde al dedo, **sin que la pantalla se desplace** mientras dibujas (el lienzo está dentro de un scroll).
   - [ ] Una partida completa con 3 y con 10 jugadores; el relevo no muestra nada del turno anterior.
   - [ ] El temporizador al llegar a 0 envía lo que haya dibujado/escrito.
   - [ ] Cambiar idioma en Ajustes cambia textos al instante y las frases de la siguiente partida.
   - [ ] Compartir una cadena abre el selector con una imagen correcta.
   - [ ] Historial: la partida aparece, se abre y se borra.
   - [ ] Girar el móvil / enviar la app a segundo plano a mitad de turno no rompe la partida.
5. Ajustes por proyecto (sin tocar código): `gradle.properties` o `-P`: `APP_ID`, `VERSION_CODE`, `VERSION_NAME`,
   `SERVER_URL`, `PRIVACY_URL`. El `applicationId` por defecto es `com.tudominio.doodledisaster`: cámbialo
   **antes** de la primera subida a Play, porque después no se puede modificar.

## Modo online (checklist adicional)
Servidor local: `cd server && npm install && npm run dev` (ver `docs/SERVER.md`). En el emulador la URL por defecto
es `ws://10.0.2.2:8080`. Prueba con **dos o tres dispositivos/emuladores**:
   - [ ] Crear sala, compartir el código y unirse desde otros dispositivos.
   - [ ] Solo el anfitrión ve los ajustes y el botón de empezar; con menos de 3 conectados no deja empezar.
   - [ ] Partida completa; durante un turno solo se ve la entrada anterior.
   - [ ] Apagar el wifi 10 s a mitad de turno y volver: debe reconectar al mismo turno ("Reconectando…").
   - [ ] Cerrar la app a mitad de partida y reabrir: el modo en línea ofrece "Volver a la sala XXXXX".
   - [ ] Un jugador sale: la partida sigue y sus turnos quedan como omitidos.
Sin verificar aún: el transporte OkHttp, las pantallas online y la detección de conexiones "zombi" por ping (40 s).

## Monetización y moderación (sin compilar todavía)
AdMob (IDs de prueba), consentimiento UMP, compra "quitar anuncios" (Billing 8), paletas desbloqueables, términos de uso,
denunciar/ocultar/expulsar: ver `docs/MONETIZATION.md` y `docs/PLAY_CHECKLIST.md`. Al compilar, es probable que haya
ajustes de API en `monetization/` (las versiones de play-services-ads, UMP y Billing del catálogo no se pudieron verificar).

Todavía no está hecho: sonido, panel/automatización para revisar denuncias, y todo lo manual de Play Console
(ver `docs/PLAY_CHECKLIST.md`).
