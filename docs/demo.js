// Local, scripted conversations. No device connection, audio or network requests.
(() => {
  const samples = [
    ["Play some music for work.", "Playing your favorite jazz.",
      "Personal recommendations use GPT-Live and a profile."],
    ["Pause the video.", "Paused.",
      "Playback controls work offline in compatible players."],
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
  let sample = 0, pending = 0;

  // Soft cloud layers follow the rhythm of the sample, like the TV orb.
  const wave = x => x * x * (3 - 2 * x);
  const fraction = x => x - Math.floor(x);
  const blend = (a, b, t) => a + (b - a) * t;
  const smooth = x => wave(Math.max(0, Math.min(1, x)));
  const field = Float32Array.from({ length: 4096 }, (_, i) => fraction(Math.sin(i * 42.39) * 31782));
  const cell = (x, y) => field[(x & 63) + (y & 63) * 64];
  function noise(x, y) {
    const a = Math.floor(x), b = Math.floor(y);
    const u = wave(x - a), v = wave(y - b);
    return blend(blend(cell(a, b), cell(a + 1, b), u),
      blend(cell(a, b + 1), cell(a + 1, b + 1), u), v);
  }

  function paint(time, power) {
    if (!pixels) return;
    const t = time / 1000;
    for (let x = 0; x < size; x++) {
      const u = x / size;
      const horizon = .55 + .07 * Math.sin(4.4 * u - 1.6 + t) - power * .14;
      for (let y = 0; y < size; y++) {
        const v = y / size;
        const fog = noise(6 * u - .4 * t, 7 * v) * .17
          + noise(15 * u + .3 * t, 17 * v) * .084 + noise(48 * u, 42 * v + .3 * t) * .045;
        const cloud = smooth((v - horizon + fog + .035) * 2.45);
        const base = smooth((v - .74) * 3);
        const i = (x + size * y) * 4;
        pixels.data[i] = blend(41 + v * 90, 247 - base * 42, cloud);
        pixels.data[i + 1] = blend(83 + v * 116, 251 - base * 34, cloud);
        pixels.data[i + 2] = blend(226 + v * 48, 255 - base * 3, cloud);
        pixels.data[i + 3] = 255;
      }
    }
    context.putImageData(pixels, 0, 0);
    canvas.dataset.ready = "true";
    canvas.style.transform = "scale(" + (.94 + power * .06) + ")";
  }

  function play() {
    cancelAnimationFrame(pending);
    const [question, answer, detail] = samples[sample];
    document.querySelector("#detail").textContent = detail;
    live.textContent = "You · " + question + " Luma · " + answer;
    const start = performance.now();
    let last = -Infinity;
    function frame(now) {
      const ms = reduced.matches ? 4000 : Math.max(0, now - start);
      if (ms - last >= 40 || ms >= 4000) {
        const voice = ms < 1500 || (ms > 1850 && ms < 3350);
        const level = voice ? .48 + .32 * Math.sin(ms / 85) + .16 * Math.sin(ms / 33) : .08;
        paint(Math.min(ms, 4000), level);
        const heard = question.slice(0, Math.floor(ms * question.length / 1400));
        input.textContent = "You · " + heard;
        reply.textContent = answer.slice(0, Math.max(0, Math.floor((ms - 1800) / 40)));
        last = ms;
      }
      if (ms < 4000) pending = requestAnimationFrame(frame);
    }
    frame(start);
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
