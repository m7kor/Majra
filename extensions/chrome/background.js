'use strict';
const api = globalThis.browser || globalThis.chrome;
const MENU_ID = 'majra-send-to-app';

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
      api.action.setBadgeBackgroundColor({ color: color || '#10b981' });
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
if (api.runtime && api.runtime.onInstalled) api.runtime.onInstalled.addListener(makeMenu);
if (api.contextMenus && api.contextMenus.onClicked) {
  api.contextMenus.onClicked.addListener(async (info) => {
    if (info.menuItemId !== MENU_ID) return;
    let url = info.linkUrl || info.srcUrl || info.pageUrl || '';
    if (!/^https?:\/\//i.test(url) && info.selectionText) {
      const m = String(info.selectionText).match(/https?:\/\/[^\s<>"']+/i);
      if (m) url = m[0];
    }
    if (!/^https?:\/\//i.test(url)) { setBadge('!', '#ef4444'); return; }
    const stored = await storageGet(['apiUrl', 'pairingKey']);
    const apiUrl = (stored.apiUrl || 'http://127.0.0.1:54321').replace(/\/+$/, '');
    const key = stored.pairingKey || '';
    if (!key) { setBadge('!', '#ef4444'); return; }
    try {
      const res = await fetch(apiUrl + '/api/download', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Majra-Client': 'extension', 'X-Majra-Pairing': key },
        body: JSON.stringify({ url, title: url, channel: 'Browser extension' })
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok && !data.error) {
        setBadge('✓', '#10b981');
      } else {
        setBadge('!', '#ef4444');
      }
    } catch (e) {
      setBadge('!', '#ef4444');
    }
    setTimeout(() => setBadge('', '#10b981'), 3500);
  });
}
