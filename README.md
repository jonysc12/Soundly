<div align="center">

  <h1>Soundly</h1>
  <p><b>Un poderoso reproductor de música local y en la nube para Android</b></p>
  
  <!-- Imagen añadida justo aquí -->
  <img src="Resources/banner.jpg" alt="Soundly Banner" width="max" />
  <br /><br />

  <!-- Badges de Estado y Tecnologías -->
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Language-Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" /></a>
  <a href="https://developer.android.com/jetpack/compose"><img src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4?style=for-the-badge&logo=android&logoColor=white" alt="Jetpack Compose" /></a>
  <a href="https://m3.material.io"><img src="https://img.shields.io/badge/Design-Material%203-757575?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material 3" /></a>
  <br />
  <img src="https://img.shields.io/badge/Android-13%2B%20(API%2033%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 13+" />
  <img src="https://img.shields.io/badge/Status-Activo%20en%20Desarrollo-FF9800?style=for-the-badge" alt="Status" />

</div>

---

## Descripción

**Soundly** es un reproductor de música moderno enfocado en brindar una experiencia de usuario fluida, elegante y altamente personalizable. 

La aplicación combina la potencia del lenguaje Kotlin y **Jetpack Compose**, adaptándose a la estética de **Material 3 Expressive** con colores dinámicos y una interfaz intuitiva. Ofrece lo mejor de dos mundos: la gestión fluida de tu biblioteca local y la integración con contenido en línea mediante el módulo **Soundly Cloud**.

---

## Características Principales

### Biblioteca Local (Music Library)
* **Inicio Inteligente:** Recomendaciones basadas en tus hábitos de escucha.
* **Reproductores Personalizables:** Elige entre **2 estilos de player** según tu preferencia visual.
* **Gestión de Letras:** Soporte para archivos de letras locales (`.lrc`) y sincronización de letras en línea.
* **Playlists:** Crea, edita, organiza y elimina tus listas de reproducción fácilmente.
* **Navegación Flexible:** Explora por carpetas, álbumes, artistas y listas dedicadas.
* **Búsqueda Avanzada:** Encuentra rápidamente cualquier pista o artista en tu colección.

### Módulo Soundly Cloud
* **Contenido Online:** Acceso e integración a recomendaciones y listas desde la nube.
* **Búsqueda Global:** Explora canciones, álbumes, artistas, playlists y videos en tiempo real.
* **Descarga de Canciones:** Descarga contenido en línea para ampliar tu biblioteca local y escucharlo offline.

---

## Tecnologías y Requisitos

* **Lenguaje:** Kotlin
* **UI Toolkit:** Jetpack Compose (Material 3 Expressive)
* **Compatibilidad:** Android 13 (API 33) en adelante
* **Estado:** Activo en desarrollo

---


## Capturas de Pantalla

| <img src="Resources/Home.png" width="100%"/> | <img src="Resources/Player.png" width="100%"/> | <img src="Resources/Artist.png" width="100%"/> |
| :---: | :---: | :---: |

---

## Publicar una actualización de Android

1. Sube `versionCode` en `app/build.gradle.kts` y asigna el `versionName` que verán los usuarios. Genera un APK completo de Release en Android Studio, firmado con la misma clave con la que distribuiste Soundly.
2. Prepara el archivo con Java disponible en `JAVA_HOME` o en `PATH`. El script comprueba el paquete y la firma. Imprime la etiqueta y guarda el APK con el nombre esperado por la app.

   ```powershell
   .\scripts\prepare-github-release.ps1 -Apk .\app\release\app-release.apk
   ```

3. Crea una release en [GitHub](https://github.com/jonysc12/Soundly/releases/new) con la etiqueta que imprime el script, por ejemplo `v2.1`. Escribe las novedades en la descripción de la release para mostrarlas dentro de Soundly. Adjunta el archivo `Soundly-<versionCode>.apk` de `build/github-release/` y publícala como la versión estable más reciente. GitHub calcula el SHA-256 del APK al subirlo.

Las instalaciones que ya incluyen el actualizador consultan esa release desde Inicio y desde **Ajustes → General → Buscar actualizaciones**. Para pasar a la primera versión con el actualizador desde una instalación anterior, instala ese primer APK firmado manualmente.

---

<div align="center">
  <sub>Desarrollado para Android.</sub>
</div>
