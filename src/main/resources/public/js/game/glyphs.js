const NS = "http://www.w3.org/2000/svg";

function node(name, attrs) {
  const element = document.createElementNS(NS, name);
  for (const [key, value] of Object.entries(attrs)) {
    element.setAttribute(key, String(value));
  }
  return element;
}

function path(d, extra = {}) {
  return node("path", { d, fill: "currentColor", ...extra });
}

function rect(x, y, width, height, extra = {}) {
  return node("rect", { x, y, width, height, fill: "currentColor", ...extra });
}

function circle(cx, cy, r, extra = {}) {
  return node("circle", { cx, cy, r, fill: "currentColor", ...extra });
}

function polygon(points, extra = {}) {
  return node("polygon", { points, fill: "currentColor", ...extra });
}

const shade = { fill: "#0a0605", opacity: "0.22" };
const line = { fill: "none", stroke: "currentColor", "stroke-width": "1.4", "stroke-linecap": "round" };

const SHAPES = {
  coin: () => [
    circle(12, 12, 7.4),
    circle(12, 12, 5.4, shade),
    circle(12, 12, 4.4, { fill: "none", stroke: "currentColor", "stroke-width": "1" })
  ],
  ruby: () => [
    polygon("12,2.5 21.5,12 12,21.5 2.5,12"),
    polygon("12,7 17,12 12,17 7,12", shade),
    path("M12 2.5 L12 21.5 M2.5 12 L21.5 12", { ...line, opacity: "0.35" })
  ],
  ingot: () => [
    polygon("2.5,17 7,9.5 21.5,9.5 17,17"),
    polygon("7,9.5 11,6.5 21.5,6.5 17.5,9.5", shade),
    path("M5.6 13.4 H19", { ...line, opacity: "0.4" })
  ],
  dagger: () => [
    path("M12 2 L14.2 7.4 L14.2 13.6 L9.8 13.6 L9.8 7.4 Z"),
    rect(7.6, 13.6, 8.8, 2.1, { rx: 1 }),
    rect(11, 15.7, 2, 6.3, { rx: 1 }),
    circle(12, 22.4, 1.1, shade)
  ],
  sword: () => [
    path("M12 1.6 L14.2 6.2 L14.2 14.4 L9.8 14.4 L9.8 6.2 Z"),
    rect(6.6, 14.4, 10.8, 2.1, { rx: 1 }),
    rect(11.1, 16.5, 1.8, 5.2, { rx: 0.9 }),
    circle(12, 22.4, 1.3)
  ],
  chest: () => [
    path("M4 9.5 Q4 5 8.2 5 L15.8 5 Q20 5 20 9.5 Z"),
    rect(4, 9.5, 16, 10.5, { rx: 1.4 }),
    rect(4, 11.6, 16, 1.1, shade),
    rect(10.7, 12.4, 2.6, 4, { rx: 0.6, ...shade })
  ],
  idol: () => [
    circle(12, 6.8, 3.5),
    path("M5.6 21.5 Q5.6 12.4 12 12.4 Q18.4 12.4 18.4 21.5 Z"),
    circle(10.7, 6.6, 0.55, shade),
    circle(13.3, 6.6, 0.55, shade),
    path("M9 17 H15", { ...line, opacity: "0.35" })
  ],
  torc: () => [
    path("M4.6 16.4 A8.4 8.4 0 0 1 19.4 16.4", { ...line, "stroke-width": "3" }),
    circle(4.6, 16.4, 1.7),
    circle(19.4, 16.4, 1.7),
    circle(12, 6.8, 1.4, shade)
  ],
  staff: () => [
    rect(11.2, 7.4, 1.7, 14.2, { rx: 0.8 }),
    circle(12, 5.8, 3.8),
    circle(12, 5.8, 1.7, shade),
    path("M6.2 19.6 Q12 15.6 17.8 19.6", { ...line, opacity: "0.25" })
  ],
  scepter: () => [
    rect(11.3, 8.2, 1.5, 13.4, { rx: 0.7 }),
    path("M7.6 8.2 L9.3 3.4 L12 6.1 L14.7 3.4 L16.4 8.2 Z"),
    circle(12, 2.6, 1, shade),
    rect(10.2, 17.6, 3.6, 1.2, { rx: 0.6, ...shade })
  ],
  horn: () => [
    path("M4.6 19.8 C4.6 11.4 10.8 5 20 3.8 C18.4 13.2 12.6 19.8 4.6 19.8 Z"),
    path("M8.4 17.6 C10.4 13.6 13.6 10.4 17.6 8.4", { ...line, opacity: "0.35" }),
    circle(4.9, 19.5, 1.5, shade)
  ],
  crown: () => [
    path("M4 18.2 L4 7.6 L8.6 10.9 L12 4.6 L15.4 10.9 L20 7.6 L20 18.2 Z"),
    rect(4, 18.2, 16, 2.1, shade),
    circle(12, 13.4, 1.3, shade)
  ],
  amulet: () => [
    path("M5.8 9.4 Q12 2.6 18.2 9.4", { ...line, "stroke-width": "1.6" }),
    circle(12, 13.6, 5.4, { fill: "none", stroke: "currentColor", "stroke-width": "2.2" }),
    circle(12, 13.6, 2.4),
    circle(12, 13.6, 1, shade)
  ],
  goblet: () => [
    path("M6.8 3.6 H17.2 L15.4 11.2 H8.6 Z"),
    rect(11.1, 11.2, 1.8, 6.4, { rx: 0.8 }),
    rect(7.8, 17.6, 8.4, 2.2, { rx: 1 }),
    node("ellipse", { cx: 12, cy: 4.6, rx: 4.6, ry: 1.2, ...shade })
  ]
};

/** One procedural glyph per treasure glyph id, drawn in currentColor. */
export function createGlyph(glyphId, className = "piece-glyph") {
  const svg = node("svg", {
    viewBox: "0 0 24 24",
    class: className,
    "aria-hidden": "true",
    focusable: "false"
  });
  const build = SHAPES[glyphId] || SHAPES.coin;
  for (const shape of build()) {
    svg.append(shape);
  }
  return svg;
}

export const GLYPH_IDS = Object.keys(SHAPES);
