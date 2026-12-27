import { Icon } from "./Icon";

export function Catalog() {
  return (
    <section className="catalog block" id="models">
      <div className="wrap">
        <div className="split introduction">
          <h2>Find a model <br />that <span>fits.</span></h2>
          <div className="copy">
            <p>Browse Hugging Face by task, format and size. Check the memory estimate before downloading. If a transfer stops, pick it up in Downloads.</p>
            <a className="link" href="models/#find-and-manage-models">Choose a model <Icon name="arrow" /></a>
          </div>
        </div>
        <div className="catalog-stage">
          <a className="computer" href="assets/screenshots/app-models-wide.png">
            <img width="1100" height="740" src="landing/app-models-wide.webp" loading="lazy" decoding="async"
              alt="CaraML on desktop with the model catalog, memory guidance and search filters" />
          </a>
          <a className="pocket" href="assets/screenshots/app-downloads.png">
            <img width="390" height="760" src="landing/app-downloads.webp" loading="lazy" decoding="async"
              alt="Downloads on a phone with transfer controls and space used by installed models" />
          </a>
        </div>
      </div>
    </section>
  );
}
