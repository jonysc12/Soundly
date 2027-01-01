<div align="center">

  <img src="Resources/soundly_logo.png" alt="Logo de Soundly" width="120" />
  <h1>Soundly</h1>
  <p><b>Tu música local y la de la nube, en un solo reproductor para Android.</b></p>

  <img src="Resources/banner.jpg" alt="Soundly: Inicio, reproductor y página de artista" width="100%" />
  <br /><br />

  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10 o superior" />
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" /></a>
  <a href="https://developer.android.com/jetpack/compose"><img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/Licencia-GPL--3.0-0A84FF?style=for-the-badge" alt="Licencia GPL-3.0" /></a>
  <br /><br />

  <a href="https://github.com/jonysc12/Soundly/releases/latest"><b>Descargar</b></a> ·
  <a href="https://t.me/soundly_app"><b>Telegram</b></a> ·
  <a href="https://github.com/jonysc12/Soundly/issues"><b>Reportar un problema</b></a>

</div>

---

## Qué es Soundly

**Soundly** es un reproductor de música para Android con dos mundos en una sola app: las canciones que ya tienes en el teléfono y, si activas **Soundly Cloud**, un catálogo en línea para buscar, escuchar y descargar.

Está hecho en Kotlin y Jetpack Compose, con un diseño de vidrio y colores que salen de la carátula de lo que suena.

## Capturas

| Inicio | Reproductor | Artista |
| :---: | :---: | :---: |
| <img src="Resources/Home.png" alt="Pantalla de Inicio" width="100%" /> | <img src="Resources/Player.png" alt="Reproductor con letra sincronizada" width="100%" /> | <img src="Resources/Artist.png" alt="Página de artista" width="100%" /> |

## Qué puedes hacer

### Escuchar
* **Tres reproductores:** Clásico, Moderno y Vinilo.
* **Letras sincronizadas** en tres estilos (Lista, Escritura y Constelación), con traducción y soporte para archivos `.lrc`.
* **Auto Mix:** une una canción con la siguiente como lo haría un DJ, cuidando tempo, tono y volumen.
* **Estudio vocal:** baja la voz de una canción para cantar encima o quedarte con los instrumentos.
* **Ecualizador, temporizador de apagado** y envío a **Chromecast**.

### Tu biblioteca
* Explora por canciones, álbumes, artistas, carpetas y playlists.
* **Trae tus playlists** de Spotify, Apple Music, YouTube Music, Tidal, Deezer y SoundCloud, o impórtalas y expórtalas como archivo.
* **Copia de seguridad** de tus datos para no empezar de cero en otro teléfono.

### Soundly Cloud
* Busca canciones, álbumes, artistas, playlists y videos.
* Recibe recomendaciones según lo que escuchas.
* Descarga canciones para oírlas sin conexión.

### Elise
**Elise** es la IA de Soundly. Le pides música con tus palabras, por escrito o por voz, y ella la busca, arma la cola o dirige la sesión presentando cada tema.

En los teléfonos compatibles usa Gemini Nano, el modelo de Google que funciona dentro del propio dispositivo. En los demás entiende muchas peticiones, pero sigue reglas fijas.

### En todo el teléfono
* Diez widgets para la pantalla de inicio.
* Isla Dinámica con lo que está sonando.
* Siete idiomas: español, inglés, alemán, portugués de Brasil, ruso, indonesio y chino simplificado.

## Instalar

Necesitas **Android 10 o superior**. Entra en [Releases](https://github.com/jonysc12/Soundly/releases/latest) y descarga uno de estos archivos:

| Archivo | Para quién |
| --- | --- |
| El que termina en `arm64-v8a` | Casi todos los teléfonos actuales |
| El que termina en `armeabi-v7a` | Teléfonos antiguos de 32 bits |
| El que no lleva terminación | Sirve en todos, pero pesa más |

Después, Soundly te avisa cuando haya una versión nueva. También puedes buscarla en **Ajustes → General → Buscar actualizaciones**.

---

## Para desarrolladores

### Compilar

Necesitas Android Studio con el SDK de Android 37, CMake 3.22.1 y **JDK 17**. Parte del motor de audio está en Rust; este script prepara lo que falta en Windows:

```powershell
.\setup-vocal-rust.ps1
```

Y luego:

```powershell
.\gradlew.bat :app:assembleDebug
```

| Carpeta | Contenido |
| --- | --- |
| `app` | La aplicación: pantallas, reproductor, biblioteca, widgets y Elise |
| `SoundlyCloud` | Búsqueda, catálogo y descargas en línea |
| `baselineProfile` | Perfiles para que la app abra y se mueva más rápido |

### Publicar una actualización

1. Sube `versionCode` en `app/build.gradle.kts` y pon en `versionName` la versión que verán los usuarios. Genera el APK de Release en Android Studio, firmado con la misma clave de siempre. En `app/release/` quedan tres archivos: `arm64-v8a`, `armeabi-v7a` y el universal. La compilación de Release no ejecuta lint; pásalo antes con `.\gradlew.bat :app:lintRelease`.
2. Borra de `app/release/` los APK de versiones anteriores y ejecuta el script, con Java disponible en `JAVA_HOME` o en `PATH`. Comprueba el paquete (`com.soundly`), la versión y la firma de cada APK, los guarda con los nombres que espera la app e imprime la etiqueta.

   ```powershell
   .\scripts\prepare-github-release.ps1 -Apk .\app\release
   ```

3. Crea una [release en GitHub](https://github.com/jonysc12/Soundly/releases/new) con esa etiqueta, por ejemplo `v2.1`, y escribe las novedades en la descripción: se muestran dentro de la app, que ya pone el título «Novedades». Adjunta los tres archivos de `build/github-release/` y publícala como la versión estable más reciente.

El actualizador descarga el APK que corresponde a cada teléfono. `Soundly-<versionCode>.apk` es el universal y no puede faltar: es el único que reconocen las versiones 2.0 y anteriores. Para que los usuarios reciban el aviso, el repositorio tiene que ser público.

---

## Créditos

Soundly existe gracias a otros proyectos libres. Parte de su código viene de estos, adaptado para la app:

| Proyecto | Qué aporta | Licencia |
| --- | --- | --- |
| [BitChord](https://github.com/TeamBitChord/BitChord) | Reproductor Moderno, letras sincronizadas y análisis para la mezcla automática | GPL-3.0 |
| [Mochy Music](https://github.com/The-Mochy-Projects/Mochy-Music) | Importación de playlists, mezcla automática y videos | GPL-3.0 |
| [AETHER](https://github.com/ksm-la/AETHER) | Estilos de letra Constelación y Escritura (este último, original de PODIUM) | GPL-3.0 |

Y usa, entre otras, estas bibliotecas:

| Biblioteca | Licencia |
| --- | --- |
| [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor) | GPL-3.0 |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) | GPL-3.0 |
| [Jaudiotagger](https://bitbucket.org/ijabz/jaudiotagger) | LGPL-2.1 |
| [MNN](https://github.com/alibaba/MNN), [Mochi Compose](https://github.com/feice11/mochi-compose), [Reorderable](https://github.com/Calvin-LL/Reorderable), AndroidX, Media3, Coil y OkHttp | Apache-2.0 |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime), [Beat This!](https://github.com/CPJKU/beat_this), [MaterialKolor](https://github.com/jordond/MaterialKolor) y jsoup | MIT |
| NanoHTTPD y commonmark-java | BSD |
| ML Kit y Google Cast | Condiciones propias de Google |

## Licencia

Copyright © 2026 jonysc12 y colaboradores de Soundly.

Soundly es software libre bajo la [Licencia Pública General de GNU, versión 3](LICENSE). Puedes usarlo, estudiarlo, modificarlo y compartirlo. Si distribuyes una versión modificada, tiene que llevar esta misma licencia y ofrecer su código. Se entrega sin ninguna garantía.

## Aviso

Soundly es un proyecto independiente. No está afiliado a Google, YouTube, Spotify, Apple, Tidal, Deezer ni SoundCloud, ni cuenta con su respaldo. Las marcas, carátulas, letras y canciones pertenecen a sus dueños. Respeta los derechos de autor y las condiciones de cada servicio cuando uses la app.
