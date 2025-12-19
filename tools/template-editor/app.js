const STORAGE_KEY = "template-editor-template";

const state = {
  template: defaultTemplate(),
  selected: null,
  counters: { image: 1, text: 1 },
  zoom: 1,
  fit: true,
  snap: true,
  drag: null,
};

const dom = {
  canvas: document.getElementById("canvas"),
  canvasOuter: document.getElementById("canvasOuter"),
  backgroundLayer: document.getElementById("backgroundLayer"),
  layerContainer: document.getElementById("layerContainer"),
  canvasWidth: document.getElementById("canvasWidth"),
  canvasHeight: document.getElementById("canvasHeight"),
  backgroundSrc: document.getElementById("backgroundSrc"),
  imageList: document.getElementById("imageList"),
  textList: document.getElementById("textList"),
  jsonPreview: document.getElementById("jsonPreview"),
  zoomRange: document.getElementById("zoomRange"),
  scaleLabel: document.getElementById("scaleLabel"),
  snapToggle: document.getElementById("snapToggle"),
  btnFit: document.getElementById("btnFit"),
  btnReset: document.getElementById("btnReset"),
  btnExport: document.getElementById("btnExport"),
  btnCopy: document.getElementById("btnCopy"),
  fileImport: document.getElementById("fileImport"),
  btnAddImage: document.getElementById("btnAddImage"),
  btnAddText: document.getElementById("btnAddText"),
  inspectorEmpty: document.getElementById("inspectorEmpty"),
  inspectorImage: document.getElementById("inspectorImage"),
  inspectorText: document.getElementById("inspectorText"),
  btnDeleteImage: document.getElementById("btnDeleteImage"),
  btnDeleteText: document.getElementById("btnDeleteText"),
};

init();

function init() {
  const saved = loadFromStorage();
  if (saved) {
    state.template = normalizeTemplate(saved);
  }
  state.counters.image = state.template.images.length + 1;
  state.counters.text = state.template.texts.length + 1;
  hydrateInputs();
  bindUI();
  renderAll();
}

function defaultTemplate() {
  return {
    canvas: { width: 1080, height: 1920 },
    background: "assets/bg.png",
    images: [
      {
        id: "avatar",
        src: "assets/avatar.png",
        x: 72,
        y: 120,
        w: 240,
        h: 240,
        fit: "cover",
      },
    ],
    texts: [
      {
        id: "title",
        x: 72,
        y: 1230,
        w: 936,
        h: 140,
        align: "left",
        fontFamily: "Noto Sans CJK SC",
        fontSize: 54,
        color: "#111111",
        text: "Editable title <b>bold</b> <color=#ff6b4a>accent</color>",
        maxLines: 2,
        ellipsis: true,
      },
    ],
  };
}

function bindUI() {
  window.addEventListener("resize", renderScale);

  dom.canvasWidth.addEventListener("input", () => {
    const v = parseNumber(dom.canvasWidth.value);
    if (v !== null) {
      state.template.canvas.width = v;
      renderCanvas();
      renderScale();
      renderJson();
    }
  });

  dom.canvasHeight.addEventListener("input", () => {
    const v = parseNumber(dom.canvasHeight.value);
    if (v !== null) {
      state.template.canvas.height = v;
      renderCanvas();
      renderScale();
      renderJson();
    }
  });

  dom.backgroundSrc.addEventListener("input", () => {
    state.template.background = dom.backgroundSrc.value.trim();
    renderCanvas();
    renderJson();
  });

  dom.btnAddImage.addEventListener("click", () => addLayer("image"));
  dom.btnAddText.addEventListener("click", () => addLayer("text"));

  dom.btnDeleteImage.addEventListener("click", () => removeSelected("image"));
  dom.btnDeleteText.addEventListener("click", () => removeSelected("text"));

  dom.zoomRange.addEventListener("input", () => {
    state.fit = false;
    state.zoom = parseFloat(dom.zoomRange.value);
    renderScale();
  });

  dom.btnFit.addEventListener("click", () => {
    state.fit = true;
    renderScale();
  });

  dom.snapToggle.addEventListener("change", () => {
    state.snap = dom.snapToggle.checked;
  });

  dom.btnReset.addEventListener("click", () => {
    state.template = defaultTemplate();
    state.selected = null;
    state.counters.image = state.template.images.length + 1;
    state.counters.text = state.template.texts.length + 1;
    hydrateInputs();
    renderAll();
  });

  dom.btnExport.addEventListener("click", () => {
    const data = JSON.stringify(serializeTemplate(), null, 2);
    const blob = new Blob([data], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "template.json";
    a.click();
    URL.revokeObjectURL(url);
  });

  dom.btnCopy.addEventListener("click", async () => {
    const data = JSON.stringify(serializeTemplate(), null, 2);
    try {
      await navigator.clipboard.writeText(data);
    } catch (err) {
      console.warn("Clipboard failed", err);
    }
  });

  dom.fileImport.addEventListener("change", async (event) => {
    const file = event.target.files[0];
    if (!file) return;
    try {
      const text = await file.text();
      const parsed = JSON.parse(text);
      state.template = normalizeTemplate(parsed);
      state.selected = null;
      state.counters.image = state.template.images.length + 1;
      state.counters.text = state.template.texts.length + 1;
      hydrateInputs();
      renderAll();
    } catch (err) {
      alert("Invalid JSON file.");
    } finally {
      dom.fileImport.value = "";
    }
  });

  dom.canvas.addEventListener("pointerdown", onCanvasPointerDown);
  window.addEventListener("pointermove", onPointerMove);
  window.addEventListener("pointerup", onPointerUp);

  bindInspectorInputs(dom.inspectorImage, "image");
  bindInspectorInputs(dom.inspectorText, "text");
}

function bindInspectorInputs(panel, type) {
  panel.querySelectorAll("[data-field]").forEach((input) => {
    input.addEventListener("input", () => {
      if (!state.selected || state.selected.type !== type) return;
      const field = input.dataset.field;
      if (field === "colorPicker") return;
      updateSelectedField(field, input);
    });
  });

  if (type === "text") {
    const colorPicker = panel.querySelector("[data-field='colorPicker']");
    colorPicker.addEventListener("input", () => {
      if (!state.selected || state.selected.type !== "text") return;
      const layer = getSelectedLayer();
      if (!layer) return;
      layer.color = colorPicker.value;
      syncInspector();
      renderCanvas();
      renderJson();
    });
  }
}

function updateSelectedField(field, input) {
  const layer = getSelectedLayer();
  if (!layer) return;
  if (field === "ellipsis") {
    layer.ellipsis = input.checked;
  } else if (field === "maxLines") {
    const v = parseNumber(input.value);
    layer.maxLines = v === null ? null : v;
  } else if (["x", "y", "w", "h", "fontSize"].includes(field)) {
    const v = parseNumber(input.value);
    if (v !== null) layer[field] = v;
  } else {
    layer[field] = input.value;
  }
  if (field === "color") {
    syncTextColor(layer.color || "#111111");
  }
  renderCanvas();
  renderJson();
}

function renderAll() {
  renderCanvas();
  renderLayerList();
  renderInspector();
  renderScale();
  renderJson();
}

function renderCanvas() {
  const { width, height } = state.template.canvas;
  dom.canvas.style.width = `${width}px`;
  dom.canvas.style.height = `${height}px`;
  dom.backgroundLayer.style.backgroundImage = state.template.background
    ? `url("${resolvePreviewSrc(state.template.background)}")`
    : "none";

  dom.layerContainer.innerHTML = "";
  state.template.images.forEach((layer, index) => {
    dom.layerContainer.appendChild(createLayerElement(layer, "image", index));
  });
  state.template.texts.forEach((layer, index) => {
    dom.layerContainer.appendChild(createLayerElement(layer, "text", index));
  });
  updateSelectionVisuals();
}

function renderLayerList() {
  dom.imageList.innerHTML = "";
  dom.textList.innerHTML = "";

  state.template.images.forEach((layer, index) => {
    dom.imageList.appendChild(createLayerItem(layer, "image", index));
  });

  state.template.texts.forEach((layer, index) => {
    dom.textList.appendChild(createLayerItem(layer, "text", index));
  });
}

function createLayerItem(layer, type, index) {
  const li = document.createElement("li");
  li.className = "layer-item";
  if (state.selected && state.selected.type === type && state.selected.index === index) {
    li.classList.add("active");
  }
  li.textContent = layer.id || `${type} ${index + 1}`;
  li.addEventListener("click", () => {
    selectLayer(type, index);
  });
  return li;
}

function createLayerElement(layer, type, index) {
  const el = document.createElement("div");
  el.className = `layer ${type}`;
  if (type === "image" && !layer.src) el.classList.add("empty");
  el.dataset.type = type;
  el.dataset.index = String(index);
  applyLayerPosition(el, layer);

  if (type === "image") {
    const img = document.createElement("img");
    img.alt = layer.id || "";
    img.src = resolvePreviewSrc(layer.src || "");
    img.draggable = false;
    img.style.objectFit = layer.fit === "contain" ? "contain" : "cover";
    el.appendChild(img);
  } else {
    el.style.textAlign = layer.align || "left";
    el.style.fontFamily = layer.fontFamily || "Noto Sans CJK SC";
    el.style.fontSize = `${layer.fontSize || 24}px`;
    el.style.color = layer.color || "#111111";
    el.innerHTML = renderMarkupToHtml(layer.text || "", {
      size: layer.fontSize || 24,
      bold: false,
      color: layer.color || "#111111",
    });
  }

  return el;
}

function applyLayerPosition(el, layer) {
  el.style.left = `${layer.x}px`;
  el.style.top = `${layer.y}px`;
  el.style.width = `${layer.w}px`;
  el.style.height = `${layer.h}px`;
}

function updateSelectionVisuals() {
  dom.layerContainer.querySelectorAll(".layer.selected").forEach((el) => {
    el.classList.remove("selected");
    el.querySelectorAll(".handle").forEach((handle) => handle.remove());
  });
  if (!state.selected) return;
  const selector = `.layer[data-type="${state.selected.type}"][data-index="${state.selected.index}"]`;
  const active = dom.layerContainer.querySelector(selector);
  if (!active) return;
  active.classList.add("selected");
  ["nw", "ne", "sw", "se"].forEach((handle) => {
    const h = document.createElement("div");
    h.className = `handle ${handle}`;
    h.dataset.handle = handle;
    active.appendChild(h);
  });
}

function renderInspector() {
  if (!state.selected) {
    dom.inspectorEmpty.classList.remove("hidden");
    dom.inspectorImage.classList.add("hidden");
    dom.inspectorText.classList.add("hidden");
    return;
  }

  dom.inspectorEmpty.classList.add("hidden");
  const layer = getSelectedLayer();
  if (!layer) return;

  if (state.selected.type === "image") {
    dom.inspectorImage.classList.remove("hidden");
    dom.inspectorText.classList.add("hidden");
    fillInspector(dom.inspectorImage, layer);
  } else {
    dom.inspectorText.classList.remove("hidden");
    dom.inspectorImage.classList.add("hidden");
    fillInspector(dom.inspectorText, layer);
    syncTextColor(layer.color || "#111111");
  }
}

function fillInspector(panel, layer) {
  panel.querySelectorAll("[data-field]").forEach((input) => {
    const field = input.dataset.field;
    if (field === "colorPicker") return;
    if (field === "ellipsis") {
      input.checked = Boolean(layer[field]);
      return;
    }
    if (field === "maxLines") {
      input.value = layer.maxLines == null ? "" : layer.maxLines;
      return;
    }
    input.value = layer[field] ?? "";
  });
}

function syncInspector() {
  renderInspector();
}

function renderScale() {
  const scale = getScale();
  dom.canvas.style.transform = `scale(${scale})`;
  dom.scaleLabel.textContent = `${Math.round(scale * 100)}%`;
}

function renderJson() {
  const data = JSON.stringify(serializeTemplate(), null, 2);
  dom.jsonPreview.textContent = data;
  saveToStorage();
}

function serializeTemplate() {
  const tpl = {
    canvas: {
      width: round(state.template.canvas.width),
      height: round(state.template.canvas.height),
    },
    background: state.template.background || "",
    images: state.template.images.map((img) => ({
      id: img.id || "",
      src: img.src || "",
      x: round(img.x),
      y: round(img.y),
      w: round(img.w),
      h: round(img.h),
      fit: (img.fit || "cover").toLowerCase(),
    })),
    texts: state.template.texts.map((txt) => ({
      id: txt.id || "",
      x: round(txt.x),
      y: round(txt.y),
      w: round(txt.w),
      h: round(txt.h),
      align: (txt.align || "left").toLowerCase(),
      fontFamily: txt.fontFamily || "Noto Sans CJK SC",
      fontSize: round(txt.fontSize || 24),
      color: txt.color || "#111111",
      text: txt.text || "",
      maxLines: txt.maxLines == null ? undefined : Math.max(0, txt.maxLines),
      ellipsis: Boolean(txt.ellipsis),
    })),
  };

  tpl.texts = tpl.texts.map((t) => {
    if (t.maxLines === undefined) {
      delete t.maxLines;
    }
    return t;
  });

  return tpl;
}

function selectLayer(type, index, options = {}) {
  state.selected = { type, index };
  if (!options.skipCanvas) {
    renderCanvas();
  } else {
    updateSelectionVisuals();
  }
  renderLayerList();
  renderInspector();
}

function addLayer(type) {
  if (type === "image") {
    const id = `image_${state.counters.image++}`;
    state.template.images.push({
      id,
      src: "",
      x: 80,
      y: 80,
      w: 240,
      h: 240,
      fit: "cover",
    });
    selectLayer("image", state.template.images.length - 1);
  } else {
    const id = `text_${state.counters.text++}`;
    state.template.texts.push({
      id,
      x: 100,
      y: 100,
      w: 360,
      h: 140,
      align: "left",
      fontFamily: "Noto Sans CJK SC",
      fontSize: 36,
      color: "#111111",
      text: "New text layer",
      maxLines: null,
      ellipsis: false,
    });
    selectLayer("text", state.template.texts.length - 1);
  }
  renderJson();
}

function removeSelected(type) {
  if (!state.selected || state.selected.type !== type) return;
  const list = type === "image" ? state.template.images : state.template.texts;
  list.splice(state.selected.index, 1);
  state.selected = null;
  renderAll();
}

function getSelectedLayer() {
  if (!state.selected) return null;
  return state.selected.type === "image"
    ? state.template.images[state.selected.index]
    : state.template.texts[state.selected.index];
}

function hydrateInputs() {
  dom.canvasWidth.value = state.template.canvas.width;
  dom.canvasHeight.value = state.template.canvas.height;
  dom.backgroundSrc.value = state.template.background || "";
  dom.zoomRange.value = state.zoom;
  dom.snapToggle.checked = state.snap;
}

function onCanvasPointerDown(event) {
  const handle = event.target.closest(".handle");
  const layerEl = event.target.closest(".layer");
  if (!layerEl) return;
  if (event.button !== undefined && event.button !== 0) return;
  event.preventDefault();

  const type = layerEl.dataset.type;
  const index = Number(layerEl.dataset.index);
  const alreadySelected =
    state.selected && state.selected.type === type && state.selected.index === index;
  if (!alreadySelected) {
    selectLayer(type, index, { skipCanvas: true });
  }
  const layer = getSelectedLayer();
  if (!layer) return;

  const rect = dom.canvas.getBoundingClientRect();
  const start = {
    x: event.clientX,
    y: event.clientY,
    layer: { ...layer },
    element: layerEl,
    type: handle ? "resize" : "move",
    handle: handle ? handle.dataset.handle : null,
    canvasOffset: { x: rect.left, y: rect.top },
  };

  const captureEl = handle || layerEl;
  state.drag = { ...start, captureEl };
  captureEl.setPointerCapture(event.pointerId);
}

function onPointerMove(event) {
  if (!state.drag) return;
  event.preventDefault();
  const scale = getScale();
  const dx = (event.clientX - state.drag.x) / scale;
  const dy = (event.clientY - state.drag.y) / scale;
  const layer = getSelectedLayer();
  if (!layer) return;

  if (state.drag.type === "move") {
    layer.x = applySnap(state.drag.layer.x + dx);
    layer.y = applySnap(state.drag.layer.y + dy);
  } else {
    const next = resizeFromHandle(state.drag.layer, dx, dy, state.drag.handle);
    layer.x = applySnap(next.x);
    layer.y = applySnap(next.y);
    layer.w = applySnap(next.w);
    layer.h = applySnap(next.h);
  }

  applyLayerPosition(state.drag.element, layer);
}

function onPointerUp(event) {
  if (!state.drag) return;
  state.drag.captureEl.releasePointerCapture(event.pointerId);
  state.drag = null;
  syncInspector();
  renderJson();
}

function resizeFromHandle(layer, dx, dy, handle) {
  const minSize = 16;
  let { x, y, w, h } = layer;

  if (handle === "nw") {
    x += dx;
    y += dy;
    w -= dx;
    h -= dy;
  } else if (handle === "ne") {
    y += dy;
    w += dx;
    h -= dy;
  } else if (handle === "sw") {
    x += dx;
    w -= dx;
    h += dy;
  } else if (handle === "se") {
    w += dx;
    h += dy;
  }

  w = Math.max(minSize, w);
  h = Math.max(minSize, h);
  return { x, y, w, h };
}

function getScale() {
  if (!state.fit) return state.zoom;
  const padding = 40;
  const maxW = dom.canvasOuter.clientWidth - padding;
  const maxH = dom.canvasOuter.clientHeight - padding;
  const { width, height } = state.template.canvas;
  const scale = Math.min(maxW / width, maxH / height);
  return Math.max(0.1, Math.min(2, scale));
}

function applySnap(value) {
  if (!state.snap) return value;
  const grid = 4;
  return Math.round(value / grid) * grid;
}

function parseNumber(value) {
  if (value === "" || value == null) return null;
  const parsed = Number(value);
  return Number.isFinite(parsed) ? parsed : null;
}

function round(value) {
  return Math.round(Number(value) || 0);
}

function normalizeTemplate(data) {
  const canvas = data.canvas || {};
  return {
    canvas: {
      width: Number(canvas.width) || 1080,
      height: Number(canvas.height) || 1920,
    },
    background: data.background || "",
    images: Array.isArray(data.images)
      ? data.images.map((img, idx) => ({
          id: img.id || `image_${idx + 1}`,
          src: img.src || "",
          x: Number(img.x) || 0,
          y: Number(img.y) || 0,
          w: Number(img.w) || 200,
          h: Number(img.h) || 200,
          fit: img.fit || "cover",
        }))
      : [],
    texts: Array.isArray(data.texts)
      ? data.texts.map((txt, idx) => ({
          id: txt.id || `text_${idx + 1}`,
          x: Number(txt.x) || 0,
          y: Number(txt.y) || 0,
          w: Number(txt.w) || 320,
          h: Number(txt.h) || 120,
          align: txt.align || "left",
          fontFamily: txt.fontFamily || "Noto Sans CJK SC",
          fontSize: Number(txt.fontSize) || 24,
          color: txt.color || "#111111",
          text: txt.text || "",
          maxLines: txt.maxLines == null ? null : Number(txt.maxLines),
          ellipsis: Boolean(txt.ellipsis),
        }))
      : [],
  };
}

function saveToStorage() {
  clearTimeout(state.saveTimer);
  state.saveTimer = setTimeout(() => {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state.template));
    } catch (err) {
      console.warn("Failed to save", err);
    }
  }, 200);
}

function loadFromStorage() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    return raw ? JSON.parse(raw) : null;
  } catch (err) {
    return null;
  }
}

function syncTextColor(color) {
  const colorInput = dom.inspectorText.querySelector("[data-field='color']");
  const picker = dom.inspectorText.querySelector("[data-field='colorPicker']");
  if (colorInput) colorInput.value = color || "";
  if (picker) {
    const hex = (color || "#111111").trim();
    if (hex.startsWith("#") && (hex.length === 7 || hex.length === 4)) {
      picker.value = hex.length === 4 ? expandShortHex(hex) : hex;
    }
  }
}

function expandShortHex(hex) {
  if (hex.length !== 4) return hex;
  return `#${hex[1]}${hex[1]}${hex[2]}${hex[2]}${hex[3]}${hex[3]}`;
}

function escapeHtml(text) {
  return text
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function resolvePreviewSrc(src) {
  const trimmed = String(src || "").trim();
  if (!trimmed) return "";
  if (/^(https?:|data:|blob:|file:)/i.test(trimmed)) return trimmed;
  if (trimmed.startsWith("./") || trimmed.startsWith("../")) return trimmed;
  if (trimmed.startsWith("/") || /^[a-zA-Z]:[\\/]/.test(trimmed)) return trimmed;
  return `../../src/main/resources/${trimmed}`;
}

function renderMarkupToHtml(input, baseStyle) {
  const base = baseStyle || { size: 24, bold: false, color: "#111111" };
  const spans = parseMarkup(input, base);
  return spans
    .map((span) => {
      if (span.text === "\n") return "<br/>";
      const style = `color:${span.style.color};font-weight:${span.style.bold ? 700 : 400};font-size:${span.style.size}px;`;
      return `<span style="${style}">${escapeHtml(span.text)}</span>`;
    })
    .join("");
}

function parseMarkup(input, base) {
  const out = [];
  const stack = [];
  let cur = { ...base };
  let buf = "";
  let i = 0;
  while (i < input.length) {
    if (input[i] === "<") {
      const j = input.indexOf(">", i);
      if (j > i) {
        const tag = input.slice(i + 1, j).trim();
        if (buf.length) {
          out.push({ text: buf, style: cur });
          buf = "";
        }
        if (tag === "br/" || tag === "br") {
          out.push({ text: "\n", style: cur });
        } else if (tag === "b") {
          stack.push(cur);
          cur = { ...cur, bold: true };
        } else if (tag === "/b") {
          cur = stack.pop() || base;
        } else if (tag.startsWith("color=")) {
          stack.push(cur);
          const v = tag.slice("color=".length).replace(/['"]/g, "");
          cur = { ...cur, color: v };
        } else if (tag === "/color") {
          cur = stack.pop() || base;
        } else if (tag.startsWith("size=")) {
          stack.push(cur);
          const v = parseFloat(tag.slice("size=".length).replace(/['"]/g, ""));
          cur = { ...cur, size: Number.isFinite(v) ? v : cur.size };
        } else if (tag === "/size") {
          cur = stack.pop() || base;
        } else {
          buf += `<${tag}>`;
        }
        i = j + 1;
        continue;
      }
    }

    const c = input[i];
    if (c === "\n") {
      if (buf.length) {
        out.push({ text: buf, style: cur });
        buf = "";
      }
      out.push({ text: "\n", style: cur });
      i += 1;
      continue;
    }
    buf += c;
    i += 1;
  }
  if (buf.length) out.push({ text: buf, style: cur });
  return mergeSpans(out);
}

function mergeSpans(spans) {
  const merged = [];
  spans.forEach((span) => {
    const prev = merged[merged.length - 1];
    if (
      prev &&
      prev.text !== "\n" &&
      span.text !== "\n" &&
      prev.style.bold === span.style.bold &&
      prev.style.size === span.style.size &&
      prev.style.color === span.style.color
    ) {
      prev.text += span.text;
    } else {
      merged.push({ text: span.text, style: span.style });
    }
  });
  return merged;
}
