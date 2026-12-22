// These sockets only talk to the loopback server co-located with the viewer.
// The PC microphone is an explicitly selected Windows input, opened on a click.
(() => {
  const $ = id => document.getElementById(id);
  let config, context, tv, call;
  const volume = () => call ? 0 : Number($("volume").value) / 100;
  function mix() {
    if (tv) tv.gain.gain.setTargetAtTime(volume(), context.currentTime, .02);
  }
  function socket(route) {
    const ws = new WebSocket(config.origin + location.pathname + route);
    ws.binaryType = "arraybuffer";
    return ws;
  }
  function player(channels, rate) {
    const gain = context.createGain();
    gain.connect(context.destination);
    let tail = 0;
    const sources = new Set();
    function play(buffer) {
      if (!buffer.byteLength || buffer.byteLength % (channels * 2)) return;
      const pcm = new Int16Array(buffer);
      const audio = context.createBuffer(channels, pcm.length / channels, rate);
      let peak = 0;
      for (let ch = 0; ch < channels; ch++) {
        const out = audio.getChannelData(ch);
        for (let i = 0; i < out.length; i++) {
          out[i] = pcm[i * channels + ch] / 32768;
          peak = Math.max(peak, Math.abs(out[i]));
        }
      }
      const now = context.currentTime;
      if (channels === 2 && tail > now + .56) return;
      if (tail < now + .009) tail = now + (channels === 2 ? .18 : .068);
      const source = context.createBufferSource();
      source.buffer = audio;
      source.connect(gain);
      sources.add(source);
      source.onended = () => {sources.delete(source);source.disconnect()};
      source.start(tail);
      tail += audio.duration;
      return peak;
    }
    function clear() {
      for (const source of sources) {source.stop();source.disconnect()}
      sources.clear();
      tail = 0;
    }
    return {gain, play, clear, stop() {clear();gain.disconnect()}};
  }
  function startAudio() {
    if (!context) context = new AudioContext({latencyHint:"interactive"});
    if (context.state !== "running") context.resume().catch(() => {
      stopAll();
      $("audioError").textContent = "{{no_output}}";
    });
  }
  function soundOff(error = "") {
    if (!tv) return;
    const current = tv;
    tv = null;
    current.ws.close();
    current.stop();
    $("sound").setAttribute("aria-pressed","false");
    $("soundText").textContent = "{{sound}}";
    $("audioError").textContent = error;
  }
  function soundOn() {
    if (!active || document.hidden || tv) return;
    startAudio();
    const ws = socket("playback");
    tv = {...player(2, 48000),ws};
    tv.gain.gain.value = volume();
    $("audioError").textContent = "";
    $("sound").setAttribute("aria-pressed","true");
    $("soundText").textContent = "{{starting}}";
    let lastAudible = performance.now(), label = "";
    ws.onmessage = ({data}) => {
      if (tv?.ws !== ws) return;
      if (typeof data === "string") return soundOff(JSON.parse(data).error);
      const now = performance.now();
      if (tv.play(data) > .0003) lastAudible = now;
      const next = call ? "{{dimmed}}" : now - lastAudible > 3600 ? "{{quiet}}" : "{{sound}}";
      if (next !== label) $("soundText").textContent = label = next;
    };
    ws.onclose = () => {
      if (tv?.ws === ws) soundOff("{{audio_retry}}");
    };
  }
  function hangUp(message = "{{mic_off}}") {
    if (!call) return;
    const current = call;
    call = null;
    clearInterval(current.beat);
    clearTimeout(current.guard);
    clearTimeout(current.silence);
    current.ws.close();
    current.stop();
    mix();
    $("luma").classList.remove("live");
    $("luma").style.removeProperty("--pulse");
    $("meter").firstElementChild.style.transform = "scaleX(0)";
    $("mic").disabled = false;
    $("talk").setAttribute("aria-pressed","false");
    $("talkText").textContent = "{{talk}}";
    $("liveStatus").textContent = message;
  }
  function line(speaker, delta, fresh = false) {
    const box = $("words");
    let row = box.lastElementChild;
    if (speaker === "user" && !fresh && call?.question?.isConnected) row = call.question;
    if (!row || row.dataset.speaker !== speaker || fresh) {
      row = document.createElement("div");
      row.dataset.speaker = speaker;
      row.textContent = ({user:"{{you}}", luma:"Luma · ", action:"{{tv}}", notice:""})[speaker];
      box.append(row);
      if (speaker === "user") call.question = row;
      if (box.childElementCount > 16) box.firstElementChild.remove();
      delta = delta.trimStart();
    }
    row.textContent += delta;
    box.scrollTop = box.scrollHeight;
  }
  function cutReply() {
    call.clear();
    call.replying = false;
    call.quietUntil = performance.now() + 180;
    clearTimeout(call.silence);
  }
  function talk() {
    if (!active || document.hidden || call || !$("mic").value) return;
    startAudio();
    const ws = socket("luma");
    call = {...player(1,24000), ws, since:0, replying:false, heard:false, online:false, quietUntil:0, left:15};
    mix();
    $("mic").disabled = true;
    $("words").textContent = "";
    $("liveStatus").textContent = "{{start_mic}}";
    $("talk").setAttribute("aria-pressed","true");
    $("talkText").textContent = "{{end}}";
    call.guard = setTimeout(() => hangUp("{{slow}}"), 28000);
    const status = () => {
      if (call?.ws !== ws || !call.since) return;
      const seconds = Math.floor((performance.now() - call.since) / 1000);
      const state = !call.online ? "{{connecting}}" : call.replying ? "{{answering}}" :
        !call.heard && seconds > 5 ? "{{mic_quiet}}" : "{{listen}}";
      const elapsed = Math.floor(seconds/60) + "{{minutes}}" + seconds%60 + "{{seconds}}";
      $("liveStatus").textContent = call.left <= 5 && !call.replying
        ? "{{idle}}" + call.left + "{{seconds}}" : state + (seconds >= 60 ? " · " + elapsed : "");
    };
    ws.onopen = () => {
      if (call?.ws !== ws || document.hidden) { ws.close(); return }
      ws.send("start " + $("mic").value);
      call.beat = setInterval(() => {
        if (document.hidden) return hangUp();
        if (ws.readyState === WebSocket.OPEN) ws.send("visible");
        status();
      }, 750);
    };
    ws.onmessage = ({data}) => {
      if (call?.ws !== ws) return;
      if (data instanceof ArrayBuffer) {
        if (performance.now() < call.quietUntil) return;
        const peak = call.play(data);
        if (peak > .003) {
          call.replying = true;
          $("luma").style.setProperty("--pulse", 1 + .11 * Math.min(1, peak * 4));
          clearTimeout(call.silence);
          call.silence = setTimeout(() => { if (call?.ws === ws) {call.replying = false;status()} }, 580);
        }
        return;
      }
      const msg = JSON.parse(data);
      if (msg.error) return hangUp(msg.error);
      if (msg.warning) line("notice",msg.warning,true);
      if (msg.ready) {clearTimeout(call.guard);call.online = true;status()}
      if ("quiet" in msg) {call.left = msg.quiet;status()}
      if (msg.recording) {
        call.since = performance.now();
        $("luma").classList.add("live");
        status();
      }
      if ("level" in msg) {
        if (msg.voice) {
          call.heard = true;
          if (call.replying) cutReply();
          if (call.quietUntil > performance.now()) call.quietUntil = performance.now() + 150;
        }
        $("meter").firstElementChild.style.transform = "scaleX(" + msg.level + ")";
        if (!call.replying) $("luma").style.setProperty("--pulse", 1 + .13 * msg.level);
      }
      if (msg.input) {
        call.heard = true;
        if (msg.interrupt && call.replying) cutReply();
        line("user",msg.input,msg.fresh);
        status();
      }
      if (msg.result) line("action",msg.result,true);
      if (msg.text) line("luma",msg.text);
    };
    ws.onclose = () => {
      if (call?.ws === ws) hangUp(call.online ? "{{ended}}" : "{{no_luma}}");
    };
  }
  function stopAll() {
    soundOff();
    hangUp();
    $("words").textContent = "";
  }
  function sync() {
    if (!active || document.hidden) stopAll();
    $("sound").disabled = !active;
    $("talk").disabled = !active || !config.microphones.length;
  }
  async function init() {
    const response = await fetch("./sound", {headers:{"X-Luma-View":"1"},cache:"no-store"});
    if (!response.ok) return;
    config = await response.json();
    if (!config.origin) return;
    $("soundBar").hidden = $("luma").hidden = false;
    config.microphones.forEach((name, i) => {
      const title = name.replace(/^Microphone \((.+)\)$/i, "$1");
      $("mic").append(new Option(title, String(i)));
    });
    if (!config.microphones.length) {
      $("mic").hidden = true;
      $("liveStatus").textContent = "{{no_mic}}";
    }
    $("summary").textContent = "{{summary}}";
    $("sound").onclick = () => tv ? soundOff() : soundOn();
    $("volume").oninput = mix;
    $("talk").onclick = event => {
      if (call) return hangUp();
      if (event.isTrusted && !document.fullscreenElement) talk();
    };
    $("pause").addEventListener("click",sync);
    document.addEventListener("visibilitychange", sync);
    document.addEventListener("fullscreenchange", () => {if (document.fullscreenElement) hangUp()});
    window.addEventListener("pagehide", stopAll);
    window.addEventListener("keydown", e => {if (e.key === "Escape") hangUp()});
    sync();
  }
  init().catch(() => {$("audioError").textContent = "{{audio_config}}"});
})();
