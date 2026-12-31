import { $, icon, setStatus, formatBytes, escapeHtml, humanKind } from './library-ui.js';

const storedPreferences = (() => { try { return JSON.parse(localStorage.getItem('pocketremote-library-preferences') || '{}'); } catch { return {}; } })();
const state = { token:'', path:[], items:[], filter:'all', view:storedPreferences.view === 'list' ? 'list' : 'grid', queue:[], queueIndex:0, autoplay:storedPreferences.autoplay !== false, showSizes:storedPreferences.showSizes !== false, authMode:'pin' };
let hostHealth = { checked:false, online:false, version:'' };
function savePreferences() {
  try { localStorage.setItem('pocketremote-library-preferences', JSON.stringify({view:state.view,autoplay:state.autoplay,showSizes:state.showSizes})); } catch { /* Private browsing may disable local preference storage. */ }
}
const kinds = { all:['dir','audio','video','image','file'], audio:['audio'], video:['video'], image:['image'], file:['file'] };
const mediaExtensions = { audio:new Set(['.mp3','.m4a','.ogg','.opus','.flac','.wav','.aac','.aiff','.wma']), video:new Set(['.mp4','.m4v','.mov','.webm','.mkv','.avi','.mpeg','.mpg','.3gp']), image:new Set(['.jpg','.jpeg','.png','.gif','.webp','.avif','.bmp','.heic','.svg']), };
const extension = name => { const i = name.lastIndexOf('.'); return i > 0 ? name.slice(i).toLowerCase() : ''; };
const joinPath = (base, name) => [...base, name].join('/');
const currentPath = () => state.path.join('/');
const classify = item => {
  if (item.kind === 'dir') return 'dir';
  const ext = extension(item.name);
  for (const kind of ['audio','video','image']) if (mediaExtensions[kind].has(ext)) return kind;
  return item.kind || 'file';
};
async function api(url, options = {}) {
  const headers = new Headers(options.headers || {});
  if (state.token) headers.set('X-Session-Token', state.token);
  if (options.body && typeof options.body === 'object' && !(options.body instanceof Blob)) {
    headers.set('Content-Type','application/json'); options.body = JSON.stringify(options.body);
  }
  let response;
  try {
    response = await fetch(url, {...options, headers});
  } catch {
    throw new Error(`Cannot reach ${location.host}. Check that PocketRemote is running, the port is correct, and this device is on the same network.`);
  }
  if (!response.ok) {
    const raw = await response.text().catch(() => '');
    const detail = raw.slice(0,220) || `Request failed (${response.status})`;
    if (response.status === 429) throw new Error('Too many attempts. Wait a minute and try again.');
    const isSignIn = url.startsWith('/api/login') || url.startsWith('/api/pair');
    if (response.status === 401 && state.token && !isSignIn && !/administrator|permission/i.test(raw)) {
      expireSession('Session expired. Sign in again.');
      throw new Error('Session expired. Sign in again.');
    }
    throw new Error(detail);
  }
  const type = response.headers.get('content-type') || '';
  return type.includes('application/json') ? response.json() : response;
}
async function fileTicket(path) { return (await api(`/api/library/ticket?path=${encodeURIComponent(path)}`, {method:'POST'})).url; }
function updateConnectionUi() {
  const pill = document.querySelector('.status-pill');
  const label = $('connectionState');
  pill.classList.remove('online', 'connecting');
  if (state.token) {
    pill.classList.add('online');
    label.textContent = 'Library connected';
    pill.title = `Connected to ${location.host}`;
  } else if (!hostHealth.checked) {
    pill.classList.add('connecting');
    label.textContent = 'Checking host…';
    pill.title = `Checking ${location.host}`;
  } else if (hostHealth.online) {
    pill.classList.add('online');
    label.textContent = hostHealth.version ? `Host online · v${hostHealth.version}` : 'Host online';
    pill.title = `Host reachable at ${location.host}`;
  } else {
    label.textContent = 'Host unreachable';
    pill.title = `Cannot reach PocketRemote at ${location.host}`;
  }
}
function setConnected(connected) {
  if (!connected) state.token = '';
  updateConnectionUi();
}
async function refreshHostHealth() {
  try {
    const response = await fetch('/api/health', { cache:'no-store' });
    if (!response.ok) throw new Error(String(response.status));
    const data = await response.json();
    hostHealth = { checked:true, online:true, version:data.version || '' };
  } catch {
    hostHealth = { checked:true, online:false, version:'' };
  }
  updateConnectionUi();
}
function updateCredentialHint() {
  const hint = $('credentialHint');
  if (!hint) return;
  if (state.authMode === 'pair') {
    hint.textContent = 'Enter the 6-digit code shown on the host. Pairing codes expire after 120 seconds.';
    hint.classList.remove('warning');
    return;
  }
  const length = $('pin').value.length;
  if (length === 0) {
    hint.textContent = 'Use the host PIN configured on your device. A 12+ character PIN is recommended.';
    hint.classList.remove('warning');
  } else if (length < 12) {
    hint.textContent = `${length} character${length === 1 ? '' : 's'} entered — any valid host PIN works, but 12+ characters is recommended.`;
    hint.classList.add('warning');
  } else {
    hint.textContent = `${length} characters · PIN length looks good.`;
    hint.classList.remove('warning');
  }
}
function expireSession(message) {
  state.token = '';
  state.path = [];
  state.items = [];
  $('libraryPanel').hidden = true;
  $('authPanel').hidden = false;
  $('pin').value = '';
  $('playerDock').hidden = true;
  $('player').pause();
  $('player').removeAttribute('src');
  $('authError').textContent = message;
  setStatus(message, 'error');
  updateCredentialHint();
  updateConnectionUi();
  refreshHostHealth();
}
function renderBreadcrumbs() {
  const node = $('breadcrumbs'); node.replaceChildren();
  const root = document.createElement('button'); root.textContent = 'Shared library'; root.disabled = state.path.length === 0; root.addEventListener('click', () => navigate([])); node.append(root);
  state.path.forEach((part, i) => {
    const sep = document.createElement('span'); sep.textContent = '/'; node.append(sep);
    const crumb = document.createElement('button'); crumb.textContent = part; crumb.disabled = i === state.path.length - 1; crumb.addEventListener('click', () => navigate(state.path.slice(0, i + 1))); node.append(crumb);
  });
  $('up').disabled = state.path.length === 0;
  $('folderTitle').textContent = state.path.at(-1) || 'Shared folder';
  $('folderSub').textContent = `${state.items.length} item${state.items.length === 1 ? '' : 's'} in this folder`;
}
async function load() {
  setStatus('Loading shared folder…');
  const data = await api(`/api/library?path=${encodeURIComponent(currentPath())}`);
  state.items = data.items.map(item => ({...item, kind:classify(item)}));
  renderBreadcrumbs(); renderItems(); setStatus('');
}
async function navigate(path) { state.path = path; $('find').value = ''; try { await load(); } catch (error) { setStatus(error.message,'error'); } }
function updateCounts() {
  const counts = {all:state.items.length,audio:0,video:0,image:0,file:0};
  state.items.forEach(item => { if (counts[item.kind] !== undefined) counts[item.kind]++; });
  for (const [key,value] of Object.entries(counts)) $(`count${key[0].toUpperCase()}${key.slice(1)}`).textContent = value;
}
function makeCard(item) {
  const card = document.createElement('article'); card.className = 'file-card';
  const path = joinPath(currentPath(), item.name), kind = item.kind;
  const title = escapeHtml(item.name);
  const glyph = kind === 'dir' ? 'folder' : kind === 'audio' ? 'audio' : kind === 'video' ? 'video' : kind === 'image' ? 'image' : 'file';
  const main = document.createElement('button'); main.className = 'file-card-main'; main.setAttribute('aria-label', `${kind === 'dir' ? 'Open folder' : kind === 'audio' ? 'Play' : kind === 'video' ? 'Play video' : kind === 'image' ? 'Preview image' : 'Download'} ${item.name}`);
  main.innerHTML = `<span class="file-art ${kind}">${icon(glyph)}</span><span class="file-copy"><strong>${title}</strong><small>${humanKind(kind)}</small></span>`;
  main.addEventListener('click', () => openItem(item,path));
  const meta = document.createElement('div'); meta.className = 'file-meta';
  const size = document.createElement('span'); size.textContent = state.showSizes && kind !== 'dir' ? formatBytes(item.size) : humanKind(kind);
  const label = document.createElement('span'); label.textContent = kind === 'dir' ? 'OPEN FOLDER' : kind.toUpperCase(); meta.append(size,label);
  const actions = document.createElement('div'); actions.className = 'file-actions';
  if (kind === 'dir') {
    const open = document.createElement('button'); open.textContent = 'Open folder'; open.addEventListener('click', () => navigate([...state.path,item.name])); actions.append(open);
  } else {
    if (kind === 'audio' || kind === 'video') { const play = document.createElement('button'); play.textContent = kind === 'audio' ? 'Play' : 'Watch'; play.addEventListener('click', () => openItem(item,path)); actions.append(play); }
    if (kind === 'image') { const preview = document.createElement('button'); preview.textContent = 'Preview'; preview.addEventListener('click', () => openItem(item,path)); actions.append(preview); }
    const download = document.createElement('button'); download.textContent = 'Download'; download.addEventListener('click', async () => { try { location.href = await fileTicket(path); } catch (error) { setStatus(error.message,'error'); } }); actions.append(download);
  }
  const rename = document.createElement('button'); rename.textContent = 'Rename'; rename.addEventListener('click', async () => {
    const nextName = prompt('Enter the new name:', item.name); if (!nextName || nextName === item.name) return;
    try { await api('/api/library/rename', {method:'POST', body:{source:path, destination:joinPath(currentPath(),nextName)}}); setStatus('Item renamed.'); await load(); }
    catch (error) { setStatus(error.message,'error'); }
  }); actions.append(rename);
  const remove = document.createElement('button'); remove.textContent = 'Delete'; remove.addEventListener('click', async () => {
    if (item.kind === 'dir') { setStatus('Folders cannot be deleted recursively. Open the folder and remove its files first.','error'); return; }
    if (!confirm(`Delete “${item.name}” from the shared library? This cannot be undone.`)) return;
    try { await api(`/api/library/file?path=${encodeURIComponent(path)}`, {method:'DELETE'}); setStatus('File deleted.'); await load(); }
    catch (error) { setStatus(error.message,'error'); }
  }); actions.append(remove);
  card.append(main,meta,actions); return card;
}
function renderItems() {
  updateCounts(); const query = $('find').value.trim().toLocaleLowerCase();
  const visible = state.items.filter(item => kinds[state.filter].includes(item.kind) && item.name.toLocaleLowerCase().includes(query));
  const grid = $('fileGrid'); grid.classList.toggle('list-view',state.view === 'list'); grid.replaceChildren(...visible.map(makeCard));
  $('emptyState').hidden = visible.length !== 0;
  if (!visible.length) {
    $('emptyTitle').textContent = query ? 'No matching files' : state.filter !== 'all' ? `No ${state.filter} files here` : 'This folder is empty';
    $('emptyCopy').textContent = query ? 'Try a different search or clear the filter.' : 'Add files to the configured shared folder on your host, or upload files here.';
  }
  $('folderSub').textContent = `${state.items.length} item${state.items.length === 1 ? '' : 's'} · ${visible.length} shown`;
}
async function openItem(item,path) {
  try {
    if (item.kind === 'dir') { await navigate([...state.path,item.name]); return; }
    const url = await fileTicket(path);
    if (item.kind === 'audio') {
      state.queue = state.items.filter(x => x.kind === 'audio').map(x => joinPath(currentPath(),x.name)); state.queueIndex = state.queue.indexOf(path); await playTrack(state.queueIndex); return;
    }
    if (item.kind === 'video') { showPreview('video', item.name, url); return; }
    if (item.kind === 'image') { showPreview('image', item.name, url); return; }
    location.href = url;
  } catch (error) { setStatus(error.message,'error'); }
}
function showPreview(type,name,url) {
  let dialog = $('previewDialog');
  if (!dialog) {
    dialog = document.createElement('dialog'); dialog.id = 'previewDialog'; dialog.className = 'settings-dialog preview-dialog';
    dialog.innerHTML = '<form method="dialog" class="dialog-head"><div><p class="eyebrow">MEDIA PREVIEW</p><h2 id="previewTitle"></h2></div><button class="icon-button" aria-label="Close preview">×</button></form><div id="previewContent" class="preview-content"></div>';
    document.body.append(dialog);
  }
  $('previewTitle').textContent = name; const content = $('previewContent'); content.replaceChildren();
  const media = document.createElement(type); media.src = url; media.controls = type === 'video'; media.alt = type === 'image' ? name : ''; media.className = 'preview-media'; content.append(media); dialog.showModal();
}
async function playTrack(index) {
  if (index < 0 || index >= state.queue.length) return;
  try {
    state.queueIndex = index; const path = state.queue[index], name = path.split('/').at(-1); const url = await fileTicket(path);
    $('player').src = url; $('nowTitle').textContent = name; $('nowSubtitle').textContent = `Track ${index + 1} of ${state.queue.length}`; $('playerDock').hidden = false;
    try { await $('player').play(); } catch { setStatus('Track ready. Press play in the player controls.'); }
  } catch (error) { setStatus(error.message, 'error'); }
}
function disconnect() { state.token = ''; state.path = []; state.items = []; $('libraryPanel').hidden = true; $('authPanel').hidden = false; $('pin').value = ''; $('authError').textContent = ''; $('playerDock').hidden = true; $('player').pause(); $('player').removeAttribute('src'); setConnected(false); updateCredentialHint(); refreshHostHealth(); setStatus('Session disconnected.'); }
async function signIn(event) {
  event.preventDefault(); $('authError').textContent = ''; const value = $('pin').value.trim(); const isCode = state.authMode === 'pair'; const button = $('loginForm button[type=submit]'); const originalLabel = button.textContent;
  if (isCode && !/^\d{6}$/.test(value)) { $('authError').textContent = 'Enter the 6-digit pairing code shown on the host.'; return; }
  if (!isCode && !value) { $('authError').textContent = 'Enter the host PIN to continue.'; return; }
  button.disabled = true; button.textContent = 'Connecting…';
  try {
    const result = await api(isCode ? '/api/pair' : '/api/login', {method:'POST',body:{[isCode ? 'code' : 'pin']:value,device:'PocketRemote Library'}});
    state.token = result.token;
    await load();
    $('authPanel').hidden = true; $('libraryPanel').hidden = false; $('pin').value = ''; setConnected(true);
  } catch (error) {
    $('authError').textContent = error.message;
    if (state.token) { expireSession(error.message); } else { setConnected(false); }
  }
  finally { button.disabled = false; button.textContent = originalLabel; }
}
$('loginForm').addEventListener('submit',signIn);
document.querySelectorAll('[data-auth-mode]').forEach(button => button.addEventListener('click', () => { state.authMode = button.dataset.authMode; $('authError').textContent = ''; document.querySelectorAll('[data-auth-mode]').forEach(x => x.classList.toggle('selected',x === button)); $('credentialLabel').textContent = state.authMode === 'pair' ? 'One-time pairing code' : 'Host PIN'; $('pin').type = state.authMode === 'pair' ? 'text' : 'password'; $('pin').inputMode = state.authMode === 'pair' ? 'numeric' : 'text'; $('pin').autocomplete = state.authMode === 'pair' ? 'one-time-code' : 'current-password'; $('pin').placeholder = state.authMode === 'pair' ? 'Enter 6-digit code' : 'Enter host PIN'; $('pin').maxLength = state.authMode === 'pair' ? 6 : 128; $('pin').value = ''; updateCredentialHint(); $('pin').focus(); }));
$('pin').addEventListener('input', () => { if (state.authMode === 'pair') $('pin').value = $('pin').value.replace(/\D/g, '').slice(0,6); updateCredentialHint(); });
$('find').addEventListener('input',renderItems);
$('up').addEventListener('click',() => navigate(state.path.slice(0,-1)));
$('refresh').addEventListener('click',() => load().catch(e => setStatus(e.message,'error')));
$('file').addEventListener('change', uploadFiles); $('emptyFile').addEventListener('change', uploadFiles);
$('newFolder').addEventListener('click', async () => { const name = prompt('New folder name:'); if (!name || !name.trim()) return; try { await api('/api/library/folder', {method:'POST', body:{path:joinPath(currentPath(),name.trim())}}); setStatus('Folder created.'); await load(); } catch (error) { setStatus(error.message,'error'); } });
async function uploadFiles(event) {
  const input = event.currentTarget, files = [...(input.files || [])]; if (!files.length) return;
  try {
    for (let i=0;i<files.length;i++) {
      const file = files[i]; setStatus(`Uploading ${i+1}/${files.length}: ${file.name}`);
      await api(`/api/library/file?path=${encodeURIComponent(joinPath(currentPath(),file.name))}`,{method:'PUT',body:file,headers:{'Content-Type':'application/octet-stream'}});
    }
    setStatus(`${files.length} file${files.length === 1 ? '' : 's'} uploaded.`); await load();
  } catch (error) { setStatus(error.message,'error'); }
  finally { input.value = ''; }
}
document.querySelectorAll('[data-filter]').forEach(button => button.addEventListener('click',() => {state.filter = button.dataset.filter; document.querySelectorAll('[data-filter]').forEach(x => x.classList.toggle('selected',x === button)); renderItems();}));
document.querySelectorAll('[data-view]').forEach(button => button.addEventListener('click',() => {state.view = button.dataset.view; document.querySelectorAll('[data-view]').forEach(x => x.classList.toggle('selected',x === button)); renderItems();}));
$('settingsOpen').addEventListener('click',() => $('settingsDialog').showModal());
$('autoplaySetting').checked = state.autoplay; $('sizeSetting').checked = state.showSizes; $('viewSetting').value = state.view;
$('autoplaySetting').addEventListener('change',event => {state.autoplay = event.target.checked; savePreferences();});
$('viewSetting').addEventListener('change',event => {state.view = event.target.value; document.querySelectorAll('[data-view]').forEach(x => x.classList.toggle('selected',x.dataset.view === state.view)); savePreferences(); renderItems();});
$('sizeSetting').addEventListener('change',event => {state.showSizes = event.target.checked; savePreferences(); renderItems();});
document.querySelectorAll('[data-view]').forEach(x => x.classList.toggle('selected',x.dataset.view === state.view));
$('disconnect').addEventListener('click',() => { $('settingsDialog').close(); disconnect(); });
$('player').addEventListener('ended',async() => { if (state.autoplay && state.queueIndex + 1 < state.queue.length) await playTrack(state.queueIndex+1); });
$('nextTrack').addEventListener('click',() => playTrack(state.queueIndex+1));
$('previousTrack').addEventListener('click',() => playTrack(Math.max(0,state.queueIndex-1)));
$('playerClose').addEventListener('click',() => { $('player').pause(); $('playerDock').hidden = true; });
updateCredentialHint();
updateConnectionUi();
refreshHostHealth();
setInterval(refreshHostHealth, 30000);
window.addEventListener('online', () => { refreshHostHealth(); });
window.addEventListener('offline', () => { updateConnectionUi(); });
