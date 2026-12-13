import { el } from "./util.js";
import { colorFor, TREASURE_COLORS } from "./config.js";
import { createGlyph } from "./game/glyphs.js";

/** 14 treasure cards from /api/catalog. The cells are the real polyomino. */
export function buildGallery(track, catalog) {
  track.replaceChildren();
  const cards = [];
  for (const treasure of catalog) {
    const cells = treasure.cells;
    let width = 0;
    let height = 0;
    for (const [x, y] of cells) {
      width = Math.max(width, x + 1);
      height = Math.max(height, y + 1);
    }
    const color = TREASURE_COLORS[treasure.glyph] || colorFor({ glyph: treasure.glyph });

    const shape = el("div", {
      class: "treasure-shape",
      attrs: { "aria-hidden": "true", "data-shape": "" }
    });
    shape.style.setProperty("grid-template-columns", `repeat(${width}, 22px)`);
    shape.style.setProperty("grid-template-rows", `repeat(${height}, 22px)`);
    const cellNodes = [];
    for (const [x, y] of cells) {
      const cell = el("span", { class: "treasure-cell" });
      cell.style.setProperty("--piece-color", color);
      cell.style.setProperty("grid-column", String(x + 1));
      cell.style.setProperty("grid-row", String(y + 1));
      shape.append(cell);
      cellNodes.push(cell);
    }

    const card = el("article", {
      class: "treasure-card",
      attrs: { "data-treasure": treasure.treasureId },
      children: [
        createGlyph(treasure.glyph, "treasure-glyph"),
        shape,
        el("h3", { class: "treasure-name", text: treasure.name }),
        el("p", {
          class: "treasure-meta",
          text: `${cells.length} cells · ${treasure.baseDensity} gold per cell`
        })
      ]
    });
    track.append(card);
    cards.push({ card, cells: cellNodes });
  }
  return cards;
}
