import { Icon } from "./Icon";
import { Coda, Incognito } from "./Artwork";
import { Topics } from "./Topics";

export function Comparison() {
  return (
    <section className="compare wrap split block">
      <div className="copy">
        <h2>Watch a picture take shape.</h2>
        <p>A diffusion model turns your prompt into a picture on your device.<span className="drag-hint" hidden> Drag to compare the first preview and the final image.</span></p>
        <blockquote>“A red lighthouse on a cliff above a blue sea, golden hour, travel poster”</blockquote>
        <div className="actions">
          <button type="button" className="button secondary play-creation" hidden>Play image creation</button>
          <a className="link" href="getting-started/#5-generate-an-image">Generate an image <Icon name="arrow" /></a>
        </div>
      </div>
      <div className="comparison">
        <span className="result-label" aria-hidden="true">Result</span>
        <img src="landing/chat-image-result-square.webp" width="354" height="354" alt="A red lighthouse on a sunlit cliff above a blue sea" loading="lazy" />
        <div className="before" hidden>
          <span className="preview-label" aria-hidden="true">Preview</span>
          <img src="landing/chat-image-projection-square.webp" width="354" height="354" alt="An early, blurred preview of the coastline" loading="lazy" />
        </div>
        <div className="handle" hidden><Icon name="down" /><Icon name="down" /></div>
        <input type="range" min="0" max="100" name="preview" defaultValue="38" aria-label="Portion showing the first image preview" hidden />
      </div>
    </section>
  );
}

export function Connections() {
  return (
    <section className="connected block">
      <div className="wrap">
        <div className="copy">
          <h2>One idea leads <span>to another.</span></h2>
          <p>Follow a topic back to an old chat. When a saved note helps answer a new question, open Source chat to check the original.<span className="graph-hint" hidden> Choose a topic to see its branch open and preview a saved chat.</span></p>
        </div>
        <Topics />
        <noscript>
          <picture>
            <source media="(max-width: 600px)" srcSet="assets/screenshots/graph-phone.png" width="390" height="760" />
            <img src="assets/screenshots/graph-wide.png" loading="lazy" width="980" height="760" alt="Knowledge graph with saved chats grouped by topic and linked to follow-ups" />
          </picture>
        </noscript>
        <a className="link" href="demo/#knowledge-graph">Explore the graph guide <Icon name="arrow" /></a>
      </div>
    </section>
  );
}

export function Privacy() {
  return (
    <section className="privacy block wrap split" id="privacy">
      <div className="copy">
        <h2>Decide what stays.</h2>
        <p>Regular chats are saved in plain text on your device. Turn on Incognito for a temporary conversation that stays out of history and can’t draw on earlier chats.</p>
        <a className="link" href="demo/#saved-and-temporary-chats">How Incognito works <Icon name="arrow" /></a>
      </div>
      <div className="disguise" data-private="true">
        <Incognito />
        <div className="privacy-demo" hidden>
          <button type="button" role="switch" aria-checked="true" aria-label="Preview Incognito" aria-describedby="history-state">
            Incognito <span className="switch" aria-hidden="true"></span>
          </button>
          <span id="history-state" aria-live="polite">Out of history</span>
        </div>
      </div>
    </section>
  );
}

export function Planner() {
  return (
    <section id="voice" className="models block">
      <div className="wrap split">
        <div className="copy" id="before-your-first-chat">
          <h2>Start small.<br /> Add a voice.</h2>
          <p>On Android and iOS, dictate a question with Whisper or listen to a reply in English. Try the voice options to see how much each adds to your download.</p>
          <a className="link" href="models/#android-and-ios-onboarding-models">Compare models <Icon name="arrow" /></a>
        </div>
        <form className="planner" aria-labelledby="planner-title" hidden>
          <span id="planner-title">Mobile model download</span>
          <div className="tally">
            <output aria-label="Download size" aria-live="polite" htmlFor="dictation speech">209.2 MiB</output>
            <svg className="sound" viewBox="0 0 82 56" aria-hidden="true" stroke="currentColor" strokeWidth="4" strokeLinecap="round">
              {[2, 5, 13, 7, 17, 24, 11, 6, 14, 8, 3].map((h, i) => (
                <path key={i} d={`M${6 + i * 7} ${28 - h}v${h * 2}`} />
              ))}
            </svg>
          </div>
          <div className="meter" aria-hidden="true"></div>
          <div className="included"><Icon name="check" /><strong>Chat</strong> LFM2.5 350M</div>
          <label><input type="checkbox" id="dictation" name="dictation" value="103609903" /><strong>Dictation</strong> Whisper tiny</label>
          <label><input type="checkbox" id="speech" name="speech" value="37526463" /><strong>Read aloud</strong> KittenTTS Nano</label>
          <small><span className="disk">209.2 MiB on disk.</span> Allow extra space for the app and temporary files.</small>
        </form>
        <noscript><a href="models/#android-and-ios-onboarding-models">See all four download sizes</a></noscript>
      </div>
    </section>
  );
}

export function Platforms() {
  return (
    <section className="wrap block platforms-section" id="local-inference-shared-kotlin">
      <div className="split">
        <div className="copy">
          <h2>Build for your device.</h2>
          <p>One Kotlin Multiplatform app, available as source. Check the <a href="getting-started/#2-install-the-tools">tools you’ll need</a>, then follow the steps for your platform.</p>
        </div>
        <div className="builds">
          {([
            ['android', 'Android', '9 or later', 'android'],
            ['apple', 'iOS', '17.2 or later', 'ios'],
            ['desktop', 'Desktop', 'macOS and Linux', 'desktop-macos-or-linux']
          ] as const).map(([key, name, version, target]) => (
            <a key={key} href={"getting-started/#" + target}><Icon name={key} /><strong>{name}</strong> <span>{version}</span><Icon name="up-right" /></a>
          ))}
        </div>
      </div>
    </section>
  );
}

export function Questions() {
  return (
    <section id="faq" className="faq wrap split block">
      <h2>Common questions</h2>
      <div className="questions">
        <details>
          <summary>Do I need an internet connection? <Icon name="plus" /></summary>
          <p>You need a connection to search Hugging Face and download models. Once installed, compatible models run locally. Some downloads require an access token or acceptance of the model’s terms. <a href="models/#network-access-and-model-licenses">Network and license details</a></p>
        </details>
        <details>
          <summary>Which models can I use? <Icon name="plus" /></summary>
          <p>Use GGUF models or supported ONNX bundles for chat. Images need a separate diffusion model. Compatibility depends on the model files and your device’s memory. <a href="models/">Check supported formats</a></p>
        </details>
        <details>
          <summary>How fast will it run? <Icon name="plus" /></summary>
          <p>Speed varies with the model, hardware and task. The <a href="benchmarks/">benchmark guide</a> reports model size, memory use and timings from real devices.</p>
        </details>
        <details>
          <summary>What happens when a reply gets too long? <Icon name="plus" /></summary>
          <p>CaraML can make room and continue the same reply up to twice. Older details can drop out of context. Tap the ring beside Stop to see how much space is left. <a href="demo/#understand-the-two-token-counts">Read the token counts</a></p>
        </details>
        <details>
          <summary>Can I generate video? <Icon name="plus" /></summary>
          <p>Videos has its own drafts and starter ideas. Generation is experimental. For a supported creative workflow, use Images with a <a href="models/#diffusion-models">compatible diffusion model</a>.</p>
        </details>
        <details id="project-status">
          <summary>Where can I download the app? <Icon name="plus" /></summary>
          <p>CaraML currently ships as source. There are no prebuilt releases yet. Follow the <a href="getting-started/">build guide</a> to run it on your device.</p>
        </details>
        <details id="source-available-with-clear-commercial-terms">
          <summary>Can I use CaraML commercially? <Icon name="plus" /></summary>
          <p>The source is available under PolyForm Noncommercial 1.0.0. Commercial use requires separate written permission. Models and dependencies have their own licenses. <a href="licensing/">Read the terms</a></p>
        </details>
      </div>
    </section>
  );
}

export function Closing() {
  return (
    <section className="closing">
      <Coda />
      <img src="assets/pal.svg" width="82" height="82" alt="" loading="lazy" />
      <h2>Got a weird idea?</h2>
      <div className="actions">
        <a className="button primary" href="getting-started/">Get started <Icon name="arrow" /></a>
        <a className="button secondary" href="docs/">Read the docs</a>
      </div>
    </section>
  );
}
