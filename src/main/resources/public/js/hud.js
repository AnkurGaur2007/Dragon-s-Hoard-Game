import { int } from "./util.js";

/**
 * Camera HUD. Everything here is decoration plus a mirror of real values that
 * also appear as normal text in the scenes. The root is aria-hidden.
 */
export function createHud(engine) {
  const hook = (name) => document.querySelector(`[data-hud="${name}"]`);
  const hooks = {
    timecode: hook("timecode"),
    scene: hook("scene"),
    frame: hook("frame"),
    level: hook("level"),
    ceiling: hook("ceiling"),
    subject: hook("subject"),
    badge: hook("badge")
  };
  const focus = document.querySelector("[data-hud-focus]");
  const lock = document.querySelector("[data-hud-lock]");
  const horizon = document.querySelector("[data-hud-horizon]");
  const progress = document.querySelector("[data-hud-progress]");
  const bars = Array.from(document.querySelectorAll("[data-hud-bar]"));
  const ruler = document.querySelector("[data-hud-ruler]");
  const gsap = window.gsap;
  const calm = engine.calm;

  let frameRequest = 0;
  let tick = 60;
  let lastScroll = 0;
  let velocity = 0;

  if (hooks.badge) {
    hooks.badge.textContent = "DP-VERIFIED OPTIMA";
  }

  function clock() {
    const now = new Date();
    const pad = (value) => String(value).padStart(2, "0");
    const frames = Math.floor((now.getMilliseconds() / 1000) * 24);
    tick += 1;
    if (hooks.timecode) {
      hooks.timecode.textContent =
        `${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}:${pad(frames)}`;
    }
    if (hooks.frame && tick % 24 === 0) {
      const current = Number(hooks.frame.dataset.current || 0);
      const total = Number(hooks.frame.dataset.total || 240);
      hooks.frame.textContent = `FRAME ${String(current).padStart(4, "0")}/${String(total).padStart(4, "0")}`;
    }
  }

  if (!calm) {
    const loop = () => {
      clock();
      frameRequest = requestAnimationFrame(loop);
    };
    frameRequest = requestAnimationFrame(loop);
  } else {
    clock();
  }

  engine.onProgress((value) => {
    if (hooks.frame) {
      hooks.frame.dataset.current = String(Math.round(value * 240));
      hooks.frame.dataset.total = "240";
    }
    if (progress) {
      progress.style.transform = `scaleY(${Math.max(0.02, value)})`;
    }
    velocity = Math.min(1, velocity * 0.7 + Math.abs(window.scrollY - lastScroll) / 120);
    lastScroll = window.scrollY;
    const histogram = bars.length ? bars : [];
    histogram.forEach((bar, index) => {
      const wave = Math.abs(Math.sin(index * 1.7 + value * 18));
      const height = 6 + Math.round((wave * 0.6 + velocity * 0.8) * 22);
      bar.style.setProperty("--bar", height + "px");
    });
    if (ruler) {
      ruler.textContent = String(Math.round(value * 100)).padStart(3, "0");
    }
  });

  if (!calm && gsap && window.matchMedia("(pointer: fine)").matches) {
    const toX = gsap.quickTo(focus, "x", { duration: 0.18, ease: "power3.out" });
    const toY = gsap.quickTo(focus, "y", { duration: 0.18, ease: "power3.out" });
    const horizonTo = gsap.quickTo(horizon, "rotation", { duration: 0.8, ease: "power3.out" });
    window.addEventListener("pointermove", (event) => {
      // The box is centred with margins, so the transform is the offset from
      // the viewport centre. It tracks the pointer with a short trail.
      toX(event.clientX - window.innerWidth / 2);
      toY(event.clientY - window.innerHeight / 2);
      horizonTo((event.clientX / window.innerWidth - 0.5) * 3);
    }, { passive: true });
    document.addEventListener("pointerover", (event) => {
      const target = event.target.closest("a, button, [data-piece], [data-placed], [data-focusable]");
      focus.classList.toggle("is-locked", Boolean(target));
      if (lock) {
        lock.textContent = target ? "LOCK" : "";
      }
    });
  }

  return {
    setScene(index, label) {
      if (hooks.scene) {
        hooks.scene.textContent =
          `SCENE ${String(index).padStart(2, "0")}/07  ${label}`;
      }
    },
    setLevel(level, ceiling) {
      if (!level) {
        if (hooks.level) {
          hooks.level.textContent = "LEVEL —  PACK —";
        }
        if (hooks.ceiling) {
          hooks.ceiling.textContent = "CEILING —";
        }
        return;
      }
      if (hooks.level) {
        hooks.level.textContent = `LEVEL ${level.id.toUpperCase()}  PACK ${level.w}x${level.h}`;
      }
      if (hooks.ceiling) {
        hooks.ceiling.textContent = `CEILING ${int(ceiling)}`;
      }
    },
    setTotals(totals, ceiling, level) {
      if (!hooks.subject || !level) {
        return;
      }
      hooks.subject.textContent =
        `GOLD ${int(totals.gold)}  USED ${totals.cellsUsed}/${level.w * level.h}`;
    },
    setResult(result) {
      if (hooks.subject && result) {
        hooks.subject.textContent =
          `OPT ${int(result.optimum.value)}  RATIO ${(result.ratio * 100).toFixed(1)}%`;
      }
    },
    setSubject(text) {
      if (hooks.subject) {
        hooks.subject.textContent = text;
      }
    },
    destroy() {
      cancelAnimationFrame(frameRequest);
    }
  };
}
