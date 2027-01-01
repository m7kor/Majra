'use strict';
const api = globalThis.browser || globalThis.chrome;
const MENU_ID = 'majra-send-to-app';
const SUPPORTED_HOSTS = ['youtube.com', 'youtu.be', 'tiktok.com', 'instagram.com', 'twitter.com', 'x.com', 'fxtwitter.com', 'vxtwitter.com', 't.co'];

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
function setBadge(text, color) {
  try {
    if (api.action && api.action.setBadgeText) {
      const maybe = api.action.setBadgeText({ text });
      if (maybe && maybe.catch) maybe.catch(() => {});
      const c = api.action.setBadgeBackgroundColor({ color: color || '#10b981' });
      if (c && c.catch) c.catch(() => {});
    }
  } catch (e) {}
}
function makeMenu() {
  try {
    const maybe = api.contextMenus.create({
      id: MENU_ID,
      title: 'إرسال إلى مَجْرَى',
      contexts: ['link', 'page', 'video', 'audio', 'selection']
    });
    if (maybe && maybe.catch) maybe.catch(() => {});
  } catch (e) {}
}
if (api.runtime && api.runtime.onInstalled) api.runtime.onInstalled.addListener(() => { makeMenu(); setBadge('', '#10b981'); });

async function sendToMajra(url) {
  if (!isSupportedUrl(url)) { setBadge('!', '#ef4444'); return false; }
  const stored = await storageGet(['apiUrl', 'pairingKey']);
  const apiUrl = String(stored.apiUrl || 'http://127.0.0.1:54321').replace(/\/+$/, '');
  const key = stored.pairingKey || '';
  if (!key) { setBadge('!', '#ef4444'); return false; }
  try {
    const res = await fetch(apiUrl + '/api/download', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Majra-Client': 'extension', 'X-Majra-Pairing': key },
      body: JSON.stringify({ url, title: url, channel: 'Browser extension' })
    });
    const data = await res.json().catch(() => ({}));
    const ok = res.ok && !data.error;
    setBadge(ok ? '✓' : '!', ok ? '#10b981' : '#ef4444');
    return ok;
  } catch (e) {
    setBadge('!', '#ef4444');
    return false;
  }
}

if (api.contextMenus && api.contextMenus.onClicked) {
  api.contextMenus.onClicked.addListener(async (info) => {
    if (info.menuItemId !== MENU_ID) return;
    let url = info.linkUrl || info.srcUrl || info.pageUrl || '';
    if (!isSupportedUrl(url) && info.selectionText) {
      const m = String(info.selectionText).match(/https?:\/\/[^\s<>"']+/i);
      if (m) url = m[0];
    }
    if (!isSupportedUrl(url)) { setBadge('!', '#ef4444'); setTimeout(() => setBadge('', '#10b981'), 3000); return; }
    await sendToMajra(url);
    setTimeout(() => setBadge('', '#10b981'), 3500);
  });
}

if (api.runtime && api.runtime.onMessage) {
  api.runtime.onMessage.addListener((message, sender, sendResponse) => {
    if (message && message.type === 'majra-quick-send') {
      sendToMajra(message.url).then((ok) => { try { sendResponse({ ok }); } catch (e) {} });
      return true;
    }
    return false;
  });
}
