import { fromGrabbed, fromHandle, handleOf, rotationOf } from "./model.js";

const ROTATE_CW = new Set(["r", "R", "e", "E"]);
const ROTATE_CCW = new Set(["q", "Q"]);

/**
 * Pointer, touch and keyboard control for one mounted game.
 * The controller (game) owns the model; this module owns what the user is holding.
 */
export function attachInput({ root, view, game }) {
  let held = null;
  let selection = null;
  let pointerX = 0;
  let pointerY = 0;
  const listeners = [];

  function listen(target, type, handler, options) {
    target.addEventListener(type, handler, options);
    listeners.push({ target, type, handler, options });
  }

  function itemOf(id) {
    return game.item(Number(id));
  }

  function announce(text) {
    game.announce(text);
  }

  function setSelection(next) {
    selection = next;
    game.setSelection(next);
  }

  function previewFor(item, turns, anchored) {
    const placement = anchored
      ? fromHandle(item, turns, anchored.x, anchored.y)
      : anchored;
    if (!placement) {
      view.clearPreview();
      return null;
    }
    const result = game.canPlace(item.id, turns, placement.x, placement.y);
    const handle = {
      x: placement.x + handleOf(item, turns).x,
      y: placement.y + handleOf(item, turns).y
    };
    view.setPreview(result.cells, result.ok, handle);
    return result;
  }

  function refreshSelectionPreview() {
    if (!selection) {
      view.clearPreview();
      return;
    }
    const item = itemOf(selection.itemId);
    if (!item) {
      return;
    }
    if (selection.anchor) {
      previewFor(item, selection.turns, selection.anchor);
    } else {
      view.clearPreview();
    }
  }

  // ---------------------------------------------------------------- pointer

  function onPointerDown(event) {
    if (!game.getState() || event.isPrimary === false) {
      return;
    }
    if (game.isLocked()) {
      return;
    }
    if (event.button !== undefined && event.button !== 0) {
      return;
    }
    // With a piece selected, any tap inside the board places it, even on a cell
    // that sits under an already placed treasure.
    if (selection) {
      const cell = view.cellAt(event.clientX, event.clientY);
      if (cell) {
        event.preventDefault();
        const item = itemOf(selection.itemId);
        const target = fromHandle(item, selection.turns, cell.x, cell.y);
        attemptPlace(item, selection.turns, target.x, target.y, "tap");
        return;
      }
    }
    const pieceEl = event.target.closest("[data-piece],[data-placed]");
    if (pieceEl) {
      event.preventDefault();
      startDrag(event, pieceEl);
      return;
    }
  }

  function startDrag(event, pieceEl) {
    const itemId = Number(pieceEl.dataset.itemId);
    const item = itemOf(itemId);
    if (!item) {
      return;
    }
    const fromBoard = pieceEl.hasAttribute("data-placed");
    let turns = fromBoard
      ? Number(pieceEl.dataset.turns)
      : selection && selection.itemId === itemId
        ? selection.turns
        : 0;
    const grabbedIndex = Number(
      (event.target.closest("[data-cell-index]") || { dataset: {} }).dataset.cellIndex || 0
    );

    if (selection) {
      setSelection(null);
    }

    const ghost = buildGhost(item, turns);
    document.body.append(ghost);
    pieceEl.classList.add("is-held");

    held = {
      itemId,
      item,
      turns,
      grabbedIndex,
      source: fromBoard ? "board" : "tray",
      sourceEl: pieceEl,
      ghost,
      pointerId: event.pointerId,
      startX: event.clientX,
      startY: event.clientY,
      startedAt: performance.now(),
      moved: false,
      original: fromBoard
        ? { x: Number(pieceEl.dataset.x), y: Number(pieceEl.dataset.y), turns: Number(pieceEl.dataset.turns) }
        : null
    };

    pointerX = event.clientX;
    pointerY = event.clientY;
    try {
      pieceEl.focus({ preventScroll: true });
    } catch (error) {
      // focus is best effort
    }
    try {
      root.setPointerCapture(event.pointerId);
    } catch (error) {
      // capture is best effort; window listeners still follow the pointer
    }
    root.addEventListener("pointermove", onPointerMove);
    root.addEventListener("pointerup", onPointerUp);
    root.addEventListener("pointercancel", onPointerCancel);
    placeGhost(pointerX, pointerY);
    previewHeld(pointerX, pointerY);
    game.emit("hoard:grab", { itemId });
    announce(`Holding ${item.name}. Drag it onto the backpack.`);
  }

  function buildGhost(item, turns) {
    const ghost = document.createElement("div");
    ghost.className = "drag-piece";
    ghost.style.setProperty("--cell", view.cellSize() + "px");
    ghost.append(view.buildPiece(item, turns));
    return ghost;
  }

  function placeGhost(clientX, clientY) {
    if (!held) {
      return;
    }
    const cell = view.cellSize();
    const cells = rotationOf(held.item, held.turns);
    const grabbed = cells[held.grabbedIndex] || cells[0];
    held.ghost.style.transform =
      `translate(${clientX - (grabbed[0] + 0.5) * cell}px, ${clientY - (grabbed[1] + 0.5) * cell}px)`;
  }

  function previewHeld(clientX, clientY) {
    if (!held) {
      return;
    }
    const boardCell = view.cellAt(clientX, clientY);
    if (!boardCell) {
      view.clearPreview();
      return;
    }
    const target = fromGrabbed(held.item, held.turns, held.grabbedIndex, boardCell.x, boardCell.y);
    const result = game.canPlace(held.itemId, held.turns, target.x, target.y);
    const handleCell = {
      x: target.x + rotationOf(held.item, held.turns)[held.grabbedIndex][0],
      y: target.y + rotationOf(held.item, held.turns)[held.grabbedIndex][1]
    };
    view.setPreview(result.cells, result.ok, handleCell);
  }

  function onPointerMove(event) {
    if (!held || event.pointerId !== held.pointerId) {
      return;
    }
    pointerX = event.clientX;
    pointerY = event.clientY;
    const dx = event.clientX - held.startX;
    const dy = event.clientY - held.startY;
    if (Math.hypot(dx, dy) > 6) {
      held.moved = true;
    }
    placeGhost(pointerX, pointerY);
    previewHeld(pointerX, pointerY);
  }

  function onPointerUp(event) {
    if (!held || event.pointerId !== held.pointerId) {
      return;
    }
    pointerX = event.clientX;
    pointerY = event.clientY;
    const info = held;
    const elapsed = performance.now() - info.startedAt;
    const wasTap = !info.moved && elapsed < 500;
    const boardCell = view.cellAt(pointerX, pointerY);

    detachPointerListeners();

    if (wasTap) {
      finishTap(info);
      return;
    }
    if (boardCell) {
      const target = fromGrabbed(info.item, info.turns, info.grabbedIndex, boardCell.x, boardCell.y);
      const result = game.canPlace(info.itemId, info.turns, target.x, target.y);
      if (result.ok) {
        cleanupHold(info, false);
        game.place(info.itemId, info.turns, target.x, target.y, "drag");
        focusAfterPlace();
        game.emit("hoard:drop", { itemId: info.itemId });
        return;
      }
      rejectDrop(info, result.reason, info.source === "board");
      return;
    }
    if (info.source === "board") {
      cleanupHold(info, false);
      game.removeToTray(info.itemId);
      announce(`${info.item.name} returned to the tray.`);
      game.emit("hoard:drop", { itemId: info.itemId });
      return;
    }
    rejectDrop(info, "dropped outside the board", false);
  }

  function finishTap(info) {
    cleanupHold(info, false);
    if (selection && selection.itemId === info.itemId) {
      cancelSelection();
      game.emit("hoard:drop", { itemId: info.itemId });
      return;
    }
    if (info.source === "board") {
      game.removeToTray(info.itemId);
      selectItem(info.item, info.turns, null);
      announce(`Picked up ${info.item.name}. Use the arrow keys and Enter, or tap a cell.`);
    } else {
      selectItem(info.item, info.turns, null);
      announce(`Selected ${info.item.name}. Tap a cell to place it, or use the arrow keys.`);
    }
    game.emit("hoard:drop", { itemId: info.itemId });
  }

  function rejectDrop(info, reason, restore) {
    const rect = info.sourceEl.getBoundingClientRect();
    const ghost = info.ghost;
    ghost.classList.add("is-returning");
    ghost.style.transform = `translate(${rect.left}px, ${rect.top}px)`;
    window.setTimeout(() => ghost.remove(), 190);
    held = null;
    info.sourceEl.classList.remove("is-held");
    view.clearPreview();
    if (restore && info.original) {
      game.place(info.itemId, info.original.turns, info.original.x, info.original.y, "restore");
    }
    view.shake(info.sourceEl);
    announce(`That does not fit: ${reason}.`);
    game.emit("hoard:drop", { itemId: info.itemId });
  }

  function cleanupHold(info, animate) {
    if (info.ghost && !animate) {
      info.ghost.remove();
    }
    info.sourceEl.classList.remove("is-held");
    view.clearPreview();
    held = null;
  }

  function onPointerCancel(event) {
    if (!held || event.pointerId !== held.pointerId) {
      return;
    }
    const info = held;
    detachPointerListeners();
    cleanupHold(info, false);
    if (info.original) {
      game.place(info.itemId, info.original.turns, info.original.x, info.original.y, "restore");
    }
    announce("Drag cancelled.");
    game.emit("hoard:drop", { itemId: info.itemId });
  }

  function detachPointerListeners() {
    root.removeEventListener("pointermove", onPointerMove);
    root.removeEventListener("pointerup", onPointerUp);
    root.removeEventListener("pointercancel", onPointerCancel);
    try {
      if (held) {
        root.releasePointerCapture(held.pointerId);
      }
    } catch (error) {
      // nothing to release
    }
  }

  // ---------------------------------------------------------------- selection

  function selectItem(item, turns, anchor) {
    const handle = handleOf(item, turns);
    const start = anchor || { x: handle.x, y: handle.y };
    setSelection({ itemId: item.id, turns, anchor: start });
    refreshSelectionPreview();
  }

  function cancelSelection(shouldAnnounce = true) {
    if (!selection) {
      return;
    }
    setSelection(null);
    view.clearPreview();
    if (shouldAnnounce) {
      announce("Selection cleared.");
    }
  }

  function rotateSelection(direction) {
    if (!selection) {
      return;
    }
    const item = itemOf(selection.itemId);
    const turns = (selection.turns + direction + 4) % 4;
    setSelection({ ...selection, turns });
    refreshSelectionPreview();
    announce(`${item.name} turned.`);
  }

  function moveAnchor(dx, dy) {
    if (!selection) {
      return;
    }
    const level = game.getLevel();
    const anchor = {
      x: Math.min(level.w - 1, Math.max(0, selection.anchor.x + dx)),
      y: Math.min(level.h - 1, Math.max(0, selection.anchor.y + dy))
    };
    setSelection({ ...selection, anchor });
    const result = refreshSelectionPreview();
    if (result && !result.ok) {
      announce(`Handle at row ${anchor.y + 1} column ${anchor.x + 1}. It does not fit there.`);
    } else {
      announce(`Handle at row ${anchor.y + 1} column ${anchor.x + 1}.`);
    }
  }

  function placeSelection() {
    if (!selection) {
      return;
    }
    const item = itemOf(selection.itemId);
    const target = fromHandle(item, selection.turns, selection.anchor.x, selection.anchor.y);
    attemptPlace(item, selection.turns, target.x, target.y, "keyboard");
  }

  function attemptPlace(item, turns, x, y, via) {
    const result = game.canPlace(item.id, turns, x, y);
    if (!result.ok) {
      view.shake(view.board);
      announce(`Cannot place ${item.name}: ${result.reason}.`);
      return false;
    }
    setSelection(null);
    view.clearPreview();
    game.place(item.id, turns, x, y, via);
    focusAfterPlace();
    return true;
  }

  function focusAfterPlace() {
    const next = root.querySelector("[data-testid=tray] [data-piece]");
    const target = next || root.querySelector('[data-action="submit"]');
    if (target) {
      target.focus({ preventScroll: true });
    }
  }

  // ---------------------------------------------------------------- keys

  function onKeyDown(event) {
    if (!game.getState()) {
      return;
    }
    if ((event.ctrlKey || event.metaKey) && (event.key === "z" || event.key === "Z")) {
      event.preventDefault();
      if (held) {
        cancelHeld();
      }
      if (selection) {
        cancelSelection(false);
      }
      game.undo();
      return;
    }
    if (event.key === "Escape") {
      if (held) {
        event.preventDefault();
        cancelHeld();
        return;
      }
      if (selection) {
        event.preventDefault();
        cancelSelection();
        return;
      }
    }
    if (held) {
      if (ROTATE_CW.has(event.key)) {
        event.preventDefault();
        rotateHeld(1);
      } else if (ROTATE_CCW.has(event.key)) {
        event.preventDefault();
        rotateHeld(-1);
      }
      return;
    }
    if (!event.ctrlKey && !event.metaKey && !event.altKey && (event.key === "h" || event.key === "H")) {
      event.preventDefault();
      game.toggleReveal();
      return;
    }
    if (game.isLocked()) {
      return;
    }
    if (ROTATE_CW.has(event.key) || ROTATE_CCW.has(event.key)) {
      const direction = ROTATE_CW.has(event.key) ? 1 : -1;
      if (selection) {
        event.preventDefault();
        rotateSelection(direction);
      } else {
        const focused = focusedPiece();
        if (focused) {
          event.preventDefault();
          selectPiece(focused, direction);
        }
      }
      return;
    }
    if (selection) {
      if (event.key === "ArrowLeft" || event.key === "ArrowRight" || event.key === "ArrowUp" || event.key === "ArrowDown") {
        event.preventDefault();
        const dx = event.key === "ArrowLeft" ? -1 : event.key === "ArrowRight" ? 1 : 0;
        const dy = event.key === "ArrowUp" ? -1 : event.key === "ArrowDown" ? 1 : 0;
        moveAnchor(dx, dy);
        return;
      }
      if (event.key === "Enter" || event.key === " ") {
        event.preventDefault();
        placeSelection();
        return;
      }
    }
    const focused = focusedPiece();
    if (focused && (event.key === "Delete" || event.key === "Backspace") && focused.hasAttribute("data-placed")) {
      event.preventDefault();
      game.removeToTray(Number(focused.dataset.itemId));
      return;
    }
  }

  function focusedPiece() {
    const active = document.activeElement;
    if (!active || typeof active.closest !== "function") {
      return null;
    }
    return active.closest("[data-piece],[data-placed]");
  }

  function onPieceActivate(event) {
    if (event.detail !== 0 || game.isLocked()) {
      return;
    }
    const pieceEl = event.target.closest("[data-piece],[data-placed]");
    if (pieceEl) {
      selectPiece(pieceEl, 0);
    }
  }

  function selectPiece(pieceEl, rotateBy) {
    const itemId = Number(pieceEl.dataset.itemId);
    const item = itemOf(itemId);
    if (!item) {
      return;
    }
    if (pieceEl.hasAttribute("data-placed")) {
      game.removeToTray(itemId);
      const turns = (Number(pieceEl.dataset.turns) + rotateBy + 4) % 4;
      selectItem(item, turns, null);
      announce(`Picked up ${item.name}. Use the arrow keys and Enter, or tap a cell.`);
      return;
    }
    const base = selection && selection.itemId === itemId ? selection.turns : 0;
    selectItem(item, (base + rotateBy + 4) % 4, null);
    announce(`Selected ${item.name}. Use the arrow keys and Enter, or tap a cell.`);
  }

  // ---------------------------------------------------------------- rotation

  function rotateHeld(direction) {
    if (!held) {
      return;
    }
    held.turns = (held.turns + direction + 4) % 4;
    const replacement = buildGhost(held.item, held.turns);
    replacement.style.transform = held.ghost.style.transform;
    held.ghost.remove();
    document.body.append(replacement);
    held.ghost = replacement;
    placeGhost(pointerX, pointerY);
    previewHeld(pointerX, pointerY);
    announce(`${held.item.name} turned.`);
  }

  function cancelHeld() {
    if (!held) {
      return;
    }
    const info = held;
    detachPointerListeners();
    cleanupHold(info, false);
    if (info.original) {
      game.place(info.itemId, info.original.turns, info.original.x, info.original.y, "restore");
    }
    announce("Drag cancelled.");
    game.emit("hoard:drop", { itemId: info.itemId });
  }

  function onWheel(event) {
    if (!held) {
      return;
    }
    event.preventDefault();
    rotateHeld(1);
  }

  function onContextMenu(event) {
    if (!held) {
      return;
    }
    event.preventDefault();
    rotateHeld(1);
  }

  function onDragStart(event) {
    if (event.target.closest("[data-piece],[data-placed]")) {
      event.preventDefault();
    }
  }

  function onResize() {
    view.layout();
    if (held) {
      placeGhost(pointerX, pointerY);
      previewHeld(pointerX, pointerY);
    }
  }

  listen(root, "pointerdown", onPointerDown);
  listen(root, "keydown", onKeyDown);
  listen(root, "click", onPieceActivate);
  listen(root, "wheel", onWheel, { passive: false });
  listen(root, "contextmenu", onContextMenu);
  listen(root, "dragstart", onDragStart);
  listen(window, "resize", onResize);

  return {
    get selection() {
      return selection;
    },
    selectFirst() {
      const first = root.querySelector("[data-piece]");
      if (first) {
        selectPiece(first, 0);
      }
    },
    rotate(direction = 1) {
      if (held) {
        rotateHeld(direction);
      } else if (selection) {
        rotateSelection(direction);
      } else {
        const first = root.querySelector("[data-piece]");
        if (first) {
          selectPiece(first, direction);
        } else {
          announce("Select a treasure first.");
        }
      }
    },
    cancel() {
      if (held) {
        cancelHeld();
      }
      if (selection) {
        cancelSelection();
      }
    },
    reset() {
      if (held) {
        cleanupHold(held, false);
      }
      selection = null;
      view.clearPreview();
    },
    destroy() {
      if (held) {
        cleanupHold(held, false);
      }
      for (const { target, type, handler, options } of listeners) {
        target.removeEventListener(type, handler, options);
      }
      listeners.length = 0;
    }
  };
}
