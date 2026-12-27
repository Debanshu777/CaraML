---
description: Evidence-based CaraML visual review with fresh Pixel 9 screenshots, production Compose previews, exact redundancy and divider decisions, and a custom typography assessment.
---

# CaraML visual screen review

Reviewed **22 November 2026**, using fresh captures from a physical Pixel 9, real installed models, live Hugging Face results, and actual local responses. This replaces the earlier source-led audit. Each visual conclusion below points to a captured screen or an explicitly labeled Compose preview.

The strongest direction is **more conversation and output, less repeated interface text**. Keep the authored Pal and readable model identity where they help. Use familiar icons for frequent voice actions, compact metadata for diagnostics, and fewer overlapping outlines and separators.

The inspected changes already simplify the composer, reply controls and selected dividers. Next priorities are the two scoped rotation findings, oversized Settings actions, onboarding at large text, repeated model metadata and history prominence. The font recommendation is **DM Sans with limited Bricolage Grotesque 600**; no new family is needed to fix the confirmed layout problems.

## Evidence and build boundaries

| Evidence group | What it shows |
| --- | --- |
| A — baseline | APK `4780d254…`, built and installed during this review. Live dark/light screens, real catalog/model records, normal and 200% text |
| B — intermediate chat | APK `f493c0d9…`. Real replies, the first microphone/button revision, and full-screen 320dp/200% checks |
| C — revised non-chat screens | APK `66269004…`. Current filters, model rows, details tabs, Downloads and Settings after divider and type-role changes |
| D — compact chat | APK `e2d9a968…`, implementing the user’s latest direct feedback. Actual empty, keyboard and completed-reply captures, including the enlarged-keyboard failure |
| R — added rotation checks on E | Both actual camera-cutout edges, sidebar states, keyboard states and landscape Filters; failures are recorded below |
| E — native keyboard correction | APK `bda52eba…`. Physical long reply, keyboard open, actual draft editing and repeated opening at 320dp/200%; normal display restored afterward |
| F — rotation geometry correction | APK `bb2cb4f8…`. Actual conversation editing and open sidebar at both cutout edges, 100/200% text, and a corrected landscape filter footer |
| G — final keyboard intent correction | APK `141a20fa…`. Actual Back dismissal, compact-menu keyboard dismissal, enlarged sidebar round trip, and the remaining initial-chat focus limitation |
| P — controlled previews | Actual Compose controls, or an isolated byte-identical copy of the private onboarding layout, with controlled data. No microphone operation or real installation implied |
| T — type specimens | Actual bundled TTF files rendered side by side. A font comparison, not a native app screenshot |

The phone is **1080 × 2424**, Android 17. Normal captures use its existing 460dpi override, approximately **376dp wide**, and 100% text. Narrow checks use **540dpi for a true 320dp viewport** and 200% text. Original density, text scale and System theme are restored after capture. Green 60/120 overlays are outside CaraML and are excluded from design judgments.

Images in this report are resized screenshot derivatives without cosmetic retouching. Original PNGs, layout dumps, hashes, build logs and preview harnesses remain under `build/unslop-review-20261122/`. Historical media and legacy Model Hub test wrappers are excluded from current-screen conclusions. There are no new iOS device captures or full desktop runtime captures; wide Compose previews are supplementary component evidence.

## Chat direction confirmed with the user

The latest instructions in **CaraML council · Visual craft** supersede the earlier permanent two-row proposal:

- Use one compact normal composer row, with a smaller model selector and microphone action.
- Use a speaker icon for read-aloud.
- Show compact reply metrics by default instead of a prominent Reply details action.
- Remove the persistent privacy subtitle and routine CaraML/Done labels.
- Adapt only when recording controls or enlarged text require it; do not shrink touch targets to force one row.

**Device verdict: accept the compact direction and the corrected conversation keyboard/menu behavior in the captured matrix. Two scoped rotation findings remain below; this is not a claim that every focus transition is solved.** [D04 — real reply](../assets/review/unslop-20261122/compact-04-chat-live-reply-dark.webp) confirms the speaker, default metrics, quiet background, absent repeated labels and one toolbar. The normal [keyboard-open composer](../assets/review/unslop-20261122/compact-03-chat-keyboard-dark.webp) retains usable model, microphone and Send controls.

![Compact conversation with a real local answer](../assets/review/unslop-20261122/compact-04-chat-live-reply-dark.webp){ width="240" }
![Same conversation at 320dp and 200 percent text](../assets/review/unslop-20261122/compact-05-chat-reply-320-200-dark.webp){ width="240" }

At 320dp/200%, model selection becomes a named icon, metrics wrap in complete units, and the composer remains visible with the keyboard closed. However, [D07 — settled native keyboard](../assets/review/unslop-20261122/compact-07-chat-keyboard-320-200-settled-dark.webp) reproduces a serious failure: the composer moves above the status bar and a large white area occupies the center. Two successive captures show the same result. This is a native integration failure, not a reason to reject the compact control direction. Visual craft corrected the Android keyboard adjustment mode. The E recapture below verifies the correction on the phone.

![Confirmed enlarged-keyboard failure before correction](../assets/review/unslop-20261122/compact-07-chat-keyboard-320-200-settled-dark.webp){ width="240" }

**E04/E06 — fixed and retested:** at 320dp/200%, an actual 221-token reply remained scrollable while the draft was edited. The draft, model selector, microphone and Send stayed between the status bar and keyboard. Hiding and reopening the keyboard retained the edited draft. The earlier white gap and offscreen composer did not recur. A Gboard font-change banner briefly increased keyboard height; it is an operating-system notification, not CaraML UI. Original 460dpi/100% text/System theme were restored and the sample draft cleared.

![Corrected native keyboard with an edited draft](../assets/review/unslop-20261122/keyboard-fix-04-keyboard-editing-320-200-dark.webp){ width="240" }
![Corrected keyboard after closing and reopening](../assets/review/unslop-20261122/keyboard-fix-06-keyboard-reopened-settled-320-200-dark.webp){ width="240" }

### What the baseline proved

[A05 — model label reduced to “Sm…”](../assets/review/unslop-20261122/baseline-05-chat-200-dark.webp) demonstrates that Dictate and Send consumed the available width. The controlled 320dp/200% recording preview shows a more severe failure: model selection disappears and Send becomes an orange vertical sliver.

![Baseline recording controls at 320dp and 200 percent text, controlled preview](../assets/review/unslop-20261122/preview-recording-before.webp){ width="240" }

This justified a layout correction. It did not justify making every normal conversation permanently taller. The intermediate revision made the controls readable, but its full-width model row and labeled reply buttons spent more vertical space than the user wanted.

### Empty Chat

Keep the welcoming character, but remove the persistent tap advertisement and generic supporting sentence when the prompt already supplies a clear starting action. The old full-screen 320dp/200% capture showed the Pal overlapping the headline. The compact revision now stacks Pal above the headline; [D02](../assets/review/unslop-20261122/compact-02-chat-empty-320-200-dark.webp) confirms that this overlap is fixed. The separate onboarding layout still needs the correction described below.

[B02 — full-screen overlap](../assets/review/unslop-20261122/intermediate-02-chat-320-200-light.webp) is device evidence, unlike a source-based guess about clipping. Prompt suggestions should remain quiet draft shortcuts, with fewer heavy rims. Do not replace removed decoration with more decorative icons.

### Conversation, voice and metrics

[B03 — real generated answer and outlined actions](../assets/review/unslop-20261122/intermediate-03-chat-reply-actions-light.webp) confirms that visible boundaries made playback easier to discover than the previous stacked text links. However, two large labels below every reply are still unnecessary for this user's preferred compact chat.

Use a bounded speaker action with an accessible name and tooltip. During playback, conventional Pause/Resume/Stop controls and a meaningful status must remain distinguishable. Metrics should be a quiet wrapping line, not a second card, a row of raised buttons, or a large default panel. A normal completed reply needs neither a repeated author name nor Done. Preserve actual error, stopped, limit and recording/transcription messages.

The same real sample prompt asked for three short robot-gardener names. B03 returned a definition; the later D04 run produced three names, with a different measured runtime. These are two actual samples, not a controlled quality comparison or evidence that UI changes improved inference. Respect the [documented starter quality limitation](../models.md#android-and-ios-onboarding-models), choose an honest representative demonstration, and keep UI and model quality judgments separate.

## Navigation drawer

[A06 — actual drawer](../assets/review/unslop-20261122/baseline-06-navigation-dark.webp) makes the destination and selected state obvious. Keep the authored identity and the utility separation above Settings. Preserve aligned icons and explicit Close. A quieter selected surface, smaller accent marker and reduced blurred route preview/warm wash are reasonable visual comparisons; the capture does not prove they are usability failures. The added rotation checks below now expose a cutout-side geometry failure; wider native desktop navigation remains outside this pass. Remove decorative row treatment before weakening destination labels. Video’s prominence should reflect its verified support, as discussed below.

## Rotation, both cutout edges and navigation state

The added check covers physical portrait → left landscape → right landscape → portrait, with keyboard and sidebar states at 100% and 200% text. Pixel window dumps confirm a **173px left cutout inset** in rotation 1 and a **173px right inset** in rotation 3. The initial-chat layout and ongoing conversation are distinct paths; passing one does not establish the other.

| Actual check | Earlier failure | Captured correction / remaining result |
| --- | --- | --- |
| Conversation keyboard, both cutout edges, 100% | Composer overlapped status bar | F02/F03 and G05 respect usable height |
| Conversation keyboard, both cutout edges, 200% | Controls became vertical slivers | F10/F11 and G15 retain readable draft and complete controls |
| Explicit Back dismissal | Keyboard immediately reopened | G06/G16 leave it hidden, with draft retained |
| Open menu from the compact landscape toolbar | Keyboard covered destinations | G08/G18 hide IME, end editing focus and expose navigation |
| Sidebar with cutout on left/right | Preview covered Close on left | F05/F07, G10/G12 show an unobstructed landscape Close |
| Lower sidebar destinations at enlarged text | Constrained viewport | G11 reaches Device by scrolling while Close/Settings remain available |
| Open sidebar returns to portrait | Panel closed and IME reappeared | F08/G13 retain the open panel with IME hidden; G13 has the header polish issue below |
| Landscape Filters, both edges and text sizes | View models was offscreen | F22/F23/F27/F28 keep it visible; F29 reaches Size by scrolling the rail |
| **Initial empty Chat draft rotates to wide navigation** | Not covered by the conversation pass | **G02 retains draft text but drops focus and IME** |

The short-height conversation now uses a side-by-side draft and toolbar. The separate header yields space while navigation remains an explicit composer action. Native bounds from F02/F03/F10/F11 confirm navigation, model, microphone and Send targets remain **at least 48dp** and outside the camera cutout. Single-line horizontal editing in this short viewport is a deliberate adaptation, not a reduction in user font size.

![Corrected enlarged landscape conversation keyboard](../assets/review/unslop-20261122/intent-fixed-15-right-keyboard-200.webp){ width="620" }
![Opening the compact menu now dismisses the keyboard](../assets/review/unslop-20261122/intent-fixed-18-right-menu-dismissed-keyboard-200.webp){ width="620" }
![Left-cutout sidebar with lower destinations reached by scrolling](../assets/review/unslop-20261122/intent-fixed-11-left-sidebar-scrolled-200.webp){ width="620" }

**Remaining focus issue:** G02 starts with an unsent draft in empty Chat. Rotation switches modal navigation to the persistent wide shell and drops editor focus/IME, although the draft survives. Keep editing continuity through that shell change. Both councils confirmed this separate limitation; it is not hidden by the passing conversation screenshots.

**Remaining drawer polish:** G13 returns an enlarged, scrolled drawer to portrait. Its restored scroll offset partly clips the header/wordmark and the top of Close. Close remained operable and was actually used, so this differs from the earlier preview obstruction. Keep the header fully accessible at the returned offset, or pin Close independently across viewport sizes.

![Remaining initial-chat focus drop after rotation; draft retained](../assets/review/unslop-20261122/intent-fixed-02-left-keyboard.webp){ width="620" }

The original failing captures are retained in group R, and F12/F13 retain the intermediate compact-menu failure. G06/G16/G18 verify the final dismissal correction. Original portrait rotation lock, 460dpi override, 100% text and System theme were restored; sample drafts were cleared. This matrix uses Android/Gboard on this Pixel. It is not native iOS landscape or every platform/route/state combination.

## Model picker

[A02 — actual installed records](../assets/review/unslop-20261122/baseline-02-model-picker-dark.webp) shows two SmolLM entries with the same displayed filename and different titles. A screenshot is not enough to conclude that their storage identities are duplicates, so do not automatically merge or delete them. Add a concise origin or installation distinction when the records would otherwise look identical.

Remove the line directly above Browse models once the action has its own boundary; it repeats the same grouping. Keep the full filename available in the picker and accessibility label. The normal composer only needs a concise model name or a recognizable selector, rather than the entire repository/quantization string.

## Images and Videos

[B06 — Images with no installed image model](../assets/review/unslop-20261122/intermediate-06-images-empty-light.webp) and [C01 — Videos with no installed video model](../assets/review/unslop-20261122/current-01-videos-empty-light.webp) make the missing prerequisite and Browse action understandable. They also repeat the same headline, tap invitation, supporting sentence and decorative structure.

Use task-specific copy such as **Create an image** or **Choose an image model**. Remove the fake input-like sample line when it is not editable; the model prerequisite and one useful action are sufficient. Keep one Pal rather than several competing decorative elements.

![Video empty state captured from the real app](../assets/review/unslop-20261122/current-01-videos-empty-light.webp){ width="240" }

Video still looks like an equally established capability in navigation. Its current [documented support limit](../models.md) does not establish a validated workflow. Qualify or gate the entry rather than asking people to discover the limitation after a large download.

### Generated image presentation

The controlled preview below uses the current result renderer with an **older, real benchmark-generated teapot image**. It is not a new image generation run. The output file hash matches the recorded benchmark result.

![Historical real generated image displayed by the current result renderer, controlled preview](../assets/review/unslop-20261122/preview-historical-image-current-renderer.webp){ width="240" }

The image naturally carries the visual interest. It needs less atmospheric background around it, and a practical inspect/save/share path. Those utilities are proposed work, not existing verified capabilities. Removing Done and repeated identity also benefits image results. A fresh supported image-generation run and missing/corrupt-file states remain outside this capture pass.

## Models and search

[A07 — baseline dark catalog](../assets/review/unslop-20261122/baseline-07-models-real-dark.webp), [A09 — 200% text](../assets/review/unslop-20261122/baseline-09-models-200-dark.webp), and [C02 — revised light catalog](../assets/review/unslop-20261122/current-02-models-light.webp) contain real catalog results. C02 shows **78,036 matches** and 30 loaded records; the count is capture-time data, not a stable product fact.

The model-name/publisher distinction, avatars and textual fit states work. The lighter row rules improve the revised screen. Keep them subtle between records and omit the final rule.

![Current real model results](../assets/review/unslop-20261122/current-02-models-light.webp){ width="240" }

The next removal pass should demote **likes** and perhaps popularity downloads from the first glance. Model identity, task and fit are more useful. Task identity can become plain secondary text instead of another filled pill. Keep meaningful fit uncertainty and any installed-variant count.

Recently viewed occupies two rows before exploration and truncates heavily at 200%. Preserve history, but make it collapsible or use compact single-column rows at enlarged text. Do not place it below an effectively endless catalog. The result summary can emphasize user-facing scope rather than loaded-record bookkeeping; any fit ranking must still state when it considers only loaded models.

Expose supported Text/Image discovery choices outside Filters. Do not present Video as established merely because it appears in this selector.

## Filters

[A08 — baseline](../assets/review/unslop-20261122/baseline-08-filters-dark.webp), [A10 — baseline at 200%](../assets/review/unslop-20261122/baseline-10-filters-200-dark.webp), and [C03 — revised](../assets/review/unslop-20261122/current-03-filters-light.webp) make the divider decision concrete.

![Filters after removing per-option rules](../assets/review/unslop-20261122/current-03-filters-light.webp){ width="240" }

**Keep the current spacing between radio options.** Text/Image/Video and GGUF/ONNX remain clearly readable without their previous horizontal rules. The active category marker and radio states do the useful work. A quiet rail boundary and sticky-footer boundary may stay.

Turn Reset into a quieter secondary action; its raised silhouette is stronger than necessary. The persistent filter dot should have truthful semantics about nondefault settings or current scope. Do not claim the split layout fails at large text: the actual A10 capture remained readable, overturning the earlier speculative criticism.

The additional [Sort capture](../assets/review/unslop-20261122/rotation-before-17-filters-sort.webp) retains useful conventional choices. Keep **Best fit among loaded** scoped; shortening it to an unqualified Best fit would overstate coverage. The actual [Size capture](../assets/review/unslop-20261122/rotation-before-18-filters-size.webp) has readable minimum/maximum values; preserve them rather than displaying an unlabeled track.

The [landscape filter capture](../assets/review/unslop-20261122/rotation-before-20-filters-landscape-open.webp) exposes a separate functional layout failure: View models is offscreen. The body’s fixed 240dp minimum plus the header/footer exceeds the short viewport. Reserve visible footer space and let the choices scroll within the remaining height. F22/F23 confirm the corrected footer at normal text, and F27/F28 at 200% text. The category rail now scrolls too, keeping Size reachable in F29. Keep the quieter styling recommendations separate from this functional correction.

## Model details and its three tabs

[C04 — Variants](../assets/review/unslop-20261122/current-04-variants-light.webp), [C05 — Model card](../assets/review/unslop-20261122/current-05-model-card-light.webp), and [C06 — Technical details](../assets/review/unslop-20261122/current-06-technical-light.webp) show live `Zyphra/ZONOS3-Mini` data.

The title treatment, three text tabs, selected underline, exact paths and downloadable artifact rows are useful. **Keep the active underline and subtle separators between artifacts.** The captured Variants screen exposes several files; it does not support a claim that the excerpt makes downloads inaccessible.

The actual redundancy is on Model card: the overview paragraph above the tabs repeats again inside the publisher article. Collapse or omit the shared excerpt when reading the full card. Preserve the publisher document itself, including its own headings, rules and images. Clearly identify publisher copy so a claim about real-time phones is not mistaken for CaraML validation.

Technical details is clearer without the internal line between the headline metrics and Architecture/Library. The white group surface already supplies grouping. Do not add another line to replace it.

### Language and tag duplication

[A14 — Languages](../assets/review/unslop-20261122/baseline-14-technical-languages-dark.webp) and [A15 — repeated language tags before Device fit](../assets/review/unslop-20261122/baseline-15-device-fit-dark.webp) show the same language codes twice. Remove language tags already represented by Languages. Collapse the remaining taxonomy, and move raw plumbing tags such as `endpoints_compatible` out of the ordinary view.

Move Device fit ahead of this large tag block. Keep **compatibility unverified**, estimate provenance and other consequential uncertainty visible at the download decision. Remove repeated framing, not the evidence that changes a person's choice.

## Downloads and removal

[A16 — installed inventory](../assets/review/unslop-20261122/baseline-16-downloads-dark.webp), [A17 — selection](../assets/review/unslop-20261122/baseline-17-downloads-selection-dark.webp), [A18 — confirmation](../assets/review/unslop-20261122/baseline-18-removal-dialog-dark.webp), and [C07 — revised list](../assets/review/unslop-20261122/current-07-downloads-light.webp) use the actual two-model inventory. No model was removed.

The trailing list rule is gone in C07; keep that change. Add a visible Select entry rather than relying on long press. Use one destructive verb: the current toolbar says Delete while the dialog says Remove. Confirmation should identify the selected count/model and device-removal consequence rather than repeat its title as a generic question.

Ready can be quiet text with a checkmark; repair/failure deserve stronger distinction. Text generation need not be a filled pill on every text-model row. Keep installed search and independent repair/removal recovery; a small inventory is not a reason to delete scalable management functions.

Transfer/recovery component previews confirm that distinct states need separate meaning. This review did not start a large new download, destroy an installation, or manufacture live failure. Queue aggregation and state recovery remain functional proposals to validate, not new measured defects.

## Device and recommendation profile

[A19 — live readings](../assets/review/unslop-20261122/baseline-19-device-dark.webp) shows 190 GB free, 201 MB of model storage, separate model memory budget/available memory and eight CPU cores. These are readings from that moment.

Storage and memory deserve the main space. Eight CPU cores does not need a card of comparable weight; combine hardware facts into a compact section. The captured cards also have a markedly smaller trailing gutter than leading gutter: normalize the horizontal padding before adding decoration.

**Balanced · Balanced** is an ambiguous summary, not proof that the two preferences are duplicates. [A20 — profile editor](../assets/review/unslop-20261122/baseline-20-profile-dark.webp) explains separate risk and optimization axes. Summarize them by name or show Default profile; retain both controls.

Device may move to utility navigation only if its evidence remains one contextual action from fit/storage decisions. Keep refresh, unavailable readings and estimate caveats.

## Settings

[C08 — light](../assets/review/unslop-20261122/current-08-settings-light.webp) and [C09 — dark](../assets/review/unslop-20261122/current-09-settings-dark.webp) confirm that the long **Manage onboarding models** button squeezes the supporting text into a narrow multi-line column.

![Current Settings and its oversized management action](../assets/review/unslop-20261122/current-08-settings-light.webp){ width="240" }

Use a navigable **Local AI** row with a concise readiness summary and trailing chevron, or stack the action below the summary. Similarly, **Downloaded models** plus **Open downloads** repeats the same destination; make one clearly actionable row instead of a label beside a large duplicate label.

Remove **Make yourself at home** and **One family of colors, everywhere** from routine preferences. They add personality but no setting information. Rename rows to **Theme**, **Accent color**, and **Reduce motion**. Keep functional help only where it explains a consequence.

[A24 — expanded palette](../assets/review/unslop-20261122/baseline-24-palette-light.webp) shows decorative four-color tiles above an actual seed picker, **Color 1**, and palette-style choices. Show the selected accent/name, not a separate decorative palette. Use meaningful seed names and disclose algorithmic palette styles as advanced. Preserve saved preferences.

### Conversation and runtime defaults

[A26](../assets/review/unslop-20261122/baseline-26-settings-generation-light.webp), [A28](../assets/review/unslop-20261122/baseline-28-settings-runtime-light.webp), and [A29](../assets/review/unslop-20261122/baseline-29-settings-gpu-light.webp) support these exact edits:

- State **Applies to new conversations** once. Remove the repeated explanation above System prompt.
- Replace System prompt plus a separate Instructions field label with one clear field label; keep its accessibility name.
- Remove **Current: Auto** when the checked Auto option already states it.
- Move cache thresholds and detailed tradeoffs into help. Keep a concise consequence beside Auto.
- Correct absolute determinism, cache speed/quality and universal Vulkan performance claims; distinguish a preference from actual backend execution.

The boundary between major Settings sections can remain. Rules after every row and inside already spaced subgroups are expendable. A border around a text field or a meaningful focus indicator is not decorative redundancy.

### Calibration

[A27 — actual optional dialog](../assets/review/unslop-20261122/baseline-27-calibration-dialog-light.webp) is understandable and offers Skip. Keep the short purpose and local-data explanation. A user who explicitly opened calibration needs a clear Run action; the preceding large card and repeated action wording can be reduced. Active, cancelled and completed calibration states were not exercised live in this pass.

## Onboarding

[A22 — live verified completion](../assets/review/unslop-20261122/baseline-22-onboarding-ready-dark.webp) is coherent: one main Start chatting action and three explicit capabilities. It repeats readiness in the subtitle, hero, sentence and each row. Remove the extra summary sentence/subtitle before deleting useful per-capability status.

Welcome, installation and failure were rendered without resetting the real app. The preview harness copies the production private layout byte-for-byte into an isolated package and supplies controlled snapshots under CaraMLTheme. File sizes in these fixtures are not live download totals.

![Controlled normal-text onboarding welcome](../assets/review/unslop-20261122/preview-onboarding-welcome.webp){ width="220" }
![Controlled 320dp 200 percent onboarding welcome](../assets/review/unslop-20261122/preview-onboarding-welcome-200.webp){ width="220" }

At normal size, the capability-first presentation works. At 320dp/200%, reserving a side column for Pal squeezes offline kit into midword wrapping. Stack Pal above the copy or remove its reserved column at large text. Keep user font scaling.

![Controlled onboarding failure with two retry scopes](../assets/review/unslop-20261122/preview-onboarding-failure.webp){ width="220" }

The single failed dictation row exposes both Retry dictation and Retry setup. Choose one primary recovery for that state, or make the global action's broader scope explicit. Keep distinct verification, queued and ready semantics, independent repair and Continue later. Do not remove error recovery to make this screen shorter.

## Exact line and divider decisions

| Location | Decision | Reason |
| --- | --- | --- |
| Between individual filter options | Remove; C03 confirms improvement | Radio selection, labels and spacing already separate options |
| Between Type/Sort/Size rail rows | Remove | Active category surface/marker supplies the structure |
| Vertical filter rail/content boundary | Keep quiet | Separates categories from their options |
| Horizontal pinned filter-footer boundary | Keep quiet | Separates the fixed action from scrollable choices |
| Above Browse models in picker | Remove | The action boundary and spacing already group it |
| Between model/artifact records | Keep subtle | Helps scan repeated records and pair actions with files |
| After final record | Remove; C07 confirms | No following group needs separation |
| Active details-tab underline | Keep | Communicates selected destination |
| Internal Technical metric line | Remove; C06 confirms | Shared group surface and spacing are sufficient |
| App-rendered Languages/Tags group separators | Simplify after removing duplicated taxonomy | Keep headings/spacing; preserve publisher document rules |
| Before Settings in drawer | Keep subtle | Separates utility from creation destinations |
| Every Settings preference row | Reduce to section-level boundaries | Titles, spacing and control alignment can group ordinary preferences |
| Input/focus/selection boundary | Keep | Functional affordance, not filler |
| Publisher-authored README rules | Preserve | Document content rather than app chrome |

## Priorities after the verified compact-chat changes

| Priority | Follow-up | Evidence |
| --- | --- | --- |
| 1 | Preserve initial-chat focus through the modal-to-wide-shell rotation; keep returned drawer header fully accessible | G02/G13; conversation keyboard/menu fixes pass |
| 2 | Stack onboarding Pal/copy at large text | Controlled welcome at 320dp/200% |
| 3 | Replace the oversized Settings management action with a clear row or stacked action | C08/C09 |
| 4 | Remove repeated model-card excerpt, language tags, ordinary labels and Auto summaries | C05, A14/A15, A26/A28/A29 |
| 5 | Reduce recent-history and popularity-metadata dominance | A09, C02 |
| 6 | Clarify identical installed-model presentation and destructive-action wording | A02, A16–18, C07 |

These are scoped recommendations; they do not authorize deleting functional capability, persisted settings or installed files.

## Custom font decision

**Retain DM Sans for ordinary UI and conversation, with Bricolage Grotesque 600 for limited brand/first-use moments.** The [normal specimen](../assets/review/unslop-20261122/preview-font-specimen.webp), [enlarged specimen](../assets/review/unslop-20261122/preview-font-specimen-200.webp), and native revised screens support quieter ordinary headings. Action labels at weight 500 remain a specimen-based proposal: current action tokens still use Bold. Retain semibold model identity against quieter publisher metadata. The specimen’s “Current” column means the baseline at generation time, before the council’s revised typography.

Both families are already bundled offline. The [official DM Sans description](https://github.com/google/fonts/blob/main/ofl/dmsans/DESCRIPTION.en_us.html) targets smaller text and documents Latin Extended coverage; local provenance records explicit static instances. No comparative Plex/Instrument native specimen was rendered, so this review does not claim a measured winner over those families.

Font-table inspection found that the bundled DM Sans files lack `tnum` and use proportional digits. Merely requesting tabular figures in a style cannot create them. Use a verified tabular face or the existing monospace for counters that actually need stable widths. Sample non-Latin coverage also requires native fallback testing. Preserve Markdown emphasis and code alignment.

## Better showcase

Lead with a short real request and a useful real result. Keep the model available without allowing repository names, privacy slogans, repeated author/status labels, or large action bars to dominate the conversation. For Images, show the actual output at useful size and make inspection/export practical. Do not use a historical image inside a fresh preview as evidence of a new generation run.

Show installation/verification once, then the offline task, then a clear model-fit decision. Keep edited timing separate from benchmark evidence. Observed starter answers varied between runs; select a representative model and prompt that satisfy the task, with limitations stated.

## Council and acceptance record

The three sub-agent reviews were rerun against fresh renders. **Product clarity** corrected earlier speculative filter/excerpt claims after inspecting pixels. **Visual craft** implemented the user's separately authorized controls and divider changes, then received the user's newer compact-chat feedback. That newer preference is the governing direction, not the earlier label-heavy compromise.

Product clarity independently accepted D01–05 and rejected final acceptance of D07 until native keyboard correction. The E pass then exercised those conditions: keyboard show/hide, actual draft editing, and a long reply. Both councils independently accepted the corrected pictured states. Native layout tests were corrected to allow the scroll container beneath fixed chrome while retaining strict bounds checks for composer controls; the screenshot remained the decisive visual check.

Product clarity and Visual craft independently accepted the final G conversation Back/menu behavior, landscape geometry and scroll reachability, with the same two scoped rotation follow-ups.

Council agreement is a design assessment. The final report distinguishes visible device results, controlled-state render results, and untested behavior. No microphone recordings, model deletions, new large downloads, new iOS/device speech validation, or comprehensive screen-reader/contrast audit are claimed.

The high-confidence remaining work is the redundant metadata/copy and the named layout cases reproduced above. Color restraint, card hierarchy and exact button emphasis are design judgments to compare in actual renders. Keep all error, incompatibility, verification and destructive-action meaning even when the ordinary UI becomes much quieter.

## Capture index

The gallery below links every included physical screenshot. Group letters identify different APK snapshots; they must not be treated as one unchanged build. [Image hashes, build hashes and preview provenance](../assets/review/unslop-20261122/provenance.json) accompany the report.

### A — baseline

| Capture | Screen |
| --- | --- |
| 01 | [chat empty dark](../assets/review/unslop-20261122/baseline-01-chat-empty-dark.webp) |
| 02 | [model picker dark](../assets/review/unslop-20261122/baseline-02-model-picker-dark.webp) |
| 03 | [chat keyboard dark](../assets/review/unslop-20261122/baseline-03-chat-keyboard-dark.webp) |
| 04 | [chat live reply dark](../assets/review/unslop-20261122/baseline-04-chat-live-reply-dark.webp) |
| 05 | [chat 200 dark](../assets/review/unslop-20261122/baseline-05-chat-200-dark.webp) |
| 06 | [navigation dark](../assets/review/unslop-20261122/baseline-06-navigation-dark.webp) |
| 07 | [models real dark](../assets/review/unslop-20261122/baseline-07-models-real-dark.webp) |
| 08 | [filters dark](../assets/review/unslop-20261122/baseline-08-filters-dark.webp) |
| 09 | [models 200 dark](../assets/review/unslop-20261122/baseline-09-models-200-dark.webp) |
| 10 | [filters 200 dark](../assets/review/unslop-20261122/baseline-10-filters-200-dark.webp) |
| 11 | [details variants dark](../assets/review/unslop-20261122/baseline-11-details-variants-dark.webp) |
| 12 | [model card dark](../assets/review/unslop-20261122/baseline-12-model-card-dark.webp) |
| 13 | [technical dark](../assets/review/unslop-20261122/baseline-13-technical-dark.webp) |
| 14 | [technical languages dark](../assets/review/unslop-20261122/baseline-14-technical-languages-dark.webp) |
| 15 | [device fit dark](../assets/review/unslop-20261122/baseline-15-device-fit-dark.webp) |
| 16 | [downloads dark](../assets/review/unslop-20261122/baseline-16-downloads-dark.webp) |
| 17 | [downloads selection dark](../assets/review/unslop-20261122/baseline-17-downloads-selection-dark.webp) |
| 18 | [removal dialog dark](../assets/review/unslop-20261122/baseline-18-removal-dialog-dark.webp) |
| 19 | [device dark](../assets/review/unslop-20261122/baseline-19-device-dark.webp) |
| 20 | [profile dark](../assets/review/unslop-20261122/baseline-20-profile-dark.webp) |
| 21 | [settings dark](../assets/review/unslop-20261122/baseline-21-settings-dark.webp) |
| 22 | [onboarding ready dark](../assets/review/unslop-20261122/baseline-22-onboarding-ready-dark.webp) |
| 23 | [settings light](../assets/review/unslop-20261122/baseline-23-settings-light.webp) |
| 24 | [palette light](../assets/review/unslop-20261122/baseline-24-palette-light.webp) |
| 25 | [settings recommendations light](../assets/review/unslop-20261122/baseline-25-settings-recommendations-light.webp) |
| 26 | [settings generation light](../assets/review/unslop-20261122/baseline-26-settings-generation-light.webp) |
| 27 | [calibration dialog light](../assets/review/unslop-20261122/baseline-27-calibration-dialog-light.webp) |
| 28 | [settings runtime light](../assets/review/unslop-20261122/baseline-28-settings-runtime-light.webp) |
| 29 | [settings gpu light](../assets/review/unslop-20261122/baseline-29-settings-gpu-light.webp) |

### B — intermediate chat

| Capture | Screen |
| --- | --- |
| 01 | [chat empty light](../assets/review/unslop-20261122/intermediate-01-chat-empty-light.webp) |
| 02 | [chat 320 200 light](../assets/review/unslop-20261122/intermediate-02-chat-320-200-light.webp) |
| 03 | [chat reply actions light](../assets/review/unslop-20261122/intermediate-03-chat-reply-actions-light.webp) |
| 04 | [reply details light](../assets/review/unslop-20261122/intermediate-04-reply-details-light.webp) |
| 05 | [reply 320 200 light](../assets/review/unslop-20261122/intermediate-05-reply-320-200-light.webp) |
| 06 | [images empty light](../assets/review/unslop-20261122/intermediate-06-images-empty-light.webp) |

### C — revised non-chat

| Capture | Screen |
| --- | --- |
| 01 | [videos empty light](../assets/review/unslop-20261122/current-01-videos-empty-light.webp) |
| 02 | [models light](../assets/review/unslop-20261122/current-02-models-light.webp) |
| 03 | [filters light](../assets/review/unslop-20261122/current-03-filters-light.webp) |
| 04 | [variants light](../assets/review/unslop-20261122/current-04-variants-light.webp) |
| 05 | [model card light](../assets/review/unslop-20261122/current-05-model-card-light.webp) |
| 06 | [technical light](../assets/review/unslop-20261122/current-06-technical-light.webp) |
| 07 | [downloads light](../assets/review/unslop-20261122/current-07-downloads-light.webp) |
| 08 | [settings light](../assets/review/unslop-20261122/current-08-settings-light.webp) |
| 09 | [settings dark](../assets/review/unslop-20261122/current-09-settings-dark.webp) |

### D — user-requested compact chat

| Capture | Screen |
| --- | --- |
| 01 | [chat empty dark](../assets/review/unslop-20261122/compact-01-chat-empty-dark.webp) |
| 02 | [chat empty 320 200 dark](../assets/review/unslop-20261122/compact-02-chat-empty-320-200-dark.webp) |
| 03 | [chat keyboard dark](../assets/review/unslop-20261122/compact-03-chat-keyboard-dark.webp) |
| 04 | [chat live reply dark](../assets/review/unslop-20261122/compact-04-chat-live-reply-dark.webp) |
| 05 | [chat reply 320 200 dark](../assets/review/unslop-20261122/compact-05-chat-reply-320-200-dark.webp) |
| 06 | [chat keyboard 320 200 dark](../assets/review/unslop-20261122/compact-06-chat-keyboard-320-200-dark.webp) |
| 07 | [chat keyboard 320 200 settled dark](../assets/review/unslop-20261122/compact-07-chat-keyboard-320-200-settled-dark.webp) |



### E — native keyboard correction

| Capture | Screen |
| --- | --- |
| 01 | [keyboard normal dark](../assets/review/unslop-20261122/keyboard-fix-01-keyboard-normal-dark.webp) |
| 02 | [long reply 320 200 dark](../assets/review/unslop-20261122/keyboard-fix-02-long-reply-320-200-dark.webp) |
| 03 | [keyboard 320 200 dark](../assets/review/unslop-20261122/keyboard-fix-03-keyboard-320-200-dark.webp) |
| 04 | [keyboard editing 320 200 dark](../assets/review/unslop-20261122/keyboard-fix-04-keyboard-editing-320-200-dark.webp) |
| 05 | [keyboard reopened 320 200 dark](../assets/review/unslop-20261122/keyboard-fix-05-keyboard-reopened-320-200-dark.webp) |
| 06 | [keyboard reopened settled 320 200 dark](../assets/review/unslop-20261122/keyboard-fix-06-keyboard-reopened-settled-320-200-dark.webp) |
| 07 | [restored normal reply dark](../assets/review/unslop-20261122/keyboard-fix-07-restored-normal-reply-dark.webp) |

### R — additional rotation and filter captures on E

| Capture | Screen |
| --- | --- |
| 02 | [landscape left keyboard](../assets/review/unslop-20261122/rotation-before-02-landscape-left-keyboard.webp) |
| 03 | [landscape left keyboard focused](../assets/review/unslop-20261122/rotation-before-03-landscape-left-keyboard-focused.webp) |
| 04 | [landscape left keyboard settled](../assets/review/unslop-20261122/rotation-before-04-landscape-left-keyboard-settled.webp) |
| 05 | [landscape right after rotation](../assets/review/unslop-20261122/rotation-before-05-landscape-right-after-rotation.webp) |
| 07 | [landscape right sidebar open](../assets/review/unslop-20261122/rotation-before-07-landscape-right-sidebar-open.webp) |
| 08 | [landscape left sidebar open](../assets/review/unslop-20261122/rotation-before-08-landscape-left-sidebar-open.webp) |
| 09 | [portrait sidebar after rotation](../assets/review/unslop-20261122/rotation-before-09-portrait-sidebar-after-rotation.webp) |
| 10 | [landscape left 200](../assets/review/unslop-20261122/rotation-before-10-landscape-left-200.webp) |
| 11 | [landscape left keyboard 200](../assets/review/unslop-20261122/rotation-before-11-landscape-left-keyboard-200.webp) |
| 12 | [landscape right keyboard 200](../assets/review/unslop-20261122/rotation-before-12-landscape-right-keyboard-200.webp) |
| 17 | [filters sort](../assets/review/unslop-20261122/rotation-before-17-filters-sort.webp) |
| 18 | [filters size](../assets/review/unslop-20261122/rotation-before-18-filters-size.webp) |
| 19 | [filters left landscape](../assets/review/unslop-20261122/rotation-before-19-filters-left-landscape.webp) |
| 20 | [filters landscape open](../assets/review/unslop-20261122/rotation-before-20-filters-landscape-open.webp) |

### F — rotation geometry before final focus fix

| Capture | Screen |
| --- | --- |
| 02 | [left keyboard](../assets/review/unslop-20261122/rotation-fixed-02-left-keyboard.webp) |
| 03 | [right keyboard](../assets/review/unslop-20261122/rotation-fixed-03-right-keyboard.webp) |
| 04 | [portrait keyboard return](../assets/review/unslop-20261122/rotation-fixed-04-portrait-keyboard-return.webp) |
| 05 | [left sidebar](../assets/review/unslop-20261122/rotation-fixed-05-left-sidebar.webp) |
| 06 | [left sidebar scrolled](../assets/review/unslop-20261122/rotation-fixed-06-left-sidebar-scrolled.webp) |
| 07 | [right sidebar](../assets/review/unslop-20261122/rotation-fixed-07-right-sidebar.webp) |
| 08 | [portrait sidebar return](../assets/review/unslop-20261122/rotation-fixed-08-portrait-sidebar-return.webp) |
| 10 | [left keyboard 200](../assets/review/unslop-20261122/rotation-fixed-10-left-keyboard-200.webp) |
| 11 | [right keyboard 200](../assets/review/unslop-20261122/rotation-fixed-11-right-keyboard-200.webp) |
| 12 | [right sidebar 200](../assets/review/unslop-20261122/rotation-fixed-12-right-sidebar-200.webp) |
| 13 | [right sidebar 200 settled](../assets/review/unslop-20261122/rotation-fixed-13-right-sidebar-200-settled.webp) |
| 15 | [portrait keyboard 200 return](../assets/review/unslop-20261122/rotation-fixed-15-portrait-keyboard-200-return.webp) |
| 22 | [filter left landscape](../assets/review/unslop-20261122/rotation-fixed-22-filter-left-landscape.webp) |
| 23 | [filter right landscape](../assets/review/unslop-20261122/rotation-fixed-23-filter-right-landscape.webp) |
| 25 | [filter size landscape](../assets/review/unslop-20261122/rotation-fixed-25-filter-size-landscape.webp) |
| 27 | [filter right 200](../assets/review/unslop-20261122/rotation-fixed-27-filter-right-200.webp) |
| 28 | [filter left 200](../assets/review/unslop-20261122/rotation-fixed-28-filter-left-200.webp) |
| 29 | [filter size rail 200](../assets/review/unslop-20261122/rotation-fixed-29-filter-size-rail-200.webp) |

### G — final keyboard-intent correction

| Capture | Screen |
| --- | --- |
| 02 | [initial draft after left rotation; keyboard/focus dropped](../assets/review/unslop-20261122/intent-fixed-02-left-keyboard.webp) |
| 05 | [left conversation keyboard](../assets/review/unslop-20261122/intent-fixed-05-left-conversation-keyboard.webp) |
| 06 | [back kept keyboard hidden](../assets/review/unslop-20261122/intent-fixed-06-back-kept-keyboard-hidden.webp) |
| 08 | [left menu dismissed keyboard](../assets/review/unslop-20261122/intent-fixed-08-left-menu-dismissed-keyboard.webp) |
| 10 | [left sidebar 200](../assets/review/unslop-20261122/intent-fixed-10-left-sidebar-200.webp) |
| 11 | [left sidebar scrolled 200](../assets/review/unslop-20261122/intent-fixed-11-left-sidebar-scrolled-200.webp) |
| 12 | [right sidebar 200](../assets/review/unslop-20261122/intent-fixed-12-right-sidebar-200.webp) |
| 13 | [portrait sidebar return at 200%; header partly clipped](../assets/review/unslop-20261122/intent-fixed-13-portrait-sidebar-200-return.webp) |
| 15 | [right keyboard 200](../assets/review/unslop-20261122/intent-fixed-15-right-keyboard-200.webp) |
| 16 | [back kept keyboard hidden 200](../assets/review/unslop-20261122/intent-fixed-16-back-kept-keyboard-hidden-200.webp) |
| 18 | [right menu dismissed keyboard 200](../assets/review/unslop-20261122/intent-fixed-18-right-menu-dismissed-keyboard-200.webp) |

## Verification and limits

The first frozen compact-chat build passed 61 focused chat tests and produced 121 Compose renders. The subsequent F geometry/filter pass recorded 96 passing checks and 125 controlled renders. The final G focus change passed 73 broader chat/sidebar checks and 12 targeted checks; those sets overlap and are not summed. The keyboard correction rebuilt Android successfully and confirmed `adjustResize` in its merged manifest. All seven native layout checker tests passed; they cover panning, occlusion, missing keyboard, fixed-header scroll semantics and microphone bounds. Main review checked actual screenshots and layout bounds, rather than relying on those fixture results alone. Strict MkDocs, the project site checker (15 pages), and `git diff --check` passed. The generated report was opened locally to inspect its images and table layout. The published index contains 101 physical screenshots across different build snapshots plus 11 explicitly labeled preview/specimen images; counts are artifacts, not unique screens or a claim of full combinatorial coverage. Full `verifyProject` and native iOS/desktop application runs were not repeated for this visual pass.

This is a screen-by-screen Android visual audit plus supplementary previews of controlled states. It is not a complete interaction certification across Android, iOS and desktop, a fresh image/video benchmark, or a screen-reader/contrast conformance audit. Remaining state/platform gaps are described beside their evidence.

## Markdown follow-up

The subsequent screenshot-led Markdown check found two concrete rendering defects: chat used plain text during generation, and default table cells truncated content to one line. Live and completed replies now share the incremental Markdown renderer, table cells wrap, and literal code has a language label, accessible Copy icon and overflow-only horizontal-scroll cue. Replacing cumulative content also resets parser and renderer caches together.

The [before-and-after Markdown evidence](../capture-archive.md#observed-before-and-after) separates known-valid production Compose fixtures from physical Pixel model output. Eight report images and their hashes are in a [separate manifest](../assets/review/markdown-20261122/provenance.json), outside the original 101+11 audit index. The updated Android APK (`15ca0e…`) built successfully; 47 focused Markdown/chat/composer/window tests passed, followed by native streaming, completed-code and horizontal-pan checks. The model did not emit a table for the live table request, so controlled renders establish the table correction. Generated code was not executed, and no syntax highlighting is claimed. The earlier rotation limitations remain open.

## Method and attribution

Applied [Unslop by Damir Sokolovsky (@heydamir)](https://github.com/heydamir/unslop/blob/main/skills/unslop/SKILL.md), licensed CC BY 4.0, with its signs and token references. Its visual principles were adapted to an accessible native Compose application. The user’s explicit compact-control direction takes precedence over the council’s earlier button-heavy proposal.
