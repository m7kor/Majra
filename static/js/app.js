/* ============================================================
   Majra Studio — Frontend (v3.9)
   Classic script, RTL-first, zero dependencies.
============================================================ */
'use strict';

/* ---------- token + fetch wrapper ---------- */
window.MAJRA_TOKEN = (document.querySelector('meta[name="majra-token"]') || {}).content || '';
(function () {
  const nativeFetch = window.fetch.bind(window);
  window.fetch = (url, opts) => {
    opts = Object.assign({}, opts || {});
    const headers = new Headers(opts.headers || {});
    if (window.MAJRA_TOKEN) headers.set('X-Majra-Token', window.MAJRA_TOKEN);
    opts.headers = headers;
    return nativeFetch(url, opts);
  };
})();

const $ = (s) => document.querySelector(s);
const $$ = (s) => [...document.querySelectorAll(s)];
const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const ic = (n, c = '') => `<svg class="ic ${c}"><use href="#i-${n}"/></svg>`;
const getVar = (n) => getComputedStyle(document.documentElement).getPropertyValue(n).trim();
const store = (k, v) => { try { localStorage.setItem('majra.' + k, JSON.stringify(v)); } catch (e) {} };
const load = (k, d) => { try { const v = localStorage.getItem('majra.' + k); return v ? JSON.parse(v) : d; } catch (e) { return d; } };

/* ---------- formatters ---------- */
function fmtBytes(b) {
  b = Number(b) || 0;
  if (b < 1024) return b.toFixed(0) + ' B';
  if (b < 1048576) return (b / 1024).toFixed(1) + ' KB';
  if (b < 1073741824) return (b / 1048576).toFixed(1) + ' MB';
  return (b / 1073741824).toFixed(2) + ' GB';
}
function fmtSpeed(b) {
  b = Number(b) || 0;
  if (b <= 0) return '0 KB/s';
  const mb = b / 1048576;
  if (mb < 0.1) { const kb = b / 1024; return (kb < 10 ? kb.toFixed(1) : Math.round(kb)) + ' KB/s'; }
  return (mb < 10 ? mb.toFixed(2) : mb.toFixed(1)) + ' MB/s';
}
function fmtDur(s) {
  s = Math.max(0, Math.round(Number(s) || 0));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60;
  return (h ? h + ':' + String(m).padStart(2, '0') : m) + ':' + String(x).padStart(2, '0');
}
function fmtViews(v) {
  v = Number(v) || 0;
  if (v >= 1e9) return (v / 1e9).toFixed(1) + 'B';
  if (v >= 1e6) return (v / 1e6).toFixed(1) + 'M';
  if (v >= 1e3) return Math.round(v / 1e3) + 'K';
  return String(v);
}
function hhmm(ts) {
  const d = new Date(ts || Date.now());
  return String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0');
}
function parseT(s) {
  if (s == null) return NaN;
  s = String(s).trim();
  if (!s) return NaN;
  const p = s.split(':').map(Number);
  if (p.some(isNaN) || p.length > 3 || p.length < 1) return NaN;
  if (p.length === 1) return p[0];
  if (p.length === 2) return p[0] * 60 + p[1];
  return p[0] * 3600 + p[1] * 60 + p[2];
}
function parseMediaUrl(text) {
  try {
    const u = new URL(String(text).trim());
    return /^https?:$/.test(u.protocol) && ['youtube.com', 'youtu.be', 'tiktok.com', 'instagram.com', 'twitter.com', 'x.com', 'fxtwitter.com', 'vxtwitter.com', 't.co'].some((d) => u.hostname === d || u.hostname.endsWith('.' + d));
  } catch (e) { return false; }
}
function sanitizeName(name) {
  return String(name || 'video').replace(/[\\/:*?"<>|\x00-\x1f]/g, '-').replace(/\s+/g, ' ').trim().slice(0, 150) || 'video';
}
function extractUrls(text) {
  const t = String(text || '').trim();
  if (!t) return [];
  const direct = t.split(/\s+/).filter(parseMediaUrl);
  const found = t.match(/https?:\/\/[^\s<>"']+/g) || [];
  return [...new Set([...direct, ...found.map((x) => x.replace(/[).,،\]]+$/g, '')).filter(parseMediaUrl)])];
}

/* ---------- constants ---------- */
const DEFAULT_SETTINGS = { path: '~/Downloads/Majra', maxConcurrent: 3, speedLimit: 0, notify: 'sound', desktop: false, githubRepo: 'm7kor/Majra', autoCheckUpdate: true, autoUpdateEngine: true, compatibleMp4: true, cookiesBrowser: '' };
const AUDIO_FORMATS = [
  { id: 'mp3320', res: '320k', label: 'MP3', note: 'توافق واسع · جودة عالية', ext: 'mp3', kbps: 320 },
  { id: 'mp3192', res: '192k', label: 'MP3', note: 'حجم أقل', ext: 'mp3', kbps: 192 },
  { id: 'm4a128', res: '128k', label: 'M4A', note: 'AAC متوافق', ext: 'm4a', kbps: 128 },
  { id: 'opus160', res: '160k', label: 'Opus', note: 'أعلى كفاءة', ext: 'opus', kbps: 160 },
  { id: 'flac', res: 'FLAC', label: 'FLAC', note: 'بدون فقد', ext: 'flac', kbps: 850 },
  { id: 'wav', res: 'WAV', label: 'WAV', note: 'PCM غير مضغوط', ext: 'wav', kbps: 1411 },
];
const CONTAINERS = [
  { id: 'mp4', label: 'MP4', note: 'الأكثر توافقًا' },
  { id: 'mkv', label: 'MKV', note: 'يدعم كل الترميزات' },
  { id: 'webm', label: 'WEBM', note: 'VP9 / Opus' },
];
const URL_GLOBALS = /^https?:/;

/* ---------- settings ---------- */
let settings = Object.assign({}, DEFAULT_SETTINGS, load('settings', {}));
let settingsSave = Promise.resolve();

function settingsPayload() {
  return {
    path: settings.path || DEFAULT_SETTINGS.path,
    maxConcurrent: Number(settings.maxConcurrent) || 3,
    speedLimit: Number(settings.speedLimit) || 0,
    githubRepo: (settings.githubRepo || DEFAULT_SETTINGS.githubRepo).trim(),
    autoUpdate: settings.autoCheckUpdate !== false,
    autoUpdateEngine: settings.autoUpdateEngine !== false,
    compatibleMp4: settings.compatibleMp4 !== false,
    cookiesBrowser: settings.cookiesBrowser || '',
  };
}
function saveSettings() {
  store('settings', settings);
  settingsSave = settingsSave.catch(() => {}).then(async () => {
    const res = await fetch('/api/settings', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(settingsPayload()) });
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'تعذر حفظ الإعدادات');
  }).catch((e) => toast('err', 'لم تُحفظ الإعدادات', e.message));
  return settingsSave;
}
async function loadServerSettings() {
  try {
    const res = await fetch('/api/settings');
    if (!res.ok) throw new Error('تعذر تحميل الإعدادات');
    const srv = await res.json();
    Object.assign(settings, srv);
    if ('autoUpdate' in srv) settings.autoCheckUpdate = srv.autoUpdate !== false;
    if ('autoUpdateEngine' in srv) settings.autoUpdateEngine = srv.autoUpdateEngine !== false;
    store('settings', settings);
    applySettingsUI();
  } catch (e) { toast('err', 'الإعدادات', e.message); }
}
function applySettingsUI() {
  if ($('#setPath')) $('#setPath').value = settings.path || DEFAULT_SETTINGS.path;
  if ($('#setMax')) { $('#setMax').value = settings.maxConcurrent; $('#setMaxVal').textContent = settings.maxConcurrent; }
  $$('#limitChips .chip').forEach((c) => c.classList.toggle('on', Number(c.dataset.v) === Number(settings.speedLimit)));
  $$('#notifyChips .chip').forEach((c) => c.classList.toggle('on', c.dataset.v === settings.notify));
  if ($('#swDesktop')) $('#swDesktop').checked = !!settings.desktop;
  if ($('#setRepo')) $('#setRepo').value = settings.githubRepo || DEFAULT_SETTINGS.githubRepo;
  if ($('#swAutoCheck')) $('#swAutoCheck').checked = settings.autoCheckUpdate !== false;
  if ($('#swAutoEngine')) $('#swAutoEngine').checked = settings.autoUpdateEngine !== false;
  if ($('#swCompatMp4')) $('#swCompatMp4').checked = settings.compatibleMp4 !== false;
  if ($('#cookiesBrowser')) $('#cookiesBrowser').value = settings.cookiesBrowser || '';
  const note = $('#setRepoNote');
  if (note) {
    const official = (settings.githubRepo || DEFAULT_SETTINGS.githubRepo).trim().toLowerCase() === 'm7kor/majra';
    note.textContent = official ? 'المستودع الرسمي — لا يُثبَّت أي تحديث إلا إذا حمل بيانًا موقّعًا بمفتاح مَجْرَى.' : 'مستودع مخصص: لن يُثبَّت أي تحديث إلا إذا كان بيانُه موقّعًا بالمفتاح الرسمي المضمّن في التطبيق.';
  }
}

/* ---------- theme ---------- */
function setTheme(t) {
  document.documentElement.dataset.theme = t;
  store('theme', t);
  const meta = $('#metaTheme');
  if (meta) meta.content = t === 'light' ? '#f4f1ec' : '#09090d';
  const btn = $('#btnTheme');
  if (btn) btn.innerHTML = ic(t === 'dark' ? 'sun' : 'moon');
}
function toggleTheme() { setTheme(document.documentElement.dataset.theme === 'dark' ? 'light' : 'dark'); }

/* ---------- toasts ---------- */
function toast(type, title, msg) {
  const colors = { ok: '--ok', warn: '--warn', err: '--danger', info: '--text2' };
  const icons = { ok: 'check', warn: 'alert', err: 'alert', info: 'info' };
  const el = document.createElement('div');
  el.className = 'toast';
  el.style.setProperty('--tc', `var(${colors[type] || colors.info})`);
  el.innerHTML = `<span class="tic">${ic(icons[type] || 'info')}</span><div class="tcol"><b>${esc(title)}</b>${msg ? `<span>${esc(msg)}</span>` : ''}</div><button class="tx" title="إغلاق">${ic('x')}</button>`;
  $('#toasts').appendChild(el);
  let dead = false;
  const kill = () => { if (dead) return; dead = true; el.classList.add('out'); setTimeout(() => el.remove(), 260); };
  el.querySelector('.tx').onclick = kill;
  setTimeout(kill, 4800);
}
function chime() {
  try {
    const Ctx = window.AudioContext || window.webkitAudioContext;
    if (!Ctx) return;
    const ctx = chime.ctx = chime.ctx || new Ctx();
    const t = ctx.currentTime;
    [[880, 0], [1318.5, 0.13]].forEach(([f, d]) => {
      const o = ctx.createOscillator(), g = ctx.createGain();
      o.type = 'sine'; o.frequency.value = f;
      g.gain.setValueAtTime(0.0001, t + d);
      g.gain.exponentialRampToValueAtTime(0.12, t + d + 0.02);
      g.gain.exponentialRampToValueAtTime(0.0001, t + d + 0.28);
      o.connect(g); g.connect(ctx.destination); o.start(t + d); o.stop(t + d + 0.3);
    });
  } catch (e) {}
}

/* ---------- video picker state ---------- */
let currentMeta = null;
let pick = null;
let batchExtras = [];

function initPick(meta) {
  const qs = meta.video_qualities || [];
  const q = qs.find((x) => x.compat) || qs[0] || null;
  return { mode: 'av', quality: q, audio: AUDIO_FORMATS[0], container: 'mp4', subs: 'none', thumb: true, meta: true, trim: false, from: '0:00', to: fmtDur(meta.duration || 0), filename: '', nameTouched: false };
}
function autoFilename(meta, p) {
  const badge = p.mode === 'a' ? p.audio.res : (p.quality ? p.quality.label : '1080p');
  const ext = p.mode === 'a' ? p.audio.ext : p.container;
  const trimTag = p.trim ? ' [مقصوص]' : '';
  return `${sanitizeName(meta.title)} [${badge}]${trimTag}.${ext}`;
}
function syncFilename() {
  if (!currentMeta || !pick) return;
  if (!pick.nameTouched) {
    pick.filename = autoFilename(currentMeta, pick);
    if ($('#fileName')) $('#fileName').value = pick.filename;
  }
}
function renderQualityGrid() {
  const grid = $('#qualityGrid');
  const qs = (currentMeta && currentMeta.video_qualities) || [];
  if (!qs.length) { grid.innerHTML = '<span class="hint">لا توجد جودات معلنة</span>'; return; }
  grid.innerHTML = qs.map((q, i) => {
    const on = pick.quality && pick.quality.id === q.id;
    const meta = [q.codec, q.fps ? (q.fps + 'fps') : '', q.mbps ? ('~' + q.mbps + ' Mbps') : ''].filter(Boolean).join(' · ');
    return `<button type="button" class="q-card ${on ? 'on' : ''}" data-qi="${i}">
      ${q.best ? '<span class="q-best">الأفضل</span>' : ''}
      <b>${esc(q.label || q.id)}</b><small>${esc(meta)}</small></button>`;
  }).join('');
  const hint = $('#qualityHint');
  if (hint) hint.textContent = `${qs.length} جودة متاحة`;
  const sel = qs.find((q) => pick.quality && q.id === pick.quality.id) || qs[0];
  if (sel) pick.quality = sel;
}
function renderAudioGrid() {
  const grid = $('#audioGrid');
  grid.innerHTML = AUDIO_FORMATS.map((a) => {
    const on = pick.audio && pick.audio.id === a.id;
    return `<button type="button" class="a-card ${on ? 'on' : ''}" data-aid="${a.id}"><b>${esc(a.label)} · ${esc(a.res)}</b><small>${esc(a.note)}</small></button>`;
  }).join('');
}
function renderContainerRow() {
  const row = $('#containerRow');
  row.innerHTML = CONTAINERS.map((c) => `<button type="button" class="chip ${pick.container === c.id ? 'on' : ''}" data-cid="${c.id}" title="${esc(c.note)}">${esc(c.label)}</button>`).join('');
}
function updateSummary() {
  if (!currentMeta || !pick) return;
  const qText = pick.mode === 'a' ? `${pick.audio.label} ${pick.audio.res} (${pick.audio.ext.toUpperCase()})` : `${pick.quality ? pick.quality.label : 'أفضل جودة'} · ${pick.container.toUpperCase()}${pick.mode === 'v' ? ' · فيديو فقط' : ''}`;
  const parts = [`<b>${esc(qText)}</b>`];
  if (currentMeta.duration) parts.push(`المدة ${fmtDur(currentMeta.duration)}`);
  if (pick.trim) {
    const f = parseT(pick.from), t = parseT(pick.to);
    if (!isNaN(f) && !isNaN(t) && t > f) parts.push(`مقطع ${fmtDur(f)} → ${fmtDur(t)}`);
  }
  $('#sumText').innerHTML = parts.join(' · ');
  syncFilename();
  $('#videoQualityBox').hidden = pick.mode === 'a';
  $('#audioBox').hidden = pick.mode !== 'a';
  $('#containerBox').style.opacity = pick.mode === 'a' ? '.45' : '1';
  $('#subsSelect').disabled = pick.mode === 'a';
}
function renderVideoCard() {
  const meta = currentMeta, p = pick;
  if (!meta || !p) return;
  $('#secVideo').hidden = false;
  const thumb = $('#vThumb');
  thumb.src = meta.thumb || window.THUMB_FALLBACK;
  thumb.onerror = () => { thumb.onerror = null; thumb.src = window.THUMB_FALLBACK; };
  $('#vDur').textContent = fmtDur(meta.duration || 0);
  $('#vPlatform').textContent = meta.platform || 'فيديو';
  $('#vAge').textContent = meta.age || '—';
  $('#vTitle').textContent = meta.title || 'فيديو بدون عنوان';
  $('#vChannel').textContent = meta.channel || '—';
  $('#vViews').textContent = fmtViews(meta.views || 0);
  $('#vOpen').href = meta.url || '#';
  $$('#modeSeg button').forEach((b) => b.classList.toggle('on', b.dataset.mode === p.mode));
  $('#optThumb').checked = p.thumb;
  $('#optMeta').checked = p.meta;
  $('#optTrim').checked = p.trim;
  $('#trimBox').hidden = !p.trim;
  $('#trimFrom').value = p.from;
  $('#trimTo').value = p.to;
  $('#subsSelect').value = p.subs;
  $('#fileName').value = p.filename;
  renderQualityGrid(); renderAudioGrid(); renderContainerRow(); updateSummary();
}
window.THUMB_FALLBACK = 'data:image/svg+xml;utf8,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="320" height="180"><rect width="320" height="180" fill="#1d1d29"/><path d="M140 70l38 20-38 20z" fill="none" stroke="#707083" stroke-width="3" stroke-linejoin="round"/><text x="160" y="152" font-family="monospace" font-size="12" fill="#707083" text-anchor="middle">no preview</text></svg>');

/* ---------- analyze ---------- */
let analyzing = false;
async function analyze(raw) {
  if (analyzing) return;
  const urls = extractUrls(raw);
  if (!urls.length) {
    setAnalyzeMsg('أدخل رابطًا صالحًا من يوتيوب أو تيك توك أو إنستغرام أو X', 'err');
    return;
  }
  const primary = urls[0];
  batchExtras = urls.slice(1, 16);
  analyzing = true;
  const btn = $('#btnAnalyze');
  btn.disabled = true;
  const oldHtml = btn.innerHTML;
  btn.innerHTML = '<span class="spin"></span><span>جارٍ التحليل…</span>';
  setAnalyzeMsg('جارٍ جلب بيانات الفيديو وأفضل الجودات…', '');
  try {
    const res = await fetch('/api/analyze', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ url: primary }) });
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'تعذر تحليل الرابط');
    currentMeta = data;
    pick = initPick(data);
    renderVideoCard();
    setAnalyzeMsg(batchExtras.length ? `تم التحليل — كما التقطنا ${batchExtras.length} رابطًا إضافيًا للتحميل الدفعي.` : 'تم جلب البيانات بنجاح. اختر الجودة ثم ابدأ التحميل.', 'ok');
    toast('ok', 'تم جلب بيانات الفيديو', data.title);
  } catch (e) {
    setAnalyzeMsg(e.message || 'تعذر تحليل الرابط', 'err');
    toast('err', 'فشل التحليل', e.message || '');
  } finally {
    analyzing = false;
    btn.disabled = false;
    btn.innerHTML = oldHtml;
  }
}
function setAnalyzeMsg(msg, cls) {
  const el = $('#analyzeMsg');
  if (!el) return;
  if (!msg) { el.hidden = true; el.textContent = ''; return; }
  el.hidden = false;
  el.className = 'inline-msg ' + (cls || '');
  el.textContent = msg;
}
function closeVideoCard() {
  currentMeta = null; pick = null; batchExtras = [];
  $('#secVideo').hidden = true;
}

/* ---------- download submission ---------- */
async function submitDownload() {
  if (!currentMeta || !pick) return;
  const dur = currentMeta.duration || 0;
  let from = 0, to = dur;
  if (pick.trim) {
    from = parseT(pick.from); to = parseT(pick.to);
    if (isNaN(from) || isNaN(to) || from < 0 || to <= from || (dur > 0 && to > dur + 1)) {
      toast('err', 'أوقات القص غير صالحة', 'صحّح حقلَي «من / إلى» ثم أعد المحاولة');
      return;
    }
  }
  const payload = {
    url: currentMeta.url || currentMeta.id,
    videoId: currentMeta.id || '',
    title: currentMeta.title || 'فيديو',
    channel: currentMeta.channel || '',
    thumb: currentMeta.thumb || '',
    duration: dur,
    mode: pick.mode,
    q: pick.quality || {},
    a: pick.audio,
    container: pick.container,
    subs: pick.mode === 'a' ? 'none' : pick.subs,
    thumbOn: !!pick.thumb,
    metaOn: !!pick.meta,
    trim: !!pick.trim,
    from: pick.trim ? from : 0,
    to: pick.trim ? to : dur,
    filename: ($('#fileName').value || '').trim() || autoFilename(currentMeta, pick),
    output_dir: settings.path,
  };
  const btn = $('#btnAdd');
  const btnText = $('#btnAddText');
  btn.disabled = true; btnText.textContent = 'جارٍ الإرسال…';
  try {
    await settingsSave.catch(() => {});
    const res = await fetch('/api/download', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) });
    const data = await res.json();
    if (!res.ok || data.error) throw new Error(data.error || 'تعذر بدء التحميل');
    toast('ok', 'بدأ التحميل', currentMeta.title);
    const extras = batchExtras.slice();
    closeVideoCard();
    $('#urlInput').value = '';
    setAnalyzeMsg('', '');
    for (const u of extras) {
      try {
        await fetch('/api/download', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ url: u, title: u, channel: 'Batch', output_dir: settings.path }) });
      } catch (e) {}
    }
    if (extras.length) toast('info', 'طابور دفعي', `تمت إضافة ${extras.length} روابط إضافية للطابور`);
    pollProgress();
    const sec = document.getElementById('secJobs');
    if (sec) sec.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  } catch (e) {
    toast('err', 'فشل بدء التحميل', e.message);
  } finally {
    btn.disabled = false; btnText.textContent = 'ابدأ التحميل';
  }
}

/* ---------- progress / SSE ---------- */
let serverJobs = [];
let serverHistory = [];
function applyProgress(data) {
  if (!data) return;
  serverJobs = data.jobs || [];
  serverHistory = data.history || [];
  const stats = data.stats || {};
  if (!progressInitialized) { serverHistory.forEach((h) => knownDoneIds.add(h.id)); progressInitialized = true; }
  serverHistory.forEach((h) => {
    if (h.status === 'done' && !knownDoneIds.has(h.id)) {
      knownDoneIds.add(h.id);
      if (settings.notify !== 'silent') toast('ok', 'اكتمل التحميل وحُفظ الملف', h.filename || h.title);
      if (settings.notify === 'sound') chime();
      if (settings.notify !== 'silent' && settings.desktop && 'Notification' in window && Notification.permission === 'granted') {
        try { new Notification('اكتمل التنزيل', { body: h.title || h.filename }); } catch (e) {}
      }
    }
  });
  renderJobs(serverJobs);
  const active = stats.active || 0, queued = stats.queued || 0, done = stats.done || 0;
  ['#mActive', '#monActive'].forEach((s) => { if ($(s)) $(s).textContent = active; });
  ['#mQueued', '#monQueued'].forEach((s) => { if ($(s)) $(s).textContent = queued; });
  ['#mDone', '#monDone'].forEach((s) => { if ($(s)) $(s).textContent = done; });
  if ($('#mBytes')) $('#mBytes').textContent = fmtBytes(stats.session_bytes || 0);
  const speedVal = stats.total_speed || 0;
  if ($('#monSpeed')) $('#monSpeed').textContent = fmtSpeed(speedVal);
  if ($('#monSpeedBig')) $('#monSpeedBig').textContent = fmtSpeed(speedVal);
  monHist.push(stats.total_speed_mb || 0);
  if (monHist.length > 60) monHist.shift();
  if (monFit || !monCtx) { try { fitMon(); monFit = false; } catch (e) {} }
  if (monCtx) drawSpark(monCtx, monW, monH, monHist, true);
  if ($('#monUpdated')) $('#monUpdated').textContent = hhmm(Date.now());
  if ($('#hdrDot')) $('#hdrDot').classList.toggle('busy', active > 0);
  if ($('#hdrState')) $('#hdrState').textContent = active > 0 ? `يعمل · ${active}` : (queued > 0 ? `منتظر · ${queued}` : 'جاهز');
  const historyJSON = JSON.stringify(serverHistory);
  if (historyJSON !== lastHistoryJSON) { lastHistoryJSON = historyJSON; renderHistory(serverHistory); }
  if (data.update && data.update.has_update) showUpdateBanner(data.update);
}
let knownDoneIds = new Set(), progressInitialized = false, polling = false, lastHistoryJSON = '';

async function pollProgress() {
  if (polling) return;
  polling = true;
  try {
    const res = await fetch('/api/progress');
    if (!res.ok) return;
    applyProgress(await res.json());
  } catch (e) { console.error('POLL ERROR:', e); }
  finally { polling = false; }
}
let progressStream = null;
function startProgressStream() {
  if (!('EventSource' in window)) { setInterval(() => { if (document.visibilityState === 'visible') pollProgress(); }, 1500); return; }
  progressStream = new EventSource('/api/events');
  progressStream.onmessage = (ev) => { try { applyProgress(JSON.parse(ev.data)); } catch (e) { console.error('SSE PARSE ERROR:', e); } };
  progressStream.onerror = () => {};
}

function renderJobs(jobs) {
  const list = $('#jobsList');
  const empty = $('#jobsEmpty');
  if (empty) empty.hidden = jobs.length > 0;
  const hint = $('#jobsHint');
  if (hint) hint.textContent = jobs.length ? `${jobs.length} مهمة نشطة الآن` : 'لا توجد مهام نشطة الآن';
  if (!list) return;
  if (!jobs.length) { list.innerHTML = ''; return; }
  list.innerHTML = jobs.map((j) => {
    const thumb = j.thumb ? esc(j.thumb) : window.THUMB_FALLBACK;
    const pct = Math.max(0, Math.min(100, Number(j.percent) || 0));
    const stage = esc(j.stage || j.status || '—');
    const speed = fmtSpeed(j.speed);
    const load = `${fmtBytes(j.downloaded)} / ${fmtBytes(j.total)}`;
    const eta = (Number(j.eta) > 0) ? fmtDur(j.eta) : '—';
    return `<article class="job" data-id="${esc(j.id)}">
      <div class="jhead">
        <img class="jthumb" src="${thumb}" alt="" onerror="this.onerror=null;this.src=window.THUMB_FALLBACK">
        <div class="jinfo"><div class="jtitle">${esc(j.title)}</div><div class="jmeta">${esc(j.filename || '')}</div></div>
        <div class="jctl"><button class="jbtn jbtn-x" data-act="cancel" data-id="${esc(j.id)}" title="إلغاء التحميل">${ic('x')}</button></div>
      </div>
      <div class="pbar"><div class="pfill" style="width:${pct}%"></div></div>
      <div class="jstats">
        <div class="jst"><span>المرحلة</span><b>${stage}</b></div>
        <div class="jst"><span>السرعة</span><b>${speed}</b></div>
        <div class="jst"><span>المحمّل</span><b>${load}</b></div>
        <div class="jst"><span>المتبقي</span><b>${eta}</b></div>
      </div>
    </article>`;
  }).join('');
}
async function cancelJob(jobId) {
  try {
    const res = await fetch(`/api/jobs/${encodeURIComponent(jobId)}/cancel`, { method: 'POST' });
    if (res.ok) toast('info', 'تم طلب إلغاء التحميل', '');
    pollProgress();
  } catch (e) { toast('err', 'تعذر إلغاء التحميل', e.message); }
}

/* ---------- history ---------- */
function renderHistory(hist) {
  const list = $('#histList'), empty = $('#histEmpty');
  const q = histQuery;
  const statusMap = { done: 'done', error: 'error', cancelled: 'cancelled' };
  const filtered = hist.filter((h) => {
    const st = statusMap[h.status] || h.status;
    return (histFilter === 'all' || st === histFilter) && (!q || String(h.title || '').toLowerCase().includes(q) || String(h.filename || '').toLowerCase().includes(q));
  });
  if ($('#histCount')) $('#histCount').textContent = hist.length;
  if (!hist.length) {
    if (list) list.innerHTML = '';
    if (empty) { empty.hidden = false; empty.querySelector('b').textContent = 'لا يوجد شيء في السجل بعد'; }
    return;
  }
  if (!filtered.length) {
    if (list) list.innerHTML = '';
    if (empty) { empty.hidden = false; empty.querySelector('b').textContent = 'لا نتائج مطابقة لبحثك'; }
    return;
  }
  if (empty) empty.hidden = true;
  if (list) {
    list.innerHTML = filtered.map((h) => {
      const st = statusMap[h.status] || h.status;
      const thumb = h.thumb ? esc(h.thumb) : window.THUMB_FALLBACK;
      const meta = `${esc(h.error || h.filename || '')} · ${fmtBytes(h.downloaded || h.total || 0)} · ${hhmm(h.ts)}`;
      const done = h.status === 'done';
      return `<div class="hrow" data-id="${esc(h.id)}">
        <span class="st ${esc(st)}"></span>
        <img class="hthumb" src="${thumb}" alt="" onerror="this.onerror=null;this.src=window.THUMB_FALLBACK">
        <div class="hcol"><div class="htitle">${esc(h.title || h.filename || '—')}</div><div class="hmeta">${meta}</div></div>
        <div class="hact">
          ${done ? `<button class="hbtn" data-act="play" title="تشغيل الملف">${ic('play')}</button><button class="hbtn" data-act="folder" title="فتح مجلد الحفظ">${ic('folder')}</button>` : ''}
          <button class="hbtn" data-act="copy" title="نسخ رابط الفيديو">${ic('copy')}</button>
          <button class="hbtn" data-act="redo" title="إعادة التحليل / التحميل">${ic('redo')}</button>
        </div>
      </div>`;
    }).join('');
  }
}
let histFilter = 'all', histQuery = '';

/* ---------- monitor sparkline ---------- */
let monHist = [], monFit = true, monW = 0, monH = 0, monCtx = null;
function fitMon() {
  const canvas = $('#monCanvas');
  if (!canvas) return;
  const r = canvas.getBoundingClientRect(), d = window.devicePixelRatio || 1;
  canvas.width = Math.max(1, r.width * d); canvas.height = Math.max(1, r.height * d);
  monCtx = canvas.getContext('2d'); monCtx.setTransform(d, 0, 0, d, 0, 0);
  monW = r.width; monH = r.height;
}
function drawSpark(x, w, h, data, grid) {
  if (!x || !w) return;
  x.clearRect(0, 0, w, h);
  if (grid) {
    x.strokeStyle = getVar('--line'); x.lineWidth = 1; x.setLineDash([3, 4]);
    [0.33, 0.66].forEach((f) => { x.beginPath(); x.moveTo(0, h * f); x.lineTo(w, h * f); x.stroke(); });
    x.setLineDash([]);
  }
  if (!data.length) return;
  const max = Math.max(0.4, ...data) * 1.18;
  const sx = w / Math.max(1, data.length - 1);
  x.beginPath();
  data.forEach((v, i) => { const px = w - i * sx, py = h - 2 - (v / max) * (h - 6); i ? x.lineTo(px, py) : x.moveTo(px, py); });
  x.strokeStyle = getVar('--accent'); x.lineWidth = 1.6; x.lineJoin = 'round'; x.stroke();
  if (data.length > 1) {
    x.lineTo(w - (data.length - 1) * sx, h); x.lineTo(w, h); x.closePath();
    const grad = x.createLinearGradient(0, 0, 0, h);
    grad.addColorStop(0, getVar('--accent-dim')); grad.addColorStop(1, 'transparent');
    x.fillStyle = grad; x.fill();
  }
}

/* ---------- drawer & UI events ---------- */
function openDrawer() { $('#drawer').classList.add('open'); $('#backdrop').classList.add('on'); loadPreflight(); loadEngineStatus(); loadExtensionStatus(); loadCookiesStatus(); }
function closeDrawer() { $('#drawer').classList.remove('open'); $('#backdrop').classList.remove('on'); }

function initEvents() {
  $('#btnSettings').onclick = openDrawer;
  $('#btnCloseDrawer').onclick = closeDrawer;
  $('#backdrop').onclick = closeDrawer;
  $('#btnTheme').onclick = toggleTheme;
  $('#btnEngineTop').onclick = openDrawer;
  $('#btnAnalyze').onclick = () => analyze($('#urlInput').value);
  $('#btnCloseCard').onclick = closeVideoCard;
  $('#btnAdd').onclick = submitDownload;

  $('#urlInput').addEventListener('keydown', (e) => {
    if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') { e.preventDefault(); analyze($('#urlInput').value); }
  });

  // settings
  $('#setPath').addEventListener('change', (e) => {
    settings.path = e.target.value.trim() || DEFAULT_SETTINGS.path;
    saveSettings();
    toast('info', 'حُدِّث مسار الحفظ', settings.path);
  });
  $('#setMax').addEventListener('input', (e) => { settings.maxConcurrent = Number(e.target.value); $('#setMaxVal').textContent = e.target.value; });
  $('#setMax').addEventListener('change', () => saveSettings());
  $('#limitChips').addEventListener('click', (e) => {
    const c = e.target.closest('.chip'); if (!c) return;
    settings.speedLimit = Number(c.dataset.v);
    $$('#limitChips .chip').forEach((x) => x.classList.toggle('on', x === c));
    saveSettings();
  });
  $('#notifyChips').addEventListener('click', (e) => {
    const c = e.target.closest('.chip'); if (!c) return;
    settings.notify = c.dataset.v;
    $$('#notifyChips .chip').forEach((x) => x.classList.toggle('on', x === c));
    saveSettings();
  });
  $('#swDesktop').addEventListener('change', (e) => {
    if (e.target.checked) {
      if (!('Notification' in window)) { e.target.checked = false; toast('err', 'غير مدعوم', 'متصفحك لا يدعم إشعارات سطح المكتب'); return; }
      Notification.requestPermission().then((perm) => {
        if (perm === 'granted') { settings.desktop = true; toast('ok', 'فُعِّلت الإشعارات', 'ستصلك تنبيهات عند اكتمال التحميل'); }
        else { settings.desktop = false; e.target.checked = false; toast('warn', 'لم يُمنح الإذن', 'فعّلها من إعدادات المتصفح لاحقًا'); }
        saveSettings();
      });
    } else { settings.desktop = false; saveSettings(); }
  });
  $('#setRepo').addEventListener('change', (e) => {
    settings.githubRepo = e.target.value.trim() || DEFAULT_SETTINGS.githubRepo;
    saveSettings(); applySettingsUI();
    toast('info', 'تم حفظ مستودع GitHub', settings.githubRepo);
  });
  $('#swAutoCheck').addEventListener('change', (e) => { settings.autoCheckUpdate = e.target.checked; saveSettings(); });
  $('#swAutoEngine').addEventListener('change', (e) => { settings.autoUpdateEngine = e.target.checked; saveSettings(); });
  $('#swCompatMp4').addEventListener('change', (e) => {
    settings.compatibleMp4 = e.target.checked;
    saveSettings();
    toast('info', 'توافق MP4', e.target.checked ? 'سيتم إنتاج H.264/AAC متوافق مع TikTok وReels' : 'سيتم الحفاظ على الكوديك الأصلي والغلاف');
  });
  $('#btnCheckUpdate').onclick = () => checkUpdate(true);
  $('#btnEngineUpdate').onclick = updateEngineNow;
  $('#cookiesBrowser').addEventListener('change', async (e) => {
    settings.cookiesBrowser = e.target.value || '';
    await saveSettings();
    loadCookiesStatus();
    toast('info', 'كوكيز YouTube', settings.cookiesBrowser ? `سيقرأ مَجْرَى الكوكيز من ${e.target.options[e.target.selectedIndex].text}` : 'تم تعطيل قراءة الكوكيز من المتصفح');
  });
  $('#cookiesFile').addEventListener('change', async (e) => {
    const file = e.target.files && e.target.files[0];
    if (!file) return;
    try {
      const text = await file.text();
      const r = await fetch('/api/cookies/import', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ content: text }) });
      const d = await r.json();
      if (!r.ok || !d.ok) throw new Error(d.error || 'تعذر استيراد الكوكيز');
      toast('ok', 'تم استيراد الكوكيز', 'أعد محاولة تحليل الرابط الآن');
      loadCookiesStatus();
    } catch (err) { toast('err', 'فشل استيراد الكوكيز', err.message); }
    e.target.value = '';
  });
  $('#btnClearCookies').onclick = async () => {
    try {
      const r = await fetch('/api/cookies/clear', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' });
      const d = await r.json();
      if (!r.ok || !d.ok) throw new Error(d.error || 'تعذر الحذف');
      toast('info', 'تم حذف ملف الكوكيز', '');
      loadCookiesStatus();
    } catch (err) { toast('err', 'تعذر حذف الكوكيز', err.message); }
  };

  // video card interactions
  $('#modeSeg').addEventListener('click', (e) => {
    const b = e.target.closest('button[data-mode]'); if (!b || !pick) return;
    pick.mode = b.dataset.mode;
    $$('#modeSeg button').forEach((x) => x.classList.toggle('on', x === b));
    updateSummary();
  });
  $('#qualityGrid').addEventListener('click', (e) => {
    const b = e.target.closest('[data-qi]'); if (!b || !pick) return;
    pick.quality = (currentMeta.video_qualities || [])[Number(b.dataset.qi)];
    renderQualityGrid(); updateSummary();
  });
  $('#audioGrid').addEventListener('click', (e) => {
    const b = e.target.closest('[data-aid]'); if (!b || !pick) return;
    pick.audio = AUDIO_FORMATS.find((a) => a.id === b.dataset.aid) || AUDIO_FORMATS[0];
    renderAudioGrid(); updateSummary();
  });
  $('#containerRow').addEventListener('click', (e) => {
    const b = e.target.closest('[data-cid]'); if (!b || !pick) return;
    pick.container = b.dataset.cid;
    renderContainerRow(); updateSummary();
  });
  $('#subsSelect').addEventListener('change', (e) => { if (pick) pick.subs = e.target.value; });
  $('#optThumb').addEventListener('change', (e) => { if (pick) pick.thumb = e.target.checked; });
  $('#optMeta').addEventListener('change', (e) => { if (pick) pick.meta = e.target.checked; });
  $('#optTrim').addEventListener('change', (e) => {
    if (!pick) return;
    pick.trim = e.target.checked;
    $('#trimBox').hidden = !pick.trim;
    if (pick.trim) syncFilename();
    updateSummary();
  });
  $('#trimFrom').addEventListener('input', (e) => { if (pick) { pick.from = e.target.value; updateSummary(); } });
  $('#trimTo').addEventListener('input', (e) => { if (pick) { pick.to = e.target.value; updateSummary(); } });
  $('#fileName').addEventListener('input', (e) => { if (pick) { pick.filename = e.target.value; pick.nameTouched = true; } });
  $('#btnResetName').onclick = () => { if (!pick) return; pick.nameTouched = false; syncFilename(); };

  // jobs / history delegation
  $('#jobsList').addEventListener('click', (e) => {
    const b = e.target.closest('[data-act="cancel"]');
    if (b) cancelJob(b.dataset.id);
  });
  $('#histList').addEventListener('click', async (e) => {
    const row = e.target.closest('.hrow'); if (!row) return;
    const jid = row.dataset.id;
    const b = e.target.closest('[data-act]');
    const act = b ? b.dataset.act : 'folder';
    const h = serverHistory.find((x) => x.id === jid);
    if (act === 'play') {
      try {
        const r = await fetch(`/api/jobs/${encodeURIComponent(jid)}/open-file`, { method: 'POST' });
        const d = await r.json();
        if (!d.ok) toast('err', 'تعذر تشغيل الملف', d.error || '');
      } catch (err) { toast('err', 'خطأ في الاتصال', err.message); }
    } else if (act === 'folder') {
      try {
        const r = await fetch(`/api/jobs/${encodeURIComponent(jid)}/open-folder`, { method: 'POST' });
        const d = await r.json();
        if (d.ok) toast('ok', 'تم فتح مجلد التحميلات', ''); else toast('err', 'تعذر فتح المجلد', d.error || '');
      } catch (err) { toast('err', 'خطأ في الاتصال', err.message); }
    } else if (act === 'copy') {
      if (h && h.url) {
        try { await navigator.clipboard.writeText(h.url); toast('ok', 'تم نسخ الرابط', h.url); } catch (err) {}
      }
    } else if (act === 'redo') {
      if (h && h.url) { $('#urlInput').value = h.url; analyze(h.url); }
    }
  });
  $('#histFilters').addEventListener('click', (e) => {
    const c = e.target.closest('.chip'); if (!c) return;
    histFilter = c.dataset.f;
    $$('#histFilters .chip').forEach((x) => x.classList.toggle('on', x === c));
    renderHistory(serverHistory);
  });
  $('#histSearch').addEventListener('input', (e) => { histQuery = e.target.value.trim().toLowerCase(); renderHistory(serverHistory); });
  $('#btnOpenDownloads').onclick = async () => {
    try {
      const r = await fetch('/api/open-downloads', { method: 'POST' });
      const d = await r.json();
      if (d.ok) toast('ok', 'تم فتح مجلد التحميلات', ''); else toast('err', 'تعذر فتح المجلد', d.error || '');
    } catch (err) { toast('err', 'خطأ في الاتصال', err.message); }
  };

  // clear history with arm
  const btnClear = $('#btnClearHist');
  let armT = null;
  const resetArm = () => { btnClear.classList.remove('arm'); btnClear.querySelector('span').textContent = 'مسح السجل'; };
  btnClear.onclick = async () => {
    if (!btnClear.classList.contains('arm')) {
      btnClear.classList.add('arm');
      btnClear.querySelector('span').textContent = 'متأكد؟ اضغط مجددًا';
      armT = setTimeout(resetArm, 2800);
      return;
    }
    clearTimeout(armT);
    resetArm();
    try {
      const res = await fetch('/api/history', { method: 'DELETE' });
      if (!res.ok) throw new Error('تعذر مسح السجل');
      serverHistory = []; lastHistoryJSON = ''; renderHistory(serverHistory);
      await pollProgress();
      toast('info', 'مُسح السجل بالكامل', 'لم تُحذف الملفات المحمّلة');
    } catch (err) { toast('err', 'تعذر المسح', err.message); }
  };
  $('#btnReset').onclick = async () => {
    settings = Object.assign({}, DEFAULT_SETTINGS);
    applySettingsUI();
    await saveSettings();
    toast('info', 'استُعيدت الإعدادات الافتراضية', '');
  };

  // extension pairing
  $('#btnCopyExt').onclick = async () => {
    const text = `API: ${$('#extUrl').textContent}\nKey: ${$('#extKey').textContent}`;
    try { await navigator.clipboard.writeText(text); toast('ok', 'تم نسخ بيانات الربط', 'الصقها في إضافة المتصفح'); }
    catch (e) { toast('warn', 'انسخ البيانات يدويًا', text); }
  };
  $('#btnExtRegen').onclick = async () => {
    try {
      const r = await fetch('/api/extension/regenerate', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' });
      const d = await r.json();
      if (d.ok) { $('#extKey').textContent = d.pairing_key; toast('ok', 'تم توليد رمز ربط جديد', 'أعد إدخاله في الإضافة'); }
    } catch (e) { toast('err', 'تعذر توليد الرمز', e.message); }
  };

  // global keyboard & paste
  document.addEventListener('keydown', (e) => {
    if (e.key === '/' && !/INPUT|TEXTAREA|SELECT/.test((document.activeElement || {}).tagName || '') && !(document.activeElement || {}).isContentEditable) {
      e.preventDefault(); $('#urlInput').focus();
    }
    if (e.key === 'Escape') { closeDrawer(); closeUpdateModal(); }
  });
  window.addEventListener('paste', (e) => {
    if (/INPUT|TEXTAREA|SELECT/.test((e.target || {}).tagName || '') || (e.target || {}).isContentEditable || analyzing) return;
    const t = ((e.clipboardData && e.clipboardData.getData('text')) || '').trim();
    const urls = extractUrls(t);
    if (urls.length) { $('#urlInput').value = t; analyze(t); toast('info', 'تم التقاط الرابط من الحافظة', 'جارٍ التحليل…'); }
  });
  window.addEventListener('resize', () => { monFit = true; });
}

/* ---------- engine / preflight / extension ---------- */
let enginePollTimer = null;
async function loadEngineStatus() {
  try {
    const r = await fetch('/api/engine/status');
    const s = await r.json();
    const installed = s.installed || '—';
    if ($('#engineTopVer')) $('#engineTopVer').textContent = 'yt-dlp ' + installed;
    if ($('#engineVer')) $('#engineVer').textContent = installed;
    if ($('#engineChecked')) $('#engineChecked').textContent = s.state && s.state.last_checked ? hhmm(s.state.last_checked * 1000) : '—';
    const st = s.state || {};
    const msg = $('#engineMsg');
    if (msg) {
      if (st.status === 'updating') msg.textContent = st.message || 'جارٍ تحديث المحرك…';
      else if (st.status === 'error') msg.textContent = 'تعذر التحديث: ' + (st.error || '');
      else if (st.restart_required) msg.textContent = `تم تنزيل الإصدار ${st.latest || ''} — أعد تشغيل التطبيق لتفعيله.`;
      else if (st.status === 'up_to_date') msg.textContent = 'المحرك محدّث بالفعل.';
      else msg.textContent = 'يُحدَّث المحرك دوريًا من PyPI بعد التحقق من البصمة، ويُطبَّق عند إعادة التشغيل.';
    }
    const btn = $('#btnEngineUpdate');
    if (btn) { btn.disabled = st.status === 'updating'; btn.querySelector('span').textContent = st.status === 'updating' ? 'جارٍ التحديث…' : 'تحديث المحرك الآن'; }
    clearTimeout(enginePollTimer);
    if (st.status === 'updating') enginePollTimer = setTimeout(loadEngineStatus, 2000);
  } catch (e) {}
}
async function updateEngineNow() {
  try {
    const r = await fetch('/api/engine/update', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' });
    const d = await r.json();
    if (!d.ok) { toast('warn', 'محرك yt-dlp', d.error || ''); return; }
    toast('info', 'محرك yt-dlp', 'جارٍ فحص PyPI وتنزيل أحدث إصدار موثّق…');
    loadEngineStatus();
  } catch (e) { toast('err', 'تعذر تحديث المحرك', e.message); }
}
async function loadPreflight() {
  try {
    const r = await fetch('/api/preflight');
    const d = await r.json();
    const box = $('#preflightList');
    if (!box) return;
    box.innerHTML = (d.checks || []).map((c) => `<div class="pf-row ${c.ok ? 'ok' : ''}"><span class="pf-dot"></span><span class="pf-label">${esc(c.label)}</span><span class="pf-detail" title="${esc(c.detail)}">${esc(c.detail)}</span></div>`).join('');
  } catch (e) {}
}
async function loadCookiesStatus() {
  try {
    const r = await fetch('/api/cookies/status');
    if (!r.ok) return;
    const d = await r.json();
    const el = $('#cookiesStatus');
    if (!el) return;
    const labels = { edge: 'Edge', chrome: 'Chrome', firefox: 'Firefox', brave: 'Brave', chromium: 'Chromium', opera: 'Opera', vivaldi: 'Vivaldi' };
    const parts = [];
    if (d.has_cookies) parts.push(`cookies.txt (${Math.max(1, Math.round((d.size || 0) / 1024))} KB)`);
    if (d.browser) parts.push(labels[d.browser] || d.browser);
    el.textContent = parts.length ? parts.join(' + ') : 'غير مفعّلة';
    el.style.color = parts.length ? 'var(--ok)' : 'var(--text3)';
    if ($('#cookiesBrowser')) $('#cookiesBrowser').value = d.browser || '';
  } catch (e) {}
}

async function loadExtensionStatus() {
  try {
    const r = await fetch('/api/extension/status');
    if (!r.ok) return;
    const d = await r.json();
    if ($('#extUrl')) $('#extUrl').textContent = d.api_url || location.origin;
    if ($('#extKey')) $('#extKey').textContent = d.pairing_key || '—';
  } catch (e) {}
}

/* ---------- app updates ---------- */
let updateData = null;
let availableUpdate = null;
let bannerInstalling = false;
let dismissedUpdateVersion = '';

function showUpdateBanner(info, force) {
  if (!info || !info.has_update || !info.update_verified || !info.download_url) return;
  if (bannerInstalling) return;
  if (!force && dismissedUpdateVersion && dismissedUpdateVersion === info.latest_version) return;
  const banner = $('#updateBanner');
  if (!banner) return;
  availableUpdate = info;
  $('#ubVersion').textContent = info.latest_version || '';
  $('#ubText').textContent = 'اضغط «تحديث الآن» ليُنزَّل التحديث ويُثبَّت تلقائيًا داخل التطبيق دون فتح أي موقع.';
  $('#ubProgress').hidden = true;
  const btn = $('#btnUbInstall');
  btn.style.display = '';
  btn.disabled = false;
  btn.querySelector('span').textContent = 'تحديث الآن';
  banner.hidden = false;
}

async function startBannerUpdate() {
  if (!availableUpdate || bannerInstalling) return;
  bannerInstalling = true;
  manualInstall = true;
  const btn = $('#btnUbInstall');
  btn.disabled = true;
  btn.querySelector('span').textContent = 'جارٍ التحديث…';
  $('#ubProgress').hidden = false;
  $('#ubBar').style.width = '0%';
  $('#ubPct').textContent = '0%';
  $('#ubLabel').textContent = 'جارٍ تنزيل التحديث والتحقق من التوقيع…';
  $('#ubText').textContent = 'لا تغلق التطبيق — سيُعاد تشغيله تلقائيًا بعد اكتمال التثبيت.';
  try {
    const res = await fetch('/api/update/install', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ download_url: availableUpdate.download_url, version: availableUpdate.latest_version }),
    });
    const d = await res.json().catch(() => ({}));
    if (!res.ok || !d.ok) throw new Error(d.error || 'تعذر بدء التحديث');
    toast('info', 'جارٍ تحديث مَجْرَى', `تنزيل الإصدار ${availableUpdate.latest_version} والتحقق من التوقيع…`);
    const timer = setInterval(async () => {
      try {
        const s = await (await fetch('/api/update/status')).json();
        if (s.percent !== undefined) {
          const pct = Math.max(0, Math.min(100, Math.round(s.percent || 0)));
          $('#ubBar').style.width = pct + '%';
          $('#ubPct').textContent = pct + '%';
        }
        if (s.status === 'ready') {
          clearInterval(timer);
          $('#ubBar').style.width = '100%';
          $('#ubPct').textContent = '100%';
          $('#ubLabel').textContent = 'اكتمل التحديث! جارٍ إعادة تشغيل التطبيق بالنسخة الجديدة…';
          btn.style.display = 'none';
          $('#ubText').textContent = 'سيُعاد فتح التطبيق تلقائيًا خلال لحظات.';
          toast('ok', 'تم التحديث بنجاح', 'جارٍ إعادة تشغيل التطبيق تلقائيًا…');
        } else if (s.status === 'error') {
          clearInterval(timer);
          bannerInstalling = false;
          $('#ubLabel').textContent = 'فشل التحديث: ' + (s.error || 'خطأ غير معروف');
          btn.disabled = false;
          btn.querySelector('span').textContent = 'إعادة المحاولة';
          toast('err', 'فشل التحديث', s.error || '');
        }
      } catch (e) {}
    }, 500);
  } catch (err) {
    bannerInstalling = false;
    btn.disabled = false;
    btn.querySelector('span').textContent = 'تحديث الآن';
    $('#ubProgress').hidden = false;
    $('#ubLabel').textContent = err.message || 'تعذر بدء التحديث';
    toast('err', 'فشل التحديث', err.message || '');
  }
}

function bindUpdateBanner() {
  if ($('#btnUbInstall')) $('#btnUbInstall').onclick = startBannerUpdate;
  if ($('#btnUbClose')) $('#btnUbClose').onclick = () => {
    if (bannerInstalling) return;
    if (availableUpdate) dismissedUpdateVersion = availableUpdate.latest_version || '';
    $('#updateBanner').hidden = true;
  };
}

let updWatchStatus = 'idle', updWatchStarted = false, manualInstall = false;

async function checkUpdate(manual = false) {
  const repo = (settings.githubRepo || DEFAULT_SETTINGS.githubRepo).trim();
  const msgEl = $('#updateCheckMsg');
  const txtBtn = $('#txtCheckUpdate');
  if (manual && txtBtn) txtBtn.textContent = 'جارٍ الفحص...';
  if (msgEl) msgEl.textContent = 'جارٍ الاتصال بـ GitHub...';
  try {
    const res = await fetch('/api/update/check', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ repo }) });
    const data = await res.json();
    if (manual && txtBtn) txtBtn.textContent = 'التحقق من وجود تحديث الآن';
    if (!data.ok) {
      if (msgEl) msgEl.innerHTML = `<span class="inline-msg warn">${esc(data.error || 'تعذر الفحص')}</span>`;
      if (manual) toast('warn', 'تحديثات GitHub', data.error || 'تعذر الاتصال بـ GitHub');
      return;
    }
    if (data.has_update) {
      updateData = data;
      const unverified = data.update_verified === false || !data.download_url;
      if (unverified) {
        if (msgEl) msgEl.innerHTML = `<span class="inline-msg warn">${esc(data.message || `يتوفر إصدار ${data.latest_version} لكنه غير موقّع`)}</span>`;
        showUpdateModal(data);
        if (manual) toast('warn', `إصدار ${data.latest_version} غير موقّع`, 'تخطّينا التحديث التلقائي لأسباب أمنية');
        return;
      }
      if (msgEl) msgEl.innerHTML = `<span class="inline-msg ok">يتوفر تحديث جديد موقّع: ${esc(data.latest_version)} — اضغط «تحديث الآن» في الإشعار</span>`;
      if (data.install_supported !== false) {
        dismissedUpdateVersion = '';
        showUpdateBanner(data, true);
        if (manual) toast('ok', `يتوفر تحديث جديد (${data.latest_version})`, 'اضغط «تحديث الآن» في الإشعار للتحديث فورًا');
      } else {
        showUpdateModal(data);
        if (manual) toast('info', `يتوفر تحديث جديد (${data.latest_version})`, 'التحديث داخل التطبيق متاح للنسخة التنفيذية فقط');
      }
    } else {
      const msg = data.message || `أنت على أحدث إصدار بالفعل (${data.current_version})`;
      if (msgEl) msgEl.innerHTML = `<span class="inline-msg ok">${esc(msg)}</span>`;
      if (manual) toast('ok', 'أحدث إصدار', msg);
    }
  } catch (e) {
    if (manual && txtBtn) txtBtn.textContent = 'التحقق من وجود تحديث الآن';
    if (msgEl) msgEl.innerHTML = '<span class="inline-msg warn">خطأ في الاتصال بالخادم المحلي</span>';
    if (manual) toast('err', 'خطأ', 'تعذر الاتصال بالخادم');
  }
}
function showUpdateModal(data) {
  $('#updVer').textContent = data.latest_version || '';
  $('#updTitle').textContent = data.title || `تحديث جديد (${data.latest_version || ''})`;
  const verified = !!(data.update_verified !== false && data.download_url);
  $('#updNotes').textContent = verified ? (data.notes || 'تحسينات وإصلاحات عامة في الأداء والسرعة.') : (data.message || 'يتوفر إصدار جديد لكنه لا يحمل بيان توقيع صالحًا، لذلك لن يُثبَّت تلقائيًا حفاظًا على أمان جهازك.');
  const gh = $('#btnGithubRelease');
  if (gh) gh.style.display = 'none';
  const applyBtn = $('#btnApplyUpdate');
  if (!verified || data.install_supported === false) applyBtn.style.display = 'none';
  else { applyBtn.style.display = 'inline-flex'; applyBtn.disabled = false; if ($('#btnApplyUpdateText')) $('#btnApplyUpdateText').textContent = 'تحديث الآن'; }
  if ($('#updProgressBox')) $('#updProgressBox').hidden = true;
  $('#updateModal').hidden = false;
}
function closeUpdateModal() { const m = $('#updateModal'); if (m) m.hidden = true; }

function watchAutoUpdate() {
  if (updWatchStarted) return;
  updWatchStarted = true;
  setInterval(async () => {
    if (document.visibilityState !== 'visible') return;
    let s;
    try { s = await (await fetch('/api/update/status')).json(); } catch (e) { return; }
    const prev = updWatchStatus;
    updWatchStatus = s.status || 'idle';
    if (manualInstall) return;
    if (s.status === 'downloading' && prev !== 'downloading') toast('info', 'جارٍ التحديث التلقائي', `تنزيل الإصدار ${s.new_version || ''} من GitHub...`);
    else if (s.status === 'ready' && prev !== 'ready') toast('ok', 'اكتمل التحديث', 'سيُعاد تشغيل التطبيق بالنسخة الجديدة...');
    else if (s.status === 'error' && prev !== 'error') toast('err', 'فشل التحديث التلقائي', s.error || '');
  }, 2500);
}

/* ---------- start ---------- */
function bindUpdateModal() {
  $('#btnCloseUpdateModal').onclick = closeUpdateModal;
  $('#updateBackdrop').onclick = closeUpdateModal;
  $('#btnApplyUpdate').onclick = async () => {
    if (!updateData || !updateData.download_url) return;
    manualInstall = true;
    const btn = $('#btnApplyUpdate');
    btn.disabled = true;
    $('#btnApplyUpdateText').textContent = 'جارٍ التحميل...';
    $('#updProgressBox').hidden = false;
    $('#updProgLabel').textContent = 'جارٍ تنزيل التحديث والتحقق من التوقيع…';
    try {
      const res = await fetch('/api/update/install', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ download_url: updateData.download_url, version: updateData.latest_version }) });
      const d = await res.json();
      if (!d.ok) {
        toast('err', 'فشل التحديث', d.error || '');
        btn.disabled = false; $('#btnApplyUpdateText').textContent = 'إعادة المحاولة';
        return;
      }
      const timer = setInterval(async () => {
        try {
          const s = await (await fetch('/api/update/status')).json();
          if (s.percent !== undefined) { $('#updProgPct').textContent = `${Math.round(s.percent)}%`; $('#updProgBar').style.width = `${s.percent}%`; }
          if (s.status === 'ready') {
            clearInterval(timer);
            $('#updProgLabel').textContent = 'اكتمل التحميل! جارٍ إعادة تشغيل التطبيق بالنسخة الجديدة...';
            toast('ok', 'تم التحديث بنجاح', 'جارٍ فتح النسخة الجديدة تلقائيًا...');
          } else if (s.status === 'error') {
            clearInterval(timer);
            $('#updProgLabel').textContent = `خطأ: ${s.error}`;
            toast('err', 'فشل التحديث', s.error);
            btn.disabled = false; $('#btnApplyUpdateText').textContent = 'إعادة المحاولة';
          }
        } catch (err) {}
      }, 500);
    } catch (err) {
      toast('err', 'خطأ', err.message);
      btn.disabled = false; $('#btnApplyUpdateText').textContent = 'إعادة المحاولة';
    }
  };
}

(function init() {
  setTheme(document.documentElement.dataset.theme || 'dark');
  initEvents();
  bindUpdateModal();
  bindUpdateBanner();
  applySettingsUI();
  loadServerSettings();
  loadEngineStatus();
  loadExtensionStatus();
  loadCookiesStatus();
  $('#urlInput').focus();
  toast('info', 'مَجْرَى جاهز', 'الصق رابط فيديو للبدء — أو استخدم إضافة المتصفح للتحميل بضغطة واحدة.');
  watchAutoUpdate();
  if (settings.autoCheckUpdate !== false) setTimeout(() => checkUpdate(false), 3000);
  startProgressStream();
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') { pollProgress(); fetch('/api/heartbeat', { method: 'POST' }).catch(() => {}); }
  });
  window.addEventListener('focus', () => { pollProgress(); });
  setInterval(() => { fetch('/api/heartbeat', { method: 'POST' }).catch(() => {}); }, 3000);
  pollProgress();
})();
