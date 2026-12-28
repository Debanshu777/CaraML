---
description: Build and publish the Next.js landing page and MkDocs guides on GitHub Pages. Maintain accurate metadata, screenshots, benchmarks, and GitHub discoverability.
---

# Maintain the documentation

The [product page](index.md) is a Next.js static export in `website/`. MkDocs builds the [documentation overview](docs.md) and guides. The `tools/docs/landing.py` hook copies the Next homepage and its browser assets into `build/site/` alongside the guides. Guides keep their existing paths, Material navigation, search, code copying and light/dark switch. The root README, module READMEs and benchmark reports provide the repository references. Avoid repeating dependency versions or performance claims across pages.

Keep these sources synchronized with each code change: update the affected site pages, root README, and module READMEs in the same task and PR. The [contribution workflow](development.md#keep-documentation-current) explains the requirement, including internal refactors and test changes; the shared agent policy supplies the change-to-page map.

## Local preview

Use Python 3.10 or newer and Node 22.13 or newer. From the repository root, run

```bash
python3 -m venv .venv
source .venv/bin/activate
python -m pip install -r tools/docs/requirements.txt
npm ci --prefix website
npm run dev --prefix website
```

On Windows, activate with `.venv\Scripts\Activate.ps1` in PowerShell. Open [the development site](http://127.0.0.1:3000/CaraML/). Next.js serves the React components. MkDocs serves the guides on port 8766 through the same preview. Use `python -m mkdocs serve` by itself for guide editing. Before the first Next build, that command shows a small navigation page at the root.

Edit `website/components/` for landing content and `docs/` for guide content. Changes to the browser code and styles rebuild automatically during development. Refresh to see them. The image and font conversions run at startup and on every production build. No native engine or model download is needed.

## Validate before publishing

Install the test browsers once with `cd website`, `npx playwright install --no-shell chromium webkit` and `cd ..`. The tests use full Chromium and WebKit. For a quick check in an installed Chrome, run `PLAYWRIGHT_CHANNEL=chrome npm test --prefix website -- --project=chromium`. Run these commands from the repository root with the Python environment active.

```bash
npm run build --prefix website
npm run typecheck --prefix website
python -m mkdocs build --strict
python tools/docs/check_site.py
npm test --prefix website
git diff --check
python tools/docs/preview_site.py
```

Open [the production preview](http://127.0.0.1:8765/CaraML/). The tests use their own server on port 8767. They cover screen changes, focus, the comparison, sample branches, the privacy preview, mobile sizes, accessibility, navigation, reduced motion and the JavaScript-free path. The checker rejects framework hydration scripts, a missing motion module, more than 28 KiB of gzipped landing JavaScript or more than 760 KiB of generated landing assets. This budget covers `landing/` and excludes shared media, guides and HTML. The checker also limits each file in `assets/previews/` to 320 KiB and verifies the video and poster links.

The build fails on missing Markdown targets and anchors. The site checker also checks generated HTML links/assets, unique titles/descriptions, canonical URLs, social metadata, structured data, sitemap coverage, and the search index. Check the following interactions after design or media changes.

- At phone and desktop widths, follow **Get started**, **Docs**, the brand link back home, and the in-page menu links. Search for “Incognito” in the guides and test both guide palettes.
- Verify no MP4 or GIF loads on the initial homepage. The full `caraml-tour.mp4` should load only on **Watch demo**. Check captions and dismiss with Escape. Verify focus returns, playback pauses and reopening resumes from the paused position. Swipe through the screenshots, try the arrow keys with the gallery focused and move the image comparison with the keyboard.
- Scroll from the hero to **Features**, reverse halfway, then resize and return. Check the default Pixel screen, wallpaper and framing against the first video frame and the reply against the last. Select another gallery screen, then scroll back and verify it travels with the phone.
- Check the Network panel at standard and high pixel densities. The moving phone and the selected slide should use the same WebP file. Update `website/screenshots.json` if a replacement PNG has different dimensions. The guides and screenshot links keep the originals.
- Follow the same handset through Downloads, Images, the graph and Incognito. Check the installed list appears before the search. Replay image creation and check the full prompt, progress and result. Drag the comparison to stop playback and check the chosen position survives scrolling away. Let the graph open Botany from the overview, then try each topic. Switch the Incognito preview with Space and return to verify the selection. Repeat at phone width and in short landscape windows.
- Compare all four mobile sizes with the [model guide](models.md#android-and-ios-onboarding-models). No model or app download should start.
- Check large type, reduced motion and the hero pause control. Pointer tilt is limited to fine pointers. Reduced motion and pause keep the phone frames in place, with the gallery and comparison still interactive. With scripts disabled, check the guide links and the graph screenshot.

The pinned Material for MkDocs release announces maintenance through 5 May 2027. Review its maintained successor before that date; keep the generated-site checks when changing themes or generators. Dependabot tracks the Python tooling as well as Actions.

### Homepage accessibility review

Run Lighthouse in a clean browser profile and check the page at phone and desktop widths. [Lighthouse scoring](https://developer.chrome.com/docs/lighthouse/accessibility/scoring) excludes manual checks. Record the results separately. A rule can be inapplicable to the initial page and relevant after you open a menu or dialog.

Check text over illustrations and gradients where automatic contrast checks can be inconclusive. Inspect the platform links, each selected topic, the graph and model links, and the closing headline at narrow and wide widths. Use the [WCAG contrast thresholds](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html) of 4.5 to 1 for regular text and 3 to 1 for large text.

| Check | What to verify |
| --- | --- |
| Keyboard access | Use Tab and Shift+Tab. Confirm each control has a visible focus indicator, including the image slider. |
| Purpose and state | Toggle Incognito and model options. Check the text, switch position, check marks and totals. |
| Tab order | Follow the header, phone, preview controls and footer. Leave the open mobile menu in both directions. |
| Reading order | Compare the accessibility tree with the visible sequence, including the phone and its controls. |
| Focus traps | Tab through the page and dismiss the menu and video with Escape. |
| Focus changes | Open the menu and player. Check the first link, close button and return to the trigger. Try both Escape and the close button, then continue with Tab. |
| Landmarks | Follow **Skip to content** and identify the header, named navigation areas, main content, model form and footer. |
| Hidden content | Verify the collapsed menu, closed player, inactive slides and hidden topic lists stay out of keyboard navigation and the accessibility tree. |
| Control names | Inspect the names of icon buttons, preview choices, slider, switch and checkboxes. |
| Control roles | Check the roles and current values in the accessibility tree while operating the controls. |

## GitHub Pages

The Website and documentation workflow builds Next.js with the npm lockfile, runs TypeScript, assembles the guides and runs the site checker and tests in Chromium and WebKit. It checks pull requests that change the site, shared fonts, documentation or publishing tools. It publishes successful builds from `main` and, while the documentation PR is stacked, `codex/project-discovery`. Pull-request events never deploy. In repository **Settings → Pages**, select **GitHub Actions** as the source. The configured project URL is `https://debanshu777.github.io/CaraML/`.

The `github-pages` environment allows those two exact branches. Once the stacked PR is merged, remove `codex/project-discovery` from the workflow's push branches and deployment conditions, and from the environment's deployment-branch rules. Deployments share a concurrency group to avoid simultaneous publication.

Published source links, license metadata, and the build guide's checkout command point to the commit used for that build. The workflow supplies `CARAML_DOCS_REVISION` and `CARAML_DOCS_BRANCH` to `tools/docs/source_revision.py`; local previews default to `main`. This keeps the public guides usable before the app changes reach the default branch.

Verify the [homepage](https://debanshu777.github.io/CaraML/) and [documentation](https://debanshu777.github.io/CaraML/docs/) after deployment. Keep the project prefix on internal links. Publish the entire `build/site/` directory. A host change also requires updating `site_url`, the Next base path and canonical metadata, the preview server and the checker base together.

Pages handles the repository path prefix. The site supplies canonical URLs, unique descriptions, Open Graph/Twitter metadata, a social preview, a sitemap, and a local search index. A project-level `robots.txt` cannot control the domain root, so none is added here. Submit the sitemap through the site owner's search-engine tools if desired; metadata does not guarantee indexing or ranking.

## GitHub discovery

Keep the repository About text specific: local AI, Kotlin/Compose Multiplatform, target platforms, and supported engines. Use relevant topics such as `kotlin-multiplatform`, `compose-multiplatform`, `on-device-ai`, `local-ai`, `gguf`, `llama-cpp`, `onnx-runtime`, and `stable-diffusion`. Do not use `open-source` while the project has a noncommercial license.

Upload `docs/assets/social-preview.png` in **Settings → General → Social preview** for GitHub link cards. The website uses `docs/assets/tour-preview.jpg` for its own link cards. Set the repository About website to the product page after deployment is verified.

## Refresh the app tour

The [app tour](demo.md), [home page](index.md) and repository README share the same dark-mode PNGs in `docs/assets/screenshots/`. Capture the production composables with the sample conversations and model catalog supplied by the JVM tests. From the repository root, run

```bash
./gradlew :app:composeApp:jvmTest -PcaramlVisualEvidenceDir=build/app-tour \
  --tests '*SettingsGalleryTest' \
  --tests '*ModelHubProductionBranchUiTest.catalogAndFiltersUseTheCurrentNavigationShell*' \
  --tests '*ModelHubVisualEvidenceTest.deviceReadingsAndUnavailableRecoveryAt390*' \
  --tests '*ModelHubProductionBranchUiTest.downloadsShowsReadinessPerRowWithoutFilterChips*' \
  --tests '*ConversationLibraryScreenTest' \
  --tests '*ChatWindowUiTest' \
  --tests '*KnowledgeGraphUiTest' \
  --tests '*ChatGenerationUiTest'
```

Open the PNGs in `build/app-tour/` and check labels, bottom controls and the selected topic before copying them. Check that chat fixtures supply an active conversation, the Incognito switch and the pencil beside a prompt, including during generation when these controls are disabled. The chat window tests also cover light mode and large text. Use the dark, 100% examples for the public tour. Keep real conversations and personal device information out of the gallery.

| Test output, without the `.png` extension | Published filename, without the `.png` extension |
| --- | --- |
| `setup-welcome` | `app-setup` |
| `models-390` | `app-models` |
| `models-1100` | `app-models-wide` |
| `brand-390-device` | `app-device` |
| `settings` | `app-settings` |
| `settings-privacy` | `app-privacy` |
| `window-dark-376-740-1.0-generating` | `chat-ribbon-generating` |
| `create-Image` | `starter-images` |
| `create-Video` | `starter-videos` |
| `library-compact` | `app-downloads` |
| `window-dark-376-740-1.0-empty` | `chat-ribbon-welcome` |
| `all-chats`, `chat-markdown`, `chat-writing`, `chat-complete` | Keep each original name |
| `context-376-collapsed`, `context-376-expanded` | Keep each original name |
| `graph-phone`, `graph-branch`, `graph-selected`, `graph-wide` | Keep each original name |

Review the README links, image descriptions and captions together. Build the site in strict mode, run the site checker, then check the gallery on both narrow and wide screens. If you replace a device recording, update its date, model and capture notes separately.

## Refresh the homepage previews

The site builds from reviewed files in `docs/assets/previews/`. Only regenerate clips when a capture changes. Install the media tools and use the [JVM development environment](getting-started.md) to capture the graph without opening personal history.

```bash
python -m pip install -r tools/docs/media-requirements.txt
./gradlew :app:composeApp:jvmTest -PcaramlVisualEvidenceDir=build/website-tour \
  --tests '*KnowledgeGraphUiTest.recordSampleGraph*'
python tools/docs/render_previews.py --graph build/website-tour/graph-motion
```

The test advances the Compose clock, opens each sample topic, selects its first chat and returns to the overview. The encoder holds the overview for an extra second. Review the tap location and timing in `website/client/previews.js` against each clip. Check the overview and selected WebPs. For the phone and Images clips, adjust these local paths and the crop and timing in the encoder to match new recordings.

```bash
python tools/docs/render_previews.py --phone \
  build/web-review/pixel/full-chat.mp4 build/web-review/captures/moon.mp4 \
  build/web-review/pixel/downloads.mp4 build/web-review/pixel/private.mp4
python tools/docs/render_previews.py --image build/chat-preview/CaraML-lighthouse.mp4
```

Record the default Chat screen, a temporary reply, Downloads before and during a search, and the Incognito switch. The current crop removes system bars from 1080 × 2424 Pixel 9 recordings. The encoder joins 3.54 seconds of the opening take with 1.88 seconds of the reply take starting at 0.65 seconds, matching the filled composer. It encodes 14 frames per second with a keyframe every second, then extracts `pixel-welcome.png` and `chat-moon.png` from that clip. It also saves the first and last stills for Downloads and Incognito. Keep the sRGB transfer curve on all three Pixel clips. Compare the rendered still and video in Chromium and WebKit because the browser may apply a different display curve to video. Inspect every frame for personal data and notifications. Keep raw captures out of Git and update the [device notes](capture-archive.md#pixel-9-homepage-reply).

For image creation, use the 390 × 756 [Compose replay](development.md#composer-and-reply-control-regressions) with SD-Turbo preview frames. The encoder also makes the optional GIF linked from the [app tour](demo.md#homepage-previews). Keep the 354 × 354 crop in `website/styles/scenes.css` aligned with `website/scripts/prepare.mjs`. Set each poster’s width and height to its source dimensions. The phone uses `object-fit: cover` for stills and clips. Center the square horizontally and check its alignment as you move the slider.

## Render the website walkthrough

The [19-second tour](demo.md#video-walkthrough) uses chat frames from the Compose test and edited transitions between published sample screens. The landing page slider compares the same 354 × 354 region in `chat-image-projection.png` and `chat-image-result.png`. Keep both captures from the same run, and update the crop in `website/scripts/prepare.mjs` if that region moves.

With the JVM [development environment](getting-started.md) and system Cairo installed, run these commands from the repository root.

```bash
python -m pip install -r tools/docs/media-requirements.txt
CARAML_CAPTURE_REVEAL=true ./gradlew :app:composeApp:jvmTest \
  -PcaramlVisualEvidenceDir=build/website-tour \
  --tests '*ChatGenerationUiTest.theWaitingSignalYieldsToWritingThenClearsForCopy'
python tools/docs/render_tour.py
```

If macOS cannot locate Cairo, run `DYLD_FALLBACK_LIBRARY_PATH="$(brew --prefix)/lib" python tools/docs/render_tour.py`. Review the chat, lighthouse and topic scenes in `docs/assets/caraml-tour.mp4` and its `tour-preview.jpg` link card. Keep `caraml-tour.vtt` and the [transcript](demo.md#video-walkthrough) aligned. Only the finished assets are published. The normal site build uses the checked-in files.

## Demo and evidence

The landing page uses the chat screen’s coral mascot, sage and coral ribbons, and fine grain. The original blue-flower artwork remains on the README cover, historical product cards and archived Pixel recording. Its lens effect uses [Paper's Lens Distortion shader](https://shaders.paper.design/lens-distortion). The earlier Flow avatar remains in `docs/assets/flow.svg`.

The flower was created with the built-in image-generation tool as marketing artwork, **not generated inside CaraML**. The source image, exact prompt, shader version, and exported frame live in `tools/docs/artwork/`. The archived Pixel recording uses a separate SD-Turbo app capture.

To change the lens effect, install Node.js and run:

```bash
npm ci --prefix tools/docs/artwork --ignore-scripts
python3 -m http.server 8766 --bind 127.0.0.1 --directory tools/docs/artwork
```

Open `http://127.0.0.1:8766` in a WebGL 2 browser. Adjust the uniforms in `tools/docs/artwork/render.js`, reload, and select **Export 1600 × 800 PNG**. Replace `tools/docs/artwork/blue-flower-lens.png` with that export. Paper Shaders is pinned to 0.0.82; its Apache-2.0 license and notices remain in the installed package. No third-party sample flower is used.

After installing `tools/docs/media-requirements.txt` and system Cairo, compose the cover and social image:

```bash
python tools/docs/render_readme.py
```

The renderer uses the bundled Bricolage Grotesque and DM Sans fonts as outlines and writes the 1600 × 560 `readme-banner.png`, its lighter WebP preview, `blue-flower-lens.webp`, and the 1200 × 630 `social-preview.png`. `grain_pattern()` adds reproducible fine grain beneath the lettering; adjust its opacity and scale to tune the texture without softening text. The intermediate SVG stays in ignored `build/artwork/`. The README loads WebP and links to the full PNG. The archived artwork uses a static shader export and requires no WebGL runtime.

The [capture archive](capture-archive.md#product-screenshots) preserves the earlier store cards. To reproduce those historical cards, run

```bash
python tools/docs/render_product_shots.py
```

The renderer composes SVG layouts around the original PNG captures, then exports 1080 × 1920 RGB PNGs and 540 × 960 WebP previews into `docs/assets/product/`. Editable layout code lives in `tools/docs/render_product_shots.py`; intermediate SVGs stay in ignored `build/product/`. CairoSVG needs a system Cairo library (`brew install cairo` on macOS or `sudo apt install libcairo2` on Debian/Ubuntu). If macOS cannot locate it, prefix the rendering command with `DYLD_FALLBACK_LIBRARY_PATH="$(brew --prefix)/lib"`. Review all four cards after editing copy or replacing captures; keep app pixels and feature claims faithful to the source screens.

Keep the [demo transcript and capture notes](capture-archive.md) synchronized with the media. Use actual app captures and public sample prompts. Clearly identify edited pacing; do not use launch-video timing as a throughput claim. Keep large raw recordings and model weights out of Git.

The documentation organization takes inspiration from [FileKit's clear setup and documentation links](https://github.com/vinceglb/FileKit), [XCalendar's platform captures](https://github.com/Debanshu777/XCalendar), and [Brag's short product-video structure](https://github.com/latent-spaces/brag). CaraML's visual composition is defined above; keep future artwork consistent with it.
