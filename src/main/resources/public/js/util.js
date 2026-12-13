export function el(tag, options = {}) {
  const node = document.createElement(tag);
  if (options.class) {
    node.className = options.class;
  }
  if (options.text != null) {
    node.textContent = String(options.text);
  }
  if (options.attrs) {
    for (const [name, value] of Object.entries(options.attrs)) {
      if (value != null && value !== false) {
        node.setAttribute(name, String(value));
      }
    }
  }
  if (options.props) {
    Object.assign(node, options.props);
  }
  if (options.on) {
    for (const [name, handler] of Object.entries(options.on)) {
      node.addEventListener(name, handler);
    }
  }
  if (options.children) {
    for (const child of options.children) {
      if (child) {
        node.append(child);
      }
    }
  }
  return node;
}

export function setVar(node, name, value) {
  node.style.setProperty(name, value);
}

export function clamp(value, min, max) {
  return Math.min(max, Math.max(min, value));
}

export function int(value) {
  return new Intl.NumberFormat("en-GB").format(value);
}

export function starText(stars) {
  const n = clamp(Number(stars) || 0, 0, 3);
  return n === 0 ? "no stars" : "★".repeat(n) + "☆".repeat(3 - n);
}

export function percent(ratio) {
  return Math.round((Number(ratio) || 0) * 100) + "%";
}

export function cellLabel(x, y, w, h) {
  return `column ${x + 1} of ${w}, row ${y + 1} of ${h}`;
}

export function debounce(fn, wait = 150) {
  let timer = 0;
  return (...args) => {
    clearTimeout(timer);
    timer = window.setTimeout(() => fn(...args), wait);
  };
}

/** Deterministic PRNG for decorative particles. */
export function mulberry32(seed) {
  let a = seed >>> 0;
  return () => {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** Split text into word spans; the parent keeps the full text in its aria-label. */
export function splitWords(node) {
  const text = node.textContent;
  node.setAttribute("aria-label", text);
  const frag = document.createDocumentFragment();
  const words = text.split(/(\s+)/);
  const out = [];
  for (const word of words) {
    if (!word) {
      continue;
    }
    if (/^\s+$/.test(word)) {
      frag.append(document.createTextNode(word));
      continue;
    }
    const span = el("span", { class: "word", attrs: { "aria-hidden": "true" }, text: word });
    const inner = el("span", { class: "word-inner", text: word });
    span.replaceChildren(inner);
    frag.append(span);
    out.push(inner);
  }
  node.replaceChildren(frag);
  return out;
}

/** Split text into character spans inside masks; aria-label keeps the real text. */
export function splitChars(node) {
  const text = node.textContent;
  node.setAttribute("aria-label", text);
  const frag = document.createDocumentFragment();
  const out = [];
  for (const char of text) {
    if (char === " ") {
      frag.append(document.createTextNode(" "));
      continue;
    }
    const mask = el("span", { class: "char-mask", attrs: { "aria-hidden": "true" } });
    const inner = el("span", { class: "char", text: char });
    mask.append(inner);
    frag.append(mask);
    out.push(inner);
  }
  node.replaceChildren(frag);
  return out;
}

/** Scale a single-line heading so it spans the safe width exactly. */
export function fitText(node, { min = 28, max = 420, safe = 0.98 } = {}) {
  const parentWidth = node.parentElement ? node.parentElement.clientWidth : window.innerWidth;
  const target = parentWidth * safe;
  // Measure one line at a fixed size, then scale it to the target width.
  node.style.setProperty("width", "max-content");
  node.style.setProperty("white-space", "nowrap");
  node.style.setProperty("font-size", "100px");
  const natural = node.getBoundingClientRect().width;
  const size = natural > 0 ? Math.min(max, Math.max(min, (100 * target) / natural)) : min;
  node.style.setProperty("font-size", size + "px");
  const best = size;
  node.style.removeProperty("width");
  node.style.removeProperty("white-space");
  return best;
}

/** Count a number up; instant when reduced motion is on. */
export function countTo(node, value, { duration = 0.9, decimals = 0, instant = false } = {}) {
  const target = Number(value) || 0;
  if (instant || !window.gsap) {
    node.textContent = target.toFixed(decimals);
    return null;
  }
  const state = { value: 0 };
  return window.gsap.to(state, {
    value: target,
    duration,
    ease: "power2.out",
    onUpdate: () => {
      node.textContent = state.value.toFixed(decimals);
    }
  });
}
