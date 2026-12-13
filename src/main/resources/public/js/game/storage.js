import { STORAGE_KEY } from "../config.js";

function emptyState() {
  return { best: {}, seenHelp: false, lastLevel: null };
}

/** Progress in localStorage, with an in-memory fallback for private mode. */
export function createStorage(key = STORAGE_KEY) {
  let memory = null;
  let persistent = true;

  function load() {
    if (memory) {
      return memory;
    }
    try {
      const raw = window.localStorage.getItem(key);
      const parsed = raw ? JSON.parse(raw) : null;
      memory = parsed && typeof parsed === "object" ? { ...emptyState(), ...parsed } : emptyState();
      if (!memory.best || typeof memory.best !== "object") {
        memory.best = {};
      }
    } catch (error) {
      persistent = false;
      memory = emptyState();
    }
    return memory;
  }

  function save(state) {
    memory = state;
    if (!persistent) {
      return;
    }
    try {
      window.localStorage.setItem(key, JSON.stringify(state));
    } catch (error) {
      persistent = false;
    }
  }

  return {
    best(levelId) {
      const entry = load().best[levelId];
      return entry && typeof entry === "object" ? entry : null;
    },
    record(levelId, result) {
      const state = load();
      const previous = state.best[levelId];
      const next = {
        score: Number(result.score) || 0,
        ratio: Number(result.ratio) || 0,
        stars: Number(result.stars) || 0,
        perfect: Boolean(result.perfect)
      };
      if (previous && (previous.score > next.score || (previous.score === next.score && previous.stars >= next.stars))) {
        return previous;
      }
      state.best[levelId] = next;
      save(state);
      return next;
    },
    seenHelp() {
      return Boolean(load().seenHelp);
    },
    markHelpSeen() {
      const state = load();
      state.seenHelp = true;
      save(state);
    },
    lastLevel() {
      return load().lastLevel || null;
    },
    setLastLevel(levelId) {
      const state = load();
      state.lastLevel = levelId;
      save(state);
    },
    isPersistent() {
      load();
      return persistent;
    }
  };
}
