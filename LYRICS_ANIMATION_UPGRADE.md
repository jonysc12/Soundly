# Animación de letras — port nativo de BitChord

## Qué es esto

El renderizador de letras sincronizadas de `Lyrics_fullscreen` es un **port
literal** del de BitChord:

- `sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/player/PlayerLyrics.kt`
- `shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/lyrics/LyricLine.kt`

BitChord **no** usa `am-lyrics` en Android: ese componente sólo existe en su
build web. Su app Android/escritorio dibuja las letras en Compose nativo, y es
ese renderizador el que se replica aquí.

## Archivos

| Archivo | Rol |
|---------|-----|
| `LyricsSweepModel.kt` | Matemática pura (sin Compose): barrido, elevación, palabras sostenidas. Probable en JVM. |
| `LyricLineComponents.kt` | Renderizador Compose: tres copias del `Text` y las funciones de dibujo. |
| `LyricsDataUtils.kt` | Modelo de datos, alineación por carril y geometría de layout. |

## Cómo se ve la animación

Una línea sincronizada se dibuja como **tres copias del mismo `Text`** en un
`Box`, todas alimentadas por un único `TextLayoutResult` de la línea completa:

1. **Apagada** — el texto sin cantar, también elevado (el cuadro entero se
   mueve: cola apagada y cabeza encendida a la vez).
2. **Bloom** — el texto difuminado (`blur` + `CompositingStrategy.Offscreen`),
   enmascarado letra a letra con `BlendMode.DstIn` al brillo que le toca. Sólo
   aparece en palabras sostenidas.
3. **Encendida** — el texto a plena luz, recortado al barrido y con el borde
   desvanecido por `DstIn`.

La elevación se aplica **fuera** del barrido, así lo que sube es el cuadro
terminado y no una copia que se desliza bajo otra.

### Barrido

La frontera avanza por **caracteres fraccionarios** (`revealedChars`). Dentro de
un tramo con tiempo propio (sílaba, o la palabra entera si no hay sílabas) el
índice se reparte por el ancho del tramo en píxeles, no letra a letra: una `w`
ancha y una `i` estrecha tardan lo mismo. El hueco entre dos palabras se rellena
a lo largo de la pausa.

### Elevación

La elevación se corta **por palabra**, no por letra: la línea se divide en las
fronteras de palabra y cada trozo se redibuja a su propia altura (`sliceRisen`),
de modo que ningún glifo se parte. Una palabra rápida sube poco y rápida; una
sostenida sube entera. La caída es la misma para todas, a lo largo de `RISE_MS`
desde el final de la palabra.

### Palabras sostenidas (letra a letra)

Sólo las palabras **sostenidas lo bastante y a la vez cortas lo bastante** se
animan letra a letra (`canGrow` / `GrowingWord`). Cada letra recorre el movimiento
de tres tiempos — hincharse y avanzar, aguantar, asentarse — con un desfase
`GROW_STAGGER` respecto a la anterior, así el movimiento **viaja** por la palabra
en vez de pulsar toda a la vez. Las últimas letras de una palabra larga, y todas
las de una que apenas llega al mínimo, se mueven e iluminan menos.

Los sistemas de escritura de bloque (han, kana, hangul), los de derecha a
izquierda y las palabras con guion se dejan fuera.

## Constantes clave (copiadas tal cual de BitChord)

```kotlin
// Componente
private val WORD_RISE_DP = 2.dp
private val GLOW_RADIUS_DP = 6.dp
private val WIPE_FEATHER_DP = 30.dp
private const val GLOW_ALPHA = 0.62f
private const val GROW_HEADROOM = 3f

// Modelo
private const val RISE_MS = 700f
private const val RISE_MIN_MS = 250f
private const val LIFT_QUICK_MS = 150f
private const val LIFT_HELD_MS = 900f
private const val GROW_MAX_CHARS = 7
private const val GROW_STAGGER = 0.09f
private const val GROW_SPAN = 1.5f
```

## Optimización de fase

`animatesFromMs` / `animatesUntilMs` definen la ventana en la que algo de la línea
se mueve. Fuera de ella la posición se congela: una línea que nadie canta cuesta
dos comparaciones por fotograma en vez de recorrer sus palabras.

## Pruebas

`app/src/test/java/com/soundly/LyricsBloomTest.kt` cubre la matemática pura:
barrido (`revealedChars`, `wordSpans`, `sweepSpans`), elevación (`wordLift`,
`wordFall`, `isLifted`), palabras sostenidas (`canGrow`, `growingWords`,
`GrowingWord.sampleInto`, `CharGrowth`) y la ventana de animación.

## Referencias

- BitChord: https://github.com/kushagrasinghx/BitChord
- Código de referencia local: `.bitchord-ref/`
- `am-lyrics` (sólo su build web): https://github.com/binimum/am-lyrics
