# CaraML website

The [homepage](https://debanshu777.github.io/CaraML/) is a separate Next.js Pages Router project. The guides still use MkDocs Material. The [documentation overview](https://debanshu777.github.io/CaraML/docs/) and all guide URLs, search, screenshots and the captioned walkthrough share the same GitHub Pages artifact.

## Development

Use Node 22.13 or newer and Python 3.10 or newer. From the repository root, create and activate the [documentation environment](../docs/maintaining-docs.md#local-preview), then run:

```sh
npm ci --prefix website
npm run dev --prefix website
```

Open [the development site](http://127.0.0.1:3000/CaraML/). Next serves the landing page and forwards guide links to the local MkDocs server on port 8766. Next refreshes component edits. Refresh the page after editing the browser scripts or CSS. Restart the command to regenerate images or fonts.

## Production and checks

From the repository root with the Python environment active:

```sh
npm run build --prefix website
npm run typecheck --prefix website
python -m mkdocs build --strict
python tools/docs/check_site.py
(cd website && npx playwright install --no-shell chromium webkit)
npm test --prefix website
python tools/docs/preview_site.py
```

Open [the assembled site](http://127.0.0.1:8765/CaraML/). The tests start their own server on port 8767 and run in full Chromium and WebKit. For a quick check with an installed Chrome, run `PLAYWRIGHT_CHANNEL=chrome npm test --prefix website -- --project=chromium`. Publish **build/site/**. The Next export alone omits the guides, shared icons, full-size screenshots and film. The [Pages workflow](../.github/workflows/docs.yml) builds both parts and checks them before deployment. No Node server or Vercel account is needed in production.

## How it works

- `pages/index.tsx` renders the page, metadata and source revision at build time. `pages/_document.tsx` supplies local font preloads and the browser entry point. Keep the early view-transition rule in sync with `tools/docs/overrides/partials/page-transition.html`.
- `components/` owns the page and original illustrations. `Journey.tsx` keeps one sticky handset next to the chapters. Each section in `.chapters` has a corresponding screen in the same order inside the handset. The model calculator uses [the mobile catalog](../docs/models.md#android-and-ios-onboarding-models), including the extra prepared voice files on disk. The four example topics come from `KnowledgeGraphUiTest.sample`.
- `scripts/prepare.mjs` encodes the app fonts as WOFF2, crops the lighthouse previews, builds WebP sizes from `screenshots.json` and bundles local JS and CSS. `components/Screenshot.tsx` uses the same dimensions for native image selection. Update the manifest when a source capture changes dimensions and check the `sizes` hints after layout changes. The guides retain the full PNGs and font licenses. Keep the original art for the [walkthrough renderer](../tools/docs/render_tour.py) in `art/horizon.svg`.
- `client/home.js` handles input without React hydration. `client/motion.js` loads GSAP core only for visitors who allow motion. Paused timelines follow native scroll, with geometry measured after layout changes. Pause or reduced motion puts both frames in their final positions.
- `client/previews.js` seeks through the recorded reply as the phone travels. On arrival it follows the current section, keeps hidden gallery links out of the tab order and plays each new chapter once. Pause, reduced motion and Save-Data suppress automatic playback. The replay controls still work on request. Shared clip URLs reuse one download. The 19-second walkthrough loads only on **Watch demo**. See [capture and encoding](../docs/maintaining-docs.md#refresh-the-homepage-previews).
- The pinned Next version supports `unstable_runtimeJS: false` for this static page. `tools/docs/check_site.py` rejects framework scripts, missing motion assets, oversize bundles and broken internal links. Review that check on framework upgrades.
- `tools/docs/landing.py` overlays the Next index and its landing assets onto the MkDocs build. Keep the project prefix, canonical URL and preview server in sync when changing the host. See [publishing and media checks](../docs/maintaining-docs.md).

## Recent Changes

The opening still and reply come from the same recording with an sRGB transfer curve. The tour heading fades in place as the phone arrives below the header. The same phone shows Downloads before and after a search, the full Images workspace, the graph overview opening into Botany and the Incognito switch. The desktop catalog appears beside Downloads on wide screens. The phone preserves each recording’s proportions and centers the comparison over the square artwork in Images. Browser tests check the landing position and confirm that closing the mobile menu immediately hides its links from assistive technology.
