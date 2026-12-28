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

export function createPreviews(hero, reduced, compact) {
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

  const gallery = document.querySelector('.gallery');
  const slides = gallery.querySelector('.slides');
  const panels = [slides, ...gallery.querySelectorAll('.panel')];
  const chapters = Array.from(document.querySelector('.chapters').children);
  const downloads = gallery.querySelector('.pocket');
  const creation = gallery.querySelector('.creation-screen');
  const graph = gallery.querySelector('.graph-screen');
  const privateScreen = gallery.querySelector('.private-screen');
  const tap = graph.querySelector('.tap');
  const chat = document.querySelector('#screen-chat');
  const flight = document.querySelector('.flight .screen');
  const seen = new Set();
  const replays = new Map([
    [downloads, document.querySelector('.play-downloads')],
    [creation, document.querySelector('.play-creation')],
  ]);
  creation.dataset.src = document.querySelector('#screen-images').dataset.src;
  let playing;
  function stop(host) {
    seen.add(host);
    if (host !== playing) return;
    const clip = host.querySelector('.clip');
    clip.pause();
    clip.remove();
    if (clip.dataset.poster) {
      const still = host.querySelector('img');
      if (still.getAttribute('src') !== clip.dataset.poster) still.src = clip.dataset.poster;
    }
    if (host === graph) tap.getAnimations().forEach(animation => animation.cancel());
    const button = replays.get(host);
    if (button) button.textContent = button.dataset.label;
    playing = null;
  }
  function play(host, url, requested = false, poster) {
    if (playing) stop(playing);
    seen.add(host);
    const still = host.querySelector('img');
    if (!url || (!requested && !enabled())) {
      if (poster) still.src = poster;
      return;
    }
    playing = host;
    const button = replays.get(host);
    if (button) button.textContent = host === creation ? 'Stop image preview' : 'Stop search';
    const finish = () => {
      if (!clip.isConnected) return;
      stop(host);
    };
    const clip = attach(host, url, video => {
      video.addEventListener('playing', () => {
        video.style.opacity = 1;
        if (poster) still.src = poster;
        if (host === graph) {
          tap.animate([
            { opacity: 0, scale: 1.5 }, { opacity: 1, scale: .8 }, { opacity: 0, scale: 1.7 },
          ], { duration: 480, delay: 1190 });
        }
      }, { once: true });
      video.addEventListener('ended', finish, { once: true });
      video.play().catch(finish);
    }, finish);
    if (poster) clip.dataset.poster = poster;
  }
  function topic(button) {
    const index = button ? Array.from(button.parentElement.children).indexOf(button) : 1;
    tap.style.left = index % 2 ? '64%' : '36%';
    tap.style.top = index < 2 ? '41%' : '54%';
    play(graph, (button || document.querySelector('[aria-controls="chats-botany"]')).dataset.src,
      false, button?.dataset.poster);
  }
  function preview(host, requested) {
    if (host === graph) topic();
    else play(host, host.dataset.src, requested, host.querySelector('img').dataset.end);
  }
  for (const [host, button] of replays) {
    button.hidden = !supported;
    button.dataset.label = button.textContent;
    button.addEventListener('click', () => {
      if (playing === host) stop(host);
      else preview(host, true);
    });
  }

  // Use the middle of the readable area below the header and sticky phone.
  // Read layout only when it changes. Passing through a chapter while jumping
  // to an anchor shouldn't download a movie.
  document.documentElement.classList.add('enhanced');
  const links = Array.from(document.querySelectorAll('#navigation a[href^="#"]'));
  let starts, end, inset, step, autoplay;
  function update() {
    activate(scrollY >= end ? -1 : starts.findLastIndex(top => scrollY >= top));
  }
  function activate(next) {
    if (step === next) return;
    step = next;
    clearTimeout(autoplay);
    if (playing) stop(playing);
    for (const link of links) {
      if (link.hash === (step === 0 ? '#features' : '#' + chapters[step]?.id)) link.setAttribute('aria-current', 'location');
      else link.removeAttribute('aria-current');
    }
    const host = panels[step] || slides;
    gallery.dataset.step = Math.max(0, step);
    slides.inert = host !== slides;
    for (const panel of panels.slice(1)) panel.classList.toggle('active', panel === host);
    if (host === slides) return;
    const still = host.querySelector('img');
    if (!still.hasAttribute('src')) {
      still.src = host === privateScreen && !enabled() ? still.dataset.end : still.dataset.poster;
    }
    autoplay = setTimeout(() => {
      if (!seen.has(host) && enabled()) preview(host, false);
    }, 220);
  }
  function measure() {
    const bar = document.querySelector('.masthead').offsetHeight;
    inset = bar + (compact.matches ? gallery.offsetHeight : 0);
    const middle = (innerHeight + inset) / 2;
    const top = gallery.parentElement.getBoundingClientRect().top + scrollY;
    starts = chapters.map(section => top + section.offsetTop - middle);
    end = top + gallery.parentElement.offsetHeight - bar;
    update();
  }
  function focusChapter(index, target) {
    // Moving a pressed control between pointerdown and click loses the tap.
    // Keep keyboard focus clear of the header and sticky phone.
    if (target.matches(':active')) return;
    update();
    const rect = target.getBoundingClientRect();
    if (index !== step || rect.top < inset || rect.bottom > innerHeight) {
      target.scrollIntoView({ block: 'center', behavior: 'instant' });
      if (step !== index) {
        const bottom = starts[index + 1] ?? end;
        scrollTo({ top: Math.max(starts[index] + 1, Math.min(bottom - 1, scrollY)), behavior: 'instant' });
      }
      update();
    }
  }
  slides.addEventListener('focusin', () => {
    if (step !== 0 || gallery.getBoundingClientRect().top > document.querySelector('.masthead').offsetHeight + 1) {
      gallery.parentElement.scrollIntoView({ behavior: 'instant', block: 'start' });
      update();
    }
  });
  chapters.forEach((section, i) => {
    section.addEventListener('focusin', event => focusChapter(i, event.target));
    section.addEventListener('pointerdown', event => {
      if (event.target.closest('button, input, [data-preview]')) activate(i);
    });
  });
  window.addEventListener('scroll', update, { passive: true });
  window.addEventListener('resize', measure);
  window.addEventListener('pageshow', measure);
  const layout = new ResizeObserver(measure);
  for (const element of [hero, gallery, ...chapters]) layout.observe(element);
  measure();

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
    clearTimeout(autoplay);
    if (playing) stop(playing);
    travel(0);
  }
  reduced.addEventListener('change', pause);
  document.addEventListener('visibilitychange', () => { if (document.hidden) pause(); });
  return { play, stop, topic, travel, pause };
}
