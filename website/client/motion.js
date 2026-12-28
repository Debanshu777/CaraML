// Only the timeline engine is needed. A passive scroll handler supplies progress.
import gsap from 'gsap/gsap-core';

export function startMotion({ header, hero, motion, reduced, compact, topics, planner, disguise, previews, setPreview, restorePreview }) {
  // Keep both endpoints in normal flow. Only the layer between them moves.
  // No scroll interception, timers or per-frame layout measurements.
  const pointer = matchMedia('(hover: hover) and (pointer: fine)');
  const handset = hero.querySelector('.handset');
  const catalog = document.querySelector('.catalog-stage');
  const stage = document.querySelector('.showcase');
  const flight = stage.querySelector('.flight');
  const transit = stage.querySelector('.transit');
  const welcome = flight.querySelector('.screen img');
  const arrival = flight.querySelector('.arrival');
  const ideas = Array.from(stage.querySelectorAll('.idea'));
  const ribbon = hero.querySelector('.ribbon');
  const stars = hero.querySelector('.constellation');
  const sky = hero.querySelector('.sky');
  const tour = document.querySelector('.tour');
  const dock = tour.querySelector('.dock');
  const halo = tour.querySelector('.halo');
  const comparison = document.querySelector('.comparison');
  const closing = document.querySelector('.closing');

  function ramp(value, from, to) {
    return Math.max(0, Math.min(1, (value - from) / (to - from)));
  }

  function smooth(t) {
    return t * t * (3 - 2 * t);
  }

  function center(element) {
    const rect = element.getBoundingClientRect();
    return { x: rect.left + rect.width / 2, y: rect.top + scrollY + rect.height / 2, width: rect.width };
  }

  let path;
  let frame;
  let dirty = true;
  let previous;
  let previousTrace;
  let previousClose;
  let previousCatalog;
  let active = false;

  function measure() {
    const origin = center(stage);
    const target = center(dock);
    const start = Math.max(0, origin.y - innerHeight * .55);
    // Both fragment navigation and centering a focused control must reach the
    // interactive phone. Account for the fixed header and scroll rounding.
    const bar = header.offsetHeight;
    const anchor = tour.getBoundingClientRect().top + scrollY - bar;
    const centered = target.y - (innerHeight + bar) / 2;
    path = {
      start,
      end: Math.max(start + 1, Math.min(anchor, centered) - 12),
      dx: target.x - origin.x,
      dy: target.y - origin.y,
      scale: target.width / origin.width,
      picture: center(comparison).y,
      graph: center(topics).y,
      close: center(closing).y,
      catalog: center(catalog).y,
    };
    dirty = false;
    previous = previousTrace = previousClose = previousCatalog = undefined;
  }

  // One normalized, reversible timeline. Dimensionless tracks survive a resize
  // without measuring transformed nodes or restarting the sequence.
  const state = {
    y: 0, cross: 0, turn: 0, screen: 0, lift: 0, show: 0, read: 0,
    fade: 0, hint: 1, scatter: 0, ink: 1, orbit: 0,
  };
  const journey = gsap.timeline({ paused: true, defaults: { ease: 'sine.inOut' } })
    .to(state, { y: 1, duration: 1, ease: 'none' }, 0)
    .to(state, { cross: 1, duration: .88 }, .06)
    .to(state, { turn: 1, duration: .46, ease: 'sine.out' }, 0)
    .to(state, { turn: 0, duration: .54, ease: 'sine.inOut' }, .46)
    .to(state, { orbit: 1, duration: .26 }, .18)
    .to(state, { orbit: 0, duration: .29 }, .51)
    .to(state, { screen: 1, duration: .31, ease: 'power2.inOut' }, .32)
    .to(state, { lift: 1, duration: .31 }, .22)
    .to(state, { show: 1, duration: .47, ease: 'power2.out' }, .53)
    .to(state, { read: 1, duration: .34 }, .48)
    .to(state, { fade: 1, duration: .68 }, .08)
    .to(state, { hint: 0, duration: .18 }, 0)
    .to(state, { scatter: 1, duration: .54 }, 0)
    .to(state, { ink: 0, duration: .34 }, .08);

  const display = { desktop: 0, phone: 0 };
  const catalogReveal = gsap.timeline({ paused: true })
    .to(display, { desktop: 1, duration: .82, ease: 'power2.out' })
    .to(display, { phone: 1, duration: .76, ease: 'sine.inOut' }, .24);

  const scatter = [[-135, -150], [135, -52], [-135, 125]];
  function travel(t) {
    journey.progress(t);
    previews.travel(t);
    const { cross, turn, screen, lift, show, read } = state;
    const roll = (compact.matches ? 6 : 8) * (1 - cross) - turn * 10;
    const tilt = (compact.matches ? -8 : -10) * (1 - cross) + turn * 27;
    // Linear vertical travel counters native scroll. Only the horizontal arc eases.
    flight.style.transform = 'translate3d(' + path.dx * cross + 'px,' + path.dy * state.y + 'px,0)' +
      ' scale(' + (1 + (path.scale - 1) * cross + .075 * turn) + ')' +
      ' perspective(85rem) rotateZ(' + roll + 'deg) rotateY(' + tilt + 'deg) rotateX(' + (1 - cross) * 4 + 'deg)';
    transit.style.opacity = state.orbit;
    transit.style.transform = 'translate3d(' + path.dx * cross + 'px,' + path.dy * state.y + 'px,0)' +
      ' rotate(' + (6 - t * 54) + 'deg) scale(' + (.75 + turn * .25) + ')';
    welcome.style.transform = 'translateX(' + -screen * 32 + '%)';
    arrival.style.opacity = 1;
    arrival.style.transform = 'translateX(' + (1 - screen) * 100 + '%)';
    if (t > .1 && previous <= .1) resetPointer();
    hero.style.setProperty('--headline', 1 - lift);
    hero.style.setProperty('--lift', -lift * 86 + 'px');
    hero.classList.toggle('exiting', t > .5);
    tour.classList.toggle('landed', t === 1);
    halo.style.transform = 'scale(' + (.48 + .52 * show) + ') rotate(' + (show - 1) * 46 + 'deg)';
    halo.style.opacity = show;
    tour.style.setProperty('--read', read);
    tour.style.setProperty('--rise', (1 - read) * 70 + 'px');
    hero.style.setProperty('--hint', state.hint);
    sky.style.opacity = 1 - state.fade;
    ribbon.style.transform = 'translateY(' + t * 22 + '%) scale(' + (1 + .28 * t) + ')';
    stars.style.rotate = -43 * t + 'deg';
    stars.style.scale = 1 + .64 * t;
    ideas.forEach((idea, index) => {
      const [x, y] = scatter[index];
      idea.style.transform = 'translate(' + x * state.scatter + '%, ' + y * state.scatter + '%) rotate(' + x * state.scatter * .32 + 'deg)';
      idea.style.opacity = state.ink;
    });
  }

  const growth = Array.from(topics.querySelectorAll('.topic'), button => ({ button, size: 0 }));
  const graphReveal = gsap.timeline({ paused: true })
    .to(growth, { size: 1, stagger: .095, duration: .57, ease: 'power2.out' }, .38);

  function draw() {
    frame = null;
    if (!active) return;
    if (dirty) measure();
    const t = ramp(scrollY, path.start, path.end);
    if (previous !== t) travel(t);
    previous = t;
    const trace = smooth(ramp(path.graph - scrollY, innerHeight * 1.18, innerHeight * .61));
    if (trace !== previousTrace) {
      previousTrace = trace;
      graphReveal.progress(trace);
      topics.style.setProperty('--trace', 1 - trace);
      for (const { button, size } of growth) {
        button.style.setProperty('--bloom', size);
        button.style.setProperty('--size', .62 + .38 * size);
      }
      topics.style.setProperty('--stack-y', (1 - trace) * 60 + 'px');
    }
    const finish = smooth(ramp(path.close - scrollY, innerHeight * 1.12, innerHeight * .62));
    if (finish !== previousClose) {
      previousClose = finish;
      closing.style.setProperty('--curl', (1 - finish) * 42 + '%');
      closing.style.setProperty('--turn', (finish - 1) * 30 + 'deg');
    }
    const depth = ramp(path.catalog - scrollY, innerHeight * 1.28, innerHeight * .55);
    if (depth !== previousCatalog) {
      previousCatalog = depth;
      catalogReveal.progress(depth);
      catalog.style.setProperty('--desktop-y', (1 - display.desktop) * 14 + '%');
      catalog.style.setProperty('--phone-y', (1 - display.phone) * 42 + '%');
      catalog.style.setProperty('--pitch', (1 - display.desktop) * 13 + 'deg');
      catalog.style.setProperty('--roll', (display.phone - 1) * 10 + 'deg');
    }
    const amount = smooth(ramp(path.picture - scrollY, innerHeight * .99, innerHeight * .51));
    setPreview(Math.round(94 - amount * 61));
  }

  function schedule() {
    if (!frame && active) frame = requestAnimationFrame(draw);
  }

  function relayout() {
    dirty = true;
    schedule();
  }

  function resetPointer() {
    handset.style.transform = '';
    for (const idea of ideas) idea.style.translate = '';
  }

  hero.addEventListener('pointermove', event => {
    if (!active || !pointer.matches || previous > .1 || event.pointerType === 'touch') return;
    const x = event.clientX / innerWidth - .5;
    const y = event.clientY / innerHeight - .5;
    handset.style.transform = 'perspective(70rem) rotateY(' + x * 15 + 'deg) rotateX(' + -y * 13 + 'deg)';
    ideas.forEach((idea, i) => {
      const distance = [39, -51, 66][i];
      idea.style.translate = x * distance + 'px ' + y * distance + 'px';
    });
  });
  hero.addEventListener('pointerleave', resetPointer);
  pointer.addEventListener('change', resetPointer);

  // Tabbing directly into the gallery should land the phone. Afterwards, focus
  // can stay in the gallery while the reader scrolls back to the welcome screen.
  dock.addEventListener('focusin', () => {
    if (active && !tour.classList.contains('landed')) {
      dock.scrollIntoView({ block: 'center', behavior: 'instant' });
    }
  });

  function syncMotion() {
    active = !reduced.matches && !hero.classList.contains('paused');
    document.documentElement.classList.toggle('kinetic', active);
    resetPointer();
    if (active) {
      dirty = true;
      draw();
    } else {
      for (const element of [flight, transit, welcome, arrival, halo, ribbon, stars, sky, ...ideas]) element.removeAttribute('style');
      previews.pause();
      restorePreview();
    }
  }
  motion.hidden = false;
  motion.addEventListener('click', () => {
    const paused = hero.classList.toggle('paused');
    motion.setAttribute('aria-label', paused ? 'Play animations' : 'Pause animations');
    syncMotion();
  });
  reduced.addEventListener('change', syncMotion);
  window.addEventListener('scroll', schedule, { passive: true });
  window.addEventListener('resize', relayout);
  window.addEventListener('pageshow', relayout);
  if ('ResizeObserver' in window) {
    const observer = new ResizeObserver(relayout);
    for (const el of [hero, tour, dock, comparison, topics, catalog, document.body]) observer.observe(el);
  }
  if ('IntersectionObserver' in window) {
    const unveil = new IntersectionObserver(entries => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        entry.target.classList.remove('pending');
        unveil.unobserve(entry.target);
      }
    }, { threshold: .25 });
    for (const element of [disguise, planner]) {
      if (element.getBoundingClientRect().top < innerHeight || reduced.matches) continue;
      element.classList.add('pending');
      unveil.observe(element);
    }
  }
  syncMotion();
}
