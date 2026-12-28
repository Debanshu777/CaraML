import { Icon } from "./Icon";
import { Screenshot } from "./Screenshot";

export function Catalog() {
  return (
    <section className="catalog block" id="models">
      <div className="wrap">
        <div className="split introduction">
          <h2>From phone <br />to <span>desktop.</span></h2>
          <div className="copy">
            <p>Run CaraML on macOS or Linux, too. Browse Hugging Face by task, format and size, then check the memory estimate before downloading a model.</p>
            <a className="link" href="models/#find-and-manage-models">Choose a model <Icon name="arrow" /></a>
          </div>
        </div>
        <div className="catalog-stage">
          <a className="computer" href="assets/screenshots/app-models-wide.png">
            <Screenshot name="app-models-wide" loading="lazy" decoding="async"
              sizes="auto, (max-width: 759px) 98vw, (max-width: 1100px) calc(73vw - 1rem), min(69vw, 60rem)"
              alt="CaraML on desktop with the model catalog, memory guidance and search filters" />
          </a>
          <a className="pocket" href="assets/screenshots/app-downloads.png">
            <Screenshot name="app-downloads" loading="lazy" decoding="async"
              sizes="auto, (max-width: 759px) 31vw, (max-width: 1100px) calc(21vw - 1rem), min(20vw, 16.25rem)"
              alt="Downloads on a phone with transfer controls and space used by installed models" />
          </a>
        </div>
      </div>
    </section>
  );
}
