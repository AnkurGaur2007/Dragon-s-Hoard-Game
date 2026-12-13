import { createApi } from "./api.js";
import { createStorage } from "./game/storage.js";
import { mountGame } from "./game/index.js";
import { createEngine } from "./engine.js";
import { createHud } from "./hud.js";
import { createEmbers } from "./embers.js";
import { initScenes } from "./scenes.js";
import { createReveal } from "./reveal.js";
import { debounce } from "./util.js";

const api = createApi();
const storage = createStorage();

const preloader = document.querySelector("[data-preloader]");
const preloadCount = document.querySelector("[data-preload-count]");
const preloadError = document.querySelector("[data-preload-error]");
const preloadRetry = document.querySelector("[data-action='preload-retry']");
const calmButton = document.querySelector("[data-action='calm']");
const helpDialog = document.querySelector("#help-dialog");
const keysDialog = document.querySelector("#keys-dialog");
const listStatus = document.querySelector("[data-testid='list-status']");
const tierSelect = document.querySelector("[data-action='random-tier']");
const mount = document.querySelector("[data-game-mount]");

const calmQuery = new URLSearchParams(window.location.search).get("calm") === "1";
let calmStored = false;
try {
  calmStored = window.localStorage.getItem("dh.calm") === "1";
} catch (error) {
  calmStored = false;
}

let engine = null;
let hud = null;
let embers = null;
let game = null;
let vault = null;
let reveal = null;
let currentLevel = null;
let progress = 0;

function setStatus(text) {
  if (listStatus) {
    listStatus.textContent = text;
  }
}

function setProgress(value) {
  progress = Math.max(progress, Math.min(100, value));
  if (preloadCount) {
    preloadCount.textContent = String(Math.round(progress)).padStart(2, "0");
  }
}

function createGrain(canvas) {
  if (!canvas || engine.calm) {
    return { start() {}, stop() {} };
  }
  const context = canvas.getContext("2d");
  if (!context) {
    return { start() {}, stop() {} };
  }
  const size = 256;
  canvas.width = size;
  canvas.height = size;
  const image = context.createImageData(size, size);
  let timer = 0;

  function paint() {
    for (let i = 0; i < image.data.length; i += 4) {
      const value = Math.random() * 255;
      image.data[i] = value;
      image.data[i + 1] = value;
      image.data[i + 2] = value;
      image.data[i + 3] = 255;
    }
    context.putImageData(image, 0, 0);
  }

  function start() {
    if (timer || document.hidden) {
      return;
    }
    paint();
    timer = window.setInterval(paint, 1000 / 12);
  }

  function stop() {
    window.clearInterval(timer);
    timer = 0;
  }

  document.addEventListener("visibilitychange", () => {
    if (document.hidden) {
      stop();
    } else {
      start();
    }
  });
  start();
  return { start, stop };
}

function fail(message) {
  if (preloadError) {
    preloadError.textContent = message;
    preloadError.hidden = false;
  }
  if (preloadRetry) {
    preloadRetry.hidden = false;
  }
  if (preloader) {
    preloader.classList.remove("is-done");
  }
}

async function loadData() {
  const preloaderStart = performance.now();
  setProgress(4);
  const meta = await api.meta();
  setProgress(28);
  const levels = await api.levels();
  setProgress(52);
  const demo = await api.demo();
  setProgress(76);
  const catalog = await api.catalog();
  setProgress(92);
  await document.fonts.ready;
  const waited = performance.now() - preloaderStart;
  if (waited < 600) {
    await new Promise((resolve) => window.setTimeout(resolve, 600 - waited));
  }
  setProgress(100);
  return { meta, levels, demo, catalog };
}

function hiddenFinish() {
  if (!preloader) {
    return;
  }
  preloader.classList.add("is-done");
  window.setTimeout(() => {
    preloader.hidden = true;
  }, 500);
}

async function boot() {
  if (preloadRetry) {
    preloadRetry.hidden = true;
  }
  if (preloadError) {
    preloadError.hidden = true;
  }
  setProgress(2);
  let data;
  try {
    data = await loadData();
  } catch (error) {
    fail(`${error.message} The game needs the local server. Start it with scripts/run.sh, then retry.`);
    return;
  }

  engine = createEngine({ calm: calmQuery || calmStored });
  hud = createHud(engine);
  embers = createEmbers(document.querySelector("[data-embers]"), { reduce: engine.calm });
  createGrain(document.querySelector("[data-grain]"));

  if (calmButton) {
    calmButton.setAttribute("aria-pressed", engine.calm ? "true" : "false");
    calmButton.textContent = engine.calm ? "Calm on" : "Calm mode";
  }

  reveal = createReveal({ engine, embers });

  game = mountGame(mount, { api, storage });
  if (!game) {
    fail("The stage could not be mounted.");
    return;
  }

  vault = initScenes(engine, data, {
    hud,
    storage,
    onOpenLevel: openLevel
  }).vault;

  bindEvents();
  hiddenFinish();
  setStatus(`${data.levels.length} campaign vaults. Best stars come from this browser.`);

  if (!storage.seenHelp()) {
    openHelp(true);
  }

  if (calmQuery) {
    setStatus("Calm mode: no smooth scroll, no pinned scenes, everything visible.");
  }

  // The HUD needs the first level once the player picks one; stand by until then.
  hud.setLevel(null, 0);
  hud.setSubject("STANDBY");

  engine.refresh();
  window.addEventListener("resize", debounce(() => engine.refresh(), 200));
}

async function openLevel(id) {
  if (!game) {
    return;
  }
  setStatus(`Opening ${id}…`);
  let level = null;
  try {
    level = await game.loadLevel(id);
  } catch (error) {
    setStatus(`That vault could not be opened: ${error.message}`);
    return;
  }
  if (!level) {
    setStatus("That vault could not be opened. Pick another one.");
    return;
  }
  currentLevel = level;
  hud.setLevel(level, level.areaBound);
  hud.setTotals({ gold: 0, cellsUsed: 0 }, level.areaBound, level);
  if (vault) {
    vault.setActive(level.id);
  }
  setStatus(`${level.name}: tier ${level.tier}, ${level.w} by ${level.h}, ${level.items.length} treasures.`);
  // Immediate jump: a running smooth scroll moves the board under the player's fingers.
  engine.scrollTo("#stage", { immediate: true });
}

function bindEvents() {
  const stageMount = document.querySelector("[data-game-mount]");
  stageMount.addEventListener("hoard:level", (event) => {
    const level = event.detail.level;
    currentLevel = level;
    hud.setLevel(level, level.areaBound);
    if (vault) {
      vault.setActive(level.id);
    }
  });
  stageMount.addEventListener("hoard:change", (event) => {
    const totals = event.detail;
    if (currentLevel) {
      hud.setTotals(totals, currentLevel.areaBound, currentLevel);
      hud.setSubject(`GOLD ${totals.gold}  USED ${totals.cellsUsed}/${currentLevel.w * currentLevel.h}`);
    }
  });
  stageMount.addEventListener("hoard:submit-start", () => {
    hud.setSubject("CLOSING THE PACK…");
  });
  stageMount.addEventListener("hoard:result", (event) => {
    const result = event.detail.result;
    hud.setResult(result);
    if (currentLevel && vault) {
      vault.refresh(currentLevel.id);
    }
    setStatus(`${result.title}: ${Math.round(result.ratio * 100)}% of the optimum, ${result.stars} of 3 stars.`);
    // The result panel keeps its own Reveal control; the choreography only
    // decorates what the player already sees, so a press never hides anything.
    window.setTimeout(() => reveal.play(result), engine.calm ? 0 : 220);
  });
  stageMount.addEventListener("hoard:error", (event) => {
    hud.setSubject("FAULT");
    setStatus(`Problem: ${event.detail.message}`);
  });

  document.addEventListener("click", (event) => {
    const button = event.target.closest("[data-action]");
    if (!button) {
      return;
    }
    const action = button.getAttribute("data-action");
    switch (action) {
      case "calm": {
        const next = !(calmStored || calmQuery);
        if (next) {
          try {
            window.localStorage.setItem("dh.calm", "1");
          } catch (error) {
            // storage may be blocked; the query flag still works
          }
        } else {
          try {
            window.localStorage.removeItem("dh.calm");
          } catch (error) {
            // ignore
          }
        }
        window.location.href = window.location.pathname + (next ? "?calm=1" : "");
        break;
      }
      case "help":
        openHelp(false);
        break;
      case "keys":
        if (keysDialog && !keysDialog.open) {
          keysDialog.showModal();
        }
        break;
      case "daily":
        loadDaily();
        break;
      case "random":
        loadRandom();
        break;
      case "again":
        engine.scrollTo("#vault");
        break;
      case "preload-retry":
        window.location.reload();
        break;
      default:
        break;
    }
  });

  if (helpDialog) {
    helpDialog.addEventListener("close", () => storage.markHelpSeen());
  }
}

function openHelp(once) {
  if (!helpDialog) {
    return;
  }
  if (once && storage.seenHelp()) {
    return;
  }
  if (!helpDialog.open) {
    helpDialog.showModal();
  }
}

async function loadDaily() {
  setStatus("Loading the daily hoard…");
  try {
    const entry = await api.daily();
    await openLevel(entry.id);
  } catch (error) {
    setStatus(`The daily hoard is not available: ${error.message}`);
  }
}

async function loadRandom() {
  const tier = Number(tierSelect ? tierSelect.value : 1) || 1;
  setStatus(`Forging a random tier ${tier} vault…`);
  try {
    const entry = await api.random(tier);
    await openLevel(entry.id);
  } catch (error) {
    setStatus(`Could not forge a random vault: ${error.message}`);
  }
}

boot();
