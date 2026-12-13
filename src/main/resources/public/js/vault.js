import { el, starText } from "./util.js";

/** 12 open doors. The locked-door motif is decorative; every level is playable. */
export function initVault({ levels, storage, onOpen }) {
  const list = document.querySelector("[data-testid='level-list']");
  if (!list) {
    return { refresh() {} };
  }

  function card(level) {
    const best = storage.best(level.id);
    const stars = el("span", {
      class: "level-best",
      text: best ? starText(best.stars) : "—",
      attrs: {
        "data-best-stars": "",
        "data-empty": best ? "false" : "true",
        title: best ? `Best ${best.score} gold, ${Math.round(best.ratio * 100)}%` : "No result yet"
      }
    });
    const button = el("button", {
      class: "level-card",
      attrs: {
        type: "button",
        "data-level-id": level.id,
        "data-tier": level.tier,
        "aria-label": `${level.name}, tier ${level.tier}, ${level.w} by ${level.h}, ${best ? best.stars + " of 3 stars" : "no result yet"}`
      },
      children: [
        el("span", { class: "level-card-name", text: level.name }),
        el("span", {
          class: "level-card-meta",
          text: `Tier ${level.tier} · ${level.w}×${level.h} · ${level.itemCount} treasures`
        }),
        stars
      ]
    });
    button.addEventListener("click", () => onOpen(level.id));
    return el("li", { children: [button] });
  }

  function render() {
    list.replaceChildren();
    for (const level of levels) {
      list.append(card(level));
    }
  }

  function refresh(levelId) {
    const button = list.querySelector(`[data-level-id="${levelId}"]`);
    if (!button) {
      return;
    }
    const best = storage.best(levelId);
    const stars = button.querySelector("[data-best-stars]");
    if (!stars) {
      return;
    }
    stars.textContent = best ? starText(best.stars) : "—";
    stars.setAttribute("data-empty", best ? "false" : "true");
    stars.title = best ? `Best ${best.score} gold, ${Math.round(best.ratio * 100)}%` : "No result yet";
  }

  function setActive(levelId) {
    for (const button of list.querySelectorAll("[data-level-id]")) {
      if (button.getAttribute("data-level-id") === levelId) {
        button.setAttribute("aria-current", "true");
      } else {
        button.removeAttribute("aria-current");
      }
    }
  }

  render();
  return { refresh, setActive };
}
