/** Small reusable view primitives shared by PocketRemote's library pages. */
export const $ = (id) => document.getElementById(id);
export const icon = (name) => `<svg aria-hidden="true"><use href="#i-${name}"></use></svg>`;
export function setStatus(message, kind = '') {
  const node = $('statusMessage');
  if (!node) return;
  node.textContent = message || '';
  node.classList.toggle('error', kind === 'error');
}
export function formatBytes(bytes = 0) {
  if (!Number.isFinite(Number(bytes)) || Number(bytes) < 0) return '—';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let value = Number(bytes), unit = 0;
  while (value >= 1024 && unit < units.length - 1) { value /= 1024; unit++; }
  return `${value.toFixed(unit === 0 || value >= 100 ? 0 : 1)} ${units[unit]}`;
}
export function escapeHtml(value = '') {
  return String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}
export function humanKind(kind) { return ({dir:'Folder',audio:'Audio',video:'Video',image:'Image',file:'File'})[kind] || 'File'; }
