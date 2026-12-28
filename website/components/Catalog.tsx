import { Icon } from "./Icon";
import { Screenshot } from "./Screenshot";

export function Catalog() {
  return (
    <section className="catalog copy" id="models">
      <h2>From phone <br />to <span>desktop.</span></h2>
      <p>Search Downloads on your phone to find an installed model. On macOS and Linux, browse the catalog and check how much memory a model needs.</p>
      <div className="catalog-stage">
        <a className="computer" href="assets/screenshots/app-models-wide.png">
          <Screenshot name="app-models-wide" loading="lazy" decoding="async"
            sizes="(max-width: 759px) min(88vw, 30rem), (max-width: 1100px) 42vw, min(39vw, 36rem)"
            alt="CaraML on desktop with the model catalog, memory guidance and search filters" />
        </a>
      </div>
      <div className="actions">
        <button type="button" className="button secondary play-downloads" hidden>Replay search</button>
        <a className="link" href="models/#find-and-manage-models">Choose a model <Icon name="arrow" /></a>
      </div>
    </section>
  );
}
