'use strict';
const api = globalThis.browser || globalThis.chrome;
const $ = (s) => document.querySelector(s);
const isFirefox = !!(api && api.runtime && api.runtime.getBrowserInfo);

const AUDIO_FORMATS = [
  { id: 'mp3320', res: '320k', label: 'MP3 320', ext: 'mp3', kbps: 320 },
  { id: 'mp3192', res: '192k', label: 'MP3 192', ext: 'mp3', kbps: 192 },
  { id: 'm4a128', res: '128k', label: 'M4A', ext: 'm4a', kbps: 128 },
  { id: 'opus160', res: '160k', label: 'Opus', ext: 'opus', kbps: 160 },
];
const SUPPORTED_HOSTS = ['youtube.com', 'youtu.be', 'tiktok.com', 'instagram.com', 'twitter.com', 'x.com', 'fxtwitter.com', 'vxtwitter.com', 't.co'];

let state = {
  apiUrl: 'http://127.0.0.1:54321',
  pairingKey: '',
  paired: false,
  tabUrl: '',
  meta: null,
  mode: 'av',
  quality: null,
  audio: AUDIO_FORMATS[0]
};

function esc(s) {
  return String(s == null ? '' : s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}
function isSupportedUrl(raw) {
  try {
    const u = new URL(String(raw || '').trim());
    if (!/^https?:$/.test(u.protocol)) return false;
    const h = u.hostname.toLowerCase();
    return SUPPORTED_HOSTS.some((d) => h === d || h.endsWith('.' + d));
  } catch (e) { return false; }
}
function storageGet(keys) {
  return new Promise((resolve) => {
    try {
      const maybe = api.storage.local.get(keys, resolve);
      if (maybe && typeof maybe.then === 'function') maybe.then(resolve);
    } catch (e) { resolve({}); }
  });
}
function storageSet(obj) {
  return new Promise((resolve) => {
    try {
      const maybe = api.storage.local.set(obj, resolve);
      if (maybe && typeof maybe.then === 'function') maybe.then(resolve);
    } catch (e) { resolve(); }
  });
}
function tabsQuery(q) {
  return new Promise((resolve) => {
    try {
      const maybe = api.tabs.query(q, resolve);
      if (maybe && typeof maybe.then === 'function') maybe.then(resolve);
    } catch (e) { resolve([]); }
  });
}
function openTab(url) {
  try {
    const maybe = api.tabs.create({ url });
    if (maybe && maybe.catch) maybe.catch(() => {});
  } catch (e) { window.open(url, '_blank'); }
}

function normalizeApi(url) {
  let u = String(url || '').trim().replace(/\/+$/, '');
  if (!u) return null;
  if (!/^https?:\/\//i.test(u)) u = 'http://' + u;
  try {
    const parsed = new URL(u);
    if (!['127.0.0.1', 'localhost'].includes(parsed.hostname)) return null;
    return parsed.origin;
  } catch (e) { return null; }
}

function headers() {
  return { 'Content-Type': 'application/json', 'X-Majra-Client': 'extension', 'X-Majra-Pairing': state.pairingKey };
}
function setStatus(ok, text) {
  $('#statusDot').className = 'dot ' + (ok ? 'ok' : 'err');
  $('#statusText').textContent = text;
  $('#statusText').title = state.apiUrl;
}
function setMsg(text, cls) {
  const el = $('#hint');
  el.textContent = text || '';
  el.className = 'msg ' + (cls || '');
}

async function ping(showMsg) {
  if (!state.pairingKey) {
    setStatus(false, 'غير مربوط — اضغط الإعدادات');
    if (showMsg) setMsg('انسخ عنوان الخادم ورمز الربط من إعدادات مَجْرَى ثم الصقهما هنا.', 'warn');
    return false;
  }
  try {
    const res = await fetch(state.apiUrl + '/api/extension/ping', { method: 'POST', headers: headers(), body: '{}' });
    const data = await res.json().catch(() => ({}));
    if (res.ok && data.ok) {
      state.paired = true;
      setStatus(true, `متصل بمَجْرَى v${data.version || ''}`);
      if (showMsg) setMsg('الاتصال ناجح ✓', 'ok');
      return true;
    }
    throw new Error(data.error || `HTTP ${res.status}`);
  } catch (e) {
    state.paired = false;
    setStatus(false, 'التطبيق غير متاح أو رمز الربط غير صحيح');
    if (showMsg) setMsg('تأكد أن تطبيق مَجْرَى مفتوح وأن العنوان ورمز الربط صحيحان.', 'err');
    return false;
  }
}

function showPairPanel(show) {
  $('#pairPanel').hidden = !show;
  $('#mainPanel').hidden = show;
  if (show) {
    $('#apiUrl').value = state.apiUrl;
    $('#pairKey').value = state.pairingKey;
  }
}

async function savePairing() {
  const url = normalizeApi($('#apiUrl').value);
  const key = $('#pairKey').value.trim();
  const msg = $('#pairMsg');
  if (!url) { msg.textContent = 'العنوان يجب أن يكون 127.0.0.1 أو localhost.'; msg.className = 'msg err'; return; }
  if (key.length < 8) { msg.textContent = 'رمز الربط قصير جدًا.'; msg.className = 'msg err'; return; }
  // Firefox MV3 requires an explicit user-gesture permission grant for localhost hosts.
  if (isFirefox && api.permissions && api.permissions.request) {
    try { await api.permissions.request({ origins: [url + '/*'] }); } catch (e) {}
  }
  state.apiUrl = url;
  state.pairingKey = key;
  await storageSet({ apiUrl: url, pairingKey: key });
  msg.textContent = 'جارٍ اختبار الاتصال…'; msg.className = 'msg';
  const ok = await ping(false);
  if (ok) {
    msg.textContent = 'تم الربط بنجاح ✓'; msg.className = 'msg ok';
    setTimeout(() => showPairPanel(false), 450);
  } else {
    msg.textContent = 'تعذر الاتصال — تأكد من فتح التطبيق ومن صحة الرمز.'; msg.className = 'msg err';
  }
}

function fmtDur(s) {
  s = Math.max(0, Math.round(Number(s) || 0));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), x = s % 60;
  return (h ? h + ':' + String(m).padStart(2, '0') : m) + ':' + String(x).padStart(2, '0');
}

function renderVideo() {
  const meta = state.meta;
  if (!meta) { $('#videoCard').hidden = true; return; }
  $('#videoCard').hidden = false;
  const img = $('#thumb');
  if (meta.thumb) { img.src = meta.thumb; img.style.display = 'block'; } else { img.style.display = 'none'; }
  img.onerror = () => { img.style.display = 'none'; };
  $('#duration').textContent = fmtDur(meta.duration);
  $('#title').textContent = meta.title || 'فيديو';
  $('#channel').textContent = (meta.channel || '') + (meta.platform ? ' · ' + meta.platform : '');
  document.querySelectorAll('.chip[data-mode]').forEach((c) => c.classList.toggle('on', c.dataset.mode === state.mode));
  const grid = $('#qualities');
  if (state.mode === 'a') {
    grid.innerHTML = AUDIO_FORMATS.map((a) => `<button class="q ${state.audio.id === a.id ? 'on' : ''}" data-ai="${esc(a.id)}">${esc(a.label)}</button>`).join('');
    return;
  }
  const qs = (meta.video_qualities || []).slice(0, 12);
  if (!state.quality || !qs.some((q) => q.id === state.quality.id)) {
    state.quality = qs.find((q) => q.compat) || qs[0] || null;
  }
  grid.innerHTML = qs.map((q, i) => `<button class="q ${state.quality && state.quality.id === q.id ? 'on' : ''}" data-qi="${i}">${esc(q.label || q.id)}</button>`).join('');
  if (!qs.length) grid.innerHTML = '<span class="msg" style="grid-column:1/-1;margin:0">أفضل جودة متاحة</span>';
}

async function analyzeUrl() {
  const url = $('#urlInput').value.trim();
  if (!isSupportedUrl(url)) { setMsg('أدخل رابط فيديو من YouTube أو TikTok أو Instagram أو X.', 'err'); return; }
  if (!state.paired && !(await ping(true))) return;
  const btn = $('#btnAnalyze');
  btn.disabled = true;
  setMsg('جارٍ تحليل الفيديو…', '');
  try {
    const res = await fetch(state.apiUrl + '/api/analyze', { method: 'POST', headers: headers(), body: JSON.stringify({ url }) });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || 'تعذر تحليل الرابط');
    state.meta = data;
    state.quality = null;
    setMsg('', '');
    renderVideo();
  } catch (e) {
    state.meta = null;
    $('#videoCard').hidden = true;
    setMsg(e.message || 'تعذر تحليل الرابط', 'err');
  } finally { btn.disabled = false; }
}

async function downloadCurrent() {
  const meta = state.meta;
  if (!meta) return;
  if (!state.paired && !(await ping(true))) return;
  const payload = {
    url: meta.url || $('#urlInput').value.trim(),
    videoId: meta.id || '',
    title: meta.title || '',
    channel: meta.channel || '',
    thumb: meta.thumb || '',
    duration: meta.duration || 0,
    mode: state.mode === 'a' ? 'a' : 'av',
    q: state.mode === 'a' ? {} : (state.quality || {}),
    a: state.mode === 'a' ? state.audio : AUDIO_FORMATS[0],
    container: 'mp4',
    subs: 'none',
    thumbOn: true,
    metaOn: true,
    trim: false,
    from: 0,
    to: meta.duration || 0
  };
  const btn = $('#btnDownload');
  btn.disabled = true; btn.textContent = 'جارٍ الإرسال…';
  try {
    const res = await fetch(state.apiUrl + '/api/download', { method: 'POST', headers: headers(), body: JSON.stringify(payload) });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || data.error) throw new Error(data.error || 'تعذر بدء التحميل');
    setMsg('تمت إضافة الفيديو إلى طابور التحميل في مَجْرَى ✓', 'ok');
    $('#btnOpenApp').hidden = false;
  } catch (e) {
    setMsg(e.message || 'تعذر بدء التحميل', 'err');
  } finally { btn.disabled = false; btn.textContent = 'تنزيل عبر مَجْرَى'; }
}

async function quickSend(url) {
  if (!isSupportedUrl(url)) { setMsg('هذا الرابط ليس من منصة مدعومة.', 'warn'); return; }
  if (!state.paired && !(await ping(true))) return;
  setMsg('جارٍ إرسال الرابط…', '');
  try {
    const res = await fetch(state.apiUrl + '/api/download', { method: 'POST', headers: headers(), body: JSON.stringify({ url, title: url, channel: 'Browser extension' }) });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || data.error) throw new Error(data.error || 'تعذر الإرسال');
    setMsg('تمت إضافة الرابط إلى طابور التحميل ✓', 'ok');
    $('#btnOpenApp').hidden = false;
  } catch (e) { setMsg(e.message || 'تعذر الإرسال', 'err'); }
}

(async function init() {
  const stored = await storageGet(['apiUrl', 'pairingKey']);
  state.apiUrl = normalizeApi(stored.apiUrl) || state.apiUrl;
  state.pairingKey = stored.pairingKey || '';
  const tabs = await tabsQuery({ active: true, currentWindow: true });
  const tab = tabs && tabs[0];
  const tabUrl = (tab && /^https?:\/\//i.test(tab.url || '')) ? tab.url : '';
  state.tabUrl = tabUrl;
  $('#urlInput').value = tabUrl;

  $('#btnSettings').onclick = () => showPairPanel($('#pairPanel').hidden);
  $('#btnSavePair').onclick = savePairing;
  $('#btnCancelPair').onclick = () => { if (state.pairingKey) showPairPanel(false); };
  $('#btnAnalyze').onclick = analyzeUrl;
  $('#urlInput').addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); analyzeUrl(); } });
  $('#btnDownload').onclick = downloadCurrent;
  $('#btnQuickSend').onclick = () => quickSend($('#urlInput').value.trim() || state.tabUrl);
  $('#btnOpenApp').onclick = () => openTab(state.apiUrl);
  $('#videoCard').addEventListener('click', (e) => {
    const modeChip = e.target.closest('.chip[data-mode]');
    if (modeChip) {
      state.mode = modeChip.dataset.mode;
      renderVideo();
      return;
    }
    const q = e.target.closest('.q[data-qi]');
    if (q && state.meta) {
      state.quality = (state.meta.video_qualities || [])[Number(q.dataset.qi)];
      renderVideo();
      return;
    }
    const a = e.target.closest('.q[data-ai]');
    if (a) {
      state.audio = AUDIO_FORMATS.find((x) => x.id === a.dataset.ai) || AUDIO_FORMATS[0];
      renderVideo();
    }
  });

  if (!state.pairingKey) {
    showPairPanel(true);
    setStatus(false, 'غير مربوط');
    return;
  }
  showPairPanel(false);
  const ok = await ping(false);
  if (ok && isSupportedUrl(tabUrl)) {
    await analyzeUrl();
  } else if (!ok) {
    setMsg('تعذر الاتصال بالتطبيق — تأكد من فتحه أو أعد إدخال رمز الربط من الإعدادات.', 'err');
  } else {
    setMsg('افتح صفحة فيديو أو الصق رابطًا ثم اضغط التحليل.', '');
  }
})();
