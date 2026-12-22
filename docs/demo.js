// Local, scripted conversations. No device connection, audio or network requests.
(() => {
  const samples = [
    ["Play some music for work.", "Playing your favorite jazz.",
      "Personal recommendations use GPT-Live and a profile."],
    ["Pause the video.", "Paused.",
      "GPT-Live can pause playback in players that accept Android media keys."],
    ["What’s on screen?", "A full moon over a mountain lake.",
      "Scene questions need GPT-Live and screenshots on request."]
  ];
  const panel = document.querySelector(".conversation");
  const input = panel.querySelector("span");
  const reply = panel.querySelector("strong");
  const live = document.querySelector('[role="status"]');
  const theme = document.querySelector("#theme");
  const buttons = document.querySelectorAll("[data-sample]");
  const reduced = matchMedia("(prefers-reduced-motion: reduce)");
  const canvas = panel.querySelector("canvas");
  const context = canvas.getContext("2d");
  const size = canvas.width;
  const pixels = context?.createImageData(size, size);
  // A seamless field of fine detail drifts through two slower swells.
  // Bake the octaves once. Only sample them near the moving cloud bank.
  const blend = (a, b, t) => a + (b - a) * t;
  function smooth(x) {
    const t = Math.max(0, Math.min(1, x));
    return t * t * (3 - 2 * t);
  }
  function clouds() {
    const texture = new Float32Array(256 * 256);
    let seed = 41;
    for (let cells = 4, weight = .55; cells <= 128; cells *= 2, weight *= .56) {
      const field = Float32Array.from({ length: cells * cells }, () => {
        seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
        return seed / 4294967296 - .5;
      });
      const at = (x, y) => field[(y % cells) * cells + x % cells];
      for (let j = 0; j < 256; j++) {
        const y = j * cells / 256, b = Math.floor(y), fy = smooth(y - b);
        for (let i = 0; i < 256; i++) {
          const x = i * cells / 256, a = Math.floor(x), fx = smooth(x - a);
          texture[j * 256 + i] += weight * blend(
            blend(at(a, b), at(a + 1, b), fx),
            blend(at(a, b + 1), at(a + 1, b + 1), fx), fy);
        }
      }
    }
    return texture;
  }
  const field = pixels && clouds();
  function fog(x, y) {
    const a = Math.floor(x), b = Math.floor(y);
    const l = a & 255, r = (a + 1) & 255;
    const top = (b & 255) * 256, bottom = ((b + 1) & 255) * 256;
    return blend(blend(field[top + l], field[top + r], x - a),
      blend(field[bottom + l], field[bottom + r], x - a), y - b);
  }

  function paint(time, power) {
    if (!pixels) return;
    const turn = (time % 6000) / 6000;
    const phase = turn * 2 * Math.PI;
    const drift = turn * 256;
    const data = pixels.data;
    for (let x = 0; x < size; x++) {
      const u = (x + .5) / size;
      const swell = Math.sin(4.65 * u - 1.32 - phase);
      const curl = Math.sin(7 * u + .45 + 2 * phase);
      const crest = .569 + .052 * swell + .014 * curl - power * (.104 - .057 * curl);
      const trough = .722 + .05 * Math.sin(5.8 * u + .33 + phase)
        + .027 * Math.cos(8.15 * u - 1 - 2 * phase) - power * .045;
      const light = 4 * Math.cos(3.2 * u - .75 + phase);
      const wind = 352 * u - drift + 15 * curl;
      const rim = .5 + .5 * Math.cos(7.5 * u - 3.9 + phase);
      const mist = 534 * u + drift - 16 * swell;
      for (let y = 0; y < size; y++) {
        const v = (y + .5) / size;
        const height = v - crest;
        let cloud = 0, shade = 0;
        if (height > -.34) {
          const a = fog(wind + v * 55, 328 * v + 29 * swell + drift);
          const b = fog(mist + 28 * a, 432 * v + 36 * a - 22 * curl);
          const soft = smooth((height + .176 + .034 * a) / .383);
          const plume = smooth((height + .111 + .267 * a + .134 * b) / .217);
          const veil = .1 + .26 * smooth(.48 - .65 * swell + 1.4 * a);
          cloud = blend(soft, plume, veil);
          shade = smooth((v - trough + .132 * a + .06 * b) / .236) * (.58 + .53 * rim);
        }
        const i = (x + size * y) * 4;
        data[i] = blend(48 + 85 * v + light, 232 - 34 * shade, cloud);
        data[i + 1] = blend(96 + 82 * v + light, 239 - 28 * shade, cloud);
        data[i + 2] = blend(229 + 24 * v + light * .33, 253 - 3 * shade, cloud);
        data[i + 3] = 255;
      }
    }
    context.putImageData(pixels, 0, 0);
    canvas.dataset.ready = "true";
  }

  // Smooth syllable envelopes lift the cloud layer, leaving the edge still.
  const beats = [0, .54, .31, .75, .24, .45, .68, .18, .64, .29, 0, 0, 0,
    .22, .76, .3, .52, .26, .8, .45, .17, .58, .34, 0];
  function envelope(ms) {
    const beat = ms / 154, i = Math.floor(beat);
    return blend(beats[i] || 0, beats[i + 1] || 0, smooth(beat - i));
  }
  const motion = document.querySelector("#motion");
  let sample = 0, pending = 0, clock = 0, elapsed = 0, last = null;
  let visible = true, paused = false;
  function render() {
    const [question, answer] = samples[sample];
    const ms = reduced.matches ? 4000 : elapsed;
    paint(clock, envelope(ms));
    const heard = "You · " + question.slice(0, Math.floor(ms * question.length / 1400));
    const spoken = answer.slice(0, Math.max(0, Math.floor((ms - 1800) / 40)));
    if (input.textContent !== heard) input.textContent = heard;
    if (reply.textContent !== spoken) reply.textContent = spoken;
  }
  function frame(now) {
    const dt = last === null ? 0 : Math.max(0, now - last);
    if (last === null || dt >= 15) {
      last = now;
      clock = (clock + dt) % 6000;
      elapsed = Math.min(4000, elapsed + dt);
      render();
    }
    pending = requestAnimationFrame(frame);
  }
  function update() {
    cancelAnimationFrame(pending);
    motion.hidden = reduced.matches;
    motion.setAttribute("aria-label", paused ? "Resume animation" : "Pause animation");
    motion.classList.toggle("paused", paused);
    last = null;
    render();
    if (visible && !paused && !document.hidden && !reduced.matches)
      pending = requestAnimationFrame(frame);
  }
  function play() {
    const [question, answer, detail] = samples[sample];
    document.querySelector("#detail").textContent = detail;
    live.textContent = "You · " + question + " Luma · " + answer;
    elapsed = 0;
    paused = false;
    update();
  }
  motion.addEventListener("click", () => { paused = !paused; update(); });
  document.addEventListener("visibilitychange", update);
  if ("IntersectionObserver" in window) {
    new IntersectionObserver(([entry]) => {
      if (visible === entry.isIntersecting) return;
      visible = entry.isIntersecting;
      update();
    }).observe(panel);
  }

  for (const button of buttons) {
    button.addEventListener("click", () => {
      sample = Number(button.dataset.sample);
      for (const tab of buttons) tab.setAttribute("aria-pressed", String(tab === button));
      play();
    });
  }
  theme.addEventListener("click", () => {
    const light = panel.classList.toggle("light");
    theme.setAttribute("aria-pressed", String(light));
    theme.title = light ? "Switch to the dark panel" : "Switch to the light panel";
  });
  document.querySelector("#replay").addEventListener("click", play);
  reduced.addEventListener("change", play);
  document.querySelector(".controls").hidden = false;
  play();
})();
