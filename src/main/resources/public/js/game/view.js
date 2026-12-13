import { el, setVar, int, starText, percent, cellLabel, clamp } from "../util.js";
import { colorFor } from "../config.js";
import { bboxOf, rotationOf } from "./model.js";
import { createGlyph } from "./glyphs.js";

function trayLabel(item) {
  const perCell = Math.round(item.value / item.cellCount);
  const cells = item.cellCount === 1 ? "1 cell" : item.cellCount + " cells";
  return `${item.name}, ${perCell} gold per cell, ${cells}, in tray`;
}

function placedLabel(item, record) {
  const perCell = Math.round(item.value / item.cellCount);
  const cells = item.cellCount === 1 ? "1 cell" : item.cellCount + " cells";
  return `${item.name}, ${perCell} gold per cell, ${cells}, placed at row ${record.y + 1} column ${record.x + 1}`;
}

export function createView(root) {
  let level = null;
  let cells = [];
  let ghostPlacements = null;
  let ghostVisible = false;
  let actionHandler = null;
  let locked = false;

  const board = el("div", {
    class: "board",
    attrs: { role: "grid", "data-testid": "board", "aria-label": "Backpack" }
  });
  const placedLayer = el("div", { class: "placed-layer" });
  const ghostLayer = el("div", { class: "ghost-layer", attrs: { hidden: "" } });
  const boardWrap = el("div", { class: "board-wrap", children: [board] });

  const titleEl = el("h2", { class: "game-title" });
  const tierEl = el("span", { class: "game-tier" });
  const headEl = el("div", {
    class: "game-head",
    children: [titleEl, tierEl]
  });

  const readout = (key, label, gold = false) => {
    const value = el("span", {
      class: "readout-value" + (gold ? " is-gold" : ""),
      attrs: { "data-readout": key }
    });
    return {
      node: el("div", {
        class: "readout",
        children: [el("span", { class: "readout-label", text: label }), value]
      }),
      value
    };
  };

  const goldReadout = readout("gold", "Pack value", true);
  const cellsReadout = readout("cells", "Cells used");
  const remainingReadout = readout("remaining", "Treasures left");
  const ceilingReadout = readout("ceiling", "Ceiling (ignores shapes)");
  const hud = el("div", {
    class: "hud",
    children: [goldReadout.node, cellsReadout.node, remainingReadout.node, ceilingReadout.node]
  });

  // Pack value against the shape-blind ceiling: the one number a player can watch grow.
  const valueBarFill = el("span", { class: "value-bar-fill", attrs: { "data-value-bar-fill": "" } });
  const valueBar = el("div", {
    class: "value-bar",
    attrs: { role: "img", "data-value-bar": "", "aria-label": "Pack value against the ceiling" },
    children: [valueBarFill]
  });

  const alertEl = el("p", { class: "alert", attrs: { role: "alert", hidden: "" } });

  // Text copy of the optimal layout for screen readers; the ghosts are decoration.
  const ghostList = el("ul", {
    class: "sr-only",
    attrs: { "data-ghost-list": "", "aria-label": "Optimal layout" }
  });

  const tray = el("div", { class: "tray", attrs: { "data-testid": "tray", "aria-label": "Treasure tray" } });
  const trayCount = el("span", { class: "tray-count" });

  const actionButton = (action, label, extra = {}) =>
    el("button", {
      class: "btn" + (extra.primary ? " btn-primary" : ""),
      text: label,
      attrs: { type: "button", "data-action": action, ...(extra.attrs || {}) }
    });

  const rotateButton = actionButton("rotate", "Rotate");
  const undoButton = actionButton("undo", "Undo");
  const clearButton = actionButton("clear", "Clear");
  const revealButton = actionButton("reveal", "Reveal");
  const submitButton = actionButton("submit", "Close the pack", { primary: true });

  const controls = el("div", {
    class: "controls",
    children: [rotateButton, undoButton, clearButton, revealButton, submitButton]
  });

  const trayPanel = el("div", {
    class: "panel",
    children: [
      el("div", { class: "tray-head", children: [el("span", { class: "panel-title", text: "Tray" }), trayCount] }),
      tray
    ]
  });

  const resultTitle = el("h2", { class: "result-title", attrs: { "data-result": "title" } });
  const resultRatio = el("span", { class: "result-ratio", attrs: { "data-result": "ratio" } });
  const resultStars = el("span", { class: "result-stars", attrs: { "data-result": "stars" } });

  const resultField = (key) => el("dd", { attrs: { "data-result": key } });
  const resultGrid = el("dl", {
    class: "result-grid",
    children: [
      el("div", { children: [el("dt", { text: "Score" }), resultField("score")] }),
      el("div", { children: [el("dt", { text: "Optimum" }), resultField("optimum")] }),
      el("div", { children: [el("dt", { text: "Ceiling" }), resultField("ceiling")] }),
      el("div", { children: [el("dt", { text: "Greedy" }), resultField("greedy")] }),
      el("div", { children: [el("dt", { text: "States explored" }), resultField("states")] }),
      el("div", { children: [el("dt", { text: "Solve time" }), resultField("solve")] })
    ]
  });

  const missedList = el("ul", { class: "missed-list" });
  const missedNote = el("p", { class: "picker-status" });
  const missedTitle = el("p", { class: "panel-title", text: "Treasures missed" });

  const yoursButton = el("button", {
    text: "Yours",
    attrs: { type: "button", "data-ghost-mode": "yours", "aria-pressed": "true" }
  });
  const optimalButton = el("button", {
    text: "Optimal",
    attrs: { type: "button", "data-ghost-mode": "optimal", "aria-pressed": "false" }
  });
  const segmented = el("div", {
    class: "segmented",
    attrs: { role: "group", "aria-label": "Board overlay" },
    children: [yoursButton, optimalButton]
  });

  const resultActions = el("div", {
    class: "result-actions",
    children: [
      actionButton("retry", "Try again"),
      actionButton("next", "Next level")
    ]
  });

  const resultPanel = el("section", {
    class: "panel result",
    attrs: { hidden: "", "data-testid": "result", "aria-label": "Result" },
    children: [
      el("div", { class: "result-head", children: [resultTitle, resultStars] }),
      resultRatio,
      resultGrid,
      missedTitle,
      missedList,
      missedNote,
      segmented,
      resultActions
    ]
  });

  const gameEl = el("div", {
    class: "game",
    attrs: { hidden: "" },
    children: [
      el("div", { class: "game-main", children: [headEl, boardWrap, hud, valueBar, alertEl, ghostList] }),
      el("div", { class: "side", children: [trayPanel, el("div", { class: "panel", children: [controls] }), resultPanel] })
    ]
  });

  const skeleton = el("div", {
    class: "skeleton",
    attrs: { "data-testid": "game-loading" },
    children: [el("span", { class: "loading-dot" }), el("p", { text: "Lighting the torches…" })]
  });

  const emptyState = el("div", {
    class: "stage-empty",
    attrs: { "data-testid": "stage-empty" },
    children: [
      el("h2", { class: "stage-empty-title", text: "Pick a vault" }),
      el("p", {
        text: "Choose one of the twelve campaign vaults, the daily hoard, or a random one. Pack the backpack, then close it."
      })
    ]
  });

  const errorPanel = el("div", { class: "alert", attrs: { role: "alert", hidden: "" } });
  const errorRetry = el("button", {
    class: "btn",
    text: "Try again",
    attrs: { type: "button", "data-action": "reload-level" }
  });
  const errorBox = el("div", {
    class: "stage-empty",
    attrs: { hidden: "" },
    children: [el("h2", { class: "stage-empty-title", text: "The vault door is stuck" }), errorPanel, errorRetry]
  });

  root.replaceChildren(gameEl, skeleton, emptyState, errorBox);

  root.addEventListener("click", (event) => {
    const ghostMode = event.target.closest("[data-ghost-mode]");
    if (ghostMode) {
      if (actionHandler) {
        actionHandler("ghost-mode", ghostMode.getAttribute("data-ghost-mode"));
      }
      return;
    }
    const button = event.target.closest("[data-action]");
    if (button && actionHandler) {
      actionHandler(button.getAttribute("data-action"), button);
    }
  });

  function setActionHandler(handler) {
    actionHandler = handler;
    return () => {
      actionHandler = null;
    };
  }

  function showLoading() {
    gameEl.hidden = true;
    errorBox.hidden = true;
    emptyState.hidden = true;
    skeleton.hidden = false;
    alertEl.hidden = true;
  }

  function showError(message) {
    gameEl.hidden = true;
    skeleton.hidden = true;
    emptyState.hidden = true;
    errorBox.hidden = false;
    errorPanel.textContent = message;
  }

  function showEmpty() {
    gameEl.hidden = true;
    skeleton.hidden = true;
    errorBox.hidden = true;
    emptyState.hidden = false;
  }

  function showGame() {
    skeleton.hidden = true;
    errorBox.hidden = true;
    emptyState.hidden = true;
    gameEl.hidden = false;
  }

  function layout() {
    if (!level) {
      return;
    }
    const width = boardWrap.clientWidth || root.clientWidth || 360;
    const availableWidth = Math.max(160, width - 8);
    const viewport = window.innerHeight || 720;
    const availableHeight = clamp(viewport * 0.48, 200, 520);
    const cell = clamp(
      Math.floor(Math.min(availableWidth / level.w, availableHeight / level.h)),
      34,
      84
    );
    root.style.setProperty("--cell", cell + "px");
  }

  function buildBoard() {
    cells = [];
    board.replaceChildren();
    board.setAttribute("aria-label", `Backpack, ${level.w} columns by ${level.h} rows`);
    board.setAttribute("aria-rowcount", String(level.h));
    board.setAttribute("aria-colcount", String(level.w));
    setVar(board, "--w", level.w);
    setVar(board, "--h", level.h);
    for (let y = 0; y < level.h; y++) {
      const row = [];
      for (let x = 0; x < level.w; x++) {
        const cell = el("div", {
          class: "cell",
          attrs: {
            "data-cell": "",
            "data-x": x,
            "data-y": y,
            role: "gridcell",
            "aria-rowindex": y + 1,
            "aria-colindex": x + 1,
            "aria-label": cellLabel(x, y, level.w, level.h)
          }
        });
        board.append(cell);
        row.push(cell);
      }
      cells.push(row);
    }
    board.append(placedLayer, ghostLayer);
  }

  function renderLevel(nextLevel) {
    level = nextLevel;
    titleEl.textContent = level.name;
    tierEl.textContent = `Tier ${level.tier} · ${level.w} × ${level.h}`;
    resultPanel.hidden = true;
    alertEl.hidden = true;
    clearGhost();
    clearPreview();
    buildBoard();
    layout();
    showGame();
  }

  function buildPiece(item, turns, options = {}) {
    const { pw, ph } = bboxOf(item, turns);
    const isPlaced = Boolean(options.placed);
    const piece = el("button", {
      class: "piece",
      attrs: {
        type: "button",
        "data-item-id": item.id,
        "aria-label": isPlaced ? placedLabel(item, options.record) : trayLabel(item),
        title: item.name
      }
    });
    setVar(piece, "--pw", pw);
    setVar(piece, "--ph", ph);
    setVar(piece, "--piece-color", colorFor(item));
    if (isPlaced) {
      piece.setAttribute("data-placed", "");
      piece.dataset.x = String(options.record.x);
      piece.dataset.y = String(options.record.y);
      piece.dataset.turns = String(options.record.turns);
      setVar(piece, "--px", options.record.x);
      setVar(piece, "--py", options.record.y);
    } else {
      piece.setAttribute("data-piece", "");
    }
    rotationOf(item, turns).forEach(([cx, cy], index) => {
      const cell = el("span", {
        class: "piece-cell",
        attrs: { "data-cell-index": index }
      });
      setVar(cell, "--cx", cx);
      setVar(cell, "--cy", cy);
      piece.append(cell);
    });
    piece.append(createGlyph(item.glyph));
    return piece;
  }

  function renderPlaced(state) {
    placedLayer.replaceChildren();
    const records = Array.from(state.placed.values());
    for (const record of records) {
      const item = state.level.items.find((entry) => entry.id === record.itemId);
      if (item) {
        placedLayer.append(buildPiece(item, record.turns, { placed: true, record }));
      }
    }
  }

  function renderTray(state, selection) {
    tray.replaceChildren();
    const scroll = tray.scrollTop;
    const remaining = state.level.items.filter((item) => !state.placed.has(item.id));
    for (const item of remaining) {
      const selected = selection && selection.itemId === item.id;
      const turns = selected ? selection.turns : 0;
      const slot = el("div", {
        class: "tray-slot" + (selected ? " is-selected" : ""),
        attrs: { "data-slot": item.id }
      });
      slot.append(buildPiece(item, turns));
      tray.append(slot);
    }
    tray.scrollTop = scroll;
    trayCount.textContent = `${remaining.length} of ${state.level.items.length} left`;
  }

  function render(state, selection) {
    renderPlaced(state);
    renderTray(state, selection);
    updateTotals(state, selection);
    if (selection) {
      const active = tray.querySelector(`[data-piece][data-item-id="${selection.itemId}"]`);
      if (active) {
        active.focus({ preventScroll: true });
      }
    }
  }

  function updateTotals(state, selection) {
    let gold = 0;
    let used = 0;
    for (const record of state.placed.values()) {
      const item = state.level.items.find((entry) => entry.id === record.itemId);
      if (item) {
        gold += item.value;
        used += item.cellCount;
      }
    }
    const total = state.level.w * state.level.h;
    goldReadout.value.textContent = int(gold);
    cellsReadout.value.textContent = `${used} / ${total}`;
    remainingReadout.value.textContent = String(state.level.items.length - state.placed.size);
    ceilingReadout.value.textContent = int(state.level.areaBound);
    const share = state.level.areaBound > 0 ? Math.min(100, (gold / state.level.areaBound) * 100) : 0;
    valueBarFill.style.setProperty("width", share.toFixed(1) + "%");
    valueBar.setAttribute("aria-label",
      `Pack value ${gold} of the ceiling ${state.level.areaBound}, ${Math.round(share)} percent`);
    setControls({
      canUndo: state.history.length > 0,
      canClear: state.placed.size > 0,
      canSubmit: state.placed.size > 0,
      hasSelection: Boolean(selection)
    });
  }

  function setControls({ canUndo = false, canClear = false, canSubmit = false, busy = false } = {}) {
    const off = busy || locked;
    undoButton.disabled = !canUndo || off;
    clearButton.disabled = !canClear || off;
    submitButton.disabled = !canSubmit || off;
    rotateButton.disabled = off;
    revealButton.disabled = busy;
  }

  // After a submit the board is a record of the run, so the pack stays as it was.
  function setLocked(value) {
    locked = Boolean(value);
    if (locked) {
      undoButton.disabled = true;
      clearButton.disabled = true;
      submitButton.disabled = true;
      rotateButton.disabled = true;
    }
  }

  function clearPreview() {
    for (const row of cells) {
      for (const cell of row) {
        cell.classList.remove("is-ok", "is-bad", "is-handle");
      }
    }
  }

  function setPreview(previewCells, ok, handle) {
    clearPreview();
    for (const cell of previewCells) {
      const node = cells[cell.y] && cells[cell.y][cell.x];
      if (node) {
        node.classList.add(ok ? "is-ok" : "is-bad");
      }
    }
    if (handle) {
      const node = cells[handle.y] && cells[handle.y][handle.x];
      if (node) {
        node.classList.add("is-handle");
      }
    }
  }

  function setSelection() {
    // selection styling lives in renderTray; kept for the input module's contract
  }

  function setAlert(message) {
    if (!message) {
      alertEl.hidden = true;
      alertEl.textContent = "";
      return;
    }
    alertEl.textContent = message;
    alertEl.hidden = false;
  }

  function showResult(result) {
    resultTitle.textContent = result.title;
    resultRatio.textContent = percent(result.ratio);
    resultStars.textContent = starText(result.stars);
    resultStars.setAttribute("aria-label", `${result.stars} of 3 stars`);
    resultGrid.querySelector('[data-result="score"]').textContent = int(result.score);
    resultGrid.querySelector('[data-result="optimum"]').textContent = int(result.optimum.value);
    resultGrid.querySelector('[data-result="ceiling"]').textContent = int(result.ceiling);
    resultGrid.querySelector('[data-result="greedy"]').textContent = int(result.greedy.value);
    resultGrid.querySelector('[data-result="states"]').textContent = int(result.optimum.statesExplored);
    resultGrid.querySelector('[data-result="solve"]').textContent = result.optimum.solveMs + " ms";
    missedList.replaceChildren();
    for (const item of result.missed) {
      missedList.append(el("li", { text: `${item.name} (${item.value} gold)` }));
    }
    missedNote.textContent = result.missed.length === 0
      ? "Nothing missed. The hoard is yours."
      : `${result.missed.length} of the optimal treasures were left behind.`;
    resultPanel.hidden = false;
    resultPanel.scrollIntoView({ block: "nearest", behavior: "auto" });
  }

  function hideResult() {
    resultPanel.hidden = true;
    setGhostMode("yours");
    clearGhost();
  }

  function hasResult() {
    return !resultPanel.hidden;
  }

  function setGhostMode(mode) {
    const yours = mode === "yours";
    yoursButton.setAttribute("aria-pressed", yours ? "true" : "false");
    optimalButton.setAttribute("aria-pressed", yours ? "false" : "true");
    ghostVisible = !yours;
    applyGhost();
  }

  function setGhost(placements) {
    ghostPlacements = placements || null;
    applyGhost();
  }

  function applyGhost() {
    if (!level || !ghostVisible || !ghostPlacements) {
      ghostLayer.hidden = true;
      ghostLayer.replaceChildren();
      ghostList.replaceChildren();
      placedLayer.classList.remove("has-dimmed");
      for (const node of placedLayer.children) {
        node.classList.remove("is-dimmed");
      }
      return;
    }
    ghostLayer.replaceChildren();
    for (const placement of ghostPlacements) {
      const item = level.items.find((entry) => entry.id === placement.itemId);
      if (!item) {
        continue;
      }
      const { pw, ph } = bboxOf(item, placement.turns);
      const ghost = el("div", {
        class: "ghost-piece",
        attrs: { "data-ghost": "", "data-item-id": item.id }
      });
      setVar(ghost, "--pw", pw);
      setVar(ghost, "--ph", ph);
      setVar(ghost, "--px", placement.x);
      setVar(ghost, "--py", placement.y);
      rotationOf(item, placement.turns).forEach(([cx, cy]) => {
        const cell = el("span", { class: "ghost-cell" });
        setVar(cell, "--cx", cx);
        setVar(cell, "--cy", cy);
        ghost.append(cell);
      });
      ghostLayer.append(ghost);
      const turns = placement.turns ? `, turned ${placement.turns} time${placement.turns === 1 ? "" : "s"}` : "";
      ghostList.append(el("li", {
        text: `${item.name} at row ${placement.y + 1}, column ${placement.x + 1}${turns}`
      }));
    }
    ghostLayer.hidden = false;
    for (const node of placedLayer.children) {
      node.classList.add("is-dimmed");
    }
  }

  function clearGhost() {
    ghostPlacements = null;
    ghostLayer.replaceChildren();
    ghostList.replaceChildren();
    ghostLayer.hidden = true;
    for (const node of placedLayer.children) {
      node.classList.remove("is-dimmed");
    }
  }

  function cellSize() {
    return board.getBoundingClientRect().width / (level ? level.w : 1);
  }

  function cellAt(clientX, clientY) {
    if (!level) {
      return null;
    }
    const rect = board.getBoundingClientRect();
    const size = rect.width / level.w;
    if (size <= 0) {
      return null;
    }
    const x = Math.floor((clientX - rect.left) / size);
    const y = Math.floor((clientY - rect.top) / size);
    if (x < 0 || y < 0 || x >= level.w || y >= level.h) {
      return null;
    }
    return { x, y };
  }

  function shake(node) {
    if (!node) {
      return;
    }
    node.classList.remove("is-shake");
    void node.offsetWidth;
    node.classList.add("is-shake");
    window.setTimeout(() => node.classList.remove("is-shake"), 260);
  }

  function setRevealLabel(text) {
    revealButton.textContent = text;
  }

  return {
    root,
    board,
    elements: { gameEl, skeleton, errorPanel, tray, resultPanel },
    buildPiece,
    renderLevel,
    render,
    updateTotals,
    setControls,
    setPreview,
    clearPreview,
    setSelection,
    setAlert,
    showResult,
    hideResult,
    hasResult,
    setGhost,
    clearGhost,
    setGhostMode,
    cellAt,
    cellSize,
    layout,
    shake,
    showLoading,
    showError,
    showEmpty,
    showGame,
    setActionHandler,
    setRevealLabel,
    setLocked
  };
}
