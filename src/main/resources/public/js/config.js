export const API_BASE = "";

export const STORAGE_KEY = "dh.progress.v1";

export const CELL_MIN = 34;
export const CELL_MAX = 84;

export const TREASURE_COLORS = {
  coin: "#e9b949",
  ruby: "#c0263f",
  ingot: "#aeb9c4",
  dagger: "#7fa6a1",
  sword: "#93b6e3",
  chest: "#a9764a",
  idol: "#d98b3a",
  torc: "#6fbf8f",
  staff: "#8f7bd8",
  scepter: "#d9c27a",
  horn: "#e0a0c0",
  crown: "#f3cf5c",
  amulet: "#e07a4f",
  goblet: "#b9c6d8"
};

export const FALLBACK_COLOR = "#d9b17a";

export function colorFor(item) {
  return TREASURE_COLORS[item.glyph] || TREASURE_COLORS[item.treasureId] || FALLBACK_COLOR;
}

export const TIER_LABELS = {
  1: "Tier 1 · Kobold Cache",
  2: "Tier 2 · Goblin Stash",
  3: "Tier 3 · Marauder's Vault",
  4: "Tier 4 · The Dragon's Hoard"
};
