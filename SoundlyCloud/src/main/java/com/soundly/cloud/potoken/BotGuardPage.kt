package com.soundly.cloud.potoken

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Minteo de PO tokens (Proof of Origin) de YouTube desde un WebView.
 *
 * ## Por qué existe esto
 * Desde 2024 YouTube exige un PO token para entregar streams utilizables. Sin él, cualquier
 * cliente InnerTube que responda en ~150 ms (p. ej. `ANDROID_VR`) devuelve una URL que el CDN
 * contesta con **403 Forbidden**. Ese era justo el suelo de latencia de la app: el único camino
 * que sobrevivía era yt-dlp (intérprete Python embebido, ~4.5 s de arranque).
 *
 * ## Protocolo (igual al de BgUtils)
 * 1. `POST /api/jnn/v1/Create`  → reto BotGuard (programa + intérprete JS).
 * 2. Ejecutar el intérprete en el WebView y `snapshot()` del programa → `botguardResponse`.
 * 3. `POST /api/jnn/v1/GenerateIT` → `integrityToken` (base64) + duración en segundos.
 * 4. `createPoTokenMinter(webPoSignalOutput, integrityToken)` — **una sola vez** por página.
 * 5. `obtainPoToken(identifier)` — por cada token que se quiera mintear.
 *
 * ## Qué token va dónde
 * - Minteado con el **visitorData** → `serviceIntegrityDimensions.poToken` del `/player`.
 * - Minteado con el **videoId**    → parámetro `&pot=` de la URL de streaming.
 *
 * El HTML de acá abajo es la página que carga el WebView; habla con Kotlin a través de
 * [PoTokenWebView]. Este archivo sólo contiene la página y el parseo de las respuestas.
 */
internal const val PO_TOKEN_HTML: String = """<!DOCTYPE html>
<html lang="es"><head><meta charset="utf-8"><title></title><script>
// Estado global. El minter se crea UNA sola vez por página y se reutiliza para todos los tokens.
var bgVm = null;
var bgProgram = null;
var poTokenMinter = null;

// Carga el programa BotGuard y espera a que el VM entregue la función de snapshot.
function loadBotGuard(challengeData) {
  bgVm = window[challengeData.globalName];
  bgProgram = challengeData.program;
  var vmFunctions = null;

  if (!bgVm) {
    throw new Error('[BotGuard] VM no encontrada en el objeto global');
  }
  if (!bgVm.a) {
    throw new Error('[BotGuard] No se pudo cargar el programa');
  }

  // Capturamos las funciones en una variable propia en lugar de usar 'this': el callback
  // se invoca sin receptor y 'this' no es fiable.
  var vmFunctionsCallback = function (asyncSnapshotFunction, shutdownFunction, passEventFunction, checkCameraFunction) {
    vmFunctions = {
      asyncSnapshotFunction: asyncSnapshotFunction,
      shutdownFunction: shutdownFunction,
      passEventFunction: passEventFunction,
      checkCameraFunction: checkCameraFunction
    };
  };

  bgVm.a(bgProgram, vmFunctionsCallback, true, undefined, function () {}, [ [], [] ]);

  return new Promise(function (resolve, reject) {
    var attempts = 0;
    var maxAttempts = 10000;
    var checkInterval = setInterval(function () {
      if (vmFunctions && vmFunctions.asyncSnapshotFunction) {
        clearInterval(checkInterval);
        resolve({ vmFunctions: vmFunctions, vm: bgVm, program: bgProgram });
      } else if (attempts >= maxAttempts) {
        clearInterval(checkInterval);
        reject(new Error('[BotGuard] Timeout esperando asyncSnapshotFunction'));
      }
      attempts++;
    }, 1);
  });
}

// Toma el snapshot del VM (lo que YouTube firma como prueba de origen).
function snapshot(botguard, args) {
  return new Promise(function (resolve, reject) {
    if (!botguard.vmFunctions || !botguard.vmFunctions.asyncSnapshotFunction) {
      return reject(new Error('[BotGuard] asyncSnapshotFunction ausente'));
    }
    botguard.vmFunctions.asyncSnapshotFunction(
      function (response) { resolve(response); },
      [ args.contentBinding, args.signedTimestamp, args.webPoSignalOutput, args.skipPrivacyBuffer ]
    );
  });
}

// Ejecuta el intérprete descargado y produce { webPoSignalOutput, botguardResponse }.
function runBotGuard(challengeData) {
  var interpreterJavascript = challengeData.interpreterJavascript.privateDoNotAccessOrElseSafeScriptWrappedValue;
  if (interpreterJavascript) {
    new Function(interpreterJavascript)();
  } else {
    throw new Error('[BotGuard] Sin intérprete JavaScript');
  }

  var webPoSignalOutput = [];

  return loadBotGuard({
    globalName: challengeData.globalName,
    program: challengeData.program
  }).then(function (botguard) {
    return snapshot(botguard, { webPoSignalOutput: webPoSignalOutput });
  }).then(function (botguardResponse) {
    return { webPoSignalOutput: webPoSignalOutput, botguardResponse: botguardResponse };
  });
}

// Crea el minter. OBLIGATORIO llamarlo exactamente una vez por página.
function createPoTokenMinter(webPoSignalOutput, integrityToken) {
  var getMinter = webPoSignalOutput[0];
  if (!getMinter) {
    throw new Error('PMD:Undefined - webPoSignalOutput[0] no está definido');
  }
  if (typeof getMinter !== 'function') {
    throw new Error('PMD:NotFunction - webPoSignalOutput[0] no es una función');
  }
  // getMinter() puede devolver un Promise o el callback directo.
  return Promise.resolve(getMinter(integrityToken)).then(function (mintCallback) {
    if (!mintCallback) {
      throw new Error('APF:Undefined - mintCallback indefinido');
    }
    if (typeof mintCallback !== 'function') {
      throw new Error('APF:NotFunction - mintCallback no es una función');
    }
    poTokenMinter = mintCallback;
    return true;
  });
}

// Mintea un token ligado al identificador recibido (visitorData o videoId).
function obtainPoToken(identifier) {
  if (!poTokenMinter) {
    throw new Error('MNT:NotInit - poTokenMinter sin inicializar');
  }
  return Promise.resolve(poTokenMinter(identifier)).then(function (result) {
    if (!result) {
      throw new Error('YNJ:Undefined - resultado indefinido');
    }
    if (!(result instanceof Uint8Array)) {
      throw new Error('ODM:Invalid - el resultado no es Uint8Array');
    }
    return result;
  });
}
</script></head><body></body></html>"""

/**
 * Parsea la respuesta cruda de `/api/jnn/v1/Create` a un objeto JSON que el WebView puede
 * incrustar directamente en JavaScript.
 *
 * La respuesta puede venir "desordenada" (scrambled): en ese caso el índice 1 es un string en
 * base64 con cada byte desplazado +97, y el reto real está dentro.
 */
internal fun parseChallengeData(rawChallengeData: String): String {
    val scrambled = JSONArray(rawChallengeData)

    val challengeData: JSONArray = if (scrambled.length() > 1 && scrambled.opt(1) is String) {
        JSONArray(descramble(scrambled.getString(1)))
    } else {
        scrambled.getJSONArray(0)
    }

    val messageId = challengeData.getString(0)
    val interpreterHash = challengeData.getString(3)
    val program = challengeData.getString(4)
    val globalName = challengeData.getString(5)
    val clientExperimentsStateBlob = challengeData.getString(7)

    val safeScript = firstStringOrNull(challengeData.opt(1))
    val trustedResourceUrl = firstStringOrNull(challengeData.opt(2))

    return JSONObject().apply {
        put("messageId", messageId)
        put("interpreterJavascript", JSONObject().apply {
            put("privateDoNotAccessOrElseSafeScriptWrappedValue", safeScript ?: JSONObject.NULL)
            put("privateDoNotAccessOrElseTrustedResourceUrlWrappedValue", trustedResourceUrl ?: JSONObject.NULL)
        })
        put("interpreterHash", interpreterHash)
        put("program", program)
        put("globalName", globalName)
        put("clientExperimentsStateBlob", clientExperimentsStateBlob)
    }.toString()
}

/**
 * Parsea la respuesta cruda de `/api/jnn/v1/GenerateIT`.
 *
 * @return el `integrityToken` como literal JavaScript `new Uint8Array([...])`, y su vida útil en segundos.
 */
internal fun parseIntegrityTokenData(rawIntegrityTokenData: String): Pair<String, Long> {
    val integrityTokenData = JSONArray(rawIntegrityTokenData)
    val tokenAsJsArray = bytesToJsUint8Array(base64ToBytes(integrityTokenData.getString(0)))
    return tokenAsJsArray to integrityTokenData.getLong(1)
}

/** Convierte un identificador (visitorData / videoId) en un literal JavaScript `new Uint8Array([...])`. */
internal fun stringToJsUint8Array(identifier: String): String =
    bytesToJsUint8Array(identifier.toByteArray(Charsets.UTF_8))

/**
 * Convierte la salida de `Uint8Array.toString()` de JavaScript ("97,98,99") a la representación
 * base64 propia de los PO tokens (URL-safe, con relleno).
 */
internal fun u8CsvToBase64(poToken: String): String {
    val bytes = poToken.split(",").map { it.trim().toInt().toByte() }.toByteArray()
    return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP)
}

private fun bytesToJsUint8Array(contents: ByteArray): String =
    "new Uint8Array([" + contents.joinToString(",") { (it.toInt() and 0xFF).toString() } + "])"

private fun firstStringOrNull(value: Any?): String? {
    val array = value as? JSONArray ?: return null
    for (i in 0 until array.length()) {
        val element = array.opt(i)
        if (element is String) return element
    }
    return null
}

/**
 * Decodifica el reto "desordenado": base64 (variante de YouTube, que usa '.' como relleno) y
 * luego suma 97 a cada byte.
 */
private fun descramble(scrambled: String): String {
    val bytes = base64ToBytes(scrambled)
    val shifted = ByteArray(bytes.size) { index -> (bytes[index] + 97).toByte() }
    return shifted.toString(Charsets.UTF_8)
}

/** Decodifica base64 en la variante de YouTube ('-', '_' y '.' como relleno). */
private fun base64ToBytes(base64: String): ByteArray {
    val normalized = base64
        .replace('-', '+')
        .replace('_', '/')
        .replace('.', '=')
    val padded = when (normalized.length % 4) {
        2 -> normalized + "=="
        3 -> normalized + "="
        else -> normalized
    }
    return Base64.decode(padded, Base64.DEFAULT)
}
