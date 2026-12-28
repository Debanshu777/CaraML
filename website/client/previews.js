// Stills and their text equivalents are always available. Download a clip only
// after the reader reaches it. Keep one local URL per small recording so that
// seeking works even on static preview servers without byte-range support.
const sources = new Map();
function source(url) {
  if (!sources.has(url)) {
    sources.set(url, fetch(url).then(response => {
      if (!response.ok) throw new Error('Preview unavailable');
      return response.blob();
    }).then(blob => URL.createObjectURL(blob)).catch(error => {
      sources.delete(url);
      throw error;
    }));
  }
  return sources.get(url);
}

export function createPreviews(hero, reduced) {
  const supported = document.createElement('video').canPlayType('video/mp4; codecs="avc1.42E01E"');
  const enabled = () => supported && !reduced.matches && !navigator.connection?.saveData &&
    !document.hidden && !hero.classList.contains('paused');

  function attach(host, url, ready, failed) {
    const clip = document.createElement('video');
    clip.className = 'clip';
    clip.muted = clip.playsInline = clip.inert = true;
    clip.setAttribute('aria-hidden', 'true');
    clip.addEventListener('error', failed, { once: true });
    host.append(clip);
    source(url).then(src => {
      if (!clip.isConnected) return;
      clip.src = src;
      ready(clip);
    }).catch(failed);
    return clip;
  }

  const comparison = document.querySelector('.comparison');
  const replay = document.querySelector('.play-creation');
  const graph = document.querySelector('.graph-screen');
  const image = document.querySelector('#screen-images');
  const chat = document.querySelector('#screen-chat');
  const flight = document.querySelector('.flight .screen');
  const seen = new Set();
  let playing;
  function stop(host) {
    seen.add(host);
    const clip = host.querySelector('.clip');
    if (!clip) return;
    clip.pause();
    clip.remove();
    if (host === comparison) replay.textContent = 'Play image creation';
    playing = null;
  }
  function play(host, url, requested = false) {
    if (playing) stop(playing);
    seen.add(host);
    if (!url || (!requested && !enabled())) return;
    playing = host;
    if (host === comparison) replay.textContent = 'Stop image preview';
    const finish = () => { if (clip.isConnected) stop(host); };
    const clip = attach(host, url, video => {
      video.addEventListener('playing', () => { video.style.opacity = 1; }, { once: true });
      video.addEventListener('ended', finish, { once: true });
      video.play().catch(finish);
    }, finish);
  }
  replay.hidden = !supported;
  replay.addEventListener('click', () => {
    if (playing === comparison) stop(comparison);
    else play(comparison, image.dataset.src, true);
  });
  if ('IntersectionObserver' in window) {
    const observer = new IntersectionObserver(entries => {
      for (const { target, isIntersecting, intersectionRatio } of entries) {
        if (!isIntersecting && playing === target) stop(target);
        if (intersectionRatio < .45 || seen.has(target) || !enabled()) continue;
        if (target === graph) play(graph, document.querySelector('.topic[aria-pressed=true]').dataset.src);
        if (target === comparison) play(comparison, image.dataset.src);
      }
    }, { threshold: [0, .45] });
    for (const host of [comparison, graph, chat, image]) observer.observe(host);
  }

  // Coalesce scroll events during decoding. Once a seek finishes, go directly
  // to the newest requested frame, including when the reader reverses direction.
  let scrub;
  let position = 0;
  function seek() {
    if (!scrub || !position || scrub.seeking || scrub.readyState < 2) return;
    const time = Math.min(1, Math.max(0, (position - .12) / .8)) * (scrub.duration - .05);
    if (Math.abs(time - scrub.currentTime) > .035) scrub.currentTime = time;
    scrub.style.opacity = Math.max(0, Math.min(1, (position - .03) * 8, (1 - position) * 12));
  }
  function travel(progress) {
    if (progress <= .02 || progress >= 1 || chat.getAttribute('aria-hidden') === 'true' || !enabled()) {
      position = 0;
      if (scrub) scrub.style.opacity = 0;
      return;
    }
    position = progress;
    if (!scrub) {
      scrub = attach(flight, chat.dataset.src, video => {
        video.addEventListener('loadeddata', seek);
        video.addEventListener('seeked', seek);
      }, () => { scrub.remove(); scrub = null; });
    }
    seek();
  }
  function pause() {
    if (playing) stop(playing);
    travel(0);
  }
  reduced.addEventListener('change', pause);
  document.addEventListener('visibilitychange', () => { if (document.hidden) pause(); });
  return { play, stop, travel, pause };
}
