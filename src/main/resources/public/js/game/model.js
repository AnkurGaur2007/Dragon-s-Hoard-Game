/**
 * Pure level state. No DOM access. All geometry comes from the payload's
 * rotations: rotations[t][i] is the cell of physical cell i after t turns.
 */

export function createState(level) {
  return {
    level,
    placed: new Map(),
    history: []
  };
}

export function itemById(state, itemId) {
  const id = Number(itemId);
  return state.level.items.find((item) => item.id === id) || null;
}

export function rotationOf(item, turns) {
  const t = ((Number(turns) % 4) + 4) % 4;
  return item.rotations[t];
}

export function cellsOf(item, turns, x, y) {
  return rotationOf(item, turns).map(([cx, cy]) => ({ x: x + cx, y: y + cy }));
}

export function bboxOf(item, turns) {
  let pw = 0;
  let ph = 0;
  for (const [cx, cy] of rotationOf(item, turns)) {
    pw = Math.max(pw, cx + 1);
    ph = Math.max(ph, cy + 1);
  }
  return { pw, ph };
}

export function handleOf(item, turns) {
  const [cx, cy] = rotationOf(item, turns)[0];
  return { x: cx, y: cy };
}

/** Placement that puts cell index 0 (the handle) on the given board cell. */
export function fromHandle(item, turns, cellX, cellY) {
  const handle = handleOf(item, turns);
  return { x: cellX - handle.x, y: cellY - handle.y };
}

/** Placement that puts the grabbed cell index on the given board cell. */
export function fromGrabbed(item, turns, index, cellX, cellY) {
  const cells = rotationOf(item, turns);
  const grabbed = cells[index] || cells[0];
  return { x: cellX - grabbed[0], y: cellY - grabbed[1] };
}

function occupiedCells(state, ignoreItemId) {
  const taken = new Set();
  for (const record of state.placed.values()) {
    if (record.itemId === Number(ignoreItemId)) {
      continue;
    }
    const item = itemById(state, record.itemId);
    if (!item) {
      continue;
    }
    for (const cell of cellsOf(item, record.turns, record.x, record.y)) {
      taken.add(cell.x + "," + cell.y);
    }
  }
  return taken;
}

export function check(state, itemId, turns, x, y) {
  const item = itemById(state, itemId);
  if (!item) {
    return { ok: false, reason: "unknown item", cells: [] };
  }
  if (!Number.isInteger(turns) || turns < 0 || turns > 3) {
    return { ok: false, reason: "bad rotation", cells: [] };
  }
  const cells = cellsOf(item, turns, x, y);
  const { w, h } = state.level;
  for (const cell of cells) {
    if (cell.x < 0 || cell.y < 0 || cell.x >= w || cell.y >= h) {
      return { ok: false, reason: "outside the board", cells };
    }
  }
  const taken = occupiedCells(state, itemId);
  for (const cell of cells) {
    if (taken.has(cell.x + "," + cell.y)) {
      return { ok: false, reason: "overlaps another treasure", cells };
    }
  }
  return { ok: true, reason: "", cells };
}

export function snapshot(state) {
  return Array.from(state.placed.values(), (record) => ({ ...record }));
}

export function restore(state, records) {
  state.placed = new Map(records.map((record) => [record.itemId, { ...record }]));
}

function commit(state) {
  state.history.push(snapshot(state));
  if (state.history.length > 60) {
    state.history.shift();
  }
}

export function place(state, itemId, turns, x, y) {
  const result = check(state, itemId, turns, x, y);
  if (!result.ok) {
    return { ok: false, reason: result.reason };
  }
  commit(state);
  state.placed.set(Number(itemId), { itemId: Number(itemId), turns, x, y });
  return { ok: true, reason: "", cells: result.cells };
}

export function remove(state, itemId) {
  const record = state.placed.get(Number(itemId));
  if (!record) {
    return null;
  }
  commit(state);
  state.placed.delete(Number(itemId));
  return record;
}

export function undo(state) {
  const previous = state.history.pop();
  if (!previous) {
    return false;
  }
  state.placed = new Map(previous.map((record) => [record.itemId, { ...record }]));
  return true;
}

export function clear(state) {
  if (state.placed.size === 0) {
    return false;
  }
  commit(state);
  state.placed.clear();
  return true;
}

export function goldOf(state) {
  let gold = 0;
  for (const record of state.placed.values()) {
    const item = itemById(state, record.itemId);
    if (item) {
      gold += item.value;
    }
  }
  return gold;
}

export function cellsUsedOf(state) {
  let used = 0;
  for (const record of state.placed.values()) {
    const item = itemById(state, record.itemId);
    if (item) {
      used += item.cellCount;
    }
  }
  return used;
}

export function totals(state) {
  const cellsTotal = state.level.w * state.level.h;
  const cellsUsed = cellsUsedOf(state);
  return {
    gold: goldOf(state),
    cellsUsed,
    cellsTotal,
    placed: state.placed.size,
    remaining: state.level.items.length - state.placed.size
  };
}

export function placementsOf(state) {
  return Array.from(state.placed.values())
    .sort((a, b) => a.itemId - b.itemId)
    .map((record) => ({
      itemId: record.itemId,
      turns: record.turns,
      x: record.x,
      y: record.y
    }));
}

export function placedRecords(state) {
  return Array.from(state.placed.values());
}
