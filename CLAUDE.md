# Reina — Guía para agentes y colaboradores

Navegador Android (WebView) que traduce al español **al vuelo**: el texto de la página en su sitio y el **texto dentro de las imágenes** (OCR en el dispositivo y traducción dibujada sobre la misma imagen). Se distribuye como APK firmado, sin Google Play. Estrategia de **costo cero**: ML Kit en el dispositivo primero; las APIs en la nube con capa gratuita solo como respaldo o bajo demanda.

La descripción para usuarios, las instrucciones de compilación y el resumen de las pruebas están en `README.md`. Este archivo recoge las **reglas, convenciones y decisiones** que hay que respetar al cambiar el código.

---

## Reglas de desarrollo (obligatorias)

1. **Planificar primero.** Antes de escribir código complejo, añadir permisos del sistema o cambiar la arquitectura, presenta el diseño y espera aprobación.
2. **Protección de cuotas.** Todo texto que vaya a un proveedor externo:
   1. se normaliza;
   2. se fragmenta según `maxCharsPerRequest`;
   3. se busca antes en la caché de Room;
   4. pasa por `QuotaGuard`, que reserva la cuota antes de llamar y corta al 90 % del límite gratuito.
3. **Secretos fuera del código.**
   - Claves de API: cifradas con `SecretStore` (AES-256-GCM, clave del Android Keystore). Nunca en el código, en `BuildConfig`, en logs ni en git. No usar `EncryptedSharedPreferences` (deprecado).
   - El keystore (`*.jks`) y `keystore.properties` están en `.gitignore`.
4. **Simplicidad.** Sin dependencias pesadas ni arquitectura empresarial: módulo único y DI manual.
5. **Sin servicios en segundo plano.** Todo se ejecuta bajo demanda: descargas de modelos, actualización de la lista de bloqueo y limpieza de cachés.
6. **Privacidad.**
   - Sin analíticas, rastreadores ni Firebase.
   - Permisos: solo `INTERNET` y `ACCESS_NETWORK_STATE`. Añadir uno nuevo requiere aprobación (regla 1).
   - OkHttp sin interceptores de log.
7. **La nube solo a petición.** Las páginas completas siempre se traducen con ML Kit. La nube se usa en «Mejorar traducción» y, si el usuario lo activa, en el texto de las imágenes.
8. **Pruebas.**
   - Toda lógica pura nueva lleva pruebas unitarias en la JVM (`app/src/test`), y `./gradlew testDebugUnitTest` debe pasar antes de dar un cambio por terminado.
   - Los cambios en WebView o UI se prueban además en un dispositivo físico. Para los casos difíciles de reproducir se usan páginas sintéticas servidas por `adb reverse`.
   - Al servidor de pruebas se le cierra el proceso por su PID; no usar `pkill -f`.
9. **Control de versiones.** No ejecutar `git init` ni crear commits salvo que se pida explícitamente.

## Convenciones

**Idioma**
- Documentación, comentarios, textos de la UI y comunicación: **español**.
- Identificadores de código (clases, funciones, variables, archivos): **inglés**.

**Arquitectura**
- MVVM con Clean Architecture ligera en un **módulo único `app`**, con paquetes por capa (`core`, `domain`, `data`, `ui`).
- DI manual mediante `AppContainer`. Coroutines y Flow.
- Lógica testeable fuera de Android:
  - las reglas puras van en objetos o clases sin dependencias de Android (`TabRules`, `NavigationGuard`, `TextRegionPlanner`, `TilePlanner`, `Sites`…);
  - las dependencias de ML Kit y Room se abstraen tras interfaces para poder usar dobles en las pruebas.
- Las WebViews tienen el `Context` de la Activity, así que viven en la UI (`WebViewPool`), nunca en el ViewModel.

**Build y dependencias**
- Gradle Kotlin DSL. Toda dependencia va en el version catalog (`gradle/libs.versions.toml`).
- Room: los esquemas se versionan en `app/schemas` y cada cambio de esquema sube la versión con `AutoMigration`.

**Puente con JavaScript**
- Usar `WebMessageListener`; nunca `addJavascriptInterface`.
- El puente solo acepta mensajes del script propio (`assets/translator.js`), y los scripts se inyectan con `addDocumentStartJavaScript`.

**Contenido personal fuera del repositorio**
- El repositorio es público: nada de nombres, dedicatorias, fotos ni datos personales en el código, los comentarios o la documentación versionada.
- Los textos y la foto de «Acerca de» son recursos (`about_title`, `about_paragraphs`, `about_closing`, `about_signature`, `about_has_photo`, `about_photo`, `about_settings_subtitle`):
  - `app/src/generic/res` tiene los valores genéricos y está versionado;
  - `app/src/personal/res` tiene la versión propia, está en `.gitignore` y se respalda fuera del proyecto junto al keystore.
- `app/build.gradle.kts` añade `src/personal/res` si existe; si no, `src/generic/res`. Nunca ambos, para que no haya recursos duplicados.
- Cualquier recurso nuevo de este tipo debe existir en las dos carpetas.

**Versiones**
- Subir `versionCode` en cada APK distribuido.
- Copiar el APK a `release/Reina-<versionName>.apk`; la carpeta está en `.gitignore`.

## Stack

| Área | Tecnología |
|---|---|
| Lenguaje y UI | Kotlin, Jetpack Compose (Material 3) |
| Navegador | WebView mediante `AndroidView` y `androidx.webkit` |
| ML en el dispositivo | ML Kit: Text Recognition v2 (latino + coreano), On-Device Translation, Language ID |
| Persistencia | Room (cachés de traducción y OCR, historial, lectura, uso de cuota); DataStore (ajustes, secretos cifrados, pestañas); caché LRU en disco para imágenes renderizadas |
| Red | OkHttp, sin Retrofit |
| SDK | `minSdk` 26, `targetSdk` y `compileSdk` 37 |

Notas del build:
- El Compose BOM está fijado en 2026.09.00, porque 2026.11.x exige compileSdk 37.1.
- El release solo incluye ABIs ARM (`arm64-v8a`, `armeabi-v7a`); el debug las incluye todas para poder usar el emulador.

## Estructura de paquetes

```
com.astar.reina   (applicationId y namespace)
├── core/            TextNormalizer, Hashing, UrlResolver, SharedText, TextChunker, Sites, AppContainer
├── domain/
│   ├── model/       Translation, OcrBlock, TranslatedImage, EngineMode, ProviderId
│   ├── TranslateTextUseCase    normalizar → idioma → caché → motor → fallback → guardar
│   ├── TranslateBatchUseCase   lotes de segmentos de página, concurrencia limitada
│   ├── TranslateImageUseCase   OCR → agrupar bloques → traducir → renderizar
│   ├── TranslateManualTextUseCase   texto compartido / PROCESS_TEXT
│   ├── TextRegionPlanner       globos como bloque; tablas y recetas por línea
│   ├── QuotaGuard              corte al 90 % por proveedor y periodo
│   └── Ports                   interfaces que implementa data/ (testeables con dobles)
├── data/
│   ├── local/       Room: caché, caché de OCR, historial, lectura, uso de cuota (+ limpieza LRU)
│   ├── settings/    SettingsRepository (DataStore), SecretStore (Keystore), TabStore
│   ├── ocr/         MlKitOcrEngine, TilePlanner (franjas solapadas), RoomOcrCache
│   ├── langid/      MlKitLanguageIdentifier
│   ├── image/       AndroidImageRenderer, PixelAnalysis, FontFitter, ImageFormat, ImageFetcher, cachés
│   ├── adblock/     DomainBlocklist, NavigationGuard, AdBlocker
│   ├── webbridge/   PageTranslationBridge, ImageTranslationQueue, RenderedImageServer
│   └── provider/    TranslationProvider, MlKitProvider, MyMemoryProvider, AzureProvider,
│                    GoogleV2Provider
├── ui/
│   ├── browser/     BrowserScreen, BrowserViewModel (pestañas), WebViewPool, TabSwitcher,
│   │                TabRules, CosmeticFilter, BottomPanel
│   ├── home/, bookmarks/, history/, settings/, about/, image/
│   ├── quick/       QuickTranslateActivity translúcida (PROCESS_TEXT / SEND)
│   └── components/, theme/
└── assets/
    ├── translator.js       recorrido del DOM, observers, sustitución de texto e imágenes
    └── adblock/            lista oisd small incluida en el APK
```

## Diseño técnico

### Traducción del texto de la página
1. El script se inyecta al inicio del documento con `WebViewCompat.addDocumentStartJavaScript`.
2. Un `TreeWalker` recorre los nodos de texto e ignora `script/style/code/pre/textarea/input`.
3. Un `IntersectionObserver` limita la traducción a lo visible o a punto de verse.
4. El texto va a Kotlin en lotes de ~20 segmentos por `WebMessageListener`.
5. El JS reemplaza el texto y guarda el original (alternar traducción/original).
6. Un `MutationObserver` cubre el contenido dinámico (scroll infinito, SPAs).
7. La traducción es por nodo de texto; agruparla por bloque queda como mejora posible.

### Orden obligatorio de `TranslateTextUseCase`
1. Normalizar: trim, espacios y saltos de línea.
2. Detectar el idioma con Language ID. Si el origen es igual al destino, devolver el texto tal cual. En textos cortos se usa el idioma de la página, porque Language ID falla con ellos.
3. Buscar en la caché de Room por `hash(normalizedText + targetLang)`. Cada entrada guarda qué motor la produjo, y en modo nube un resultado local no cuenta como acierto.
4. Traducir:
   - en modo local, con ML Kit;
   - en modo nube, fragmentando según `maxCharsPerRequest`, consultando `QuotaGuard` y llamando al proveedor.
5. Si hay error, timeout o la cuota está agotada, recurrir a ML Kit.
6. Guardar en la caché, y también en el historial si es una traducción manual.

### Traducción de imágenes
```
<img> entra en el viewport (IntersectionObserver)
  ↓ filtros: tamaño mínimo (~120 px), sin iconos/sprites, no ya procesada, no animada
JS envía {id, currentSrc, tamaño renderizado} a Kotlin
  ↓
Bytes: descargados con OkHttp desde shouldInterceptRequest (una sola descarga; respeta el Referer)
  ↓
Caché de OCR por hash de bytes → si hay acierto, ir directo al render
  ↓
ML Kit OCR; las tiras altas se procesan por franjas solapadas con BitmapRegionDecoder, sin reducir la resolución
  ↓ ¿sin texto o ya en el idioma destino? → marcar la imagen y no tocarla
TextRegionPlanner: globos = un bloque; tablas y recetas por línea/celda (números y unidades intactos)
  ↓
AndroidImageRenderer: rellena con el fondo muestreado, cubre restos de letras y dibuja el texto ajustado con contraste
  ↓
JS sustituye src/srcset y conserva el original (pulsación larga = alternar)
```

Reglas:
- La concurrencia de OCR está limitada y la cola es prioritaria: primero la pestaña activa y lo más cercano al viewport.
- El interruptor «Traducir imágenes» es independiente del de texto.
- Las imágenes animadas (GIF, WebP, APNG) se omiten.
- Las imágenes de fondo CSS, `<canvas>` y el video quedan fuera de alcance.
- OCR:
  - reconocedor coreano (que también lee latino) si la página es coreana o de idioma desconocido;
  - reconocedor latino en el resto;
  - sin japonés, chino ni texto vertical.
- ML Kit a veces separa cada línea de un globo en bloques distintos (se unen), y sus cajas miden ~la altura de las mayúsculas (hay un paso de cobertura para los restos de letras).

### Motores de traducción
- **Local (por defecto): ML Kit.** Gratuito, ilimitado y sin conexión. Los modelos (~30 MB por idioma) se descargan bajo demanda.
- **Nube (opcional), detrás de la interfaz `TranslationProvider`:**

  ```kotlin
  interface TranslationProvider {
      val id: ProviderId
      val maxCharsPerRequest: Int
      suspend fun translate(text: String, sourceLang: String?, targetLang: String): Result<Translation>
  }
  ```

  | Proveedor | Capa gratuita | Notas |
  |---|---|---|
  | MyMemory | ~5k caracteres/día anónimo, ~50k/día con `de=<email>` | Proveedor inicial; el email lo configura el usuario |
  | Azure Translator F0 | 2M caracteres/mes | Sin sobregiro |
  | Google Cloud Translation v2 | 500k caracteres/mes | — |

### Bloqueo de anuncios y redirecciones
- **Lista:** oisd *small* (no EasyList ni StevenBlack), activa por defecto.
  - Está incluida en `assets/adblock` y se guarda como hashes FNV-1a de 64 bits ordenados, con búsqueda binaria por sufijo (~0,5 MB en memoria).
  - «Actualizar» en Ajustes la descarga bajo demanda y la valida antes de reemplazar la actual.
  - oisd *small* no incluye a propósito dominios de clic como `ad.doubleclick.net`.
- **Subrecursos:** se bloquean en `shouldInterceptRequest` con un 403 vacío, nunca los del propio sitio. Un CSS cosmético inyectado al inicio del documento oculta los huecos.
- **`NavigationGuard`** (marco principal):
  - **Se permiten:** las navegaciones al mismo sitio, los enlaces tocados, las 3xx y los saltos automáticos de hasta 5 s tras una navegación permitida.
  - **Se bloquea con aviso «Abrir»:** todo lo demás.
- **Otras apps** (`market:`, `intent:`, `tel:`…): siempre se pregunta, y solo tras un gesto del usuario. Un `intent://` con `browser_fallback_url` carga la versión web en Reina.
- **«Mismo sitio»:** heurística propia en `core/Sites`, no la PSL de OkHttp, que no carga en pruebas JVM y en Android depende de un inicializador.
- **Excepciones por sitio:** desde el menú ⋯ («Bloquear anuncios aquí»).
- **Sin contador de bloqueos.**

### Pestañas
- `BrowserViewModel` maneja una `BrowserTab` por pestaña, con su estado, su puente de traducción y su sitio.
- Las WebViews viven en `WebViewPool`, con un máximo de 6 vivas (LRU). Las demás se hibernan con `saveState`, que conserva el historial, y se recrean al volver a ellas.
- `ImageTranslationQueue` es compartida, con generaciones por pestaña y prioridad a la activa.
- Las pestañas (URL y título) se guardan en DataStore `tabs` (`TabStore`). Las miniaturas no se guardan.
- Botones:
  - «+» abre una pestaña nueva;
  - el contador abre el selector, en cuadrícula, con «Cerrar todas».
- Enlaces de otras apps: abren una pestaña nueva, o usan la activa si está vacía.
- `target=_blank` y `window.open`: abren una pestaña nueva solo tras un toque y si `NavigationGuard` lo permite; si no, aviso «Ventana emergente bloqueada · Abrir».
- Pulsación larga en un enlace: abrir en una pestaña nueva en segundo plano (aviso «Ver»), copiar o compartir.
- «Atrás» sin historial en una pestaña abierta por otra la cierra y vuelve a la de origen.

## Decisiones de producto

- **Idiomas:** destino español; origen principalmente inglés y coreano.
- **Casos de uso que guían el diseño:** webtoons (inglés y coreano), recetas, tablas de medidas de ropa, patrones y contenido general.
- **Sin conversión de unidades.**
- **Historial:** no hay historial de páginas visitadas. Solo existen:
  - el historial de traducciones manuales;
  - «Continuar leyendo» (URL, título y posición de las últimas 20 páginas).
- **Navegador predeterminado:** Reina puede elegirse como tal.
- **«Mejorar traducción»:** funciona como modo del menú (el siguiente toque elige el párrafo). Si el párrafo no tiene enlaces se traduce entero; si los tiene, nodo a nodo.
- **«Texto de imágenes con la nube»:** apagado por defecto.
- **Sitios `http://`:** se permiten, con aviso «No seguro» en la barra.
- **Buscador:** Google por defecto; se puede cambiar a DuckDuckGo o Bing en Ajustes.
- **Fuera de alcance:** clima, contador de rastreadores y escáner QR.
- **Limitaciones aceptadas del WebView:**
  - sin extensiones;
  - Google bloquea el inicio de sesión con cuenta de Google;
  - sesiones separadas de Chrome;
  - descargas, subida de archivos y video a pantalla completa se implementan aparte.
- **Seguridad del WebView:** Safe Browsing activo, `allowFileAccess=false` y sin acceso a contenido local.

## Fases de desarrollo y pruebas

El trabajo se organizó en fases. Cada una se cerró con:
- pruebas unitarias en la JVM (en la tabla, el total acumulado);
- pruebas manuales en un dispositivo físico ARM.

| Fase | Alcance | Tests (acumulado) | Estado |
|---|---|---|---|
| 1. Núcleo | ML Kit (traducción y Language ID), Room, `TranslateTextUseCase`, navegador WebView, favoritos, traducción del texto de la página | 18 | Hecha |
| 2. Imágenes al vuelo | Captura de bytes, OCR por franjas, agrupación de bloques, renderizado, sustitución, alternar original, cachés | 49 | Hecha |
| 3. Entradas externas | «Abrir con» y navegador predeterminado, texto e imágenes compartidas, `PROCESS_TEXT`, historial de traducciones, «Continuar leyendo» | 59 | Hecha |
| 4. Nube | Ajustes, `SecretStore`, MyMemory/Azure/Google v2, `QuotaGuard`, «Mejorar traducción» | 83 | Hecha |
| 5. Bloqueo | Lista oisd, bloqueo de subrecursos, CSS cosmético, `NavigationGuard`, aviso para otras apps, excepciones por sitio | 101 | Hecha |
| 6. Pestañas | `WebViewPool` con hibernación, cola compartida, selector, persistencia, menú de enlace | 106 | Hecha |

### Pruebas por fase

**Fase 1**
- **Unitarias:** `TextNormalizerTest`, `HashingTest`, `UrlResolverTest`, `TranslateTextUseCaseTest`.
  - Cubren la normalización, la clave de caché por idioma y la resolución de URL frente a búsqueda.
  - Del caso de uso: mismo idioma, idioma de la página como pista, modelo ausente y lotes deduplicados.
- **Manuales:** navegación y traducción de páginas reales.

**Fase 2**
- **Unitarias:** `TextRegionPlannerTest`, `TilePlannerTest`, `PixelAnalysisTest`, `FontFitterTest`, `ImageFormatTest`, `TranslateImageUseCaseTest`.
  - Agrupación de globos frente a líneas de tablas y recetas, usando cajas reales capturadas del dispositivo.
  - Franjas solapadas y fusión de bloques.
  - Fondo muestreado y crecimiento dentro del globo.
  - Ajuste de fuente.
  - Formatos animados.
  - Flujo completo con caché.
- **Manuales:** páginas sintéticas (globo en inglés, tabla de medidas, receta, tira coreana de 5000 px), pulsación larga e interruptor de imágenes.

**Fase 3**
- **Unitarias:**
  - `SharedTextTest`: distingue enlace de texto en lo compartido.
  - `TranslateManualTextUseCaseTest`: estructura de líneas, texto ya en español, modelo ausente.
- **Manuales:** compartir desde Chrome, `PROCESS_TEXT`, imagen compartida, «Continuar leyendo».
- **Pendiente:** «Reemplazar» en un campo editable y elegir Reina como predeterminado.

**Fase 4**
- **Unitarias:** `TextChunkerTest`, `QuotaGuardTest`, `TranslateTextCloudTest`, `CloudParsersTest`.
  - Fragmentación exacta, incluidos los bytes UTF-8 en coreano.
  - Corte al 90 % y periodos UTC.
  - Fallback a ML Kit.
  - Respuestas y errores de cada proveedor.
- **Manuales:** MyMemory real; Azure con una clave inválida (rechazo correcto).
- **Pendiente:** Azure y Google con claves reales.

**Fase 5**
- **Unitarias:**
  - `DomainBlocklistTest`: subdominios sí, padres y dominios parecidos no; carga de la lista incluida.
  - `NavigationGuardTest`: toque, 3xx, ventana de 5 s, sufijos públicos.
  - `SitesTest`.
- **Manuales:** una página sintética servida por `adb reverse` con:
  - recursos de anuncios y CSS;
  - capa JS;
  - `market://`;
  - `intent://` con versión web;
  - redirección JS tardía;
  - excepción por sitio;
  - «Actualizar lista».
- **Pendiente:** sitios reales con anuncios agresivos y logins OAuth.

**Fase 6**
- **Unitarias:** `TabRulesTest`: qué pestaña queda activa al cerrar y qué WebView hibernar (LRU, nunca la visible).
- **Manuales:**
  - `target=_blank` y «Atrás» de vuelta al origen;
  - `window.open` bloqueado;
  - abrir en segundo plano;
  - miniaturas;
  - restauración tras forzar el cierre;
  - 8 pestañas con hibernación conservando el historial;
  - traducción en una pestaña restaurada;
  - «Cerrar todas».

**Pendiente general:** probar en sitios reales de webtoons.

## Firma y distribución

- **Firma:**
  - el APK de release se firma con un keystore local;
  - `keystore.properties` (claves `storeFile`, `storePassword`, `keyAlias`, `keyPassword`) y el `.jks` viven en la raíz del proyecto, con permisos 600, y nunca se versionan;
  - se respaldan fuera del proyecto (junto con `app/src/personal/`), porque sin ellos no se pueden publicar actualizaciones que se instalen encima.
- **Compilación:** `./gradlew assembleRelease` genera `app/build/outputs/apk/release/app-release.apk`, que se copia a `release/Reina-<versión>.apk`.
- **Historial de versiones:**

  | Versión | versionCode | Contenido |
  |---|---|---|
  | 1.0 | 1 | Fases 1–4 |
  | 1.1 | 2 | Bloqueo de anuncios y pestañas |
