import { debounce } from "./util.js";

/**
 * The only place that creates Lenis and ScrollTrigger.
 * Motion queries always include (prefers-reduced-motion: no-preference), so the
 * reduced and calm runs get no scrub, no smooth scroll and no pinned scenes.
 */
export function createEngine({ calm = false } = {}) {
  const gsap = window.gsap;
  const ScrollTrigger = window.ScrollTrigger;
  const reduceQuery = window.matchMedia("(prefers-reduced-motion: reduce)");
  const calmMode = calm || reduceQuery.matches;

  if (gsap && ScrollTrigger) {
    gsap.registerPlugin(ScrollTrigger);
  }

  let lenis = null;
  if (!calmMode && gsap && ScrollTrigger && typeof window.Lenis === "function") {
    lenis = new window.Lenis({ lerp: 0.085, smoothWheel: true });
    lenis.on("scroll", ScrollTrigger.update);
    gsap.ticker.add((time) => lenis.raf(time * 1000));
    gsap.ticker.lagSmoothing(0);
  }

  const mm = gsap ? gsap.matchMedia() : null;
  const progressCallbacks = [];

  function emitProgress() {
    const max = document.documentElement.scrollHeight - window.innerHeight;
    const progress = max > 0 ? Math.min(1, Math.max(0, window.scrollY / max)) : 0;
    for (const callback of progressCallbacks) {
      callback(progress);
    }
  }

  if (ScrollTrigger) {
    ScrollTrigger.addEventListener("refresh", emitProgress);
  }
  window.addEventListener("scroll", emitProgress, { passive: true });

  const refresh = debounce(() => {
    if (ScrollTrigger) {
      ScrollTrigger.refresh();
    }
    emitProgress();
  }, 180);

  document.addEventListener("click", (event) => {
    const link = event.target.closest('a[href^="#"]');
    if (!link) {
      return;
    }
    const target = document.querySelector(link.getAttribute("href"));
    if (!target) {
      return;
    }
    event.preventDefault();
    scrollTo(target);
  });

  function scrollTo(target, options = {}) {
    const node = typeof target === "string" ? document.querySelector(target) : target;
    if (!node) {
      return;
    }
    if (lenis) {
      lenis.scrollTo(node, { offset: 0, immediate: !!options.immediate });
    } else {
      node.scrollIntoView({ block: "start" });
    }
  }

  function stop() {
    if (lenis) {
      lenis.stop();
    }
  }

  function start() {
    if (lenis) {
      lenis.start();
    }
  }

  /**
   * Registers animations. q()/desktop() only run when motion is allowed,
   * so reduced motion keeps the plain, visible document.
   */
  const api = {
    gsap,
    ScrollTrigger,
    lenis,
    calm: calmMode,
    matches(query, callback) {
      if (!mm) {
        return () => {};
      }
      return mm.add(query, callback);
    },
    motion(callback) {
      return api.matches("(prefers-reduced-motion: no-preference)", callback);
    },
    desktop(callback) {
      return api.matches("(min-width: 900px) and (prefers-reduced-motion: no-preference)", callback);
    },
    refresh,
    onProgress(callback) {
      progressCallbacks.push(callback);
      callback(0);
      return () => {
        const index = progressCallbacks.indexOf(callback);
        if (index >= 0) {
          progressCallbacks.splice(index, 1);
        }
      };
    },
    scrollTo,
    stop,
    start,
    destroy() {
      if (mm) {
        mm.revert();
      }
      if (lenis) {
        lenis.destroy();
      }
      if (ScrollTrigger) {
        ScrollTrigger.getAll().forEach((trigger) => trigger.kill());
      }
      window.removeEventListener("scroll", emitProgress);
    }
  };

  return api;
}

export const SCENES = [
  { id: "hero", label: "SIGNAL" },
  { id: "premise", label: "PREMISE" },
  { id: "gallery", label: "TREASURES" },
  { id: "oracle", label: "ORACLE" },
  { id: "vault", label: "VAULT" },
  { id: "stage", label: "STAGE" },
  { id: "fin", label: "END" }
];
