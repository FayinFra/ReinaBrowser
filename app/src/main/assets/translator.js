/*
 * Reina — traducción al vuelo de texto e imágenes.
 * Inyectado al inicio de cada documento (solo frame principal).
 * Protocolo con Kotlin: ver PageTranslationBridge.kt.
 */
(function () {
  'use strict';
  if (window.top !== window.self) return;

  var BRIDGE_NAME = '%%BRIDGE_NAME%%';
  var TOKEN = '%%TOKEN%%';
  var bridge = window[BRIDGE_NAME];
  if (!bridge) return;
  // El JS de la página no debe poder usar el puente.
  try { delete window[BRIDGE_NAME]; } catch (e) { /* ignorar */ }

  var BATCH_SIZE = 20;
  var FLUSH_DELAY_MS = 150;
  var MAX_IN_FLIGHT = 3;
  var BATCH_TIMEOUT_MS = 60000;
  var MAX_SEGMENT = 5000;
  var SAMPLE_CHARS = 1500;
  var MIN_IMAGE_PX = 120;
  var MAX_IMG_RETRIES = 2;       // reintentos automáticos de una imagen que falló
  var IMG_RETRY_DELAY_MS = 4000; // por reintento (4 s, 8 s)
  var MAX_SEAM_GAP = 2;          // px CSS entre dos imágenes apiladas para considerarlas una sola
  var RENDERED_HOST = 'reina.invalid';
  var SKIP = 'script,style,noscript,code,pre,kbd,samp,textarea,input,select,option,svg,math,' +
    'template,iframe,canvas,[contenteditable=""],[contenteditable="true"],[translate="no"],.notranslate';
  var LETTER = /\p{L}/u;

  var configured = false;
  var enabled = false;       // modo Traducción (true) / Original (false)
  var imagesEnabled = false; // interruptor "Traducir imágenes"
  var skipPage = false;      // página ya en español: no se recorre el texto
  var pageLang = null;
  var debugImages = false;   // solo en debug: informar por qué se omite cada imagen

  function textActive() { return configured && enabled && !skipPage; }
  // Las imágenes se procesan aunque la página esté en español: pueden contener otro idioma.
  function imagesActive() { return configured && enabled && imagesEnabled; }

  function post(obj) {
    obj.token = TOKEN;
    bridge.postMessage(JSON.stringify(obj));
  }

  // =====================================================================
  // TEXTO
  // =====================================================================

  // Text -> { orig, trans, status, reqId }   status: new | queued | sent | done | failed | skip
  var state = new WeakMap();
  var waiting = new WeakMap(); // Element -> Set<Text> pendientes de entrar en pantalla
  var pending = new Map();     // reqId -> Text
  var batches = new Map();     // batchId -> { ids, timer }
  var queue = [];
  var nextReqId = 1;
  var nextBatchId = 1;
  var inFlight = 0;
  var flushTimer = 0;

  var io = new IntersectionObserver(onIntersect, { rootMargin: '100% 0px 100% 0px' });

  function walk(root, visit) {
    if (!root) return;
    if (root.nodeType === Node.TEXT_NODE) {
      var parent = root.parentElement;
      if (parent && !parent.closest(SKIP)) visit(root);
      return;
    }
    if (root.nodeType === Node.ELEMENT_NODE && root.closest(SKIP)) return;
    var walker = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT, {
      acceptNode: function (n) {
        if (n.nodeType === Node.ELEMENT_NODE) {
          return n.matches(SKIP) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_SKIP;
        }
        return NodeFilter.FILTER_ACCEPT;
      }
    });
    var node;
    while ((node = walker.nextNode())) visit(node);
  }

  function eligibleText(value) {
    return !!value && value.length <= MAX_SEGMENT && LETTER.test(value);
  }

  function register(node) {
    var st = state.get(node);
    if (st) return st;
    if (!eligibleText(node.nodeValue) || !node.parentElement) return null;
    st = { orig: node.nodeValue, trans: null, status: 'new', reqId: 0 };
    state.set(node, st);
    watch(node);
    return st;
  }

  function watch(node) {
    var el = node.parentElement;
    if (!el) return;
    var set = waiting.get(el);
    if (!set) { set = new Set(); waiting.set(el, set); }
    set.add(node);
    io.unobserve(el);
    io.observe(el); // observe() dispara un aviso inicial con la visibilidad actual
  }

  function onIntersect(entries) {
    if (!textActive()) return;
    for (var i = 0; i < entries.length; i++) {
      var entry = entries[i];
      if (!entry.isIntersecting) continue;
      var el = entry.target;
      io.unobserve(el);
      var set = waiting.get(el);
      if (!set) continue;
      waiting.delete(el);
      set.forEach(enqueue);
    }
  }

  function enqueue(node) {
    var st = state.get(node);
    if (!st || (st.status !== 'new' && st.status !== 'failed') || !node.isConnected) return;
    st.status = 'queued';
    queue.push(node);
    if (queue.length >= BATCH_SIZE) {
      flush();
    } else if (!flushTimer) {
      flushTimer = setTimeout(function () { flushTimer = 0; flush(); }, FLUSH_DELAY_MS);
    }
  }

  function flush() {
    while (inFlight < MAX_IN_FLIGHT && queue.length) {
      var nodes = queue.splice(0, BATCH_SIZE);
      var segments = [];
      var ids = [];
      for (var i = 0; i < nodes.length; i++) {
        var node = nodes[i];
        var st = state.get(node);
        if (!st || st.status !== 'queued') continue;
        var id = nextReqId++;
        st.status = 'sent';
        st.reqId = id;
        pending.set(id, node);
        ids.push(id);
        segments.push({ id: id, text: st.orig.trim() });
      }
      if (!segments.length) continue;
      var batchId = nextBatchId++;
      inFlight++;
      batches.set(batchId, {
        ids: ids,
        timer: setTimeout(function (b) { return function () { finishBatch(b, {}, null); }; }(batchId), BATCH_TIMEOUT_MS)
      });
      post({ type: 'batch', batchId: batchId, pageLang: pageLang, segments: segments });
    }
  }

  function finishBatch(batchId, items, failed) {
    var batch = batches.get(batchId);
    if (!batch) return;
    batches.delete(batchId);
    clearTimeout(batch.timer);
    inFlight--;
    var failedSet = failed ? new Set(failed) : null;
    for (var i = 0; i < batch.ids.length; i++) {
      var id = batch.ids[i];
      var node = pending.get(id);
      pending.delete(id);
      if (!node) continue;
      var st = state.get(node);
      if (!st || st.reqId !== id || st.status !== 'sent' || st.improved) continue; // el sitio cambió el texto entretanto
      var text = items[id];
      if (typeof text === 'string') {
        st.trans = keepSpaces(st.orig, text);
        st.status = 'done';
        if (enabled && node.nodeValue === st.orig) node.nodeValue = st.trans;
      } else if (!failedSet || failedSet.has(id)) {
        st.status = 'failed';
      } else {
        st.status = 'skip';
      }
    }
    flush();
  }

  function keepSpaces(orig, translated) {
    var lead = orig.match(/^\s*/)[0];
    var trail = orig.match(/\s*$/)[0];
    return lead + translated + trail;
  }

  function applyTextMode() {
    improvedBlocks.forEach(function (el) { highlight(el, enabled); });
    walk(document.body, function (node) {
      var st = state.get(node);
      if (!st || st.trans === null) return;
      var want = enabled ? st.trans : st.orig;
      var current = node.nodeValue;
      if (current !== want && (current === st.orig || current === st.trans)) node.nodeValue = want;
    });
  }

  function refreshText() {
    if (!document.body) return;
    walk(document.body, function (node) {
      var st = state.get(node);
      if (!st) { register(node); return; }
      if (st.status === 'failed') st.status = 'new';
      if (st.status === 'new') watch(node);
    });
    applyTextMode();
  }

  // =====================================================================
  // MEJORAR TRADUCCIÓN (nube, un párrafo a la vez)
  // =====================================================================

  var BLOCK_SEL = 'p,li,td,th,h1,h2,h3,h4,h5,h6,blockquote,dd,dt,figcaption,caption,summary,label';
  var MAX_IMPROVE_CHARS = 3000;
  var improveMode = false;
  var nextImproveId = 1;
  var improvePending = new Map(); // reqId -> { block, nodes, whole, opacity }
  var improvedBlocks = new Set();

  function highlight(el, on) {
    el.style.backgroundColor = on ? 'rgba(255, 214, 102, 0.28)' : (el.dataset.reinaBg || '');
  }

  function findBlock(target) {
    var el = target && (target.nodeType === Node.ELEMENT_NODE ? target : target.parentElement);
    if (!el || el.closest(SKIP)) return null;
    var block = el.closest(BLOCK_SEL) || el;
    if ((block.textContent || '').length > MAX_IMPROVE_CHARS) block = el;
    return block;
  }

  function collectNodes(block) {
    var nodes = [];
    walk(block, function (node) {
      var st = state.get(node) || register(node);
      if (st && LETTER.test(st.orig)) nodes.push(node);
    });
    return nodes;
  }

  // Fase de captura: el toque elegido no abre enlaces ni dispara acciones del sitio.
  document.addEventListener('click', function (e) {
    if (!improveMode) return;
    e.preventDefault();
    e.stopPropagation();
    e.stopImmediatePropagation();
    improveMode = false;
    var block = findBlock(e.target);
    var nodes = block ? collectNodes(block) : [];
    var total = 0;
    nodes.forEach(function (n) { total += state.get(n).orig.length; });
    if (!nodes.length || total > MAX_IMPROVE_CHARS) {
      post({ type: 'improve', reqId: 0, pageLang: pageLang, segments: [] });
      return;
    }
    // Párrafo sin enlaces ni controles: se traduce entero (mejor contexto).
    // Con enlaces: nodo por nodo, para no perder el texto de los enlaces.
    var whole = nodes.length > 1 && !block.querySelector('a,button,input,select,textarea');
    var segments = whole
      ? [{ id: 0, text: nodes.map(function (n) { return state.get(n).orig; }).join('').replace(/\s+/g, ' ').trim() }]
      : nodes.map(function (n, i) { return { id: i, text: state.get(n).orig.trim() }; });
    var reqId = nextImproveId++;
    improvePending.set(reqId, { block: block, nodes: nodes, whole: whole, opacity: block.style.opacity });
    block.style.opacity = '0.5';
    post({ type: 'improve', reqId: reqId, pageLang: pageLang, segments: segments });
  }, true);

  function onImproved(msg) {
    var req = improvePending.get(msg.reqId);
    improvePending.delete(msg.reqId);
    if (!req) return;
    req.block.style.opacity = req.opacity;
    var items = msg.items || {};
    var changed = false;
    req.nodes.forEach(function (node, i) {
      var st = state.get(node);
      if (!st) return;
      var text = req.whole ? (i === 0 ? items[0] : '') : items[i];
      if (typeof text !== 'string') return;
      st.trans = text === '' ? '' : keepSpaces(st.orig, text);
      st.status = 'done';
      st.improved = true;
      if (enabled) node.nodeValue = st.trans;
      changed = true;
    });
    if (changed) {
      if (!improvedBlocks.has(req.block)) req.block.dataset.reinaBg = req.block.style.backgroundColor || '';
      improvedBlocks.add(req.block);
      highlight(req.block, enabled);
    }
  }

  // =====================================================================
  // IMÁGENES
  // =====================================================================

  // img -> { status, reqId, src, url, orig, applied, showOriginal, retries }
  //   status: new | sent | done | skip | failed | small (pequeña en pantalla; se vigila si crece)
  //   orig: atributos originales guardados al aplicar la traducción
  //   above/below: vecinas pegadas que se enviaron con la última petición (globos cortados)
  //   updating: ya resuelta, pedida otra vez con una vecina nueva; redo: repetir al terminar la actual
  var imgState = new WeakMap();
  var imgPending = new Map(); // reqId -> img
  var nextImgId = 1;
  var imgIo = new IntersectionObserver(onImgIntersect, { rootMargin: '100% 0px 100% 0px' });
  // Imágenes grandes que se ven pequeñas (carrusel, maquetación sin terminar): se reevalúan si crecen.
  var imgResize = typeof ResizeObserver === 'function' ? new ResizeObserver(onImgResize) : null;

  function scanImages(root) {
    if (!root || root.nodeType !== Node.ELEMENT_NODE) return;
    if (root.tagName === 'IMG') registerImg(root);
    var imgs = root.getElementsByTagName ? root.getElementsByTagName('img') : [];
    for (var i = 0; i < imgs.length; i++) registerImg(imgs[i]);
  }

  function registerImg(img) {
    var st = imgState.get(img);
    if (!st) {
      st = { status: 'new', reqId: 0, src: null, url: null, orig: null, applied: false, showOriginal: false, retries: 0 };
      imgState.set(img, st);
    }
    if (st.status === 'new' || st.status === 'failed') observeImg(img);
    return st;
  }

  function observeImg(img) {
    imgIo.unobserve(img);
    imgIo.observe(img);
  }

  function onImgIntersect(entries) {
    if (!imagesActive()) return;
    for (var i = 0; i < entries.length; i++) {
      if (entries[i].isIntersecting) requestImage(entries[i].target);
    }
  }

  function requestImage(img) {
    var st = imgState.get(img);
    if (!st || (st.status !== 'new' && st.status !== 'failed')) return;
    if (!img.complete || img.naturalWidth === 0) {
      if (!st.waitingLoad) {
        st.waitingLoad = true;
        img.addEventListener('load', function () { st.waitingLoad = false; requestImage(img); }, { once: true });
      }
      return;
    }
    var src = img.currentSrc || img.src;
    var rect = img.getBoundingClientRect();
    var reason = null;
    if (src.indexOf(RENDERED_HOST) !== -1) reason = 'propia';
    else if (!/^https?:/i.test(src)) reason = 'sin URL http (' + src.slice(0, 5) + ')';
    else if (/\.svg(\?|#|$)/i.test(src)) reason = 'svg';
    else if (img.naturalWidth < MIN_IMAGE_PX || img.naturalHeight < MIN_IMAGE_PX) reason = 'pequeña';
    if (reason) {
      st.status = 'skip';
      imgIo.unobserve(img);
      if (reason !== 'propia') reportSkip(img, src, reason);
      return;
    }
    if (rect.width < MIN_IMAGE_PX || rect.height < MIN_IMAGE_PX) {
      st.status = 'small';
      imgIo.unobserve(img);
      if (imgResize) imgResize.observe(img);
      reportSkip(img, src, 'pequeña en pantalla');
      return;
    }
    imgIo.unobserve(img);
    var id = nextImgId++;
    st.status = 'sent';
    st.reqId = id;
    st.src = src;
    st.updating = st.redo = false;
    sendImage(img, st, rect, false);
    // Las vecinas que se pidieron sin esta (aún no había cargado) se repiten con ella.
    if (st.aboveImg) refreshSeam(st.aboveImg, 'below', src);
    if (st.belowImg) refreshSeam(st.belowImg, 'above', src);
    st.aboveImg = st.belowImg = null;
  }

  function sendImage(img, st, rect, update) {
    imgPending.set(st.reqId, img);
    st.aboveImg = stackedNeighbor(img, rect, -1);
    st.belowImg = stackedNeighbor(img, rect, 1);
    st.above = st.aboveImg ? originalSrc(st.aboveImg) : null;
    st.below = st.belowImg ? originalSrc(st.belowImg) : null;
    var viewport = window.innerHeight || 0;
    var distance = rect.top > viewport ? rect.top - viewport : (rect.bottom < 0 ? -rect.bottom : 0);
    var msg = {
      type: 'image', id: st.reqId, src: st.src, pageLang: pageLang,
      w: Math.round(rect.width), h: Math.round(rect.height), distance: Math.round(distance)
    };
    if (st.above) msg.above = st.above;
    if (st.below) msg.below = st.below;
    if (update) msg.update = true;
    post(msg);
  }

  function originalSrc(img) {
    var st = imgState.get(img);
    return st && st.applied && st.orig ? st.orig.current : (img.currentSrc || img.src);
  }

  /** Imagen ya cargada pegada por arriba (-1) o por abajo (1), del mismo ancho: webtoon partido en trozos. */
  function stackedNeighbor(img, rect, direction) {
    var imgs = document.images;
    var index = Array.prototype.indexOf.call(imgs, img);
    var other = index < 0 ? null : imgs[index + direction];
    if (!other || !other.complete || other.naturalWidth < MIN_IMAGE_PX || other.naturalHeight < MIN_IMAGE_PX) return null;
    if (!/^https?:/i.test(originalSrc(other))) return null;
    var r = other.getBoundingClientRect();
    var gap = direction > 0 ? r.top - rect.bottom : rect.top - r.bottom;
    return Math.abs(gap) <= MAX_SEAM_GAP && Math.abs(r.left - rect.left) <= 1 && Math.abs(r.width - rect.width) <= 1
      ? other : null;
  }

  /** [img] se pidió sin su vecina [side], que ahora es [src]: se vuelve a pedir sin quitar la traducción actual. */
  function refreshSeam(img, side, src) {
    var st = imgState.get(img);
    if (!st || st[side] === src || !st.src) return;
    if (st.status === 'sent' || st.updating) { st.redo = true; return; }
    if (st.status === 'done' || st.status === 'skip') updateImage(img, st);
  }

  function updateImage(img, st) {
    st.redo = false;
    st.updating = true;
    st.reqId = nextImgId++;
    sendImage(img, st, img.getBoundingClientRect(), true);
    st.aboveImg = st.belowImg = null;
  }

  function reportSkip(img, src, reason) {
    if (debugImages) post({ type: 'imageSkip', reason: reason, src: String(src).slice(0, 300) });
  }

  function onImgResize(entries) {
    for (var i = 0; i < entries.length; i++) {
      var img = entries[i].target;
      var st = imgState.get(img);
      if (!st || st.status !== 'small') { imgResize.unobserve(img); continue; }
      var rect = img.getBoundingClientRect();
      if (rect.width >= MIN_IMAGE_PX && rect.height >= MIN_IMAGE_PX) {
        imgResize.unobserve(img);
        st.status = 'new';
        if (imagesActive()) observeImg(img);
      }
    }
  }

  /** Fallo transitorio (descarga, timeout): se vuelve a pedir al rato si sigue en pantalla. */
  function scheduleRetry(img, st) {
    st.retries++;
    if (st.retries > MAX_IMG_RETRIES) return;
    var reqId = st.reqId;
    setTimeout(function () {
      if (st.status === 'failed' && st.reqId === reqId && imagesActive() && img.isConnected) observeImg(img);
    }, IMG_RETRY_DELAY_MS * st.retries);
  }

  function onImageResult(msg) {
    var img = imgPending.get(msg.id);
    imgPending.delete(msg.id);
    if (!img) return;
    var st = imgState.get(img);
    if (!st || st.reqId !== msg.id) return;
    if (st.updating) { onImageUpdated(img, st, msg); return; }
    if (st.status !== 'sent') return;
    if ((img.currentSrc || img.src) !== st.src && !st.applied) { // el sitio cambió la imagen entretanto
      st.status = 'new';
      observeImg(img);
      return;
    }
    if (msg.status === 'done' && msg.url) {
      st.status = 'done';
      st.url = msg.url;
      if (imagesActive() && !st.showOriginal) applyImage(img, st);
    } else if (msg.status === 'skip') {
      st.status = 'skip';
    } else {
      st.status = 'failed';
      if (msg.retry !== false) scheduleRetry(img, st);
    }
    if (st.redo && (st.status === 'done' || st.status === 'skip')) updateImage(img, st);
  }

  /** Llegó la versión con la vecina nueva. Si falló o no hay nada que cambiar, se queda la que había. */
  function onImageUpdated(img, st, msg) {
    st.updating = false;
    if (!st.applied && originalSrc(img) !== st.src) return; // el sitio la cambió; ya se vigila aparte
    if (msg.status === 'done' && msg.url && msg.url !== st.url) {
      st.status = 'done';
      st.url = msg.url;
      if (st.applied) img.setAttribute('src', st.url);
      else if (imagesActive() && !st.showOriginal) applyImage(img, st);
    }
    if (st.redo) updateImage(img, st);
  }

  function attr(el, name) { return el.hasAttribute(name) ? el.getAttribute(name) : null; }
  function setAttr(el, name, value) { if (value === null) el.removeAttribute(name); else el.setAttribute(name, value); }

  /** Sustituye la imagen por la traducida, guardando todo lo necesario para restaurarla. */
  function applyImage(img, st) {
    if (st.applied) return;
    var picture = img.parentElement && img.parentElement.tagName === 'PICTURE' ? img.parentElement : null;
    var sources = picture ? Array.prototype.slice.call(picture.getElementsByTagName('source')) : [];
    st.orig = {
      current: st.src,
      src: attr(img, 'src'),
      srcset: attr(img, 'srcset'),
      width: attr(img, 'width'),
      height: attr(img, 'height'),
      sources: sources.map(function (s) { return { el: s, srcset: attr(s, 'srcset') }; })
    };
    // Mantener el tamaño de maquetación aunque la imagen traducida tenga otra resolución (las muy
    // grandes se reducen). Solo el ancho: el alto sale de la proporción, que es la misma; un
    // atributo height deformaría la imagen si el sitio fija el ancho por CSS (width:100%).
    if (st.orig.width === null && st.orig.height === null) {
      img.setAttribute('width', String(img.naturalWidth));
    }
    st.applied = true;
    sources.forEach(function (s) { s.removeAttribute('srcset'); });
    img.removeAttribute('srcset');
    img.setAttribute('src', st.url);
  }

  function restoreImage(img, st) {
    if (!st.applied || !st.orig) return;
    var o = st.orig;
    st.applied = false;
    o.sources.forEach(function (s) { setAttr(s.el, 'srcset', s.srcset); });
    setAttr(img, 'srcset', o.srcset);
    setAttr(img, 'src', o.src);
    setAttr(img, 'width', o.width);
    setAttr(img, 'height', o.height);
  }

  function applyImagesMode() {
    var imgs = document.images;
    for (var i = 0; i < imgs.length; i++) {
      var st = imgState.get(imgs[i]);
      if (!st || st.status !== 'done') continue;
      if (imagesActive() && !st.showOriginal) applyImage(imgs[i], st); else restoreImage(imgs[i], st);
    }
  }

  function refreshImages() {
    if (!document.body) return;
    var imgs = document.images;
    for (var i = 0; i < imgs.length; i++) {
      var st = registerImg(imgs[i]);
      if (st.status === 'failed') { st.status = 'new'; st.retries = 0; observeImg(imgs[i]); }
    }
    applyImagesMode();
  }

  /** ¿El cambio de atributo lo hizo el sitio (y no Reina)? */
  function siteChangedImage(img, st) {
    if (st.applied) return attr(img, 'src') !== st.url || attr(img, 'srcset') !== null;
    if (st.orig) return attr(img, 'src') !== st.orig.src || attr(img, 'srcset') !== st.orig.srcset;
    return true;
  }

  /** Igual para el srcset de un <source> dentro de <picture>. */
  function siteChangedSource(source, st) {
    if (!st.orig) return true;
    var entry = null;
    for (var i = 0; i < st.orig.sources.length; i++) if (st.orig.sources[i].el === source) entry = st.orig.sources[i];
    if (!entry) return true;
    return st.applied ? attr(source, 'srcset') !== null : attr(source, 'srcset') !== entry.srcset;
  }

  function resetImage(img) {
    var st = imgState.get(img);
    if (!st) return;
    if (st.status === 'new' && !st.applied && !st.orig) return;
    st.status = 'new';
    st.applied = false;
    st.orig = null;
    st.url = null;
    st.showOriginal = false;
    st.retries = 0;
    st.updating = st.redo = false;
    st.above = st.below = null;
    if (imgResize) imgResize.unobserve(img);
    if (imagesActive()) observeImg(img);
  }

  // Pulsación larga sobre una imagen traducida: alternar original/traducida (solo esa imagen).
  document.addEventListener('contextmenu', function (e) {
    var img = e.target;
    if (!img || img.tagName !== 'IMG') return;
    var st = imgState.get(img);
    if (!st || st.status !== 'done') return;
    e.preventDefault();
    st.showOriginal = !st.showOriginal;
    if (st.showOriginal) restoreImage(img, st); else applyImage(img, st);
  }, true);

  // Si la imagen traducida no carga, volver a la original.
  document.addEventListener('error', function (e) {
    var img = e.target;
    if (!img || img.tagName !== 'IMG') return;
    var st = imgState.get(img);
    if (st && st.applied && attr(img, 'src') === st.url) {
      restoreImage(img, st);
      st.status = 'skip';
    }
  }, true);

  // =====================================================================
  // CAMBIOS DINÁMICOS (SPA, scroll infinito, cargadores diferidos)
  // =====================================================================

  var mutations = new MutationObserver(function (records) {
    for (var i = 0; i < records.length; i++) {
      var r = records[i];
      if (r.type === 'attributes') {
        var el = r.target;
        var img = el.tagName === 'IMG' ? el
          : (el.tagName === 'SOURCE' && el.parentElement && el.parentElement.tagName === 'PICTURE'
            ? el.parentElement.querySelector('img') : null);
        if (!img) continue;
        var ist = imgState.get(img);
        if (!ist) { if (imagesActive()) registerImg(img); continue; }
        if (el === img ? siteChangedImage(img, ist) : siteChangedSource(el, ist)) resetImage(img);
      } else if (r.type === 'characterData') {
        var node = r.target;
        var st = state.get(node);
        if (st) {
          var value = node.nodeValue;
          if (value === st.orig || value === st.trans) continue; // cambio propio
          st.orig = value;
          st.trans = null;
          st.reqId = 0;
          if (eligibleText(value)) { st.status = 'new'; if (textActive()) watch(node); } else { st.status = 'skip'; }
        } else if (textActive()) {
          walk(node, register);
        }
      } else {
        for (var j = 0; j < r.addedNodes.length; j++) {
          var added = r.addedNodes[j];
          if (textActive()) walk(added, register);
          if (imagesActive()) scanImages(added);
        }
      }
    }
  });

  // =====================================================================
  // MENSAJES DESDE KOTLIN
  // =====================================================================

  function refreshAll() {
    if (textActive()) refreshText(); else applyTextMode();
    if (imagesActive()) refreshImages(); else applyImagesMode();
  }

  bridge.onmessage = function (event) {
    var msg;
    try { msg = JSON.parse(event.data); } catch (e) { return; }
    switch (msg.type) {
      case 'config':
        configured = true;
        enabled = !!msg.enabled;
        imagesEnabled = !!msg.images;
        debugImages = !!msg.debug;
        pageLang = msg.pageLang || null;
        skipPage = !!msg.skip;
        refreshAll();
        break;
      case 'mode':
        enabled = !!msg.value;
        skipPage = false; // decisión explícita del usuario
        refreshAll();
        break;
      case 'images':
        imagesEnabled = !!msg.value;
        if (imagesActive()) refreshImages(); else applyImagesMode();
        break;
      case 'retry':
        refreshAll();
        break;
      case 'result':
        finishBatch(msg.batchId, msg.items || {}, msg.failed || []);
        break;
      case 'imageResult':
        onImageResult(msg);
        break;
      case 'improveMode':
        improveMode = !!msg.value;
        break;
      case 'improved':
        onImproved(msg);
        break;
      case 'restore':
        if (typeof msg.y === 'number' && msg.y > 0) restoreScroll(msg.y);
        break;
    }
  };

  // =====================================================================
  // CONTINUAR LEYENDO (posición de desplazamiento)
  // =====================================================================

  var scrollTimer = 0;
  var restoring = false;

  function reportScroll() {
    if (restoring) return;
    var doc = document.documentElement;
    post({
      type: 'scroll',
      y: Math.round(window.scrollY),
      h: Math.round(Math.max(doc.scrollHeight, document.body ? document.body.scrollHeight : 0)),
      vh: Math.round(window.innerHeight)
    });
  }

  window.addEventListener('scroll', function () {
    clearTimeout(scrollTimer);
    scrollTimer = setTimeout(reportScroll, 700);
  }, { passive: true });

  // Las imágenes perezosas hacen crecer la página: se reintenta hasta llegar o hasta que el
  // usuario toque la pantalla.
  function restoreScroll(y) {
    var tries = 0;
    restoring = true;
    function stop() {
      restoring = false;
      window.removeEventListener('touchstart', stop);
    }
    window.addEventListener('touchstart', stop, { passive: true });
    (function step() {
      if (!restoring) return;
      window.scrollTo(0, y);
      if (Math.abs(window.scrollY - y) < 4 || ++tries > 40) { stop(); return; }
      setTimeout(step, 250);
    })();
  }

  // =====================================================================
  // ARRANQUE
  // =====================================================================

  function sampleText() {
    var out = '';
    walk(document.body, function (node) {
      if (out.length >= SAMPLE_CHARS) return;
      var v = node.nodeValue.trim();
      if (v && LETTER.test(v)) out += v + '\n';
    });
    return out.slice(0, SAMPLE_CHARS);
  }

  function start() {
    if (!document.body) return;
    mutations.observe(document.body, {
      childList: true, subtree: true, characterData: true,
      attributes: true, attributeFilter: ['src', 'srcset']
    });
    post({ type: 'hello', href: location.href, lang: document.documentElement.lang || '', sample: sampleText() });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start, { once: true });
  } else {
    start();
  }
})();
