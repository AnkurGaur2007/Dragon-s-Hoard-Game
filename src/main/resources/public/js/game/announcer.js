import { el } from "../util.js";

/** Polite live region for every game action. */
export function createAnnouncer(parent) {
  const region = el("p", {
    class: "sr-only",
    attrs: {
      role: "status",
      "aria-live": "polite",
      "aria-atomic": "true",
      "data-testid": "live"
    }
  });
  parent.append(region);

  let last = "";

  return {
    region,
    say(text) {
      const message = String(text || "").trim();
      if (!message) {
        return;
      }
      if (message === last) {
        region.textContent = "";
      }
      region.textContent = message;
      last = message;
    }
  };
}
