# Reina

**Navegador para Android que traduce al español mientras navegas, incluido el texto que aparece dentro de las imágenes.**

Reina es un navegador basado en WebView que traduce las páginas en el propio dispositivo y al vuelo:

- **Texto de la página:** se reemplaza en su sitio, sin recargar y sin romper el diseño.
- **Texto dentro de imágenes:** OCR en el dispositivo, y la traducción se dibuja encima de la misma imagen (globos de webtoons, tablas de medidas, recetas, patrones…).

Funciona sin cuentas ni servidores propios. La traducción usa ML Kit: es gratuita, ilimitada y funciona sin conexión. Los proveedores en la nube con capa gratuita (MyMemory, Azure Translator, Google Cloud Translation) son opcionales y solo se usan cuando el usuario los pide.

> Proyecto personal, distribuido como APK firmado (no está en Google Play). Idioma de destino: español. Idiomas de origen principales: inglés y coreano.

---

## Índice

- [Funciones](#funciones)
- [Por qué un navegador propio](#por-qué-un-navegador-propio)
- [Requisitos](#requisitos)
- [Compilar y ejecutar](#compilar-y-ejecutar)
- [Arquitectura](#arquitectura)
- [Cómo funciona la traducción](#cómo-funciona-la-traducción)
- [Historial de desarrollo y pruebas](#historial-de-desarrollo-y-pruebas)
- [Privacidad y seguridad](#privacidad-y-seguridad)
- [Limitaciones conocidas](#limitaciones-conocidas)
- [Créditos](#créditos)
- [Licencia](#licencia)

---

## Funciones

**Traducción**
- Traducción automática del texto de la página: solo lo visible o a punto de verse, con soporte para scroll infinito y SPAs.
- Traducción de imágenes al vuelo:
  - OCR latino y coreano.
  - Las tiras verticales muy altas se procesan por franjas solapadas.
  - Pulsación larga sobre una imagen para ver la original o la traducida, guardarla o compartirla.
  - Si un sitio rechaza la descarga de la app, la imagen se carga igual (sin traducir); las que fallan se reintentan solas.
- Interruptores independientes para texto e imágenes; alternar entre traducción y original.
- «Mejorar traducción»: retraduce un párrafo con un proveedor en la nube, bajo demanda.

**Navegación**
- Pestañas múltiples:
  - selector en dos columnas con miniaturas, buscador y «Deshacer» al cerrar una pestaña;
  - hibernación automática (máximo 6 WebViews vivas);
  - grupos con nombre y color propios (Lectura, Recetas…): cada uno es una tarjeta con mosaico y, al entrar, su color llena la pantalla;
  - arrastrar y soltar para agrupar pestañas, sacarlas de un grupo y ordenar;
  - tira con las pestañas del grupo en la barra inferior, para cambiar entre ellas sin abrir el selector;
  - restauración al volver a abrir la app.
- Bloqueo de anuncios con la lista [oisd small](https://oisd.nl/):
  - CSS que oculta los huecos de anuncios;
  - bloqueo de redirecciones no autorizadas;
  - aviso antes de abrir Play Store u otra app.
- La barra inferior se oculta al desplazar hacia abajo y vuelve al subir, como en Chrome; también se oculta mientras escribes en un formulario de la página.
- Favoritos (con respaldo en un archivo) e historial de traducciones manuales.
- Descargas, subida de archivos y video a pantalla completa.
- Guardar o compartir imágenes, también ya traducidas, con una pulsación larga.
- Tema claro u oscuro, automático según el teléfono o fijo, que también oscurece las páginas.
- Abrir un enlace en una pestaña nueva dentro de un grupo, desde su menú.
- Pantalla de inicio con fondos ilustrados que cambian cada día (o cada hora, o cada vez que se abre).

**Mascota**
- Una osita que vive sobre la barra inferior: busca con la lupa mientras se traduce, saluda, se tapa con la cobija y se duerme, se asoma tras la barra mientras lees, se sorprende cuando se bloquea un anuncio y a veces le saca una foto a la página cuando la guardas en favoritos.
- De vez en cuando hace alguna travesura pequeña: pasea, juega al escondite, come helado (que a veces se le cae) o lee contigo; alguna vez empuja la página un poquito, se ríe y la devuelve a su sitio.
- También explora: trepa en zigzag por la pantalla, se queda un rato en la pared y decide si sube más o baja (en zigzag o de un salto). A veces sale por un lado y se asoma después por un borde.
- Se puede arrastrar a cualquier sitio; al soltarla cae al suelo y recuerda su rincón.
- Cuatro niveles en Ajustes: Desactivada, Tranquila, Juguetona (por defecto) y Traviesa. Pulsación larga sobre ella para dormirla una hora o desactivarla (con «Deshacer»).

**Integración con Android**
- Puede ser el navegador predeterminado y abrir enlaces compartidos desde otras apps.
- «Traducir con Reina» en el menú de texto seleccionado de cualquier app (`ACTION_PROCESS_TEXT`).
- Traducción de capturas e imágenes compartidas.

**Nube opcional y controlada**
- Claves de API cifradas con el Android Keystore.
- `QuotaGuard` corta al 90 % de la capa gratuita de cada proveedor, para no generar cargos nunca.

## Por qué un navegador propio

- **Extensiones o apps externas:** una app de terceros no puede modificar el contenido de las páginas dentro de Chrome o Firefox.
- **Navegadores comerciales:** traducen el texto, pero no las imágenes en línea. Google Lens lo hace imagen por imagen, a mano y enviando la imagen a un servidor.
- **`AccessibilityService` con overlay:** se descartó porque es frágil, se desalinea al hacer scroll y consume mucha batería.

## Requisitos

| | |
|---|---|
| Android | 8.0 o superior (`minSdk` 26); `targetSdk` 37 |
| Arquitecturas (release) | `arm64-v8a`, `armeabi-v7a` |
| Desarrollo | Android Studio reciente, JDK 17+, SDK de Android 37 |
| Espacio | ~30 MB por par de idiomas de ML Kit (se descargan bajo demanda) |

## Compilar y ejecutar

```bash
# Build de depuración (incluye todas las ABI para usar el emulador)
./gradlew assembleDebug

# Pruebas unitarias (JVM)
./gradlew testDebugUnitTest

# Instalar en un dispositivo conectado
./gradlew installDebug
```

### Build de release firmado

La firma se lee de un archivo `keystore.properties` en la raíz del proyecto. Ese archivo está en `.gitignore`, igual que cualquier `*.jks`:

```properties
storeFile=mi-keystore.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Para generar el APK:

```bash
./gradlew assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

Sin `keystore.properties`, el build de release se genera sin firmar.

### Regenerar los dibujos de la mascota

Los WebP de `app/src/main/res/drawable-nodpi/mascot_*.webp` salen de los dibujos originales (PNG con fondo blanco) y de un video de la osita caminando:

```bash
python3 tools/mascot_assets.py <carpeta_con_los_originales>
```

El script quita el fondo, escala los estados a la misma altura y extrae un ciclo de 18 pasos del video. Necesita Python 3 con Pillow y numpy, y `ffmpeg`. Los nombres de archivo esperados están al principio del script. Imprime la velocidad medida de la caminata: si cambia, hay que actualizar `WALK_DP_PER_FRAME` en `MascotOverlay`.

### Personalizar «Acerca de»

Los textos de la pantalla «Acerca de» salen de `app/src/generic/res/values/about.xml`. Para tener una versión propia (una dedicatoria o una foto) sin publicarla:

1. Crea `app/src/personal/res` con los mismos recursos.
2. Si `about_has_photo` vale `true`, añade la foto en `drawable-nodpi/about_photo.webp`.

Si esa carpeta existe, Gradle la usa en lugar de la genérica. Está en `.gitignore`.

### Fondos de la pantalla de inicio

Los fondos salen de dos carpetas, y la app usa las dos juntas:

- `app/src/generic/assets/home_backgrounds/`: versionada, va en todos los APK.
- `app/src/personal/assets/home_backgrounds/`: fuera de git (`.gitignore`); se añade si existe, salvo con `-PaboutGeneric`.

Un mismo nombre de archivo en las dos carpetas detiene el build. Se aceptan WebP, PNG y JPEG en vertical (la app los recorta por el centro). Para convertir diseños a WebP vertical (máx. 1080 × 2400):

```bash
python3 tools/home_backgrounds.py <carpeta_con_los_diseños> [carpeta_destino]
```

Por defecto el destino es la carpeta personal. Cada cuánto cambia el fondo se elige en Ajustes › Inicio (cada vez, cada hora, cada día o sin fondo).

### Proveedores en la nube (opcional)

No hace falta configurar nada para usar la app: por defecto todo pasa por ML Kit. Para usar la nube, introduce las claves en **Ajustes → Traducción**. Nunca van en el código, en `BuildConfig` ni en el repositorio.

| Proveedor | Capa gratuita | Necesita |
|---|---|---|
| MyMemory | ~5k caracteres/día (~50k con email) | Nada; email opcional |
| Azure Translator F0 | 2M caracteres/mes | Clave y región |
| Google Cloud Translation v2 | 500k caracteres/mes | Clave de API |

## Arquitectura

MVVM con una Clean Architecture ligera en un **módulo único** (`app`), organizado en paquetes por capa:

- **Inyección de dependencias:** manual, con `AppContainer`.
- **Asincronía:** Coroutines y Flow.
- **Servicios en segundo plano:** ninguno; todo se ejecuta bajo demanda.

```
com.astar.reina
├── core/        Utilidades puras (normalización, hashing, URLs, sitios) y AppContainer
├── domain/      Casos de uso: TranslateText, TranslateBatch, TranslateImage, QuotaGuard…
├── data/
│   ├── local/       Room: caché de traducciones, caché de OCR, historial, cuotas
│   ├── settings/    DataStore (ajustes, pestañas) y SecretStore (Keystore + AES-GCM)
│   ├── ocr/         ML Kit Text Recognition (latino + coreano, por franjas)
│   ├── langid/      ML Kit Language ID
│   ├── image/       Renderizado de la traducción sobre la imagen, caché de bytes
│   ├── adblock/     Lista de dominios, NavigationGuard, AdBlocker
│   ├── webbridge/   Puente WebView ↔ Kotlin (WebMessageListener) y cola de imágenes
│   └── provider/    ML Kit, MyMemory, Azure, Google v2
├── ui/          Compose: browser (pestañas, WebViewPool), home, bookmarks, history,
│                settings, quick (traducción rápida translúcida), mascot, components, theme
└── assets/
    ├── translator.js       Recorrido del DOM, observers, sustitución de texto e imágenes
    └── adblock/            Lista oisd small incluida en el APK
```

### Stack

| Área | Tecnología |
|---|---|
| Lenguaje y UI | Kotlin, Jetpack Compose (Material 3) |
| Navegador | WebView mediante `AndroidView` y `androidx.webkit` |
| ML en el dispositivo | ML Kit: Text Recognition v2 (latino + coreano), Translation, Language ID |
| Persistencia | Room (con AutoMigration y esquemas versionados en `app/schemas`) y DataStore |
| Red | OkHttp, sin Retrofit |
| Build | Gradle Kotlin DSL y version catalog (`gradle/libs.versions.toml`) |

## Cómo funciona la traducción

### Texto de la página

1. Un script se inyecta al inicio del documento con `WebViewCompat.addDocumentStartJavaScript`.
2. Un `TreeWalker` recorre los nodos de texto. Ignora `script`, `style`, `code`, `pre` y los campos de formulario.
3. Un `IntersectionObserver` limita la traducción a lo visible o a punto de verse.
4. El texto se envía a Kotlin en lotes de ~20 segmentos mediante `WebMessageListener`, no con `addJavascriptInterface`. El puente solo acepta mensajes del script propio.
5. `TranslateTextUseCase` procesa cada segmento en este orden:
   1. normaliza el texto;
   2. detecta el idioma;
   3. consulta la caché de Room;
   4. traduce con el motor elegido;
   5. si algo falla, recurre a ML Kit;
   6. guarda el resultado en la caché.
6. El script reemplaza el texto y guarda el original. Un `MutationObserver` traduce el contenido que se añade después.

### Imágenes

```
<img> entra en el viewport → filtros (tamaño mínimo, sin iconos, sin animadas)
  → bytes capturados en shouldInterceptRequest (sin descargar dos veces y respetando el Referer)
  → caché de OCR por hash de bytes
  → ML Kit OCR (franjas solapadas en tiras altas) → agrupación en bloques/globos/celdas
  → traducción por bloque (los números y unidades de las tablas se conservan)
  → ImageRenderer: rellena con el color de fondo muestreado y dibuja el texto ajustado
  → el JS sustituye src/srcset, conservando el original para alternar
```

### Bloqueo de anuncios y redirecciones

- **Subrecursos:** las peticiones a dominios de la lista oisd small se bloquean en `shouldInterceptRequest`, nunca las del propio sitio. La lista se guarda como hashes de 64 bits ordenados (~0,5 MB en memoria) y se busca por sufijo de dominio.
- **CSS cosmético:** se inyecta al inicio del documento para ocultar los huecos de anuncios.
- **Navegación del marco principal:** `NavigationGuard` permite las navegaciones al mismo sitio, los enlaces tocados, las redirecciones 3xx y los saltos automáticos hasta 5 s después de una navegación permitida. El resto se bloquea con un aviso «Abrir».
- **Otras apps** (`market:`, `intent:`, `tel:`…): siempre se pregunta antes de abrirlas. Un `intent://` con `browser_fallback_url` carga la versión web dentro de Reina.
- **Excepciones:** se pueden añadir por sitio desde el menú ⋯.

## Historial de desarrollo y pruebas

El proyecto se construyó por fases. Cada fase entregó funcionalidad usable, pruebas unitarias en la JVM y pruebas manuales en un dispositivo físico ARM con páginas sintéticas servidas por `adb reverse`.

| Fase | Entrega | Pruebas unitarias nuevas | Total |
|---|---|---|---|
| 1 | Núcleo: navegador y traducción de texto | 18 | 18 |
| 2 | Traducción de imágenes al vuelo | 31 | 49 |
| 3 | Entradas externas e historial | 10 | 59 |
| 4 | Proveedores en la nube y cuotas | 24 | 83 |
| 5 | Bloqueo de anuncios y redirecciones | 18 | 101 |
| 6 | Pestañas múltiples | 5 | 106 |
| 7 | Grupos de pestañas (y corrección de lenguas hermanas en la detección) | 17 | 123 |
| 8 | Mascota interactiva | 32 | 155 |
| 9 | Imágenes más robustas, barra que se oculta y fondos del inicio | 21 | 176 |
| 10 | Mascota exploradora | 13 | 189 |
| 11 | Selector de pestañas renovado | 3 | 192 |
| 12 | Tira de pestañas del grupo | 4 | 196 |
| 13 | Globos cortados entre dos imágenes | 7 | 203 |
| 14 | Archivos, video, memoria y respaldo de favoritos | 11 | 214 |
| 15 | Abrir enlaces en un grupo desde su menú | 1 | 215 |
| 16 | Tema oscuro | 2 | 217 |
| 17 | Arrastrar y soltar pestañas y grupos | 7 | 224 |

### Fase 1 — Núcleo

Incluye:
- navegador WebView con barra de URL/búsqueda, favoritos y aviso «No seguro» en `http://`;
- ML Kit (traducción y Language ID) y caché en Room;
- traducción del texto de la página al vuelo.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `TextNormalizerTest` | Espacios, saltos de línea, texto sin letras |
| `HashingTest` | SHA-256 conocido; la clave de caché depende del idioma destino |
| `UrlResolverTest` | Dominio → https, texto → búsqueda, esquemas no web |
| `TranslateTextUseCaseTest` | Normalización y caché; mismo idioma; idioma de la página como pista en textos cortos; modelo ausente; lotes deduplicados con una sola consulta a la caché |

**Pruebas manuales:** navegación y traducción de páginas reales en inglés.

### Fase 2 — Imágenes al vuelo

Incluye:
- intercepción de bytes y OCR por franjas;
- agrupación de bloques y renderizado;
- sustitución en la página y alternar original/traducida;
- cachés de OCR y de imágenes renderizadas.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `TextRegionPlannerTest` | Globos de diálogo como un bloque; recetas y tablas por línea; números y tallas intactos; cajas reales capturadas del dispositivo |
| `TilePlannerTest` | Franjas solapadas en tiras altas; fusión de bloques duplicados en el solape |
| `PixelAnalysisTest` | Color de fondo muestreado; crecer dentro del globo sin cruzar su borde; color de texto con contraste |
| `FontFitterTest` | Mayor tamaño de fuente que cabe en la caja |
| `ImageFormatTest` | Detección de GIF/WebP/APNG animados y SVG |
| `TranslateImageUseCaseTest` | Flujo completo con caché; imagen sin texto o ya en español; modelo ausente; GIF animado omitido |

**Pruebas manuales:** páginas sintéticas con un globo en inglés, una tabla de medidas, una receta y una tira coreana de 5000 px; también la pulsación larga y el interruptor de imágenes.

**Ajustes tras la prueba en el dispositivo:**
- ML Kit a veces separa cada línea de un globo en bloques distintos; ahora se unen.
- Las cajas de ML Kit pueden dejar fuera parte de la primera letra; se añadió un paso de cobertura.
- Language ID falla con textos cortos; en esos casos se usa el idioma de la página.

### Fase 3 — Entradas externas

Incluye:
- «Abrir con» y opción de navegador predeterminado;
- texto compartido: un enlace se abre en el navegador, el resto se traduce;
- `PROCESS_TEXT` y traducción de imágenes compartidas (compartir o guardar el resultado);
- historial de traducciones manuales y «Continuar leyendo» (retirado después).

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `SharedTextTest` | Distinguir entre enlace y texto en lo compartido (título + URL, puntuación final, textos largos con enlace) |
| `TranslateManualTextUseCaseTest` | Conserva la estructura de líneas; texto ya en español; modelo ausente; solo números |

**Pruebas manuales:** compartir desde Chrome, `PROCESS_TEXT` desde otras apps e imagen compartida.

### Fase 4 — Nube bajo demanda

Incluye:
- pantalla de Ajustes;
- `SecretStore` (AES-256-GCM con clave del Android Keystore);
- proveedores MyMemory, Azure y Google v2;
- `QuotaGuard` (Room, periodos UTC, reserva de cuota antes de cada llamada);
- «Mejorar traducción».

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `TextChunkerTest` | Fragmentación por párrafo y oración que se reconstruye exacta; bytes UTF-8 en coreano; palabras enormes |
| `QuotaGuardTest` | Corte al 90 %; reinicio diario; cuota mensual compartida; el email amplía el límite de MyMemory |
| `TranslateTextCloudTest` | Fragmentar y reunir; cuota agotada o error → ML Kit; en modo nube, la caché local no cuenta como acierto |
| `CloudParsersTest` | Respuestas reales y de error de MyMemory, Azure y Google (autenticación, cuota, límite de frecuencia, respuesta inválida) |

**Pruebas manuales:**
- MyMemory con llamadas reales;
- Azure con una clave inválida, para comprobar que se rechaza correctamente.

### Fase 5 — Bloqueo de anuncios y redirecciones

Incluye:
- lista oisd small incluida en el APK y actualizable bajo demanda;
- bloqueo de subrecursos y CSS cosmético;
- `NavigationGuard`;
- aviso antes de abrir otras apps;
- excepciones por sitio.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `DomainBlocklistTest` | Cabecera y duplicados; bloqueo de dominio y subdominios, nunca de padres ni de dominios parecidos; mayúsculas y punto final; carga la lista incluida |
| `NavigationGuardTest` | Dominio bloqueado incluso con toque; mismo sitio siempre permitido; sufijos públicos; 3xx y primera página; toque en enlace o fuera de él; salto automático temprano o tardío |
| `SitesTest` | Dominio registrable, IPs y `localhost`, URLs no web |

**Pruebas manuales:** una página sintética con:
- recursos de anuncios;
- capa JS que redirige al tocar;
- `market://` e `intent://` con versión web;
- redirección JS tardía.

También se probaron la excepción por sitio y «Actualizar lista».

### Fase 6 — Pestañas

Incluye:
- `WebViewPool` con un máximo de 6 WebViews vivas; las demás se hibernan con `saveState`, conservando el historial;
- cola de imágenes compartida que prioriza la pestaña activa;
- selector con miniaturas;
- persistencia en DataStore;
- menú de pulsación larga en enlaces.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `TabRulesTest` | Al cerrar, qué pestaña queda activa (la que la abrió, la siguiente o la anterior); la WebView menos usada se hiberna, nunca la visible |

**Pruebas manuales:**
- `target=_blank` y vuelta a la pestaña de origen con «Atrás»;
- `window.open` bloqueado desde un overlay;
- abrir en segundo plano;
- miniaturas en el selector;
- restauración tras forzar el cierre;
- 8 pestañas con hibernación, conservando el historial;
- traducción en una pestaña restaurada;
- «Cerrar todas».

### Fase 7 — Grupos de pestañas

Incluye:
- grupos con el nombre que elija el usuario; cada pestaña está en un grupo como máximo;
- color por grupo: 20 predefinidos (pastel, vivos y fuertes) o uno personalizado (selector de tono, saturación y brillo, o hexadecimal); el texto del chip se adapta al contraste;
- chips en el selector para filtrar (sustituidos en la fase 11 por tarjetas de grupo);
- crear un grupo eligiendo varias pestañas, añadir más, quitar una, renombrar y eliminar el grupo (sus pestañas no se cierran: pasan a «Sin grupo»);
- un grupo que se queda sin pestañas desaparece solo;
- los enlaces abiertos en pestaña nueva heredan el grupo de su origen; «Nueva pestaña» con un grupo filtrado la crea dentro de él;
- persistencia de los grupos junto a las pestañas.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `TabGroupRulesTest` | Validación de nombres; grupos contiguos al crear, añadir, mover y quitar; eliminar un grupo conserva sus pestañas; grupos vacíos |
| `GroupColorsTest` | Paleta pastel, primer color libre, hexadecimal, HSV de ida y vuelta, contraste del texto |
| `SimilarLanguagesTest` | Entre lenguas hermanas (es/gl, ca/es…) manda el idioma declarado por la página; en otros desacuerdos, la detección |

**Pruebas manuales (emulador y dispositivo físico):** crear, renombrar, añadir, quitar y eliminar; colores de la paleta y personalizados; nombre duplicado rechazado; grupo que se vacía; herencia al abrir un enlace en segundo plano; restauración tras forzar el cierre.

### Fase 8 — Mascota interactiva

Incluye:
- 15 estados dibujados (reposo, saludo, lupa, asomándose, dormida, despertando, sorpresa, enojada, carcajadas, cámara, cobija, helado, helado caído y de espaldas mirando arriba y abajo) y un ciclo de caminar de 18 fotogramas sacado de un video; el avance por pantalla está sincronizado con los pasos para que no patine;
- recursos en WebP con transparencia (~580 KB en total), recortados del fondo blanco original;
- reacciones ligadas a la app: lupa mientras carga o se traducen imágenes, sorpresa al bloquear anuncios o ventanas emergentes, asomada tras la barra mientras se desplaza la página;
- toque (saluda; 5 toques seguidos la enojan), arrastre con caída y rebote, pulsación larga con menú (dormir 1 hora, nivel de travesuras, desactivar);
- sueño tras 90 s sin actividad, con despertar gruñón (un toque se frota los ojos y vuelve a dormirse; dos la despiertan);
- travesuras según el nivel: pasear, escondite (tócala para encontrarla), volver a su rincón si la dejas en el centro, protestar junto al contador cuando hay muchas pestañas, comer helado (a veces se le cae, y solo justo después de comerlo) y leer contigo; con tiempos de espera y un límite por sesión;
- «leer contigo»: de espaldas mira la página y baja la mirada; alguna vez la empuja un poco, se ríe y la devuelve a su sitio. Nunca mientras desplazas o se traduce algo, con un máximo de empujones por sesión; si la tocas, se gira y la página vuelve; si la desplazas tú, se queda donde la pusiste;
- foto al guardar un favorito (al azar, y después de que se cierre el aviso);
- sin permisos nuevos: vive dentro de la app, no flota sobre otras.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `MascotBrainTest` | Estados y prioridades; saludo, lupa, escondite por scroll; cobija, sueño y despertar gruñón; enfado por toques rápidos (y no por lentos); arrastre y nuevo rincón; protesta en el centro (Traviesa); velocidad de la caminata; frecuencia y límite de travesuras por nivel; escondite; contador de pestañas; siesta de 1 hora; bajar de nivel cancela la travesura; helado (caída al azar, solo tras comerlo, el toque no lo tira); leer contigo (empujón y devolución, toque, agarre, scroll propio y del usuario, sin empujón al traducir ni sin página, límite por sesión); foto al guardar un favorito |

**Pruebas manuales (emulador y dispositivo físico):** saludo, asomarse al desplazar, arrastre en el aire con sorpresa y caída, mantener pulsada y mover (agarra sin abrir el menú), menú, desactivar y «Deshacer», enojo y alejarse caminando, protesta en el centro en Traviesa, lupa mientras carga, sueño y despertar, posición conservada tras forzar el cierre, sección de Ajustes; en el dispositivo, además, paseo, escondite y contador en uso real, helado con caída, leer contigo con la página devuelta a su posición exacta y foto al guardar un favorito.

### Fase 9 — Imágenes más robustas, barra que se oculta y fondos del inicio

Incluye:
- **Imágenes:**
  - si un sitio rechaza a OkHttp (401/403/429/503 o una página de desafío en lugar de la imagen), la imagen la carga la WebView y ese host deja de interceptarse durante la sesión;
  - reintentos automáticos de las imágenes que fallan;
  - reevaluación de las imágenes que crecen después de cargarse;
  - la imagen traducida ya no se deforma cuando el sitio fija su ancho por CSS;
  - en las compilaciones debug, el log explica por qué no se traduce cada imagen.
- **Barra inferior que se oculta:**
  - sigue al dedo y se acomoda al soltar;
  - la página solo cambia de tamaño una vez por gesto;
  - ignora los desplazamientos de la propia app;
  - se oculta con el teclado de un formulario de la página;
  - ajuste para dejarla fija.
- **Fondos del inicio:**
  - rotación sin repetir dos seguidos;
  - fondos genéricos y personales combinados;
  - velo del color del tema y pastillas en el texto pequeño para que se lea.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `InterceptPolicyTest` | Imagen válida, rechazo del host (401/403/429/503 y HTML con 200), errores sueltos que no marcan el host, mayúsculas y límite de hosts recordados |
| `ToolbarAutoHideTest` | Seguir al dedo, arriba del todo siempre visible, lanzamiento tras soltar, desplazamientos de la app ignorados, acomodo al soltar, mostrar y desactivar, recorte por cambio de tamaño ignorado, teclado de formulario, barra más baja |
| `HomeBackgroundPickerTest` | Sin fondos o desactivado, cada vuelta muestra todos, nunca el mismo dos periodos seguidos, estable dentro del periodo, «cada vez» sin repetir el anterior, días y horas locales |

**Pruebas manuales (dispositivo físico):**
- página sintética con un host que rechaza a OkHttp, página de desafío, imagen que falla tres veces e imagen que crece;
- barra al bajar, subir, llegar al final del documento y abrir un enlace;
- teclado de la barra de direcciones frente al de un formulario real;
- fondo personal en el inicio, legibilidad y chips del ajuste en 720 px.

### Fase 10 — Mascota exploradora

Incluye:
- **Explorar:**
  - trepa en zigzag junto a una pared, inclinándose hacia donde avanza;
  - descansa en la pared, hace algo (saluda, busca con la lupa, se ríe o saca una foto) y decide al azar si sube más o baja, en zigzag o de un salto;
  - hasta el 60 % de la altura en el inicio y el 35 % sobre una página, para no tapar la lectura (Juguetona sube menos y una sola vez).
- **Asomarse por un borde:** sale caminando de la pantalla y se asoma después por un borde, con tres dibujos nuevos (un ojo, media cara, casi entera), volteados para el izquierdo.
- **Nunca se queda en el aire:** si desplazas la página se esconde tras la barra; si la agarras o deja de caber, cae al suelo y vuelve a su rincón.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `ClimbPlannerTest` | Zigzag que sube en diagonal cambiando de sentido y sin salirse; termina en la pared elegida, cerca de ella y sin pasar del límite; bajada hasta el suelo |
| `MascotBrainTest` (ampliación) | Explorar solo en Juguetona y Traviesa y con sitio; parada en la pared y vuelta al rincón; subir más, bajar en zigzag o de un salto; Juguetona más bajo y una sola vez; asomarse en orden y por los dos lados; toque al asomarse; scroll, límite que baja y agarre estando arriba |

**Pruebas manuales (dispositivo físico, con intervalos acortados):** zigzag e inclinación en el inicio, descanso en la pared, subir más, bajada en zigzag, salto, salir por un lado y asomarse por el borde derecho.

### Fase 11 — Selector de pestañas renovado

Incluye:
- dos columnas siempre; cada grupo es una sola tarjeta de su color con un mosaico de miniaturas («+N» si no caben);
- al entrar en un grupo, su color llena toda la pantalla y el texto se adapta al contraste;
- buscador por título y dirección en todas las pestañas;
- «Deshacer» al cerrar una pestaña: vuelve a su sitio, a su grupo y con su historial;
- miniaturas guardadas en la caché privada de la app; se borran al cerrar la pestaña.

**Pruebas unitarias:**

| Clase de prueba | Qué cubre |
|---|---|
| `TabGroupRulesTest` (ampliación) | Una tarjeta por grupo en el orden global; mosaico con «+N»; búsqueda sin acentos ni mayúsculas; pestaña reabierta en su posición y su grupo |

**Pruebas manuales (dispositivo físico):** mosaico con «+N», colores claros y oscuros a pantalla completa, miniaturas tras reiniciar, búsqueda con teclado y «Deshacer», también cuando el grupo había desaparecido.

### Fase 12 — Tira de pestañas del grupo

Incluye:
- fila de iconos sobre la dirección, con el color del grupo, cuando la pestaña activa está en uno;
- cambiar de pestaña con un toque, cerrar la activa (con «Deshacer»), crear una en el grupo y abrir el grupo en el selector;
- al cerrar la activa se pasa a otra de su mismo grupo;
- iconos de los sitios guardados en la caché privada; se borran al cerrar la pestaña.

**Pruebas unitarias:** `TabRulesTest` (ampliación): qué pestaña queda activa al cerrar dentro de un grupo. `TabGroupRulesTest` (ampliación): posición de una pestaña nueva en el grupo.

**Pruebas manuales (dispositivo físico):** cambiar, crear, cerrar, deshacer, abrir el grupo, teclado, desplazamiento y reinicio.

### Fase 13 — Globos cortados entre dos imágenes

Los webtoons parten cada episodio en muchas imágenes apiladas, y el corte puede pasar por medio de un globo. Reina lee la unión de las dos, traduce el globo entero y reparte el mismo dibujo entre ambas.

**Pruebas unitarias:** `SeamRulesTest` (qué texto cruza el corte y qué líneas quedan cubiertas) y `TranslateImageUseCaseTest` (globo traducido una sola vez y repartido).

**Pruebas en el dispositivo:** ocho uniones reales de un webtoon, alternar original y traducción, imagen que carga tarde y un episodio en m.webtoons.com.

### Fase 14 — Archivos, video y memoria

Descargas, subida de archivos, video a pantalla completa, menú de imagen, respaldo de favoritos y recuperación de páginas que Android cierra por falta de memoria.

**Pruebas unitarias:** `FileNamesTest`, `AcceptTypesTest`, `RenderRecoveryTest` y `BookmarkBackupTest`.

**Pruebas en el dispositivo:** todas las funciones con una página de prueba, incluida una que agota la memoria de verdad.

### Fase 15 — Abrir en grupo desde el menú de enlace

**Pruebas unitarias:** nombre automático del grupo.

**Pruebas manuales (dispositivo físico):** grupo nuevo desde una página suelta y pestaña añadida al grupo existente.

### Fase 16 — Tema oscuro

**Pruebas unitarias:** contraste de 4,5 o más en los cuatro temas, claros y oscuros.

**Pruebas manuales (dispositivo físico):** las tres opciones, cambio automático sin perder pestañas, páginas con y sin modo oscuro propio, imágenes sin alterar y todas las pantallas.

### Pendiente de validar

- Sitios con anuncios agresivos. En webtoons reales (m.webtoons.com) el texto de las imágenes se traduce.
- Inicios de sesión (contraseña y OAuth) con el bloqueo activo: omitidos por ahora, sin prioridad.
- Azure y Google con claves reales.

## Privacidad y seguridad

- Sin analíticas, rastreadores ni Firebase.
- Permisos: solo `INTERNET` y `ACCESS_NETWORK_STATE`.
- WebView:
  - Safe Browsing activo;
  - `allowFileAccess = false`;
  - sin acceso a contenido local.
- Las claves de API se guardan cifradas con AES-256-GCM, con una clave del Android Keystore. No se usa `EncryptedSharedPreferences`, que está deprecado.
- Por defecto todo se traduce en el dispositivo. A la nube solo se envía lo que el usuario pide.

## Limitaciones conocidas

- **Tipografía:** las fuentes muy estilizadas y el texto curvo o vertical se reconocen mal. No hay OCR para japonés ni chino.
- **Fondos:** el relleno plano puede notarse sobre fondos complejos.
- **Tema oscuro:** alguna página puede verse rara al oscurecerse (se apaga en Ajustes); en Android 8–11 el arranque y las páginas siguen el modo del teléfono, no el ajuste de Reina.
- **Formatos de imagen omitidos:**
  - GIF, WebP y APNG animados;
  - imágenes de fondo CSS y `<canvas>`;
  - video.
- **Coreano → español:** ML Kit traduce pasando por el inglés, así que la calidad es menor.
- **WebView:**
  - Google bloquea el inicio de sesión con cuenta de Google;
  - la sesión es independiente de la de Chrome;
  - no admite extensiones.

## Créditos

- [ML Kit](https://developers.google.com/ml-kit): OCR, traducción e identificación de idioma en el dispositivo.
- [oisd](https://oisd.nl/): lista de dominios de anuncios (*small*).
- [OkHttp](https://square.github.io/okhttp/), Jetpack Compose, Room, DataStore y AndroidX WebKit.

## Licencia

[MIT](LICENSE). La lista oisd y las bibliotecas de terceros conservan sus propias licencias.
