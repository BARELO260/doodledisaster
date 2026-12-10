# Monetización: anuncios y compra

## Qué hace el código
- **Intersticial**: solo al **salir de la pantalla final de una partida** (local u online). Ninguna pantalla de turno,
  dibujo o revelación lo llama. Regla (`AdPolicy`, probada): como máximo 1 de cada 2 partidas, mínimo 4 min entre
  anuncios, 60 s de gracia tras abrir la app, nunca con anuncios quitados, sin consentimiento o sin anuncio cargado.
- **Recompensado (opcional)**: en Ajustes → "Paletas de pincel", ver un anuncio desbloquea una paleta de colores
  (cosmético real, se usa en el lienzo). Sin consentimiento o sin anuncio disponible, avisa y no desbloquea nada.
- **Quitar anuncios**: compra única (Play Billing 8). Tras comprarla desaparecen los intersticiales y, por decisión de
  producto (`REMOVE_ADS_UNLOCKS_COSMETICS` en `core/.../Cosmetics.kt`), se desbloquean todas las paletas.
  "Restaurar compras" y la comprobación en cada arranque cubren reinstalaciones, otro dispositivo y reembolsos.
- **Consentimiento**: UMP de Google. El SDK de anuncios **no se inicializa** hasta que el consentimiento lo permite.
  Si tu mensaje de UMP exige opciones de privacidad (UE/Reino Unido), aparece el botón en Ajustes.

## IDs de prueba y reales
Debug y, por defecto, release usan los **IDs de prueba oficiales de Google** (nunca generan ingresos ni riesgo de
sanción por clics propios). Para producción pasa tus IDs al compilar:
```
-PADMOB_APP_ID=ca-app-pub-XXXX~YYYY -PADMOB_INTERSTITIAL_ID=ca-app-pub-XXXX/ZZZZ -PADMOB_REWARDED_ID=ca-app-pub-XXXX/WWWW
```
Si falta alguno, el release avisa en consola y sale con anuncios de prueba. **Nunca hagas clic en tus propios anuncios reales.**

## Lo que debes hacer tú (no se puede hacer desde el código)
1. **AdMob**: crear cuenta, registrar la app (con el package definitivo), crear un intersticial y un recompensado, y
   crear el mensaje de consentimiento (Privacidad y mensajes → Consentimiento europeo / opciones de privacidad).
2. **app-ads.txt** en tu dominio de desarrollador y enlazado en la ficha de Play (AdMob te indica el contenido).
3. **Play Console → Monetizar → Productos únicos**: crear el producto con ID **`remove_ads`** (o cambia
   `REMOVE_ADS_PRODUCT_ID` en `app/build.gradle.kts`), con precio, y **activarlo**. Hasta entonces el botón de compra
   aparece desactivado (sin precio).
4. **Probar compras**: añade cuentas de prueba (License testers) y sube una versión a una pista de pruebas; las compras
   solo funcionan con la app instalada desde Play.
5. **Perfil de pagos / impuestos** en Play Console.

## Limitaciones honestas
- La compra se valida en el dispositivo, sin servidor propio (ver `BillingManager`). Para un artículo de bajo valor es
  habitual, pero puede falsearse con root.
- Escrito contra Billing 8.0; hay versión 9 publicada (mayo 2026): revisa sus notas antes de subir de versión.
- Nada de esto ha sido compilado ni ejecutado todavía (ver `docs/PRIMER_BUILD.md`).
- Si decides dirigir el juego a **menores de 13**, aplica la política de Familias de Google (SDKs certificados, sin
  anuncios personalizados) y habría que rediseñar esta parte. La configuración actual asume público general.
