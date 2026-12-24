/* Spotify Desktop Mobile — Koshmarjk, KANC v1.0
 * https://github.com/Koshmarjk/spotify-desktop-mobile */
function install(css, viewport) {
  if (self !== top || location.hostname !== 'open.spotify.com') return;
  if (window.__sdEnsureCustomCss) return window.__sdEnsureCustomCss();
  const id = 'spotify-desktop-custom-css';
  const observer = new MutationObserver(ensure);
  function ensure() {
    observer.disconnect();
    observer.observe(document, {childList:true});
    const root = document.documentElement;
    if (!root) return;
    observer.observe(root, {childList:true});
    const head = document.head;
    const host = head || root;
    let style = document.getElementById(id);
    if (!style) {
      style = document.createElement('style');
      style.id = id;
    }
    if (style.textContent !== css) style.textContent = css;
    if (style.parentNode !== host) host.appendChild(style);
    observer.observe(style, {childList:true, characterData:true, subtree:true});
    if (!head) return;
    let metas = head.querySelectorAll('meta[name="viewport" i]');
    if (!metas.length) {
      const meta = document.createElement('meta');
      meta.name = 'viewport';
      head.appendChild(meta);
      metas = [meta];
    }
    for (const meta of metas) {
      if (meta.content !== viewport) meta.content = viewport;
      observer.observe(meta, {attributes:true, attributeFilter:['content','name']});
    }
    observer.observe(head, {childList:true});
  }
  window.__sdEnsureCustomCss = ensure;
  ensure();
}
