import {
  check,
  clear as clearModel,
  createState,
  itemById,
  place as placeInModel,
  placementsOf,
  remove as removeFromModel,
  totals,
  undo as undoModel
} from "./model.js";
import { createView } from "./view.js";
import { attachInput } from "./input.js";
import { createAnnouncer } from "./announcer.js";

/**
 * mountGame(root, {api, storage}) -> {loadLevel(id), destroy()}
 * The module owns the stage; the shell only needs to call loadLevel.
 */
export function mountGame(root, { api, storage }) {
  const view = createView(root);
  const announcer = createAnnouncer(root);

  let state = null;
  let busy = false;
  let result = null;
  let selection = null;
  let ghostOn = false;
  let solution = null;
  let campaignPromise = null;

  const game = {
    getState() {
      return state;
    },
    getLevel() {
      return state ? state.level : null;
    },
    item(itemId) {
      return state ? itemById(state, itemId) : null;
    },
    cellAt(clientX, clientY) {
      return view.cellAt(clientX, clientY);
    },
    cellSize() {
      return view.cellSize();
    },
    isLocked() {
      return result !== null;
    },
    canPlace(itemId, turns, x, y) {
      return state ? check(state, itemId, turns, x, y) : { ok: false, reason: "no level", cells: [] };
    },
    place(itemId, turns, x, y) {
      if (!state) {
        return { ok: false, reason: "no level" };
      }
      const outcome = placeInModel(state, itemId, turns, x, y);
      if (!outcome.ok) {
        return outcome;
      }
      refresh();
      const item = itemById(state, itemId);
      const counts = totals(state);
      announcer.say(
        `Placed ${item.name}. Pack value ${counts.gold}, ${counts.cellsUsed} of ${counts.cellsTotal} cells used.`
      );
      emitChange();
      return outcome;
    },
    removeToTray(itemId) {
      if (!state) {
        return null;
      }
      const record = removeFromModel(state, itemId);
      if (!record) {
        return null;
      }
      refresh();
      const item = itemById(state, itemId);
      announcer.say(`${item.name} returned to the tray.`);
      emitChange();
      return record;
    },
    setSelection(next) {
      selection = next;
      if (state) {
        view.render(state, selection);
      }
    },
    announce(text) {
      announcer.say(text);
    },
    emit(name, detail) {
      root.dispatchEvent(new CustomEvent(name, { detail, bubbles: true }));
    },
    undo() {
      if (!state) {
        return;
      }
      if (!undoModel(state)) {
        announcer.say("Nothing to undo.");
        return;
      }
      refresh();
      const counts = totals(state);
      announcer.say(`Undone. Pack value ${counts.gold}, ${counts.cellsUsed} of ${counts.cellsTotal} cells used.`);
      emitChange();
    },
    clearAll() {
      if (!state) {
        return;
      }
      if (!clearModel(state)) {
        announcer.say("The pack is already empty.");
        return;
      }
      refresh();
      announcer.say("Pack cleared.");
      emitChange();
    },
    async toggleReveal() {
      if (!state) {
        return;
      }
      if (ghostOn) {
        ghostOn = false;
        view.setGhostMode("yours");
        view.setRevealLabel("Reveal");
        announcer.say("Showing your layout.");
        return;
      }
      const levelId = state.level.id;
      let placements = null;
      if (result) {
        placements = result.optimum.placements;
      } else if (solution && solution.levelId === levelId) {
        placements = solution.placements;
      } else {
        try {
          const data = await api.solution(levelId);
          solution = { levelId, placements: data.placements };
          placements = data.placements;
        } catch (error) {
          view.setAlert(`Could not load the optimal layout: ${error.message}`);
          announcer.say("The optimal layout is not available.");
          return;
        }
        if (!state || state.level.id !== levelId) {
          return;
        }
      }
      view.setGhost(placements);
      ghostOn = true;
      view.setGhostMode("optimal");
      view.setRevealLabel("Hide optimal");
      announcer.say("Showing the optimal layout.");
    }
  };

  const input = attachInput({ root, view, game });

  function emitChange() {
    if (!state) {
      return;
    }
    game.emit("hoard:change", totals(state));
  }

  function refresh() {
    if (!state) {
      return;
    }
    view.render(state, selection);
    if (result) {
      view.setGhost(result.optimum.placements);
    } else if (ghostOn && solution && solution.levelId === state.level.id) {
      view.setGhost(solution.placements);
    }
    view.setControls({
      canUndo: state.history.length > 0,
      canClear: state.placed.size > 0,
      canSubmit: state.placed.size > 0,
      busy
    });
  }

  async function loadLevel(id) {
    busy = false;
    result = null;
    view.setLocked(false);
    selection = null;
    ghostOn = false;
    input.reset();
    view.showLoading();
    view.setAlert(null);
    try {
      const level = await api.level(id);
      state = createState(level);
      view.renderLevel(level);
      view.hideResult();
      view.setRevealLabel("Reveal");
      refresh();
      emitChange();
      game.emit("hoard:level", { level });
      if (storage) {
        storage.setLastLevel(level.id);
      }
      announcer.say(`${level.name}. ${level.w} by ${level.h} backpack, ${level.items.length} treasures.`);
      return level;
    } catch (error) {
      state = null;
      view.showError(error.message || "The level could not be loaded.");
      game.emit("hoard:error", { message: error.message || "The level could not be loaded." });
      announcer.say("The level could not be loaded.");
      return null;
    }
  }

  async function submit() {
    if (!state || busy || result || state.placed.size === 0) {
      return;
    }
    busy = true;
    view.setControls({ busy: true });
    game.emit("hoard:submit-start", {});
    announcer.say("Closing the pack. The exact solver is counting.");
    try {
      const data = await api.submit(state.level.id, placementsOf(state));
      result = data;
      busy = false;
      view.showResult(data);
      view.setGhost(data.optimum.placements);
      ghostOn = false;
      view.setGhostMode("yours");
      view.setAlert(null);
      if (storage) {
        storage.record(state.level.id, data);
      }
      game.emit("hoard:result", { result: data });
      announcer.say(
        `${data.title}. ${Math.round(data.ratio * 100)} percent of the optimum, ${data.stars} of 3 stars. Score ${data.score} of ${data.optimum.value}.`
      );
      view.setControls({
        canUndo: state.history.length > 0,
        canClear: state.placed.size > 0,
        canSubmit: true,
        busy: false
      });
      view.setLocked(true);
      view.setRevealLabel("Reveal");
    } catch (error) {
      busy = false;
      view.setControls({
        canUndo: state.history.length > 0,
        canClear: state.placed.size > 0,
        canSubmit: true,
        busy: false
      });
      view.setAlert(`Could not close the pack: ${error.message} Your treasures are still on the board.`);
      game.emit("hoard:error", { message: error.message || "Submit failed" });
      announcer.say(`Could not close the pack: ${error.message}`);
    }
  }

  function retry() {
    if (!state) {
      return;
    }
    input.reset();
    selection = null;
    result = null;
    ghostOn = false;
    view.setLocked(false);
    state = createState(state.level);
    view.hideResult();
    view.setGhost(null);
    view.setRevealLabel("Reveal");
    view.setAlert(null);
    refresh();
    emitChange();
    announcer.say("Pack cleared. Build a new hoard.");
  }

  async function nextLevel() {
    if (!state) {
      return;
    }
    if (!campaignPromise) {
      campaignPromise = api.levels().catch((error) => {
        campaignPromise = null;
        throw error;
      });
    }
    let entries;
    try {
      entries = await campaignPromise;
    } catch (error) {
      game.emit("hoard:error", { message: error.message });
      announcer.say("The next level is not available.");
      return;
    }
    if (!entries.length) {
      return;
    }
    const current = state.level.id;
    let nextId = entries[0].id;
    const match = /^c(\d{2})$/.exec(current);
    if (match) {
      const index = entries.findIndex((entry) => entry.id === current);
      nextId = entries[(index + 1) % entries.length].id;
    }
    await loadLevel(nextId);
  }

  function onAction(action, value) {
    switch (action) {
      case "rotate":
        input.rotate(1);
        break;
      case "undo":
        game.undo();
        break;
      case "clear":
        game.clearAll();
        break;
      case "submit":
        submit();
        break;
      case "retry":
        retry();
        break;
      case "next":
        nextLevel();
        break;
      case "reveal":
        game.toggleReveal();
        break;
      case "ghost-mode":
        ghostOn = value === "optimal";
        view.setGhostMode(value);
        view.setRevealLabel(ghostOn ? "Hide optimal" : "Reveal");
        if (result) {
          view.setGhost(result.optimum.placements);
        }
        break;
      case "reload-level":
        if (state) {
          loadLevel(state.level.id);
        }
        break;
      default:
        break;
    }
  }

  const unbindActions = view.setActionHandler(onAction);
  view.showEmpty();

  return {
    loadLevel,
    destroy() {
      unbindActions();
      input.destroy();
      root.replaceChildren();
    }
  };
}
