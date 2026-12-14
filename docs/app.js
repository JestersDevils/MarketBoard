'use strict';

// ---------------------------------------------------------------------------
// Tracked indices
// ---------------------------------------------------------------------------

/**
 * isEquity: U.S. stock indices (top row; they drive the open/closed status).
 * futures: contract used for the overnight implied open.
 * isEvening: Asian indices, fetched and shown 6 PM to midnight ET only.
 */
const TRACKED_INDICES = [
  { symbol: '^DJI', name: 'Dow Jones Industrial Average', isEquity: true, futures: 'YM=F', futuresLabel: 'Dow futures' },
  // No futures track the Nasdaq Composite; Nasdaq-100 futures are the standard proxy.
  { symbol: '^IXIC', name: 'Nasdaq Composite', isEquity: true, futures: 'NQ=F', futuresLabel: 'Nasdaq-100 futures' },
  { symbol: '^GSPC', name: 'S&P 500', isEquity: true, futures: 'ES=F', futuresLabel: 'S&P 500 futures' },
  { symbol: '^VIX', name: 'CBOE Volatility Index (VIX)' },
  { symbol: 'DX-Y.NYB', name: 'U.S. Dollar Index (DXY)' },
  { symbol: '^TNX', name: 'U.S. 10-Year Treasury Yield (%)' },
  { symbol: '^N225', name: 'Nikkei 225', isEvening: true },
  { symbol: '^HSI', name: 'Hang Seng', isEvening: true },
  { symbol: '^NSEI', name: 'Nifty 50', isEvening: true },
];

const REFRESH_MS = 15_000;
const ROTATE_MS = 10_000;
const STALE_SECONDS = 20 * 60;

// ---------------------------------------------------------------------------
// New York time
// ---------------------------------------------------------------------------

const NY = 'America/New_York';
const nyPartsFmt = new Intl.DateTimeFormat('en-US', {
  timeZone: NY, hourCycle: 'h23', weekday: 'short',
  year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', second: 'numeric',
});

/** Calendar fields of [ms] in New York. */
function nyParts(ms) {
  const p = {};
  for (const { type, value } of nyPartsFmt.formatToParts(new Date(ms))) p[type] = value;
  return {
    year: +p.year, month: +p.month, day: +p.day,
    hour: +p.hour % 24, minute: +p.minute, second: +p.second,
    weekday: p.weekday, // Mon, Tue, ...
  };
}

/** Epoch ms of a New York wall-clock time. */
function nyToEpoch(year, month, day, hour, minute) {
  const guess = Date.UTC(year, month - 1, day, hour, minute);
  let t = guess;
  for (let i = 0; i < 2; i++) {
    const p = nyParts(t);
    const asUtc = Date.UTC(p.year, p.month - 1, p.day, p.hour, p.minute, p.second);
    t += guess - asUtc;
  }
  return t;
}

const isWeekday = (p) => p.weekday !== 'Sat' && p.weekday !== 'Sun';
const minutesOf = (p) => p.hour * 60 + p.minute;
const hm = (h, m) => h * 60 + m;

const STATUS = {
  PRE: { label: 'Pre-Market', cls: 'ext' },
  OPEN: { label: 'Market Open', cls: 'open' },
  AFTER: { label: 'After Hours', cls: 'ext' },
  CLOSED: { label: 'Market Closed', cls: '' },
};

/** NYSE/Nasdaq regular hours. Holidays are caught by the stale-data check. */
function clockStatus(ms = Date.now()) {
  const p = nyParts(ms);
  if (!isWeekday(p)) return STATUS.CLOSED;
  const m = minutesOf(p);
  if (m < hm(4, 0)) return STATUS.CLOSED;
  if (m < hm(9, 30)) return STATUS.PRE;
  if (m < hm(16, 0)) return STATUS.OPEN;
  if (m < hm(20, 0)) return STATUS.AFTER;
  return STATUS.CLOSED;
}

/** 6:00 PM to 9:15 AM ET: stock indices show the futures-implied open. */
function showImpliedOpen(ms = Date.now()) {
  const m = minutesOf(nyParts(ms));
  return m >= hm(18, 0) || m < hm(9, 15);
}

/** 6:00 PM to midnight ET: Asian indices rotate with VIX / DXY / 10Y. */
const showEveningIndices = (ms = Date.now()) => minutesOf(nyParts(ms)) >= hm(18, 0);

/** Epoch seconds of the first weekday 9:30 ET open after [epochSeconds]. */
function nextOpenAfter(epochSeconds) {
  const p = nyParts(epochSeconds * 1000);
  let day = Date.UTC(p.year, p.month - 1, p.day); // calendar day as a UTC midnight
  for (let i = 0; i < 10; i++, day += 86_400_000) {
    const d = new Date(day);
    const dow = d.getUTCDay();
    if (dow === 0 || dow === 6) continue;
    const open = nyToEpoch(d.getUTCFullYear(), d.getUTCMonth() + 1, d.getUTCDate(), 9, 30) / 1000;
    if (open > epochSeconds) return open;
  }
  return epochSeconds + 86_400;
}

// ---------------------------------------------------------------------------
// Data source: Yahoo Finance chart endpoint through a CORS proxy
// ---------------------------------------------------------------------------

const PROXY_KEY = 'marketboard.proxy';
const PUBLIC_PROXIES = [
  'https://corsproxy.io/?url={url}',
  'https://api.allorigins.win/raw?url={url}',
  'https://api.codetabs.com/v1/proxy?quest={url}',
];

function customProxy() {
  const fromQuery = new URLSearchParams(location.search).get('proxy');
  if (fromQuery) localStorage.setItem(PROXY_KEY, fromQuery);
  return (localStorage.getItem(PROXY_KEY) || '').trim();
}

function proxyCandidates() {
  const custom = customProxy();
  return custom ? [custom] : PUBLIC_PROXIES;
}

function applyProxy(template, url) {
  const enc = encodeURIComponent(url);
  return template.includes('{url}') ? template.replace('{url}', enc) : template + enc;
}

let workingProxy = 0; // index into proxyCandidates() that last succeeded

async function fetchJson(url) {
  const candidates = proxyCandidates();
  let lastError;
  for (let i = 0; i < candidates.length; i++) {
    const idx = (workingProxy + i) % candidates.length;
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), 10_000);
    try {
      const res = await fetch(applyProxy(candidates[idx], url), { signal: ctrl.signal, cache: 'no-store' });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const json = await res.json();
      workingProxy = idx;
      return json;
    } catch (e) {
      lastError = e.name === 'AbortError' ? new Error('Timed out') : e;
    } finally {
      clearTimeout(timer);
    }
  }
  throw lastError ?? new Error('No proxy');
}

async function yahooChart(symbol, query) {
  const url = `https://query2.finance.yahoo.com/v8/finance/chart/${encodeURIComponent(symbol)}?${query}`;
  const body = await fetchJson(url);
  const result = body?.chart?.result?.[0];
  if (!result) throw new Error(body?.chart?.error?.description || 'No data');
  return result;
}

const num = (v) => (typeof v === 'number' && Number.isFinite(v) ? v : null);

function pointsOf(result) {
  const ts = result.timestamp || [];
  const closes = result.indicators?.quote?.[0]?.close || [];
  const pts = [];
  for (let i = 0; i < Math.min(ts.length, closes.length); i++) {
    const p = num(closes[i]);
    if (p !== null) pts.push({ t: ts[i], p });
  }
  return pts;
}

async function fetchQuote(index) {
  const result = await yahooChart(index.symbol, 'interval=1m&range=1d');
  const meta = result.meta || {};
  const points = pointsOf(result);
  const price = num(meta.regularMarketPrice) ?? points.at(-1)?.p;
  if (price == null) throw new Error('No price');
  const previousClose = num(meta.chartPreviousClose) ?? num(meta.previousClose) ?? price;

  const regular = meta.currentTradingPeriod?.regular;
  const first = points[0]?.t ?? Math.floor(Date.now() / 1000);
  // Near-24h instruments (e.g. DXY) print outside the regular period; widen the bounds to cover every point.
  const sessionStart = Math.min(regular?.start > 0 ? regular.start : first, first);
  const last = points.at(-1)?.t ?? sessionStart;
  const sessionEnd = Math.max(regular?.end > sessionStart ? regular.end : sessionStart + 390 * 60, last);

  const prices = points.map((x) => x.p);
  return {
    index, price, previousClose, points, sessionStart, sessionEnd,
    // Yahoo reports 0 for some instruments (e.g. ^TNX); fall back to the series.
    dayHigh: (meta.regularMarketDayHigh > 0 ? meta.regularMarketDayHigh : null) ?? (prices.length ? Math.max(...prices) : price),
    dayLow: (meta.regularMarketDayLow > 0 ? meta.regularMarketDayLow : null) ?? (prices.length ? Math.min(...prices) : price),
    marketTime: meta.regularMarketTime > 0 ? meta.regularMarketTime : (points.at(-1)?.t ?? 0),
    impliedFrom: null,
  };
}

async function fetchSeries(symbol, fromEpochSeconds) {
  const to = Math.floor(Date.now() / 1000) + 60;
  const result = await yahooChart(symbol, `interval=1m&period1=${fromEpochSeconds}&period2=${to}`);
  const meta = result.meta || {};
  const points = pointsOf(result);
  const price = num(meta.regularMarketPrice) ?? points.at(-1)?.p;
  if (price == null) throw new Error('No price');
  const previousClose = num(meta.chartPreviousClose) ?? num(meta.previousClose) ?? price;
  return { price, previousClose, points };
}

/**
 * Futures-implied open: the index's last close moved by the % the futures have moved since that close.
 * The reference is the futures price at the cash close, so the day session's move isn't double counted.
 */
function impliedOpenQuote(cash, futures, label) {
  const closeTime = cash.marketTime;
  const indexClose = cash.price;
  const atClose = [...futures.points].reverse().find((x) => x.t <= closeTime)?.p ?? futures.previousClose;
  const ratio = indexClose / atClose;
  const points = futures.points.filter((x) => x.t >= closeTime).map((x) => ({ t: x.t, p: x.p * ratio }));
  const implied = futures.price * ratio;
  const prices = [...points.map((x) => x.p), implied];
  const lastTime = points.at(-1)?.t ?? closeTime;
  return {
    index: cash.index,
    price: implied,
    previousClose: indexClose,
    dayHigh: Math.max(...prices),
    dayLow: Math.min(...prices),
    points,
    sessionStart: closeTime,
    sessionEnd: Math.max(nextOpenAfter(closeTime), lastTime),
    marketTime: cash.marketTime,
    impliedFrom: label,
  };
}

async function loadIndex(index, implied) {
  const cash = await fetchQuote(index);
  if (!index.futures || !implied) return cash;
  // Start an hour before the cash close so the futures price at the close is in the series.
  const series = await fetchSeries(index.futures, cash.marketTime - 3600);
  return impliedOpenQuote(cash, series, index.futuresLabel);
}

// ---------------------------------------------------------------------------
// State and polling
// ---------------------------------------------------------------------------

const state = {
  items: new Map(TRACKED_INDICES.map((i) => [i.symbol, { index: i, quote: null, error: null }])),
  status: clockStatus(),
  lastRefresh: null,
  refreshing: false,
  rotateTick: 0,
};

let refreshPromise = null;

function refresh() {
  if (!refreshPromise) refreshPromise = doRefresh().finally(() => { refreshPromise = null; });
  return refreshPromise;
}

async function doRefresh() {
  state.refreshing = true;
  renderHeader();
  const implied = showImpliedOpen();
  const evening = showEveningIndices();
  const toFetch = TRACKED_INDICES.filter((i) => evening || !i.isEvening);
  const results = await Promise.allSettled(toFetch.map((i) => loadIndex(i, implied)));
  results.forEach((r, n) => {
    const item = state.items.get(toFetch[n].symbol);
    if (r.status === 'fulfilled') {
      item.quote = r.value;
      item.error = null;
    } else {
      // Keep showing the last good quote and flag the failure.
      item.error = r.reason?.message || 'Update failed';
    }
  });
  state.status = effectiveStatus();
  state.lastRefresh = Date.now();
  state.refreshing = false;
  render();
}

/** Clock says open but no stock index has printed for 20+ minutes: a holiday or an early close. */
function effectiveStatus() {
  const s = clockStatus();
  if (s !== STATUS.OPEN) return s;
  const times = [...state.items.values()].filter((x) => x.index.isEquity && x.quote).map((x) => x.quote.marketTime);
  if (!times.length) return s;
  return Date.now() / 1000 - Math.max(...times) > STALE_SECONDS ? STATUS.CLOSED : s;
}

let pollTimer = null;

async function pollLoop() {
  clearTimeout(pollTimer);
  await refresh();
  if (!document.hidden) pollTimer = setTimeout(pollLoop, REFRESH_MS);
}

// Poll only while the page is visible.
document.addEventListener('visibilitychange', () => {
  if (document.hidden) {
    clearTimeout(pollTimer);
  } else {
    pollLoop();
    requestWakeLock();
  }
});

// ---------------------------------------------------------------------------
// Formatting
// ---------------------------------------------------------------------------

const fmt2 = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const fmt0 = new Intl.NumberFormat('en-US', { maximumFractionDigits: 0 });
const formatPrice = (v) => fmt2.format(v);
const formatAxis = (v) => (Math.abs(v) >= 1000 ? fmt0.format(v) : fmt2.format(v));
const formatSigned = (v) => (v >= 0 ? '+' : '−') + fmt2.format(Math.abs(v));

const clockFmt = new Intl.DateTimeFormat('en-US', {
  timeZone: NY, weekday: 'long', month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit', second: '2-digit',
});
const updatedFmt = new Intl.DateTimeFormat('en-US', { timeZone: NY, hour: 'numeric', minute: '2-digit', second: '2-digit' });
const axisTimeFmt = new Intl.DateTimeFormat('en-US', { timeZone: NY, hour: 'numeric', minute: '2-digit', hour12: true });

function formatClock(ms) {
  const p = {};
  for (const { type, value } of clockFmt.formatToParts(new Date(ms))) p[type] = value;
  return `${p.weekday}, ${p.month} ${p.day}  ·  ${p.hour}:${p.minute}:${p.second} ${p.dayPeriod} ET`;
}
const formatAxisTime = (sec) => axisTimeFmt.format(new Date(sec * 1000)).replace(/\s?[AP]M$/, '');

// ---------------------------------------------------------------------------
// Rendering
// ---------------------------------------------------------------------------

const $ = (id) => document.getElementById(id);
const cards = new Map(); // symbol -> { el, canvas, item }

function renderHeader() {
  $('clock').textContent = formatClock(Date.now());
  const chip = $('status');
  chip.className = `chip ${state.status.cls}`;
  chip.querySelector('.chip-label').textContent = state.status.label;
  $('updated').textContent = state.lastRefresh
    ? `Updated ${updatedFmt.format(new Date(state.lastRefresh))}`
    : state.refreshing ? 'Loading…' : '';
}

/** VIX / DXY / 10Y, except 6 PM to midnight ET, when they alternate with Nikkei / Hang Seng / Nifty. */
function bottomRow() {
  const all = [...state.items.values()];
  const others = all.filter((x) => !x.index.isEquity && !x.index.isEvening);
  const evening = all.filter((x) => x.index.isEvening);
  return showEveningIndices() && state.rotateTick % 2 === 1 ? evening : others;
}

function cardFor(item) {
  let c = cards.get(item.index.symbol);
  if (!c) {
    const el = $('card-template').content.firstElementChild.cloneNode(true);
    el.querySelector('.name').textContent = item.index.name;
    c = { el, canvas: el.querySelector('canvas'), item };
    cards.set(item.index.symbol, c);
    resizeObserver.observe(c.canvas);
  }
  c.item = item;
  return c;
}

function fillCard(c) {
  const { el, item } = c;
  const q = item.quote;
  el.classList.toggle('empty', !q);
  if (!q) {
    el.querySelector('.message').textContent = item.error ? `Couldn't load: ${item.error}` : 'Loading…';
    el.querySelector('.implied').textContent = '';
    return;
  }
  const change = q.price - q.previousClose;
  const pct = q.previousClose ? (change / q.previousClose) * 100 : 0;
  const up = change >= 0;
  el.classList.toggle('up', up);
  el.classList.toggle('down', !up);
  el.querySelector('.implied').textContent = q.impliedFrom ? `Implied open · ${q.impliedFrom}` : '';
  el.querySelector('.price').textContent = formatPrice(q.price);
  el.querySelector('.change').textContent = `${up ? '▲' : '▼'} ${formatSigned(change)}  (${formatSigned(pct)}%)`;
  const implied = !!q.impliedFrom;
  el.querySelector('.s1').textContent = implied ? 'Close' : 'Prev Close';
  el.querySelector('.s2').textContent = implied ? 'O/N Low' : 'Day Low';
  el.querySelector('.s3').textContent = implied ? 'O/N High' : 'Day High';
  el.querySelector('.v1').textContent = formatPrice(q.previousClose);
  el.querySelector('.v2').textContent = formatPrice(q.dayLow);
  el.querySelector('.v3').textContent = formatPrice(q.dayHigh);
  el.querySelector('.warning').textContent = item.error ? `⚠ Last update failed (${item.error}); showing previous data` : '';
  drawChart(c);
}

function placeRow(container, items) {
  const els = items.map((item) => cardFor(item).el);
  const same = els.length === container.children.length && els.every((e, i) => container.children[i] === e);
  if (!same) container.replaceChildren(...els);
  items.forEach((item) => fillCard(cards.get(item.index.symbol)));
}

function render() {
  renderHeader();
  const all = [...state.items.values()];
  placeRow($('equities'), all.filter((x) => x.index.isEquity));
  placeRow($('others'), bottomRow());
  renderBanner();
}

function renderBanner() {
  const all = [...state.items.values()].filter((x) => !x.index.isEvening);
  const allFailed = state.lastRefresh && all.every((x) => !x.quote && x.error);
  const banner = $('banner');
  banner.hidden = !allFailed;
  if (allFailed) {
    banner.innerHTML = customProxy()
      ? 'Couldn\'t reach Yahoo Finance through your proxy. Check it in <button type="button" data-open-settings>Settings</button>.'
      : 'Couldn\'t load data: the free public CORS proxies are down or rate-limited. ' +
        'Set up your own proxy (see <code>proxy/worker.js</code> in the repo) and add it in <button type="button" data-open-settings>Settings</button>.';
  }
}

// ---------------------------------------------------------------------------
// Chart
// ---------------------------------------------------------------------------

const resizeObserver = new ResizeObserver((entries) => {
  for (const e of entries) {
    const c = [...cards.values()].find((x) => x.canvas === e.target);
    if (c) drawChart(c);
  }
});

function cssVar(name) {
  return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
}

/**
 * Line chart of the session. The x-axis spans the whole session, so the line grows left to right.
 * Dashed line = previous close.
 */
function drawChart(c) {
  const q = c.item.quote;
  const canvas = c.canvas;
  const cssW = canvas.clientWidth;
  const cssH = canvas.clientHeight;
  if (!q || !cssW || !cssH) return;
  const dpr = window.devicePixelRatio || 1;
  if (canvas.width !== Math.round(cssW * dpr) || canvas.height !== Math.round(cssH * dpr)) {
    canvas.width = Math.round(cssW * dpr);
    canvas.height = Math.round(cssH * dpr);
  }
  const ctx = canvas.getContext('2d');
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  ctx.clearRect(0, 0, cssW, cssH);

  const compact = Math.min(window.innerWidth, window.innerHeight) < 600;
  const labelSize = compact ? 9 : 13;
  const rightGutter = compact ? 50 : 72;
  const bottomGutter = compact ? 16 : 24;
  const topPad = 8;
  const w = cssW - rightGutter;
  const h = cssH - bottomGutter - topPad;
  if (w <= 0 || h <= 0) return;

  const color = q.price - q.previousClose >= 0 ? cssVar('--up') : cssVar('--down');
  const text2 = cssVar('--text2');
  const pts = q.points;
  const prices = pts.map((x) => x.p);
  let lo = Math.min(...prices, q.previousClose);
  let hi = Math.max(...prices, q.previousClose);
  const pad = hi - lo > 0 ? (hi - lo) * 0.08 : hi * 0.002;
  lo -= pad;
  hi += pad;

  const start = q.sessionStart;
  const end = Math.max(q.sessionEnd, pts.at(-1)?.t ?? q.sessionEnd);
  const span = Math.max(end - start, 1);
  const x = (t) => Math.min(Math.max(((t - start) / span) * w, 0), w);
  const y = (p) => topPad + ((hi - p) / (hi - lo)) * h;

  // Baseline
  ctx.strokeStyle = cssVar('--grid');
  ctx.lineWidth = 1;
  ctx.beginPath();
  ctx.moveTo(0, topPad + h);
  ctx.lineTo(w, topPad + h);
  ctx.stroke();

  // Previous close
  ctx.save();
  ctx.strokeStyle = text2;
  ctx.globalAlpha = 0.6;
  ctx.setLineDash([5, 5]);
  ctx.beginPath();
  ctx.moveTo(0, y(q.previousClose));
  ctx.lineTo(w, y(q.previousClose));
  ctx.stroke();
  ctx.restore();

  if (pts.length >= 2) {
    const line = new Path2D();
    pts.forEach((pt, i) => (i ? line.lineTo(x(pt.t), y(pt.p)) : line.moveTo(x(pt.t), y(pt.p))));
    const fill = new Path2D(line);
    fill.lineTo(x(pts.at(-1).t), topPad + h);
    fill.lineTo(x(pts[0].t), topPad + h);
    fill.closePath();
    const grad = ctx.createLinearGradient(0, topPad, 0, topPad + h);
    grad.addColorStop(0, color + '4D'); // ~30% alpha
    grad.addColorStop(1, color + '00');
    ctx.fillStyle = grad;
    ctx.fill(fill);
    ctx.strokeStyle = color;
    ctx.lineWidth = 2.5;
    ctx.lineJoin = 'round';
    ctx.lineCap = 'round';
    ctx.stroke(line);
    const last = pts.at(-1);
    ctx.fillStyle = color;
    ctx.beginPath();
    ctx.arc(x(last.t), y(last.p), 5, 0, Math.PI * 2);
    ctx.fill();
  }

  // Y labels: high, previous close, low
  ctx.fillStyle = text2;
  ctx.font = `${labelSize}px system-ui, sans-serif`;
  ctx.textBaseline = 'middle';
  ctx.textAlign = 'left';
  for (const v of [hi - pad, q.previousClose, lo + pad]) {
    const ty = Math.min(Math.max(y(v), labelSize / 2), topPad + h - labelSize / 2);
    ctx.fillText(formatAxis(v), w + 8, ty);
  }

  // X labels: start, midpoint, end
  ctx.textBaseline = 'top';
  const times = [start, start + Math.floor((q.sessionEnd - start) / 2), q.sessionEnd];
  times.forEach((t, i) => {
    ctx.textAlign = i === 0 ? 'left' : i === times.length - 1 ? 'right' : 'center';
    const lx = i === 0 ? 0 : i === times.length - 1 ? w : x(t);
    ctx.fillText(formatAxisTime(t), lx, topPad + h + 4);
  });
}

// ---------------------------------------------------------------------------
// Screen: wake lock, full screen, settings
// ---------------------------------------------------------------------------

let wakeLock = null;
async function requestWakeLock() {
  try {
    if ('wakeLock' in navigator && !document.hidden && !wakeLock) {
      wakeLock = await navigator.wakeLock.request('screen');
      wakeLock.addEventListener('release', () => { wakeLock = null; });
    }
  } catch { /* not allowed (e.g. battery saver); ignore */ }
}

$('fullscreen').addEventListener('click', () => {
  if (document.fullscreenElement) document.exitFullscreen();
  else document.documentElement.requestFullscreen?.().catch(() => {});
  requestWakeLock();
});

$('refresh').addEventListener('click', () => { refresh(); requestWakeLock(); });

function openSettings() {
  $('proxy-input').value = customProxy();
  $('settings').showModal();
}
$('settings-btn').addEventListener('click', openSettings);
$('banner').addEventListener('click', (e) => { if (e.target.closest('[data-open-settings]')) openSettings(); });
$('settings').addEventListener('close', () => {
  if ($('settings').returnValue !== 'save') return;
  const v = $('proxy-input').value.trim();
  if (v) localStorage.setItem(PROXY_KEY, v);
  else localStorage.removeItem(PROXY_KEY);
  // Drop ?proxy= so it doesn't override the new setting on reload.
  if (new URLSearchParams(location.search).has('proxy')) history.replaceState(null, '', location.pathname);
  workingProxy = 0;
  pollLoop();
});

// ---------------------------------------------------------------------------
// Start
// ---------------------------------------------------------------------------

setInterval(renderHeader, 1000);
setInterval(() => {
  state.rotateTick = showEveningIndices() ? state.rotateTick + 1 : 0;
  placeRow($('others'), bottomRow());
}, ROTATE_MS);
window.addEventListener('resize', () => cards.forEach(drawChart));

render();
pollLoop();
requestWakeLock();
