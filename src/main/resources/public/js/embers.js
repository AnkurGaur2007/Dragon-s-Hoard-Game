import { mulberry32 } from "./util.js";

/**
 * DECORATIVE ONLY. Drifting embers behind the content; they carry no game data.
 * The canvas is fixed, DPR capped at 2 and paused when the tab is hidden.
 */
export function createEmbers(canvas, { reduce = false } = {}) {
  const context = canvas.getContext("2d");
  if (!context) {
    return { burst() {}, resize() {}, destroy() {} };
  }
  const random = mulberry32(0x51f7);
  let width = 0;
  let height = 0;
  let dpr = 1;
  let particles = [];
  let running = !reduce;
  let frame = 0;
  let last = 0;
  let scrollBoost = 0;

  function count() {
    return window.innerWidth < 900 ? 60 : 120;
  }

  function spawn(index) {
    return {
      x: random() * width,
      y: height + random() * height * 0.4,
      r: 0.6 + random() * 2.2,
      speed: 8 + random() * 26,
      sway: random() * Math.PI * 2,
      swaySpeed: 0.2 + random() * 0.6,
      life: random(),
      heat: 0.35 + random() * 0.65,
      id: index
    };
  }

  function resize() {
    dpr = Math.min(2, window.devicePixelRatio || 1);
    width = window.innerWidth;
    height = window.innerHeight;
    canvas.width = Math.floor(width * dpr);
    canvas.height = Math.floor(height * dpr);
    canvas.style.setProperty("width", width + "px");
    canvas.style.setProperty("height", height + "px");
    context.setTransform(dpr, 0, 0, dpr, 0, 0);
    const total = count();
    particles = Array.from({ length: total }, (_, index) => spawn(index));
    if (reduce) {
      draw(0);
    }
  }

  function draw(delta) {
    context.clearRect(0, 0, width, height);
    context.globalCompositeOperation = "lighter";
    for (const particle of particles) {
      if (running) {
        particle.y -= (particle.speed + scrollBoost) * delta;
        particle.sway += particle.swaySpeed * delta;
        particle.x += Math.sin(particle.sway) * 12 * delta;
        particle.life += delta * 0.08;
        if (particle.y < -20) {
          Object.assign(particle, spawn(particle.id));
        }
      }
      const flicker = 0.55 + Math.sin(particle.life * 6.2) * 0.25;
      context.beginPath();
      context.fillStyle = `rgba(255, ${110 + Math.floor(particle.heat * 90)}, 40, ${0.32 * flicker})`;
      context.arc(particle.x, particle.y, particle.r, 0, Math.PI * 2);
      context.fill();
      context.beginPath();
      context.fillStyle = `rgba(242, 184, 75, ${0.16 * flicker})`;
      context.arc(particle.x, particle.y, particle.r * 2.6, 0, Math.PI * 2);
      context.fill();
    }
    context.globalCompositeOperation = "source-over";
  }

  function loop(time) {
    if (!running) {
      return;
    }
    if (!last) {
      last = time;
    }
    const delta = Math.min(0.05, (time - last) / 1000);
    last = time;
    draw(delta);
    scrollBoost *= 0.94;
    frame = requestAnimationFrame(loop);
  }

  function burst(x, y, amount = 26) {
    if (reduce) {
      return;
    }
    for (let i = 0; i < amount; i++) {
      const particle = spawn(particles.length + i);
      particle.x = x + (random() - 0.5) * 90;
      particle.y = y + (random() - 0.5) * 60;
      particle.speed = 40 + random() * 120;
      particle.r = 0.8 + random() * 2.6;
      particles.push(particle);
    }
    particles = particles.slice(-(count() * 3));
  }

  function onVisibility() {
    const visible = !document.hidden;
    if (visible && !running && !reduce) {
      running = true;
      last = 0;
      frame = requestAnimationFrame(loop);
    } else if (!visible) {
      running = false;
      cancelAnimationFrame(frame);
    }
  }

  function onScroll() {
    scrollBoost = Math.min(90, scrollBoost + 18);
  }

  resize();
  if (!reduce) {
    frame = requestAnimationFrame(loop);
  }
  window.addEventListener("resize", resize);
  document.addEventListener("visibilitychange", onVisibility);
  window.addEventListener("scroll", onScroll, { passive: true });

  return {
    burst,
    resize,
    setReduce(value) {
      running = !value;
      if (value) {
        draw(0);
      }
    },
    destroy() {
      running = false;
      cancelAnimationFrame(frame);
      window.removeEventListener("resize", resize);
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("scroll", onScroll);
    }
  };
}
