# CaraML design principles

## Overview

**One quiet workspace for local AI.** Carry the chat screen’s grain, drifting light and fine edges into setup, model management and settings. Let people see what is on their device, what is happening now and what they can do next. The content should read clearly even with every effect switched off.

## Colors

Use the active `AppTheme` palette, including custom seeds and dark mode. Primary indicates the main action, selection or measured progress. Secondary softens supporting controls. Tertiary is a small part of the ambient light. Use surface and ink roles for structure. Reserve error ink for failures and destructive actions. Pair every status with a word or icon.

## Typography

Use Bricolage Grotesque for the wordmark, page names and welcome headlines. Use DM Sans for actions, settings, file names and metadata. Keep Source Serif 4 for long-form reading and monospace for code and identifiers. Align changing numbers with tabular figures. Keep meaningful units with their values. Let long labels wrap before shrinking text.

## Layout

Use a single reading column with 16–24 dp side gutters on phones. Keep related labels and values 4–8 dp apart and allow 16–24 dp between groups. Align dividers with the text they separate. On wide windows keep the sidebar visible when space permits and cap the reading width. Respect safe areas, the keyboard and large type. Keep the final action reachable by scrolling.

## Elevation & Depth

Draw a single field of color and fine grain behind each page. Let the light drift on a 32-second loop in the creative workspace. Elsewhere it settles after a 900 ms entrance so a page at rest needs no background animation. Move the strongest pool toward the edge for reading and dense lists. Use translucent surfaces where controls float above scrolling content or where a group needs a boundary. Use a thin rim and a tonal change for depth. Turn off the field, blur and translucency together when soft effects are disabled.

## Shapes

Follow the theme’s 8, 12, 18 and 24 dp radii from small details through larger groups. Use a circle for an avatar or a single compact action. Reserve pills for short choices. Use the shared StatusMark for fit, availability and transfer states. Pair a 14 dp icon with a short label, a tinted wash and a fine edge. Use 20 dp app-bar and chat icons, 18 dp sidebar actions and smaller marks in history rows. Retain at least 48 dp interactive targets. Preserve focus rings and accessible names.

## Components

- **Navigation** uses the same frosted app bar on every page. Let content scroll behind the bar and keep the first item clear at rest. Align the navigation action, title and controls, allowing a second row at large text sizes. Show the active destination with a quiet fill and stronger ink.
- **Recent chats** expand in the sidebar. Search opens the full Chat history page. Keep the conversation title prominent and identify its mode with a small mark. Keep New chat available when Chats is collapsed. Anchor Search and Settings at the bottom.
- **Setup and chat** use the most open canvas. Give a welcome, an empty thread or a waiting state one focal illustration. Use a labeled Incognito switch in the app bar. Hide the setup shortcut once both speech models verify and keep speech management available in Settings.
- **Starter ideas** use small illustrated scenes in the palette of the horizon. A recurring subject can become a story, a picture or a moving scene. Each tap creates an editable draft. Withdraw the replacement shortcut as soon as the person edits it.
- **Writing** takes precedence over decoration. Hold the light at its current position while the editor has focus. Resume from that position when focus leaves. Keep the cursor, text selection and keyboard unobstructed.
- **Models and details** lead with identity and compatibility. Keep the query, filters and download actions easy to find. Separate variants with hairlines and allow technical names to wrap.
- **Downloads and device** put current work and capacity in context. Draw progress only from known values. Keep paused, missing, failed and unknown states distinct.
- **Settings** group controls by consequence. Keep a label next to its control and expose the current choice without relying on color.
- **Shortcuts** should lead to a real action at the point of need. Link storage readings to the files they describe. Keep selection discoverable without a long press. Offer a way back from every local filter, including when all results disappear.
- **Chat history** and **Knowledge graph** use the shared frosted page header, ambient background and Back action. Preserve the search and scroll position when the graph covers history. Draw the graph with the app’s body type, theme accent for topics and a single media legend. Keep labels upright on both halves. Pair the canvas with an equivalent list, explicit zoom controls and a full-title preview before opening a conversation.
- **Search and editing** keep the header stationary as the keyboard moves. Inset the scrolling content once. Let the drawer move the preview as a single layer and keep its original colors.
- **Motion** follows the shared motion policy. Respond immediately to a press, settle on release and reverse direction when navigating back. Use the 240 ms status timing for short changes. With reduced motion, stop ambient drift and spatial movement and use a brief opacity change or an immediate update.

## Do's and Don'ts

- Check compact and wide windows, light and dark themes, enlarged type, reduced motion and opaque surfaces using real Compose screens.
- Keep destructive actions explicit. Never imply an estimate is a measurement or invent a percentage.
- Avoid stacked glass panels, hard offset shadows, decorative badges and a separate accent for each destination.
- Keep shared visual behavior in `core/theme` and `core/ui`. Feature code owns the meaning of each state and action.
