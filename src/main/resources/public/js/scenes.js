import { el, fitText, splitChars, splitWords, countTo, debounce } from "./util.js";
import { buildGallery } from "./gallery.js";
import { initOracle } from "./oracle.js";
import { initVault } from "./vault.js";
import { SCENES } from "./engine.js";

function sceneObserver(engine, hud) {
  const sections = SCENES.map((scene) => document.getElementById(scene.id)).filter(Boolean);
  if (!("IntersectionObserver" in window)) {
    return;
  }
  const observer = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (!entry.isIntersecting) {
          continue;
        }
        const index = sections.indexOf(entry.target);
        const scene = SCENES[index];
        if (scene) {
          hud.setScene(index + 1, scene.label);
        }
      }
    },
    { rootMargin: "-45% 0px -45% 0px", threshold: 0 }
  );
  sections.forEach((section) => observer.observe(section));
}

function themeObserver() {
  const premise = document.getElementById("premise");
  if (!premise) {
    return;
  }
  // Bone only while the premise holds the middle of the viewport; dark everywhere else.
  let queued = false;
  const update = () => {
    queued = false;
    const rect = premise.getBoundingClientRect();
    const line = window.innerHeight * 0.45;
    document.body.dataset.theme = rect.top < line && rect.bottom > line ? "bone" : "dark";
  };
  const onChange = () => {
    if (!queued) {
      queued = true;
      window.requestAnimationFrame(update);
    }
  };
  window.addEventListener("scroll", onChange, { passive: true });
  window.addEventListener("resize", onChange);
  update();
}

export function initScenes(engine, data, { hud, storage, onOpenLevel }) {
  const gsap = engine.gsap;
  const heroTitle = document.querySelector("#hero-title");
  const heroInner = document.querySelector("[data-hero-inner]");
  const premiseTitle = document.querySelector("[data-split-words]");
  const heroSubline = document.querySelector("[data-hero-subline]");
  const galleryTrack = document.querySelector("[data-gallery-track]");

  sceneObserver(engine, hud);
  themeObserver();

  if (data.meta) {
    const tiers = data.meta.tiers ? data.meta.tiers.length : 4;
    heroSubline.textContent =
      `${data.meta.campaignCount} VAULTS / ${tiers} TIERS / EVERY HAUL SCORED AGAINST THE EXACT OPTIMUM`;
  }

  const letters = heroTitle ? splitChars(heroTitle) : [];
  const fitHero = () => {
    if (heroTitle) {
      fitText(heroTitle, { min: 40, max: 380, safe: 0.985 });
    }
  };
  fitHero();
  if ("ResizeObserver" in window && heroTitle) {
    const ro = new ResizeObserver(debounce(fitHero, 120));
    ro.observe(heroInner || heroTitle.parentElement);
  }

  const cut = el("div", { class: "hero-cut", attrs: { "aria-hidden": "true" } });
  const hero = document.getElementById("hero");
  if (hero) {
    hero.append(cut);
  }

  const cards = galleryTrack ? buildGallery(galleryTrack, data.catalog || []) : [];

  const vault = initVault({ levels: data.levels || [], storage, onOpen: onOpenLevel });

  if (gsap) {
    engine.motion(() => {
      gsap.set(letters, { yPercent: 115 });
      gsap.to(letters, {
        yPercent: 0,
        duration: 1.1,
        stagger: 0.045,
        ease: "expo.out",
        delay: 0.15
      });
      gsap.from(".hero-kicker, .hero-tagline, .hero-subline, .hero-cue", {
        opacity: 0,
        y: 14,
        duration: 0.7,
        stagger: 0.1,
        delay: 0.6,
        ease: "power2.out"
      });

      const heroTl = gsap.timeline({
        scrollTrigger: {
          trigger: "#hero",
          start: "top top",
          end: "+=180%",
          scrub: 0.6,
          pin: true,
          invalidateOnRefresh: true
        }
      });
      heroTl
        .to(letters, {
          yPercent: (index) => (index % 2 === 0 ? -120 : 120),
          opacity: 0,
          filter: "blur(9px)",
          stagger: 0.012,
          duration: 0.7,
          ease: "none"
        }, 0)
        .to(heroInner, { scale: 1.22, duration: 0.9, ease: "none" }, 0)
        .to("[data-hero-cue]", { opacity: 0, duration: 0.1 }, 0)
        .to(".letterbox-top", { scaleY: 1, duration: 0.25 }, 0)
        .to(".letterbox-bottom", { scaleY: 1, duration: 0.25 }, 0)
        .to(cut, {
          clipPath: "circle(140% at 50% 50%)",
          duration: 0.25,
          ease: "power2.in"
        }, 0.75);

      const words = premiseTitle ? splitWords(premiseTitle) : [];
      gsap.fromTo(words, { opacity: 0.12 }, {
        opacity: 1,
        stagger: 0.12,
        ease: "none",
        scrollTrigger: {
          trigger: "#premise",
          start: "top 75%",
          end: "center 60%",
          scrub: 0.6,
          invalidateOnRefresh: true
        }
      });

      gsap.fromTo("[data-premise-line]",
        { strokeDasharray: 1200, strokeDashoffset: 1200 },
        {
          strokeDashoffset: 0,
          ease: "none",
          scrollTrigger: {
            trigger: ".premise-stats",
            start: "top 85%",
            end: "bottom 45%",
            scrub: 0.6
          }
        });

      // Gallery: pinned horizontal drive on desktop, stack on mobile.
      engine.desktop(() => {
        const distance = () => Math.max(0, galleryTrack.scrollWidth - window.innerWidth + 60);
        gsap.to(galleryTrack, {
          x: () => -distance(),
          ease: "none",
          scrollTrigger: {
            trigger: "#gallery",
            start: "top top",
            end: () => "+=" + distance(),
            scrub: 0.6,
            pin: ".gallery-pin",
            invalidateOnRefresh: true,
            onUpdate: () => lightCards(cards)
          }
        });
      });

      // Letterbox retracts for the vault and the stage.
      ["#vault", "#stage"].forEach((selector) => {
        gsap.to(".letterbox-top, .letterbox-bottom", {
          scaleY: 0,
          duration: 0.3,
          ease: "power2.out",
          scrollTrigger: { trigger: selector, start: "top 80%", toggleActions: "play none none reverse" }
        });
      });

      gsap.from(".fin-logotype", {
        opacity: 0,
        scale: 0.94,
        filter: "blur(6px)",
        duration: 1,
        ease: "power2.out",
        scrollTrigger: { trigger: ".fin-logotype", start: "top 90%" }
      });
      gsap.from(".flip", {
        opacity: 0,
        y: 24,
        duration: 0.6,
        stagger: 0.08,
        scrollTrigger: { trigger: ".flip-grid", start: "top 85%" }
      });
    });
  }

  statsOnEnter();

  function statsOnEnter() {
    const stats = {
      treasures: document.querySelector("[data-stat='treasures']"),
      cells: document.querySelector("[data-stat='cells']"),
      ceiling: document.querySelector("[data-stat='ceiling']")
    };
    if (!data.demo) {
      return;
    }
    const values = {
      treasures: data.demo.level.items.length,
      cells: data.demo.level.w * data.demo.level.h,
      ceiling: data.demo.ceiling
    };
    if (!engine.gsap || engine.calm) {
      stats.treasures.textContent = String(values.treasures);
      stats.cells.textContent = String(values.cells);
      stats.ceiling.textContent = String(values.ceiling);
      return;
    }
    engine.ScrollTrigger.create({
      trigger: ".premise-stats",
      start: "top 80%",
      once: true,
      onEnter: () => {
        countTo(stats.treasures, values.treasures, { duration: 0.8 });
        countTo(stats.cells, values.cells, { duration: 0.8 });
        countTo(stats.ceiling, values.ceiling, { duration: 0.8 });
      }
    });
  }

  function lightCards(list) {
    const center = window.innerWidth / 2;
    for (const entry of list) {
      const rect = entry.card.getBoundingClientRect();
      const distance = Math.abs(rect.left + rect.width / 2 - center);
      const near = Math.max(0, 1 - distance / (window.innerWidth * 0.45));
      const lit = Math.round(near * entry.cells.length);
      entry.cells.forEach((cell, index) => {
        cell.classList.toggle("is-lit", index < lit);
      });
    }
  }

  initOracle(engine, data.demo);

  // Flip cards: keyboard and pointer both toggle aria-pressed.
  for (const flip of document.querySelectorAll("[data-flip]")) {
    flip.addEventListener("click", () => {
      const pressed = flip.getAttribute("aria-pressed") === "true";
      flip.setAttribute("aria-pressed", pressed ? "false" : "true");
    });
  }

  return { vault };
}
