# Publicar en Google Play: lo que hay que completar a mano

Nada de esto lo he podido hacer ni verificar desde aquí. Marca cada punto al completarlo.

## 0. Antes de compilar el release
- [ ] **Package definitivo** (`-PAPP_ID=com.tuempresa.doodledisaster`): no se puede cambiar después de publicar.
- [ ] `-PVERSION_CODE` (entero que sube en cada subida) y `-PVERSION_NAME`.
- [ ] `-PSERVER_URL_RELEASE=wss://...` (servidor desplegado con TLS, ver `docs/SERVER.md`).
- [ ] `-PPRIVACY_URL` y `-PTERMS_URL`: páginas públicas (plantilla en `docs/PRIVACY_POLICY_TEMPLATE.md`).
- [ ] IDs reales de AdMob (ver `docs/MONETIZATION.md`).
- [ ] Sustituir arte/icono/fuentes (ver `docs/ASSETS.md`) y revisar traducciones con hablantes nativos.

## 1. Firma y .aab
```
keytool -genkeypair -v -keystore upload-keystore.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
cp keystore.properties.example keystore.properties     # y rellénalo (no se versiona)
./gradlew :app:bundleRelease -PAPP_ID=... -PVERSION_CODE=1 -PSERVER_URL_RELEASE=wss://... -PPRIVACY_URL=... -PTERMS_URL=...
# resultado: app/build/outputs/bundle/release/app-release.aab
```
Guarda `upload-keystore.jks` y sus contraseñas en un lugar seguro y con copia de seguridad. Usa **Play App Signing**
(Google custodia la clave final; tú firmas con la clave de subida).

## 2. Requisitos técnicos verificados en fuentes oficiales (dic 2026)
- **targetSdk 36** para apps nuevas y actualizaciones desde el 31/08/2026 (ya configurado). Reconfirma en Play Console.
- **Play Billing 8 o superior** desde el 31/08/2026 (configurado: 8.0.0).
- Esto es lo que verifiqué; **lo que no está en esta lista no está verificado.**

## 3. Política de contenido de usuarios (UGC) — afecta al modo online
La política de Google Play exige a las apps con contenido de usuarios: **Términos de uso aceptados, sistema in-app
para reportar contenido y usuarios, y poder bloquear/expulsar usuarios abusivos**, y moderación efectiva.
Lo implementado: aceptación de términos antes de jugar en línea; menú por jugador para **denunciar** (3 motivos),
**ocultar su contenido** y, si eres anfitrión, **expulsar** (con veto de IP en esa sala). Las denuncias se escriben en
el log del servidor como una línea JSON (`"type":"report"`, con lo que escribió el denunciado).
- [ ] **Tú debes revisar esas denuncias** y actuar (no hay panel ni automatización). Decide un proceso y un contacto.
- [ ] Redactar los **Términos de uso** públicos: definir conductas y contenidos objetables (lo exige la política).
- [ ] Valorar si Google considerará suficiente el bloqueo por sala (ocultar/expulsar) o querrá un bloqueo persistente
      entre partidas; es un riesgo de revisión que no puedo descartar.

## 4. Ficha de Play Console (todo manual)
- [ ] Cuenta de desarrollador y verificación de identidad. Las cuentas personales nuevas pueden tener que hacer una
      **prueba cerrada con testers** durante un tiempo antes de producción: confirma el requisito actual en Play Console.
- [ ] Nombre, descripción corta y larga (en cada idioma que quieras), icono 512×512, gráfico destacado 1024×500,
      capturas de teléfono (mín. 2).
- [ ] **Política de privacidad** (URL).
- [ ] **Seguridad de los datos** (formulario). Punto de partida, ajústalo a tu versión final y a la guía de Google/AdMob:
      el SDK de anuncios trata identificadores del dispositivo/de publicidad, datos aproximados de ubicación (por IP)
      y diagnósticos; el modo online envía a tu servidor el **nombre de jugador, textos y dibujos** (se mantienen en
      memoria mientras dura la sala; las denuncias se registran); el historial se guarda solo en el dispositivo;
      Google gestiona los pagos. Declara también el uso del **ID de publicidad**.
- [ ] **Anuncios**: declarar que la app contiene anuncios.
- [ ] **Público objetivo**: elige a conciencia. Está pensado para público general; si incluyes menores de 13 se aplica la
      política de Familias.
- [ ] **Clasificación de contenido** (cuestionario IARC): indica interacción entre usuarios, contenido generado por
      usuarios, anuncios y compras dentro de la app.
- [ ] Categoría, datos de contacto (email público), país de distribución.
- [ ] **Compras**: el producto `remove_ads` creado y activo.
- [ ] Declaración de permisos: la app solo pide INTERNET y ACCESS_NETWORK_STATE; las bibliotecas añaden BILLING y el
      permiso de ID de publicidad (AD_ID).

## 5. Pruebas antes de producción
Seguir `docs/PRIMER_BUILD.md` (partida local, online con 2-3 dispositivos, reconexión, idiomas, compartir) y probar:
- [ ] Anuncios de prueba: intersticial al terminar partida; recompensado desbloquea paleta; nunca en un turno.
- [ ] Compra con cuenta de prueba, restaurar, reembolso.
- [ ] Flujo de consentimiento (usa un dispositivo/VPN de la UE o el modo de depuración de UMP).
- [ ] Denunciar, ocultar y expulsar en una sala real.
- [ ] Android 7 (API 24) y un Android reciente; pantalla pequeña y tableta.
