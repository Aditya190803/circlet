// One sample day of heart rate runs through the page: 24 hours from 10 PM, one value a minute.
const START_HOUR = 22;
const MINUTES = 24 * 60;

const bump = (m, at, width) => Math.exp(-(((m - at) / width) ** 2));
const plateau = (m, from, to, edge) => 1 / (1 + Math.exp(-(m - from) / edge)) / (1 + Math.exp((m - to) / edge));

const day = Array.from({ length: MINUTES }, (_, m) => {
  const asleep = plateau(m, 53, 549, 9);
  let bpm = 74 - 24 * asleep + 4 * Math.sin(m / 47) * asleep;
  bpm += 34 * plateau(m, 640, 668, 4) + 22 * bump(m, 868, 14) + 12 * bump(m, 760, 30) + 10 * bump(m, 1010, 40);
  bpm += 84 * plateau(m, 1207, 1239, 3) + 16 * bump(m, 1262, 22);
  const jitter = Math.sin(m * 1.7) + Math.sin(m * 0.61 + 2) + Math.sin(m * 3.1 + 1);
  return bpm + jitter * (asleep > 0.5 ? 0.9 : 2.6);
});

const lerp = (a, b, t) => a + (b - a) * t;
const clamp = (x, lo = 0, hi = 1) => Math.min(hi, Math.max(lo, x));
const ease = (t) => t * t * (3 - 2 * t);
const still = matchMedia("(prefers-reduced-motion: reduce)");
const narrow = matchMedia("(max-width: 860px)");

function clockAt(minute) {
  const total = (START_HOUR * 60 + Math.floor(minute)) % MINUTES;
  const hour = Math.floor(total / 60);
  return `${hour % 12 || 12}:${String(total % 60).padStart(2, "0")} ${hour < 12 ? "AM" : "PM"}`;
}

/** Draws the day up to [now] in full strength and the rest faintly. [hours] adds the time scale. */
function draw(canvas, now, hours) {
  const width = canvas.clientWidth;
  const height = canvas.clientHeight;
  if (!width || !height) return;
  const ratio = Math.min(devicePixelRatio || 1, 2);
  if (canvas.width !== Math.round(width * ratio) || canvas.height !== Math.round(height * ratio)) {
    canvas.width = Math.round(width * ratio);
    canvas.height = Math.round(height * ratio);
  }
  const g = canvas.getContext("2d");
  const colours = getComputedStyle(canvas);
  g.setTransform(ratio, 0, 0, ratio, 0, 0);
  g.clearRect(0, 0, width, height);
  const foot = hours ? 34 : 18;
  const x = (m) => (m / (MINUTES - 1)) * width;
  const y = (bpm) => height - foot - ((bpm - 42) / 128) * (height - foot - 14);
  const line = (from, to) => {
    g.beginPath();
    for (let m = from; m <= to; m += 2) g.lineTo(x(m), y(day[m]));
    g.stroke();
  };
  const at = clamp(Math.floor(now), 0, MINUTES - 1);
  g.lineJoin = g.lineCap = "round";
  g.lineWidth = 1.5;
  g.strokeStyle = colours.getPropertyValue("--rule");
  if (hours) line(at - (at % 2), MINUTES - 1);
  g.lineWidth = narrow.matches ? 2 : 2.75;
  g.strokeStyle = g.fillStyle = colours.getPropertyValue("--trace");
  line(0, at);
  g.beginPath();
  g.arc(clamp(x(at), 7, width - 7), y(day[at]), 6, 0, 7);
  g.fill();
  if (!hours) return;
  g.fillStyle = colours.getPropertyValue("--dim");
  g.font = "500 13px Figtree, sans-serif";
  g.textAlign = "center";
  const step = narrow.matches ? 6 : 3;
  for (let h = 2; h < 24; h += step) {
    const hour = (START_HOUR + h) % 24;
    g.fillText(`${hour % 12 || 12} ${hour < 12 ? "AM" : "PM"}`, x(h * 60), height - 10);
  }
}

// The hero line draws itself once, up to bedtime of the next day.
const hero = document.getElementById("hero-trace");
let heroAt = still.matches ? MINUTES - 1 : 0;
function playHero(started) {
  const t = clamp((performance.now() - started) / 2600);
  heroAt = ease(t) * (MINUTES - 1);
  draw(hero, heroAt, false);
  if (t < 1) requestAnimationFrame(() => playHero(started));
}

// The pinned day. Each chapter holds, then time runs on to the next while its screen wipes in.
const story = document.querySelector(".story");
const chapters = [...document.querySelectorAll(".chapter")];
const strip = document.getElementById("day-trace");
const TIMES = [53, 549, 552, 900, 1240, 1420];
const LENGTHS = [1.7, 1, 1, 1, 1, 1];
const TOTAL = LENGTHS.reduce((a, b) => a + b);
const HOLD = 0.55;

function storyAt(progress) {
  let left = clamp(progress) * TOTAL;
  let i = 0;
  while (i < LENGTHS.length - 1 && left >= LENGTHS[i]) left -= LENGTHS[i++];
  const within = clamp(left / LENGTHS[i]);
  // The night is the one chapter that plays through while it is on screen.
  const hold = i === 0 ? 0.08 : HOLD;
  const next = TIMES[i + 1] ?? TIMES[i];
  const minute = lerp(TIMES[i], next, ease(clamp((within - hold) / (1 - hold))));
  const wipe = i === LENGTHS.length - 1 ? 0 : ease(clamp((within - 0.72) / 0.28));
  return { i, minute, wipe };
}

const bar = document.querySelector(".top");
const toned = [...document.querySelectorAll("main > section[data-tone], footer")];
const words = [];
let shownChapter = -1;
let last = "";

function setTone(tone) {
  if (document.body.dataset.tone === tone) return;
  document.body.dataset.tone = tone;
  document.querySelector('meta[name="theme-color"]').content = tone === "day" ? "#16262f" : "#0a141b";
}

function update() {
  const view = innerHeight;
  bar.classList.toggle("stuck", scrollY > 24);
  let tone = null;
  for (const part of toned) {
    const box = part.getBoundingClientRect();
    if (box.top <= view * 0.55 && box.bottom > view * 0.55) tone = part.dataset.tone;
  }
  const box = story.getBoundingClientRect();
  if (document.documentElement.classList.contains("pin") && box.top < view && box.bottom > 0) {
    const at = storyAt(-box.top / (box.height - view));
    const front = at.wipe > 0.5 ? at.i + 1 : at.i;
    chapters.forEach((chapter, n) => {
      const shown = n <= at.i ? 1 : n === at.i + 1 ? at.wipe : 0;
      chapter.lastElementChild.style.setProperty("--in", shown);
      if (front !== shownChapter) chapter.classList.toggle("on", n === front);
    });
    shownChapter = front;
    if (box.top <= view * 0.55 && box.bottom > view * 0.55) tone = chapters[front].dataset.tone;
    document.getElementById("clock").textContent = clockAt(at.minute);
    document.getElementById("bpm").textContent = `${Math.round(day[Math.floor(at.minute)])} bpm`;
    const key = `${Math.floor(at.minute)} ${tone} ${innerWidth} ${view}`;
    if (key !== last) {
      last = key;
      draw(strip, at.minute, true);
    }
  }
  if (tone) setTone(tone);
  if (words.length) {
    const area = words[0].parentElement.getBoundingClientRect();
    const read = clamp((view * 0.82 - area.top) / (view * 0.5 + area.height * 0.4));
    words.forEach((word, n) => word.classList.toggle("lit", n / words.length < read));
  }
}

let queued = false;
function queue() {
  if (queued) return;
  queued = true;
  requestAnimationFrame(() => {
    queued = false;
    update();
  });
}

function arrange() {
  document.documentElement.classList.add("live");
  document.documentElement.classList.toggle("pin", !still.matches && innerHeight >= 520);
  last = "";
  draw(hero, heroAt, false);
  update();
}

const statement = document.querySelector("[data-fill]");
if (!still.matches) {
  const text = statement.textContent.split(" ");
  statement.textContent = "";
  text.forEach((word, n) => {
    const span = document.createElement("span");
    span.className = "word";
    span.textContent = word;
    statement.append(span, n < text.length - 1 ? " " : "");
    words.push(span);
  });
}

// Features: one open at a time, with its screen in the phone beside the list.
const picks = [...document.querySelectorAll(".pick")];
const screens = [...document.querySelectorAll(".explore-phone img")];
picks.forEach((pick, chosen) => pick.addEventListener("click", () => {
  picks.forEach((other, n) => other.setAttribute("aria-expanded", String(n === chosen)));
  screens.forEach((screen, n) => screen.classList.toggle("on", n === chosen));
}));

const copy = document.getElementById("copy");
copy.hidden = false;
copy.addEventListener("click", async () => {
  const status = document.getElementById("copied");
  try {
    await navigator.clipboard.writeText(document.getElementById("source-url").textContent);
    status.textContent = "Copied. Paste it into AltStore.";
  } catch {
    status.textContent = "Copying is blocked here. Select the address and copy it by hand.";
  }
});

addEventListener("scroll", queue, { passive: true });
addEventListener("resize", arrange);
still.addEventListener("change", () => location.reload());
// The tone fades over 0.7 s, so the canvas is redrawn once its colours have settled.
document.body.addEventListener("transitionend", (event) => {
  if (event.target === document.body) { last = ""; update(); }
});
document.fonts?.ready.then(arrange);
arrange();
if (!still.matches) playHero(performance.now());
