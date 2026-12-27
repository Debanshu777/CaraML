import { Icon } from "./Icon";

export function Brand() {
  return (
    <a className="brand" href="#top" aria-label="CaraML home"><img src="assets/pal.svg" width="42" height="42" alt="" />CaraML</a>
  );
}

export function Header({ source }: { source: string }) {
  return (
    <header className="masthead">
      <div className="wrap">
        <Brand />
        <nav id="navigation" aria-label="Main">
          <a href="#features">Features</a>
          <a href="#privacy">Privacy</a>
          <a href="#models">Models</a>
          <a href="docs/">Docs <Icon name="up-right" /></a>
        </nav>
        <a className="github" href={source}><Icon name="github" /> GitHub</a>
        <button type="button" className="menu round" aria-label="Menu" aria-expanded="false" aria-controls="navigation" hidden>
          <Icon name="menu" /><Icon name="close" />
        </button>
      </div>
    </header>
  );
}

export function Footer({ source }: { source: string }) {
  return (
    <footer className="wrap">
      <Brand />
      <nav aria-label="Resources">
        <a href="docs/">Documentation</a>
        <a href="architecture/">Architecture</a>
        <a href="benchmarks/">Benchmarks</a>
        <a href="#faq">FAQ</a>
        <a href="licensing/">License</a>
        <a href={source}>GitHub <Icon name="up-right" /></a>
      </nav>
      <small>© Debanshu Datta</small>
    </footer>
  );
}

export function Demo() {
  return (
    <dialog aria-labelledby="demo-title">
      <div className="dialog-head">
        <h2 id="demo-title">Inside CaraML</h2>
        <form method="dialog"><button className="round" aria-label="Close demo" autoFocus><Icon name="close" /></button></form>
      </div>
      <video controls playsInline preload="none" aria-label="CaraML chat, images and saved conversations">
        <source src="assets/caraml-tour.mp4" type="video/mp4" />
        <track kind="captions" src="assets/caraml-tour.vtt" srcLang="en" label="English" />
      </video>
      <p>Sample conversations · <a href="demo/#video-walkthrough">Transcript and capture notes</a></p>
    </dialog>
  );
}
