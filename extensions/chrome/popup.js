'use strict';
const api = globalThis.browser || globalThis.chrome;
const $ = (s) => document.querySelector(s);

const AUDIO_DEFAULT = { id: 'mp3320', res: '320k', label: 'MP3', note: '320kbps', ext: 'mp3', kbps: 320 };
let state = { apiUrl: 'http://127.0.0.1:54321', pairingKey: '', paired: false, tabUrl: '', meta: null, mode: 'av', quality: null };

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

function normalizeApi(url) {
  let u = String(url || '').trim().replace(/\/+$/, '');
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
}
function setMsg(text, cls) {
  const el = $('#hint');
  el.textContent = text || '';
  el.className = 'msg ' + (cls || '');
}

async function ping(showMsg) {
  if (!state.pairingKey) {
    setStatus(false, 'غير مربوط — اضغط الإعدادات');
    if (showMsg) setMsg('أضف رمز الربط من إعدادات التطبيق أولًا.', 'warn');
    return false;
  }
  try {
    const res = await fetch(state.apiUrl + '/api/extension/ping', { method: 'POST', headers: headers(), body: '{}' });
    const data = await res.json().catch(() => ({}));
    if (res.ok && data.ok) {
      state.paired = true;
      setStatus(true, `متصل بمَجْرَى ${data.version || ''}`.trim());
      if (showMsg) setMsg('الاتصال ناجح ✓', 'ok');
      return true;
    }
    throw new Error(data.error || `HTTP ${res.status}`);
  } catch (e) {
    state.paired = false;
    setStatus(false, 'التطبيق غير متاح أو رمز الربط خاطئ');
    if (showMsg) setMsg('تأكد أن تطبيق مَجْرَى مفتوح وأن رمز الربط صحيح.', 'err');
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
  img.src = meta.thumb || '';
  img.onerror = () => { img.style.display = 'none'; };
  img.onload = () => { img.style.display = 'block'; };
  $('#duration').textContent = fmtDur(meta.duration);
  $('#title').textContent = meta.title || 'فيديو';
  $('#channel').textContent = (meta.channel || '') + (meta.platform ? ' · ' + meta.platform : '');
  const qs = (meta.video_qualities || []).slice(0, 12);
  if (!state.quality || !qs.some((q) => q.id === state.quality.id)) {
    state.quality = qs.find((q) => q.compat) || qs[0] || null;
  }
  $('#qualities').innerHTML = state.mode === 'a'
    ? '<span class="msg" style="grid-column:1/-1;margin:0">سيُحمَّل الصوت بصيغة MP3 بجودة 320kbps.</span>'
    : qs.map((q, i) => `<button class="q ${state.quality && state.quality.id === q.id ? 'on' : ''}" data-qi="${i}">${q.label || q.id}</button>`).join('');
}

async function analyzeUrl() {
  const url = $('#urlInput').value.trim();
  if (!/^https?:\/\//i.test(url)) { setMsg('أدخل رابط فيديو صالحًا.', 'err'); return; }
  if (!state.paired && !(await ping(true))) return;
  const btn = $('#btnAnalyze');
  btn.disabled = true;
  setMsg('جارٍ التحليل…', '');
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
    q: state.quality || {},
    a: AUDIO_DEFAULT,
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
  } catch (e) {
    setMsg(e.message || 'تعذر بدء التحميل', 'err');
  } finally { btn.disabled = false; btn.textContent = 'تنزيل عبر مَجْرَى'; }
}

async function quickSend(url) {
  if (!url) { setMsg('لا يوجد رابط في هذه الصفحة.', 'warn'); return; }
  if (!state.paired && !(await ping(true))) return;
  setMsg('جارٍ إرسال الرابط…', '');
  try {
    const res = await fetch(state.apiUrl + '/api/download', { method: 'POST', headers: headers(), body: JSON.stringify({ url, title: url, channel: 'Browser extension' }) });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || data.error) throw new Error(data.error || 'تعذر الإرسال');
    setMsg('تمت إضافة الرابط إلى طابور التحميل ✓', 'ok');
  } catch (e) { setMsg(e.message || 'تعذر الإرسال', 'err'); }
}

(async function init() {
  const stored = await storageGet(['apiUrl', 'pairingKey']);
  state.apiUrl = stored.apiUrl || state.apiUrl;
  state.pairingKey = stored.pairingKey || '';
  const tabs = await tabsQuery({ active: true, currentWindow: true });
  const tab = tabs && tabs[0];
  const tabUrl = (tab && /^https?:\/\//i.test(tab.url || '')) ? tab.url : '';
  state.tabUrl = tabUrl;
  $('#urlInput').value = tabUrl;
  if (!state.pairingKey) {
    showPairPanel(true);
    setStatus(false, 'غير مربوط');
  } else {
    showPairPanel(false);
    const ok = await ping(false);
    if (!ok) setMsg('تعذر الاتصال بالتطبيق — تأكد من فتحه أو أعد إدخال رمز الربط من الإعدادات.', 'err');
  }
  $('#btnSettings').onclick = () => showPairPanel($('#pairPanel').hidden);
  $('#btnSavePair').onclick = savePairing;
  $('#btnCancelPair').onclick = () => { if (state.pairingKey) showPairPanel(false); };
  $('#btnAnalyze').onclick = analyzeUrl;
  $('#urlInput').addEventListener('keydown', (e) => { if (e.key === 'Enter') { e.preventDefault(); analyzeUrl(); } });
  $('#btnDownload').onclick = downloadCurrent;
  $('#btnQuickSend').onclick = () => quickSend($('#urlInput').value.trim() || state.tabUrl);
  $('#videoCard').addEventListener('click', (e) => {
    const chip = e.target.closest('.chip[data-mode]');
    if (chip) {
      state.mode = chip.dataset.mode;
      document.querySelectorAll('.chip[data-mode]').forEach((c) => c.classList.toggle('on', c === chip));
      renderVideo();
      return;
    }
    const q = e.target.closest('.q[data-qi]');
    if (q && state.meta) {
      state.quality = (state.meta.video_qualities || [])[Number(q.dataset.qi)];
      renderVideo();
    }
  });
})();
