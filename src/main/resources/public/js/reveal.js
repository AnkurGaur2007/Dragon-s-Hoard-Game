import { el, countTo } from "./util.js";

/**
 * Result choreography. Runs on top of the real result panel; it never changes
 * the numbers, and controls stay usable while it plays.
 */
export function createReveal({ engine, embers }) {
  const gsap = engine.gsap;
  const calm = engine.calm;
  let banner = null;

  function flash() {
    if (calm || !gsap) {
      return;
    }
    const node = el("div", { class: "reveal-flash", attrs: { "aria-hidden": "true" } });
    document.body.append(node);
    gsap.fromTo(node, { opacity: 0 }, {
      opacity: 0.5,
      duration: 0.12,
      ease: "power2.out",
      onComplete: () => {
        gsap.to(node, {
          opacity: 0,
          duration: 0.5,
          delay: 0.05,
          onComplete: () => node.remove()
        });
      }
    });
  }

  function stampStars(panel, stars) {
    const node = panel.querySelector("[data-result='stars']");
    if (!node) {
      return;
    }
    node.replaceChildren();
    for (let i = 0; i < 3; i++) {
      const star = el("span", {
        class: "stamp-star" + (i < stars ? " is-on" : ""),
        text: i < stars ? "★" : "☆"
      });
      node.append(star);
    }
    if (calm || !gsap) {
      return;
    }
    gsap.from(node.querySelectorAll(".stamp-star.is-on"), {
      scale: 2.4,
      rotation: -18,
      opacity: 0,
      duration: 0.5,
      stagger: 0.12,
      ease: "back.out(2.2)"
    });
  }

  function showBanner(text) {
    if (banner) {
      banner.remove();
    }
    banner = el("div", {
      class: "perfect-banner",
      attrs: { role: "status" },
      children: [el("span", { class: "perfect-banner-text", text })]
    });
    document.body.append(banner);
    window.setTimeout(() => {
      if (banner) {
        banner.remove();
        banner = null;
      }
    }, 3600);
  }

  function play(result) {
    const panel = document.querySelector("[data-testid='result']");
    if (!panel) {
      return;
    }
    flash();
    stampStars(panel, result.stars);

    const title = panel.querySelector("[data-result='title']");
    const score = panel.querySelector("[data-result='score']");
    if (score) {
      score.textContent = "0";
      countTo(score, result.score, { duration: calm ? 0 : 0.9, instant: calm });
    }
    if (title && !calm && gsap) {
      gsap.from(title, { y: 18, opacity: 0, duration: 0.55, ease: "power3.out", delay: 0.1 });
    }

    const missed = panel.querySelectorAll(".missed-list li");
    if (missed.length && !calm && gsap) {
      gsap.from(missed, { opacity: 0, x: -8, duration: 0.4, stagger: 0.05, delay: 0.3 });
    }

    if (result.perfect) {
      showBanner("DRAGON'S HEIR");
      if (!calm) {
        const rect = panel.getBoundingClientRect();
        embers.burst(rect.left + rect.width / 2, rect.top + rect.height / 2, 40);
      }
    }
  }

  return { play };
}
