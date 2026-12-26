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
- `-PaboutGeneric` fuerza los genéricos aunque exista `src/personal` (APK para compartir: `release/Reina-<versionName>-generica.apk`).
- Cualquier recurso nuevo de este tipo debe existir en las dos carpetas.
- Fondos del inicio: a diferencia de «Acerca de», se **combinan**. `src/generic/assets/home_backgrounds` (versionada) va siempre y `src/personal/assets/home_backgrounds` se añade si existe (no con `-PaboutGeneric`). Un nombre repetido en las dos detiene el build.

**Versiones**
- Subir `versionCode` en cada APK distribuido.
- Copiar el APK a `release/Reina-<versionName>.apk`; la carpeta está en `.gitignore`.

## Stack

| Área | Tecnología |
|---|---|
| Lenguaje y UI | Kotlin, Jetpack Compose (Material 3) |
| Navegador | WebView mediante `AndroidView` y `androidx.webkit` |
| ML en el dispositivo | ML Kit: Text Recognition v2 (latino + coreano), On-Device Translation, Language ID |
| Persistencia | Room (cachés de traducción y OCR, historial, uso de cuota); DataStore (ajustes, secretos cifrados, pestañas); caché LRU en disco para imágenes renderizadas |
| Red | OkHttp, sin Retrofit |
| SDK | `minSdk` 26, `targetSdk` y `compileSdk` 37 |

Notas del build:
- El Compose BOM está fijado en 2026.09.00, porque 2026.11.x exige compileSdk 37.1.
- El release solo incluye ABIs ARM (`arm64-v8a`, `armeabi-v7a`); el debug las incluye todas para poder usar el emulador.

## Estructura de paquetes

```
com.astar.reina   (applicationId y namespace)
├── core/            FileNames, AcceptTypes, TextNormalizer, Hashing, UrlResolver, SharedText, TextChunker, Sites, AppContainer,
│                    DebugLog (solo debug)
├── domain/
│   ├── model/       Translation, OcrBlock, TranslatedImage, EngineMode, ProviderId
│   ├── TranslateTextUseCase    normalizar → idioma → caché → motor → fallback → guardar
│   ├── TranslateBatchUseCase   lotes de segmentos de página, concurrencia limitada
│   ├── TranslateImageUseCase   OCR → agrupar bloques → traducir → renderizar
│   ├── TranslateManualTextUseCase   texto compartido / PROCESS_TEXT
│   ├── SeamTranslator, SeamRules   globos cortados entre dos imágenes apiladas
│   ├── TextRegionPlanner       globos como bloque; tablas y recetas por línea
│   ├── QuotaGuard              corte al 90 % por proveedor y periodo
│   └── Ports                   interfaces que implementa data/ (testeables con dobles)
├── data/
│   ├── local/       Room: caché, caché de OCR, historial, uso de cuota (+ limpieza LRU)
│   ├── settings/    SettingsRepository (DataStore), SecretStore (Keystore), TabStore
│   ├── ocr/         MlKitOcrEngine, TilePlanner (franjas solapadas), RoomOcrCache
│   ├── download/    Downloader (gestor de descargas del sistema)
│   ├── langid/      MlKitLanguageIdentifier
│   ├── image/       AndroidImageRenderer, AndroidSeamStitcher, ImageExporter, PixelAnalysis, FontFitter, ImageFormat, ImageFetcher,
│   │                InterceptPolicy, HomeBackgroundStore, TabThumbnailStore, cachés
│   ├── adblock/     DomainBlocklist, NavigationGuard, AdBlocker
│   ├── webbridge/   PageTranslationBridge, ImageTranslationQueue, RenderedImageServer
│   └── provider/    TranslationProvider, MlKitProvider, MyMemoryProvider, AzureProvider,
│                    GoogleV2Provider
├── ui/
│   ├── browser/     BrowserScreen, BrowserViewModel (pestañas), WebViewPool, TabSwitcher,
│   │                GroupDialogs, TabRules, TabGroupRules, TabDropRules, TabDrag, GroupColors, CosmeticFilter, BottomPanel,
│   │                TabGroupStrip, ToolbarAutoHide, FileActions (descargas e imágenes), PageDialogs,
│   │                RenderRecovery
│   ├── home/        HomeScreen, HomeWallpaper, HomeBackgroundPicker
│   ├── bookmarks/, history/, settings/, about/, image/
│   ├── mascot/      MascotBrain (comportamiento, lógica pura), ClimbPlanner (zigzag, lógica pura),
│   │                MascotOverlay (Compose), PagePusher (empuja la página y la devuelve)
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
2. Detectar el idioma con Language ID. Si el origen es igual al destino, devolver el texto tal cual. En textos cortos se usa el idioma de la página, porque Language ID falla con ellos. Si detecta una lengua hermana del idioma de la página (gallego en una página en español, catalán/español, etc.; pares en `SimilarLanguages`), manda el de la página.
   - El idioma de la página sigue la misma regla: la detección sobre la muestra manda, salvo entre lenguas hermanas del `lang` declarado (caso real: Google en español detectado como gallego pedía el modelo de gallego).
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
JS sustituye src/srcset y conserva el original (pulsación larga = menú de imagen)
```

Reglas:
- La concurrencia de OCR está limitada y la cola es prioritaria: primero la pestaña activa y lo más cercano al viewport.
- El interruptor «Traducir imágenes» es independiente del de texto.
- Captura con OkHttp (`InterceptPolicy`, lógica pura): si el sitio rechaza a OkHttp (401/403/429/503, o HTML en lugar de la imagen: Cloudflare, anti-hotlink), la imagen la carga la WebView y el host deja de interceptarse durante la sesión. Esas imágenes se ven, pero no se traducen (no hay bytes).
- Una imagen que falla se reintenta sola 2 veces (4 s y 8 s), salvo si falta un modelo. Una imagen grande que se ve pequeña (<120 px) se vigila con `ResizeObserver` y se reevalúa si crece.
- Al sustituir una imagen sin `width`/`height` se fija solo `width` (un `height` la deformaría si el sitio fija el ancho por CSS).
- Diagnóstico: en compilaciones debug (`DebugLog`, tag `Reina`) el log dice por qué no se traduce cada imagen. En release no se escribe nada.
- Si un sitio no muestra imágenes por su detector de bloqueadores, la solución es la excepción «Bloquear anuncios aquí».
- **Globos cortados entre dos imágenes** (webtoons: el episodio son muchas imágenes apiladas):
  - `translator.js` envía con cada imagen sus vecinas ya cargadas (`above`/`below`) si están pegadas y miden lo mismo de ancho. Si una vecina carga después, la anterior se vuelve a pedir (`update`) sin quitar mientras tanto su traducción;
  - `SeamTranslator` lee una franja con el final de una y el principio de la otra (`AndroidSeamStitcher`), traduce solo los textos que cruzan el corte (`SeamRules`, lógica pura) y los dibuja una vez; cada imagen copia su mitad (`ImagePatch`) y no traduce por su cuenta esas líneas;
  - sin nada dibujado a los dos lados del corte no se hace OCR; sin texto que cruce, la imagen comparte el resultado guardado sin vecinas;
  - no cubre un globo repartido entre tres imágenes ni textos que lleguen al borde exterior de la franja (se traducen por partes).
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
- Las pestañas (URL, título, grupo y clave de miniatura) y los grupos se guardan en DataStore `tabs` (`TabStore`).
- Las miniaturas y los iconos de los sitios se guardan en la caché privada (`TabThumbnailStore`, `cacheDir/tab_thumbnails`), se borran al cerrar la pestaña y los huérfanos se limpian al arrancar. Las miniaturas se capturan al dejar la pestaña, abrir el selector o pausar la Activity; el icono se descarta al cambiar de sitio.
- **Selector** (`TabSwitcher`), siempre en 2 columnas:
  - pantalla principal: pestañas sueltas y grupos en el orden global; cada grupo es una sola tarjeta de su color con mosaico 2×2 («+N» si tiene más de 4 pestañas) y menú ⋮ (`TabGroupRules.items` y `mosaic`);
  - al tocar un grupo se entra en él y **toda la pantalla lleva su color**, incluidas las barras del sistema; texto, iconos y borde de la pestaña activa usan el color de contraste. También al añadirle pestañas;
  - buscador por título y dirección en todas las pestañas (`TabGroupRules.search`, sin distinguir mayúsculas ni acentos);
  - «Atrás»: cancela la selección, sale del grupo, borra la búsqueda y, por último, cierra el selector.
- **Tira del grupo** (`TabGroupStrip`), dentro de la barra inferior y sobre la dirección, con el color del grupo:
  - solo si la pestaña activa está en un grupo; se oculta con la barra al desplazar y desaparece al escribir una dirección o con el teclado abierto;
  - un icono por pestaña (sin icono, la inicial del sitio); la activa lleva un aro con ✕; «⌃» abre el selector dentro del grupo y «＋» crea una pestaña en él.
- Al cerrar la pestaña activa se queda en su grupo mientras tenga otras (`TabRules.nextActive`).
- **Deshacer:** cerrar una pestaña desde el selector o la tira avisa «Se cerró… · Deshacer» (solo la última). Vuelve a su posición y a su grupo, aunque este hubiera desaparecido, con el historial de su WebView. Cerrar con «Atrás» o «Cerrar todas» no lo ofrece.
- **Grupos** (`TabGroupRules`, lógica pura):
  - nombre libre del usuario (sin vacíos ni duplicados, máximo 30 caracteres); una pestaña está en un grupo como máximo;
  - color por grupo (`GroupColors`, lógica pura): 20 predefinidos en tres filas (pastel, vivos y fuertes, con el mismo tono por columna; por defecto el primero libre, empezando por los pastel) o uno personalizado con un selector propio en `Canvas` (saturación/brillo, tono y hexadecimal); el texto sobre el color se elige por contraste WCAG; se edita con «Editar grupo»;
  - las pestañas de un grupo se mantienen contiguas en el orden global;
  - eliminar un grupo no cierra sus pestañas: pasan a «Sin grupo»; un grupo sin pestañas desaparece solo;
  - un enlace abierto en pestaña nueva hereda el grupo de su origen; «Nueva pestaña» desde dentro de un grupo entra en él, al final si la pestaña activa es de fuera (`TabGroupRules.insertionIndex`); el «+» de la barra y los enlaces de otras apps no tienen grupo;
  - pulsación larga en la tarjeta de una pestaña para añadirla, moverla o quitarla.
- **Arrastrar y soltar** (`TabDropRules`, lógica pura; `TabDragState` y `tabDragGestures`): la pulsación larga levanta la tarjeta; si se suelta sin moverla, abre su menú.
  - Pantalla principal: pestaña suelta sobre otra → diálogo «Grupo nuevo» (el grupo queda en el sitio de la de destino); sobre un grupo → entra en él. Un grupo sobre cualquier tarjeta solo cambia de sitio, nunca se mezcla. Las pestañas sueltas no se reordenan ahí, porque soltar sobre una tarjeta ya significa agrupar.
  - Dentro de un grupo: sobre otra pestaña → ocupa su sitio; sobre la barra de arriba → sale del grupo. Si es la última se avisa antes de que el grupo se elimine (también con «Quitar del grupo»).
  - Añadir y sacar pestañas ofrece «Deshacer» (`TabDropRules.restore`), que recupera también el grupo y respeta lo que cambió entretanto.
  - Al buscar o seleccionar no se arrastra: la pulsación larga abre el menú, como con TalkBack.
  - El gesto lo sigue el contenedor en el pase inicial, no la tarjeta: la lista se desplaza sola cerca de los bordes y la tarjeta original puede salir de ella.
- Botones:
  - «+» abre una pestaña nueva;
  - el contador abre el selector, con «Cerrar todas» en su menú.
- Enlaces de otras apps: abren una pestaña nueva, o usan la activa si está vacía. Si el selector estaba abierto, se cierra (`externalOpened`).
- `target=_blank` y `window.open`: abren una pestaña nueva solo tras un toque y si `NavigationGuard` lo permite; si no, aviso «Ventana emergente bloqueada · Abrir».
- Pulsación larga en un enlace: abrir en una pestaña nueva en segundo plano (aviso «Ver»), abrirla en grupo, copiar o compartir.
  - «Abrir en pestaña nueva en grupo» (`openInGroup`): entra en el grupo de la página actual; si no tiene, crea uno con las dos, sin preguntar («Grupo», «Grupo 2»… y el primer color libre).
- «Atrás» sin historial en una pestaña abierta por otra la cierra y vuelve a la de origen.

### Archivos, video y memoria
- **Descargas** (`Downloader`, `FileActions`):
  - siempre se pregunta antes, con nombre y tamaño, y con advertencia si es una app; solo una pregunta a la vez;
  - Android 10+: gestor de descargas del sistema, a «Descargas», con las cookies y el Referer de la página. Android 8 y 9: el usuario elige dónde guardar y se copia con OkHttp (la otra vía pediría permiso de almacenamiento);
  - una pestaña abierta solo para el archivo (`target=_blank`) se cierra;
  - `blob:` y `data:` no se descargan: se avisa.
- **Nombre del archivo** (`FileNames`, lógica pura): `Content-Disposition` o la dirección, sin rutas ni caracteres de cambio de sentido.
- **Subir archivos:** selector del sistema (`ACTION_GET_CONTENT`). Siempre se responde a la página, también al cancelar; si no, no vuelve a abrirlo. Solo se aceptan `content://` de otras apps. Sin cámara.
- **Video a pantalla completa:** `FullscreenVideo` tapa toda la pantalla, sin barras y girando con el teléfono; «Atrás» o cambiar de pestaña salen.
- **Menú de imagen** (pulsación larga): ver original o traducida, guardar, compartir y, si lleva a otra página, las opciones del enlace. Lo pide `translator.js` (`imageMenu`), solo con toques reales; los iconos de menos de 60 px quedan para el menú de enlace. Se guarda lo que se ve.
- **Página cerrada por memoria:** `onRenderProcessGone` siempre devuelve `true`; si no, Android cierra la app entera (también en la WebView temporal de ventanas nuevas). La pestaña visible se recarga sola, y si se repite antes de 1 min se queda en «Esta página se cerró · Recargar» (`RenderRecovery`, lógica pura). Todas las WebViews comparten proceso: las demás se crean de nuevo al entrar en ellas, sin su historial de «Atrás».
- **Respaldo de favoritos** (Ajustes › Favoritos; `BookmarkBackup`, lógica pura): JSON con nombre, dirección, icono y orden. Importar solo añade los que faltan y descarta lo que no sea `http(s)`.

### Barra inferior que se oculta
- Como Chrome: sigue al scroll px a px (se oculta al bajar, vuelve al subir) y al terminar el gesto se acomoda del todo visible u oculta. Lógica pura en `ToolbarAutoHide`.
- La barra flota sobre la página; la WebView solo cambia de tamaño al cruzar el 0 (ocupa también el sitio de la barra en cuanto esta empieza a bajar y lo devuelve cuando se ve del todo), no en cada fotograma.
- Solo la mueven los desplazamientos del usuario (dedo o lanzamiento hasta 1,5 s después de soltar), nunca el empujón de la mascota ni los de la propia página. Tras cada cambio de tamaño se ignora el scroll 200 ms (al final del documento la WebView recorta su scroll y entraría en bucle).
- Vuelve siempre: arriba del todo, página nueva o cambio de pestaña, pantalla de inicio (fija). Ajuste «Ocultar la barra al desplazar», activado por defecto.
- Teclado: si lo abre un campo de la página (formularios), la barra se oculta (`forcedHidden`) y la página llega hasta el teclado; al cerrarlo vuelve. Si lo abre la barra de direcciones, la barra se queda.
- La mascota sigue a la barra: con la barra oculta se apoya en el borde inferior y no va al contador de pestañas.

### Pantalla de inicio: fondos
- `HomeBackgroundStore` lista `assets/home_backgrounds` (WebP, PNG o JPEG) y decodifica al ancho de la pantalla, con los dos últimos en memoria. Añadir o quitar fondos es solo cambiar archivos.
- Rotación (`HomeBackgroundPicker`, lógica pura), en Ajustes › Inicio: cada vez, cada hora, cada día (por defecto) o sin fondo.
  - Cada hora y cada día recorren todos los fondos en un orden barajado por vuelta, con horas y días locales, y nunca repiten el mismo dos periodos seguidos.
  - «Cada vez» elige al azar, distinto del anterior.
  - Se elige al aparecer el inicio.
- `HomeWallpaper` va detrás de todo, también de la barra inferior. Con fondo:
  - la WebView de la pestaña se oculta (`INVISIBLE`) para que no asome;
  - un velo del color del tema (más denso arriba y abajo, y bastante más en oscuro: los fondos son claros) hace legible el texto;
  - el texto pequeño sobre el dibujo (ayuda, «Añadir», nombres de favoritos) lleva una pastilla (`legibleOnWallpaper`).
- `tools/home_backgrounds.py` convierte diseños a WebP vertical (máx. 1080 × 2400, recorte centrado); por defecto los deja en la carpeta personal.

### Tema oscuro
- Ajustes › Apariencia: «Como el teléfono» (por defecto), «Claro» u «Oscuro» (`DarkMode`). Es independiente de los cuatro temas de color; cada uno tiene su paleta oscura en `Theme.kt`.
- `ReinaTheme` decide claro u oscuro y ajusta los iconos de las barras del sistema. Usar siempre los colores del tema con su papel: `ink` y `muted` para texto, `accent` con `onAccent`, `onPrimary` sobre `onAccent`, `swatch` (siempre claro) detrás de la corona. `ThemeContrastTest` exige 4,5 en todas las parejas.
- `applyNightMode` pasa el ajuste a Android 12+ (`setApplicationNightMode`), y con él cambian `values-night` (arranque y ventanas) y el `isLightTheme` que la WebView comunica a las páginas. En Android 8–11 el arranque y las páginas siguen al teléfono.
- `MainActivity` declara `uiMode` en `configChanges`: cambiar de tema no recrea las WebViews.
- **Páginas:** las que tienen modo oscuro propio usan el suyo; las demás se oscurecen con `setAlgorithmicDarkeningAllowed` («Oscurecer también las páginas», activado por defecto). Las imágenes no se invierten.
- Los colores de los grupos no cambian con el tema.

### Mascota
- Una osita sobre la barra inferior, dentro del área de la página (`MascotOverlay` en `BrowserScreen`). No flota sobre otras apps: eso pediría `SYSTEM_ALERT_WINDOW`.
- Solo captura los toques sobre su cuerpo; el resto llega a la WebView. Lo que queda por debajo del «suelo» se recorta, y así se asoma desde detrás de la barra.
- **Comportamiento en `MascotBrain`** (lógica pura, reloj y `Random` inyectados). Prioridad: agarrada → escondida por scroll → pasos en cola (reacciones, paseos, travesuras) → dormida → lupa → reposo.
- **Eventos:** scroll de la WebView visible (`WebViewPool.onScrolled`), bloqueos (`BrowserViewModel.mascotBlocked`), favorito guardado (`mascotBookmarked`; espera a que se cierre el aviso, que la taparía), traducción en curso (carga de la página, imágenes en cola, «Mejorar»).
- **Niveles** (`MascotLevel` en ajustes): Desactivada (ni se compone), Tranquila (solo reacciona), Juguetona (travesura cada ~5 min, máx. 6 por sesión), Traviesa (~2 min, máx. 15, más variedad). Siempre se esconde al desplazar la página.
- **Reacciones:** saludo al tocarla, enojo con 5 toques rápidos, sorpresa al bloquear algo, lupa al traducir, cobija antes de dormirse, y foto al guardar un favorito (1 de cada 2 veces, como mucho cada 2 min).
- **Travesuras** (Juguetona y Traviesa): paseo, escondite, contador de pestañas (Traviesa, 8 o más), helado, «leer contigo», salir por un lado y asomarse, y explorar.
  - **Asomarse por un borde:** sale caminando de la pantalla y a los 3–6 s se asoma por el borde derecho o el izquierdo (el dibujo volteado): un ojo, media cara, casi entera, y sale caminando. Un toque mientras se asoma la hace salir y saludar.
  - **Explorar:** trepa en zigzag (`ClimbPlanner`: tramos de 40–80 dp en una franja de 90–150 dp junto a una pared, para no tardar ~10 s por tramo cruzando la pantalla), descansa en la pared, hace algo (saludo, lupa, carcajada o cámara; el dibujo de asomarse es sobre la barra y en el aire sería una cabeza flotando) y decide al azar subir más o bajar, en zigzag o de un salto. En la pared, 1 de cada 3 veces se va por el costado y se asoma después a otra altura.
    - Altura máxima: el 60 % del área en el inicio y el 35 % sobre una página (`MASCOT_CLIMB_*` en `BrowserScreen`), nada con «Mejorar»; Juguetona sube hasta el 70 % de eso y una sola vez por exploración, Traviesa hasta 3.
    - Solo si el usuario no desplazó la página en los últimos 5 s.
    - Regla: nunca se queda en el aire. Si se le acaban los pasos, va a caminar por el suelo, la agarran o el límite baja, cae al suelo (la UI anima la caída desde `fallFrom`). Si el usuario desplaza la página, se esconde tras la barra al instante y vuelve a su rincón.
    - Un toque arriba la hace saludar sin bajar.
  - **Helado:** come ~5 s y 1 de cada 4 veces se le cae. Regla: el helado caído solo se muestra justo después de comerlo (si algo se interpone, se omite). Un toque no se lo tira.
  - **Leer contigo:** de espaldas mira la página (arriba) y luego baja la mirada; 1 de cada 3 veces empuja la página 60 dp, se ríe y la devuelve. Solo con una página cargada que se pueda desplazar, sin teclado ni «Mejorar», sin traducción en curso y si el usuario no la desplazó en los últimos 5 s. Máx. 2 empujones por sesión en Juguetona y 4 en Traviesa.
  - El empujón lo hace `PagePusher` con el scroll nativo de la WebView (sin JS) y recuerda la WebView y la posición: un toque, agarrarla, bajar de nivel o desactivarla devuelven la página. Si el usuario la desplaza, la página es suya y no se devuelve. Su propio scroll no la hace esconderse.
- El reloj corre solo con la Activity en primer plano: por fotograma mientras camina, cuatro veces por segundo si está quieta. Sin animaciones continuas.
- **Recursos** en `res/drawable-nodpi/mascot_*.webp`: 18 estados a 384 px de alto de pie (96 dp en pantalla) y la tira de caminar (18 fotogramas de 166×252). El fotograma se elige por la distancia caminada (0,875 dp por fotograma, medido en el video) para que los pies no patinen.
- El rincón se guarda como fracción del ancho (`mascotHome`).
- Los WebP se regeneran con `tools/mascot_assets.py <carpeta>` (Pillow, numpy y ffmpeg); no se editan a mano. Si cambia la altura de exportación o la velocidad medida, se actualizan `STATE_PX_PER_DP` y `WALK_DP_PER_FRAME` en `MascotOverlay`.
  - La app dibuja cada estado centrado en la posición de la osita: los dibujos asimétricos (cobija, helado caído) se centran en la corona (`CENTER_ON_HEAD`) y el helado caído se corta a la altura de los pies (`FEET_BASE`), para que no salte al cambiar de dibujo.
  - Los tres del borde (`EDGE_CUT`) traen una línea guía y la mano por delante: el script corta en la línea, o antes si la mano es una bola suelta sobre el cuerpo, y quita la mano (en la pantalla no hay pared que agarrar). La app pega ese corte al borde de la pantalla.

## Decisiones de producto

- **Idiomas:** destino español; origen principalmente inglés y coreano.
- **Casos de uso que guían el diseño:** webtoons (inglés y coreano), recetas, tablas de medidas de ropa, patrones y contenido general.
- **Sin conversión de unidades.**
- **Historial:** no hay historial de páginas visitadas. Solo existe el de traducciones manuales.
- **Inicio solo con favoritos.** «Continuar leyendo» se retiró (tabla incluida, Room v5): mostraba páginas abiertas para otros fines, y al cargar tarde las imágenes la posición recuperada se desplazaba. No añadir «más visitados» ni nada que aparezca en el inicio sin que el usuario lo elija.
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
  - sin descargas de archivos creados por la página (`blob:`).
- **Seguridad del WebView:** Safe Browsing activo, `allowFileAccess=false` y sin acceso a contenido local.

## Fases de desarrollo y pruebas

El trabajo se organizó en fases. Cada una se cerró con:
- pruebas unitarias en la JVM (en la tabla, el total acumulado);
- pruebas manuales en un dispositivo físico ARM.

| Fase | Alcance | Tests (acumulado) | Estado |
|---|---|---|---|
| 1. Núcleo | ML Kit (traducción y Language ID), Room, `TranslateTextUseCase`, navegador WebView, favoritos, traducción del texto de la página | 18 | Hecha |
| 2. Imágenes al vuelo | Captura de bytes, OCR por franjas, agrupación de bloques, renderizado, sustitución, alternar original, cachés | 49 | Hecha |
| 3. Entradas externas | «Abrir con» y navegador predeterminado, texto e imágenes compartidas, `PROCESS_TEXT`, historial de traducciones, «Continuar leyendo» (retirado después) | 59 | Hecha |
| 4. Nube | Ajustes, `SecretStore`, MyMemory/Azure/Google v2, `QuotaGuard`, «Mejorar traducción» | 83 | Hecha |
| 5. Bloqueo | Lista oisd, bloqueo de subrecursos, CSS cosmético, `NavigationGuard`, aviso para otras apps, excepciones por sitio | 101 | Hecha |
| 6. Pestañas | `WebViewPool` con hibernación, cola compartida, selector, persistencia, menú de enlace | 106 | Hecha |
| 7. Grupos de pestañas | Grupos con nombre y color, filtro por chips, selección múltiple, herencia, persistencia; corrección de lenguas hermanas en la detección | 123 | Hecha |
| 8. Mascota | 15 estados y caminar, arrastre, menú, sueño con cobija, travesuras por nivel (helado, leer contigo y empujar la página), foto al guardar favorito, ajustes | 155 | Hecha |
| 9. Mejoras | Imágenes más robustas (`InterceptPolicy`, reintentos, reevaluación por tamaño), barra inferior que se oculta, fondos del inicio | 176 | Hecha |
| 10. Mascota exploradora | Trepar en zigzag, bajar en zigzag o de un salto, salir por un lado y asomarse por un borde | 189 | Hecha |
| 11. Selector de pestañas | Grupos como tarjetas con mosaico, color del grupo a pantalla completa, buscador, «Deshacer» y miniaturas guardadas | 192 | Hecha |
| 12. Tira del grupo | Pestañas del grupo en la barra inferior, cerrar sin salir del grupo, iconos de sitios guardados | 196 | Hecha |
| 13. Globos cortados | Texto repartido entre dos imágenes apiladas (webtoons) | 203 | Hecha |
| 14. Archivos y memoria | Descargas, subir archivos, video a pantalla completa, menú de imagen, respaldo de favoritos, recuperación de páginas cerradas por memoria | 214 | Hecha |
| 15. Menú de enlace con grupo | «Abrir en pestaña nueva en grupo» | 215 | Hecha |
| 16. Tema oscuro | Automático, claro u oscuro; páginas oscurecidas | 217 | Hecha |
| 17. Arrastrar y soltar | Agrupar, sacar y ordenar pestañas arrastrando; ordenar grupos | 224 | Hecha |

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
- **Manuales:** compartir desde Chrome, `PROCESS_TEXT`, imagen compartida.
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
- **Pendiente:** sitios reales con anuncios agresivos, e iniciar sesión en sitios con el bloqueo activo (contraseña y OAuth). Se omitió a propósito antes de la 1.3 por no ser prioritario; si un inicio de sesión falla, probar primero con «Bloquear anuncios aquí» apagado.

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

**Fase 7**
- **Unitarias:**
  - `TabGroupRulesTest`: nombres válidos, contigüidad al crear, añadir, mover y quitar; eliminar un grupo conserva sus pestañas; grupo vacío eliminado y filtro de vuelta a «Todas».
  - `GroupColorsTest`: paleta, primer color libre, hexadecimal, HSV de ida y vuelta y contraste del texto.
  - `SimilarLanguagesTest` y un caso nuevo en `TranslateTextUseCaseTest`: gallego detectado en una página en español.
- **Manuales (emulador API 37):**
  - crear (selección múltiple y desde la pulsación larga), nombre duplicado rechazado, renombrar, añadir pestañas, quitar una, eliminar el grupo conservando sus pestañas;
  - grupo que desaparece al cerrar su última pestaña, con el filtro de vuelta a «Todas»;
  - herencia al abrir un enlace en segundo plano; el «+» de la barra crea la pestaña sin grupo;
  - restauración tras forzar el cierre;
  - colores: paleta, selector personalizado (arrastre y hexadecimal), texto blanco sobre color oscuro, edición y restauración; los grupos guardados sin color reciben uno de la paleta.
- **Manuales (dispositivo físico, Android 15, 720×1600):** todo lo anterior.

**Fase 8**
- **Unitarias:** `MascotBrainTest`: estados y prioridades, sueño y despertar gruñón, enfado por toques rápidos, arrastre y rincón, protesta en el centro, velocidad, frecuencia y límite de travesuras por nivel, escondite, contador de pestañas, siesta y bajar de nivel.
- **Manuales (emulador API 37):** saludo, asomarse al desplazar, arrastre con sorpresa y caída, mantener y mover sin abrir el menú, menú, desactivar con «Deshacer», enojo y caminata, protesta en Traviesa, lupa al cargar, sueño y despertar, rincón conservado tras forzar el cierre, Ajustes.
- **Unitarias (ampliación):** helado que se cae a veces y solo justo después de comerlo (también si una reacción se interpone), toque que no lo tira; leer contigo con y sin empujón, página devuelta al tocarla, agarrarla o bajar de nivel, scroll propio que no la esconde, scroll del usuario que se queda con la página, sin empujón con traducción en curso ni sin página ni justo después de desplazar, límite de empujones; foto al azar y con espera; cobija antes de dormir.
- **Manuales (dispositivo físico, Android 15, 720×1600):** todo lo anterior más paseo, escondite y contador en uso real; helado con caída, leer contigo con empujón y página devuelta a su posición exacta, foto al guardar un favorito tras cerrarse el aviso (con intervalos y probabilidades acortados en una compilación temporal).

**Fase 9**
- **Unitarias:**
  - `InterceptPolicyTest`: imagen válida, rechazo del host (401/403/429/503 y HTML con 200), errores sueltos que no marcan el host, límite de hosts.
  - `ToolbarAutoHideTest`: seguir al dedo, arriba siempre visible, lanzamiento, scroll de la app ignorado, acomodo, desactivar, recorte por cambio de tamaño, teclado de formulario.
  - `HomeBackgroundPickerTest`: vueltas completas, sin repetir seguidos, estable en el periodo, «cada vez» sin repetir, días y horas locales.
- **Manuales (dispositivo físico, Android 15, 720×1600):**
  - página sintética por `adb reverse` con un host que rechaza a OkHttp, una página de desafío, una imagen que falla tres veces y una imagen que crece;
  - barra al bajar, subir, llegar al final del documento y abrir un enlace;
  - teclado de la barra de direcciones frente al de un formulario real;
  - fondo personal en el inicio, legibilidad y chips del ajuste.

**Fase 10**
- **Unitarias:**
  - `ClimbPlannerTest`: zigzag que sube de verdad, en diagonal y cambiando de sentido, dentro de los bordes; termina en la pared elegida; se queda en una franja junto a ella; no pasa del límite; bajada en zigzag hasta el suelo.
  - `MascotBrainTest` (ampliación): explora solo en Juguetona y Traviesa y con sitio; zigzag hasta una pared, descanso y vuelta al rincón; subir más, bajar en zigzag o de un salto; Juguetona más bajo y una sola vez; asomarse en orden y por los dos lados; toque al asomarse; scroll, límite que baja y agarre estando arriba.
- **Manuales (dispositivo físico, Android 15, 720×1600, con intervalos acortados en una compilación temporal):** zigzag e inclinación al trepar en el inicio, descanso en la pared, subir más, bajada en zigzag, salto con sorpresa, sueño al terminar; salir por la izquierda y asomarse por el borde derecho con el corte pegado al borde.
- **Pendiente:** ver en el dispositivo el asomarse por el borde izquierdo (volteado) y explorar sobre una página.

**Fase 11**
- **Unitarias:** `TabGroupRulesTest` (ampliación): una tarjeta por grupo en el orden global, mosaico con «+N», búsqueda sin acentos ni mayúsculas, pestaña reabierta en su posición y su grupo.
- **Manuales (dispositivo físico, Android 15, 720×1600):** grupo de 5 con mosaico y «+2»; color pastel y oscuro personalizado a pantalla completa; miniaturas, grupo y color tras reiniciar la app; búsqueda con el teclado abierto; cerrar la pestaña activa y deshacer; vaciar un grupo y recuperarlo con «Deshacer».
- **Pendiente:** muchas pestañas y grupos a la vez en uso real.

**Fase 12**
- **Unitarias:** `TabRulesTest` (ampliación): al cerrar la activa se queda en su grupo; la última del grupo sigue la regla general. `TabGroupRulesTest` (ampliación): posición de una pestaña nueva, desde dentro y desde fuera del grupo.
- **Manuales (dispositivo físico, Android 15, 720×1600):** cambiar, crear, cerrar y deshacer desde la tira; abrir el grupo con «⌃»; tira oculta con el teclado de la dirección y al desplazar, y deslizable con 8 pestañas; herencia del grupo por enlace `_blank`, `window.open` y segundo plano; iconos tras forzar el cierre.
- **Pendiente:** cierre de la última del grupo desde la tira.

**Fase 13**
- **Unitarias:** `SeamRulesTest` (franja, qué texto cruza, líneas cubiertas, algo dibujado) y `TranslateImageUseCaseTest` (ampliación): globo traducido una vez y repartido, vecina sin texto cortado, vecina que no se puede juntar.
- **Manuales (dispositivo físico, Android 15, 720×1600):** ocho uniones reales de un webtoon servidas por `adb reverse`, con el globo entero y sin marca en el corte; alternar original y traducción; vecina que carga tarde y corrige la imagen de arriba; el mismo episodio en m.webtoons.com.
- **Pendiente:** webtoons en coreano y «Texto de imágenes con la nube».

**Fase 14**
- **Unitarias:** `FileNamesTest` (nombre del servidor o de la dirección, rutas y caracteres engañosos, apps), `AcceptTypesTest`, `RenderRecoveryTest` (una recarga y para) y `BookmarkBackupTest` (ida y vuelta, archivos ajenos, direcciones no web).
- **Manuales (dispositivo físico, Android 15, 720×1600), con una página sintética por `adb reverse`:** descarga con cookie y nombre con acentos, desde `_blank` (la pestaña se cierra), aviso de app y de `blob:`; subir uno y dos archivos, y repetir tras cancelar; menú de imagen con y sin enlace, guardar la traducida y abrir compartir; video a pantalla completa y «Atrás»; memoria agotada de verdad una vez (se recarga) y dos seguidas (se detiene y «Recargar» funciona); exportar, importar, repetir la importación y rechazar otro archivo.
- **Actualización 1.2 → 1.3 con el APK final:** se conservan favoritos con icono, tema, pestañas, historial y modelos; las lecturas guardadas desaparecen.
- **Pendiente:** girar el video, y guardar en Android 8 y 9 (sin prioridad: los teléfonos en uso tienen Android 15).
- La pulsación larga nativa va antes que la de la página: si la WebView la consume, no llega `contextmenu` (por eso las imágenes devuelven `false`).

**Fase 15**
- **Unitarias:** `TabGroupRulesTest` (ampliación): nombre automático libre, sin distinguir mayúsculas.
- **Manuales (dispositivo físico, Android 15, 720×1600):** crear el grupo desde una página suelta, segunda pestaña en el mismo grupo y grupo nuevo desde otra página suelta.

**Fase 16**
- **Unitarias:** `ThemeContrastTest`: contraste de cada pareja de texto y fondo en los cuatro temas, claro y oscuro; los fondos oscuros lo son de verdad.
- **Manuales (dispositivo físico, Android 15, 720×1600):** las tres opciones y el interruptor de páginas; cambiar el modo del teléfono con la app abierta (misma página y pestañas); página sin modo oscuro, página con el suyo e imagen con los colores intactos; m.webtoons.com; inicio con fondo, selector, grupo, menús, hoja rápida, Historial, Ajustes y Acerca de; los cuatro temas de color.
- **Pendiente:** Android 8–11 y ver el arranque (círculo celeste tras la corona).

**Fase 17**
- **Unitarias:** `TabDropRulesTest`: qué pasa al soltar cada tarjeta en cada sitio, orden nuevo de pestañas y grupos enteros, y «Deshacer» con el grupo eliminado, con cambios entretanto y con el nombre ya ocupado.
- **Manuales (dispositivo físico, Android 15, 720×1600, tema oscuro):** agrupar arrastrando (crear y cancelar), añadir a un grupo, mover un grupo sobre una pestaña y sobre otro grupo, ordenar dentro de un grupo, sacar una pestaña y la última (cancelar, aceptar y «Deshacer»), desplazamiento automático, «Atrás» a mitad del arrastre, menús con la pulsación larga (también al buscar) y orden conservado tras forzar el cierre.
- `createGroup` reordena antes de crear el grupo: `commitTabs` quita los grupos vacíos.
- **Pendiente:** el gesto con el tema claro y con TalkBack.

**Pendiente general:** webtoons reales probados en m.webtoons.com (texto de imágenes traducido).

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
  | 1.2 | 3 | Grupos de pestañas, corrección de lenguas hermanas y mascota |
  | 1.3 | 4 | Fases 9–14: selector de pestañas y tira del grupo, fondos del inicio, barra que se oculta, globos cortados, descargas, archivos, video, menú de imagen, respaldo de favoritos; sin «Continuar leyendo» |
  | 1.4 | 5 | Fases 15 y 16: «Abrir en pestaña nueva en grupo», tema oscuro y más colores para los grupos |
  | 1.5 | 6 | Fase 17: arrastrar y soltar pestañas y grupos; el selector se cierra al abrir enlaces de otras apps |
