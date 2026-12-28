import type { ReactNode } from "react";
import { Icon } from "./Icon";
import { Stars, Ideas } from "./Artwork";
import { Screenshot } from "./Screenshot";

export function Device({ children }: { children: ReactNode }) {
  return (
    <div className="handset">
      <div className="hardware" aria-hidden="true"></div>
      <div className="glass">
        <div className="status" aria-hidden="true">
          <span>9:41</span>
          <svg viewBox="0 0 62 14" fill="currentColor">
            <path d="M0 12 13 1v11zM18 4Q26-2 34 4L26 13Z"/>
            <rect x="39" y="2" width="20" height="10" rx="2.8" fill="none" stroke="currentColor"/>
            <rect x="40.5" y="3.5" width="17" height="7" rx="1.5"/><path d="M60 5h1.5v4H60z"/>
          </svg>
        </div>
        <div className="screen">{children}</div>
      </div>
    </div>
  );
}

export function Hero({ horizon }: { horizon: string }) {
  return (
    <section className="hero" id="chat-and-create-offline">
      <div className="sky" aria-hidden="true">
        <div className="light"></div>
        <div className="horizon" dangerouslySetInnerHTML={{ __html: horizon }} />
        <Stars />
      </div>
      <div className="wrap stage">
        <div className="pitch">
          <h1>AI that runs<br /><span>on your device.</span></h1>
          <p>Chat and create images on your phone or desktop. Once you’ve downloaded your models, CaraML works offline.</p>
          <div className="actions">
            <a className="button primary" href="getting-started/">Get started <Icon name="arrow" /></a>
            <a className="button secondary" id="watch" href="demo/#video-walkthrough"><Icon name="play" /> Watch demo</a>
          </div>
          <div className="platforms" role="group" aria-label="Supported platforms">
            <a href="getting-started/#android"><Icon name="android" /> Android</a>
            <a href="getting-started/#ios"><Icon name="apple" /> iOS</a>
            <a href="getting-started/#desktop-macos-or-linux"><Icon name="desktop" /> Desktop</a>
          </div>
        </div>
        <div className="showcase">
          <svg className="transit" viewBox="-510 -340 1020 680" aria-hidden="true" fill="none">
            <defs>
              <linearGradient id="trail" x1="0" y1="0" x2="1" y2=".22">
                <stop stopColor="#ffcba4" stopOpacity=".08" />
                <stop offset=".23" stopColor="#ff8258" />
                <stop offset=".74" stopColor="#c5d1a8" />
                <stop offset="1" stopColor="#fee6cd" stopOpacity=".12" />
              </linearGradient>
            </defs>
            <g stroke="url(#trail)">
              <ellipse rx="478" ry="148" strokeOpacity=".9" />
              <ellipse rx="500" ry="174" strokeOpacity=".36" />
              <ellipse rx="448" ry="128" strokeOpacity=".4" />
            </g>
            <circle cx="-363" cy="-96" r="9" fill="#ff805e" />
            <circle cx="427" cy="67" r="6" fill="#c5d1a8" />
            <use href="#glint" transform="translate(-267 186) scale(.8)" fill="#fff2d1" />
            <use href="#glint" transform="translate(296 -202) scale(1.05)" fill="#fff2d1" />
          </svg>
          <Ideas />
          <div className="flight">
            <Device>
              <Screenshot name="pixel-welcome" fetchPriority="high"
                sizes="(max-width: 759px) clamp(13rem, 54vw, 16.5rem), (max-width: 1100px) clamp(13.25rem, min(25.5vw, 31svh), 18rem), clamp(15rem, min(22.6vw, 34svh), 22rem)"
                alt="CaraML Chat with the coral mascot, Incognito switch, message field and starter ideas" />
              <Screenshot className="arrival" fetchPriority="low" name="chat-moon" alt="" decoding="async" />
            </Device>
          </div>
        </div>
      </div>
      <a className="more" href="#features" aria-label="Explore features"><Icon name="down" /></a>
      <button type="button" className="round motion" aria-label="Pause animations" hidden><Icon name="pause" /><Icon name="play" /></button>
    </section>
  );
}

const screens = [
  {
    key: "chat", label: "Ask a question", image: "chat-moon", anchor: "composer-and-reply-controls",
    description: "Ask for a poem about the moon. Watch a local model write its reply on a Pixel 9, then copy it or listen to it.",
    alt: "A Pixel 9 chat asking for a haiku about the moon, with the finished reply and copy and read-aloud buttons",
    clip: "assets/previews/reply.mp4",
  },
  {
    key: "images", label: "Create an image", image: "chat-image-result", anchor: "current-chat-screens",
    description: "Start with a few words. Watch a red lighthouse emerge from the first blurry shapes as the model fills in the details.",
    alt: "The Images workspace with the prompt and finished picture of a red lighthouse above the sea",
    clip: "assets/previews/lighthouse.mp4",
  },
  {
    key: "library", label: "Find an old chat", image: "all-chats", anchor: "saved-and-temporary-chats",
    description: "Search the words you remember, pin a favorite, or follow a source link back to the conversation that informed an answer.",
    alt: "Saved conversations with search and a pinned kitchen calendar",
    clip: undefined,
  },
] as const;

export function Tour({ children }: { children: ReactNode }) {
  return (
    <section id="features" className="wrap split tour" aria-label="Product tour">
      <div className="gallery" data-scene="chat">
        <div className="halo" aria-hidden="true">
          <svg viewBox="0 0 500 500" fill="none">
            <ellipse cx="250" cy="250" rx="293" ry="108" transform="rotate(-35 250 250)" stroke="#f5f1da" strokeOpacity=".6"/>
            <ellipse cx="250" cy="250" rx="321" ry="135" transform="rotate(-35 250 250)" stroke="#f5f1da" strokeOpacity=".25"/>
            <circle cx="53" cy="296" r="9" fill="#fb835e"/>
            <circle cx="445" cy="203" r="6" fill="#faf1d9"/>
            <path d="M69 101q2 22 18 24-16 2-18 24-2-22-18-24 16-2 18-24m361 236q2 16 12 17-10 2-12 17-2-15-12-17 10-1 12-17" fill="#fff2da"/>
          </svg>
        </div>
        <div className="dock">
          <Device>
            <div className="slides" tabIndex={0} role="region" aria-label="Sample app screens" aria-live="polite">
              {screens.map(({key, image, alt, clip}, i) => (
                <figure key={key} id={"screen-" + key} data-src={clip} aria-hidden={i !== 0}>
                  <a href={"assets/screenshots/" + image + ".png"} tabIndex={i ? -1 : 0}>
                    <Screenshot name={image} alt={alt} loading={i ? "lazy" : "eager"} fetchPriority="low" />
                  </a>
                </figure>
              ))}
            </div>
            <div className="panel pocket" data-src="assets/previews/downloads.mp4" aria-hidden="true">
              <img data-poster="assets/previews/downloads.webp" data-end="assets/previews/downloads-end.webp" width={376} height={740} alt="" />
            </div>
            <div className="panel creation-screen" aria-hidden="true">
              <Screenshot name="chat-image-result" alt="" loading="lazy" />
              <div className="before" hidden>
                <img src="landing/chat-image-projection-square.webp" width={354} height={354} alt="" loading="lazy" />
              </div>
            </div>
            <div className="panel graph-screen" aria-hidden="true">
              <img data-poster="assets/previews/overview.webp" width={390} height={760} alt="" />
              <span className="tap" />
            </div>
            <div className="panel private-screen" data-src="assets/previews/incognito.mp4" aria-hidden="true">
              <img data-poster="assets/previews/incognito.webp" data-end="assets/previews/incognito-end.webp" width={376} height={740} alt="" />
            </div>
          </Device>
        </div>
      </div>
      <div className="chapters">
        <section className="copy introduction" id="what-works-today">
          <h2 id="tour-heading">It starts with <br />an idea.</h2>
          <div className="choices" aria-label="App previews" role="group">
            {screens.map(({key, label, description, anchor}, i) => (
              <a key={key} href={"demo/#" + anchor} data-preview={key}
                aria-controls={"screen-" + key} aria-current={i === 0 ? "true" : undefined}>
                <Icon name={key} />
                <span>
                  <strong>{label}</strong>
                  <span className="detail" aria-hidden={i !== 0}><span>{description}</span></span>
                </span>
                <Icon name="arrow" />
              </a>
            ))}
          </div>
          <a className="link" href="demo/">Take the full app tour <Icon name="arrow" /></a>
        </section>
        {children}
      </div>
    </section>
  );
}
