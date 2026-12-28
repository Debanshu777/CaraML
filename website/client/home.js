import { createPreviews } from './previews.js';

const header = document.querySelector('.masthead');
const menu = document.querySelector('.menu');
const navigation = document.querySelector('#navigation');
const hero = document.querySelector('.hero');
const motion = document.querySelector('.motion');
const reduced = matchMedia('(prefers-reduced-motion: reduce)');
const compact = matchMedia('(max-width: 759px)');

const previews = createPreviews(hero, reduced);

function setMenu(open) {
  navigation.inert = compact.matches && !open;
  header.classList.toggle('expanded', open);
  menu.setAttribute('aria-expanded', String(open));
  menu.setAttribute('aria-label', open ? 'Close menu' : 'Open menu');
}

function resizeMenu() {
  const hadFocus = navigation.contains(document.activeElement) || menu === document.activeElement;
  // Match the expanded menu's tab order to its position below the toggle.
  if (compact.matches) menu.after(navigation);
  else header.querySelector('.github').before(navigation);
  setMenu(false);
  menu.hidden = !compact.matches;
  if (hadFocus) (compact.matches ? menu : navigation.querySelector('a')).focus();
}
resizeMenu();
compact.addEventListener('change', resizeMenu);
menu.addEventListener('click', () => {
  const open = !header.classList.contains('expanded');
  setMenu(open);
  if (open) navigation.querySelector('a').focus({ preventScroll: true });
});
document.addEventListener('keydown', event => {
  if (event.key === 'Escape' && header.classList.contains('expanded')) {
    setMenu(false);
    menu.focus({ preventScroll: true });
  }
});
document.addEventListener('click', event => {
  if (header.classList.contains('expanded') && (!header.contains(event.target) || event.target.closest('a'))) {
    setMenu(false);
  }
});
header.addEventListener('focusout', event => {
  if (event.relatedTarget && !header.contains(event.relatedTarget)) setMenu(false);
});

function updateHeader() {
  header.classList.toggle('scrolled', window.scrollY > 12);
}
updateHeader();
window.addEventListener('scroll', updateHeader, { passive: true });

if ('IntersectionObserver' in window) {
  new IntersectionObserver(([entry]) => {
    hero.classList.toggle('offscreen', !entry.isIntersecting);
  }).observe(hero);
  const sections = new IntersectionObserver(entries => {
    for (const entry of entries) {
      const link = header.querySelector('a[href="#' + entry.target.id + '"]');
      if (entry.isIntersecting) link.setAttribute('aria-current', 'location');
      else link.removeAttribute('aria-current');
    }
  }, { rootMargin: '-25% 0px -60% 0px' });
  for (const link of header.querySelectorAll('nav a[href^="#"]')) {
    sections.observe(document.querySelector(link.hash));
  }

  const entrance = new IntersectionObserver(entries => {
    for (const entry of entries) {
      if (!entry.isIntersecting) continue;
      entry.target.classList.add('revealed');
      entry.target.classList.remove('waiting');
      entrance.unobserve(entry.target);
    }
  }, { rootMargin: '0px 0px -5% 0px' });
  for (const section of document.querySelectorAll('.compare .copy, .privacy .copy, .catalog .introduction, .models .wrap, .platforms-section .split, .faq > *, .closing > :not(.coda)')) {
    if (reduced.matches || section.getBoundingClientRect().top < innerHeight) continue;
    section.classList.add('waiting');
    entrance.observe(section);
  }
}

const demo = document.querySelector('dialog');
const video = demo.querySelector('video');
const watch = document.querySelector('#watch');
if (typeof demo.showModal === 'function') {
  watch.setAttribute('aria-haspopup', 'dialog');
  watch.setAttribute('aria-controls', demo.id);
  watch.addEventListener('click', event => {
    event.preventDefault();
    // WebKit can fetch a source even with preload="none". Set it once so
    // reopening the player also keeps the visitor's playback position.
    if (!video.hasAttribute('src')) {
      video.controls = true;
      video.src = video.dataset.src;
    }
    // WebKit may leave a clicked link unfocused. Give the dialog a return target
    // before opening so its queued close event can't steal the next keystroke.
    watch.focus({ preventScroll: true });
    demo.showModal();
    // Playback can be denied by browser settings. Keep the native controls available.
    video.play().catch(() => {});
  });
  demo.addEventListener('close', () => {
    video.pause();
  });
  demo.addEventListener('click', event => {
    if (event.target !== demo) return;
    const box = demo.getBoundingClientRect();
    if (event.clientX < box.left || event.clientX > box.right ||
        event.clientY < box.top || event.clientY > box.bottom) demo.close();
  });
}

// Native snap scrolling supplies touch momentum. Keep the captions in sync with swipes.
const slides = document.querySelector('.slides');
const choices = Array.from(document.querySelectorAll('[data-preview]'));
function selectScreen(index) {
  document.querySelector('.gallery').dataset.scene = choices[index].dataset.preview;
  const arrival = document.querySelector('.arrival');
  const selected = slides.children[index].querySelector('img');
  previews.play(slides.children[index], slides.children[index].dataset.src);
  if (arrival.srcset !== selected.srcset) {
    arrival.srcset = selected.srcset;
    arrival.src = selected.src;
  }
  choices.forEach((choice, i) => {
    const current = index === i;
    const frame = slides.children[i];
    if (!current && frame.contains(document.activeElement)) slides.focus({ preventScroll: true });
    choice.querySelector('.detail').setAttribute('aria-hidden', String(!current));
    if (current) choice.setAttribute('aria-current', 'true');
    else choice.removeAttribute('aria-current');
    frame.setAttribute('aria-hidden', String(!current));
    frame.querySelector('a').tabIndex = current ? 0 : -1;
  });
}
function showScreen(index, animate) {
  selectScreen(index);
  slides.scrollTo({
    left: slides.clientWidth * index,
    behavior: animate && !reduced.matches ? 'smooth' : 'instant',
  });
}
choices.forEach((choice, index) => {
  // Without scripts these are guide links. With previews enabled they act as buttons.
  choice.setAttribute('role', 'button');
  choice.addEventListener('keydown', event => {
    if (event.key !== ' ') return;
    event.preventDefault();
    if (!event.repeat) choice.click();
  });
  choice.addEventListener('click', event => {
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    showScreen(index, event.detail !== 0);
  });
});
// Do not change the selection to a passing slide on the way to the requested one.
slides.addEventListener('onscrollend' in slides ? 'scrollend' : 'scroll', () => {
  const index = Math.round(slides.scrollLeft / slides.clientWidth);
  if (choices[index] && !choices[index].hasAttribute('aria-current')) selectScreen(index);
}, { passive: true });
slides.addEventListener('keydown', event => {
  if (!['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
  event.preventDefault();
  const step = event.key === 'ArrowLeft' ? -1 : 1;
  const current = choices.findIndex(choice => choice.hasAttribute('aria-current'));
  slides.focus({ preventScroll: true });
  showScreen(Math.max(0, Math.min(choices.length - 1, current + step)), false);
});

const slider = document.querySelector('.comparison input');
const before = document.querySelector('.before');
const handle = document.querySelector('.handle');
slider.hidden = before.hidden = handle.hidden = false;
document.querySelector('.drag-hint').hidden = false;
function reveal() {
  const percent = slider.valueAsNumber;
  before.style.clipPath = 'inset(0 ' + (100 - percent) + '% 0 0)';
  handle.style.transform = 'translateX(' + (percent - 50) + '%)';
  slider.setAttribute('aria-valuetext', percent + '% preview, ' + (100 - percent) + '% finished image');
}
// Once someone takes the handle, scrolling must never override their choice.
let manualComparison = false;
for (const event of ['pointerdown', 'focus', 'input']) {
  slider.addEventListener(event, () => {
    manualComparison = true;
    previews.stop(slider.parentElement);
  });
}
slider.addEventListener('input', reveal);
reveal();

// Sum the pinned download bytes before rounding, just as in the mobile catalog.
const planner = document.querySelector('.planner');
const options = Array.from(planner.querySelectorAll('input'));
const chatBytes = 219312832;
const maximum = chatBytes + options.reduce((sum, input) => sum + Number(input.value), 0);
function updateSize(event) {
  const total = options.reduce((sum, input) => sum + (input.checked ? Number(input.value) : 0), chatBytes);
  const preparedVoiceBytes = document.querySelector('#speech').checked ? 33954515 : 0;
  planner.querySelector('.disk').textContent = ((total + preparedVoiceBytes) / 1048576).toFixed(1) + ' MiB on disk.';
  const output = planner.querySelector('output');
  output.value = (total / 1048576).toFixed(1) + ' MiB';
  if (event?.type === 'change' && !reduced.matches && !hero.classList.contains('paused') && output.animate) {
    const direction = event.target.checked ? 1 : -1;
    planner.querySelectorAll('.sound path').forEach((bar, i) => {
      bar.getAnimations().forEach(animation => animation.cancel());
      bar.animate([{ scale: '1 1' }, { scale: '1 .28' }, { scale: '1 1' }],
        { duration: 320, delay: i * 28, easing: 'ease-in-out' });
    });
    output.getAnimations().forEach(animation => animation.cancel());
    output.animate([
      { opacity: .52, transform: 'translateY(' + (direction * 8) + 'px)' },
      { opacity: 1, transform: 'translateY(0)' },
    ], { duration: 290, easing: 'cubic-bezier(.23, 1, .32, 1)' });
  }
  planner.querySelector('.meter').style.setProperty('--remaining', (1 - total / maximum) * 100 + '%');
}
planner.hidden = false;
planner.addEventListener('change', updateSize);
window.addEventListener('pageshow', updateSize);
updateSize();

// A small, browsable subset of the sample graph. Keep the guide as the full example.
const topics = document.querySelector('.topics');
const buttons = Array.from(topics.querySelectorAll('.topic'));
const branches = topics.querySelectorAll('.branches path');
const graph = topics.querySelector('.graph-screen');
function chooseTopic(index) {
  graph.querySelector('img').src = buttons[index].dataset.poster;
  previews.play(graph, buttons[index].dataset.src);
  buttons.forEach((button, i) => {
    const selected = i === index;
    button.setAttribute('aria-pressed', String(selected));
    document.getElementById(button.getAttribute('aria-controls')).hidden = !selected;
    branches[i].classList.toggle('selected', selected);
  });
}
buttons.forEach((button, i) => button.addEventListener('click', () => chooseTopic(i)));
topics.hidden = document.querySelector('.graph-hint').hidden = false;

const disguise = document.querySelector('.disguise');
const incognito = disguise.querySelector('[role=switch]');
incognito.addEventListener('click', () => {
  const enabled = incognito.getAttribute('aria-checked') !== 'true';
  disguise.classList.remove('pending');
  disguise.dataset.private = String(enabled);
  incognito.setAttribute('aria-checked', String(enabled));
  document.querySelector('#history-state').textContent = enabled ? 'Out of history' : 'Saved locally';
});
disguise.querySelector('.privacy-demo').hidden = false;

// The controls are independent of animation. Reduced-motion visits skip GSAP.
async function enableMotion() {
  if (reduced.matches) return;
  reduced.removeEventListener('change', enableMotion);
  try {
    const { startMotion } = await import('./motion.js');
    startMotion({
      header, hero, motion, reduced, compact, topics, planner, disguise, previews,
      setPreview(percent) {
        if (manualComparison || slider.valueAsNumber === percent) return;
        slider.value = percent;
        reveal();
      },
      restorePreview() {
        if (!manualComparison) {
          slider.value = slider.defaultValue;
          reveal();
        }
      },
    });
  } catch (error) {
    document.documentElement.classList.remove('kinetic');
    motion.hidden = true;
    console.error('Animation unavailable', error);
  }
}
reduced.addEventListener('change', enableMotion);
enableMotion();
