import { el } from "./util.js";

/** Oracle scene: the real knapsack table, the ceiling value and the rows it picks. */
export function initOracle(engine, demo) {
  const table = document.querySelector("[data-dp-table]");
  const ceilingEl = document.querySelector("[data-oracle-ceiling]");

  if (!table || !demo || !demo.explain) {
    return;
  }

  const dp = demo.explain;
  const rows = dp.table.length;
  const cols = dp.table[0].length;
  const chosen = new Set(dp.chosenItemIds);
  const body = el("tbody", {});
  for (let i = 0; i < rows; i++) {
    const tr = el("tr", {});
    for (let c = 0; c < cols; c++) {
      const td = el("td", { text: String(dp.table[i][c]) });
      // The table is readable straight away, never an empty grid.
      td.classList.add(chosen.has(i - 1) ? "is-chosen" : "is-shown");
      tr.append(td);
    }
    body.append(tr);
  }
  table.replaceChildren(body);
  table.setAttribute("aria-label", `Knapsack table, ${rows - 1} items by ${cols} capacity`);
  if (ceilingEl) {
    ceilingEl.textContent = String(dp.ceiling);
  }
}
