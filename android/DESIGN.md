---
name: Gravity Android
description: Flat desktop-derived tools with native Android controls and behavior.
colors:
  canvas-light: "#FFFFFF"
  canvas-dark: "#161616"
  canvas-weak-light: "#FAFAFA"
  canvas-weak-dark: "#101010"
  command-light: "#EEEEEE"
  command-dark: "#2E2E2E"
  text-light: "#161616"
  text-dark: "#EDEDED"
  strong-text-light: "#0A0A0A"
  strong-text-dark: "#FAFAFA"
  secondary-text-light: "#5C5C5C"
  secondary-text-dark: "#AEAEAE"
  border-light: "#E6E6E6"
  border-dark: "#2D2D2D"
  strong-border-light: "#CCCCCC"
  strong-border-dark: "#454545"
  accent-light: "#242424"
  accent-dark: "#DBDBDB"
  link-light: "#3A5BF6"
  link-dark: "#A2BCFF"
  selection: "#3B5CF6"
  focus-ring: "#7698FD"
typography:
  title2:
    fontFamily: Inter
    fontSize: "20sp"
    fontWeight: 530
    lineHeight: "26sp"
    letterSpacing: "-0.32sp"
  headline:
    fontFamily: Inter
    fontSize: "16sp"
    fontWeight: 530
    lineHeight: "22sp"
    letterSpacing: "-0.16sp"
  body:
    fontFamily: Inter
    fontSize: "15sp"
    fontWeight: 440
    lineHeight: "23sp"
  subheadline:
    fontFamily: Inter
    fontSize: "14sp"
    fontWeight: 440
    lineHeight: "20sp"
  footnote:
    fontFamily: Inter
    fontSize: "13sp"
    fontWeight: 440
    lineHeight: "18sp"
  labelLarge:
    fontFamily: Inter
    fontSize: "14sp"
    fontWeight: 530
    lineHeight: "20sp"
  terminal-output:
    fontFamily: OpenMono
    fontSize: "12sp"
    lineHeight: "17sp"
rounded:
  sm: "6dp"
  control: "8dp"
  card: "10dp"
  panel: "12dp"
  sheet: "16dp"
spacing:
  s4: "4dp"
  s8: "8dp"
  s10: "10dp"
  s12: "12dp"
  screenHorizontal: "16dp"
components:
  button-primary:
    rounded: "{rounded.control}"
    typography: "{typography.labelLarge}"
    padding: "10dp 16dp"
  command-surface:
    rounded: "{rounded.control}"
    padding: "12dp"
---

> **Gravity identity:** the visual direction for the Gravity client is in
> [DESIGN-GRAVITY.md](DESIGN-GRAVITY.md). It overrides the visual tokens and chat styling
> below; the behavior, accessibility, and native-control rules in this document still apply.

# Design System: Gravity Android

## Overview

Gravity uses OpenCode's desktop visual language inside a Kotlin and Jetpack Compose Android application. The established character is restrained, dense, and functional: flat neutral surfaces, hairline separation, small corners, Inter labels, and code-oriented output. Material 3 Expressive provides native control structure and interaction behavior.

This is a descriptive capture of the incumbent system, including the native Terminal, Git, and Browser tools. Source code is authoritative. It does not establish a new creative metaphor or claim live browser-host visual verification. Values in the frontmatter use native dp and sp units, not web pixels.

**Key Characteristics:**

- Flat surfaces with hairline borders and restrained floating-surface shadows.
- Desktop-derived typography with Android font scaling.
- Native dialogs, menus, text fields, system back, IME handling, and accessibility semantics.
- Explicit connection, selection, confirmation, and browser-control states.

Authority: `AGENTS.md`; `core/src/main/kotlin/ai/opencode/core/ui/BrandPalette.kt`, `OpenCodeColors.kt`, `OpenCodeTypography.kt`, `OpenCodeShapes.kt`, `OpenCodeSurfaces.kt`, `OpenCodeButtons.kt`, and `TapTarget.kt`; and the `GravityTerminalView.kt`, `GravityGitView.kt`, `GravityBrowserView.kt`, and `SessionGravityToolsView.kt` implementations in `feature/session/src/main/kotlin/ai/opencode/feature/session/`.

## Colors

The default Gravity palette is neutral, with separate blue selection and focus signals. The light and dark frontmatter values describe `BrandPalette.opencode` at standard contrast. The runtime theme remains the source for other palettes, dynamic System colors, and increased contrast.

### Primary

The neutral `accent-light` and `accent-dark` roles provide the primary action color. Resolve primary backgrounds and their contrasting foregrounds through Material roles; do not hardcode one appearance into a screen. Selection blue is for selected controls, not the primary button fill. The focus ring has its own blue token.

### Tertiary

The light and dark link roles provide navigation and unread/new-item signals. They are distinct from the neutral primary accent.

### Neutral

Canvas, command fill, primary text, strong text, secondary text, and borders each have light and dark roles. `OpenCodeSurfaces.commandFill` resolves to `surfaceStrong` in light mode and `userBubble` in dark mode. Floating fills use canvas in light mode and a derived step between code band and user bubble in dark mode.

Use `OpenCodeTheme.colors` for semantic roles and `MaterialTheme.colorScheme` for Material controls. Increased contrast can promote borders and text to stronger variants. Destructive actions use `colors.destructive`; failure and warning roles remain available in the core theme. Terminal/Git confirmation destruction is explicitly red. The tools currently display their shared error message with `destructive` as well; this is an observed implementation detail, not a new global color rule.

**The Semantic Role Rule.** Use the resolved theme roles rather than copying swatch values into feature code.

## Typography

Inter is bundled for interface text. The variable font maps Normal to actual axis weight 440 and Medium to 530; SemiBold uses 600 and Bold uses 670. Frontmatter weights describe the actual Inter axes. Native code still selects the corresponding Compose weight.

OpenMono is bundled for code, paths, and tool output, including Terminal output and the Git diff viewer. Its Regular face also serves Medium, while Bold also serves SemiBold, avoiding synthesized weights.

The tool screen title uses `title2`; branch names use `headline`; ordinary and empty-state text uses `body`; status and supporting text uses `footnote`. Material controls inherit the mapped typography, including `labelLarge`. Shared alert dialogs provide `headline` titles and `subheadline` bodies. Terminal text is selectable, unwrapped, and uses the terminal-output role. Git diff text is selectable, unwrapped monospace at the same font size, with inherited line height rather than an explicit terminal line height.

**The Native Scale Rule.** Keep text in sp and allow platform font scaling; never freeze the interface to a screenshot's pixel size.

## Layout

The three Operate tools share a full-screen native `Dialog`, a background `Surface`, safe drawing insets, IME padding, and the standard horizontal screen inset. The header has a minimum height (56dp), a weighted title, Refresh, and Close. Loading or busy state shows a full-width linear progress indicator; the resting slot is a small spacer. Error and notice text sit below the header.

Tool content is a vertical column with the established stack spacing. Terminal output, Git's file list, and the Browser frame each take the remaining vertical space. Fields and adjacent actions use weighted rows; actions next to input fields have a minimum height (56dp). Terminal special keys and Browser navigation controls scroll horizontally. The layout is native and width-driven; these tools do not define a separate tablet breakpoint or web-style grid.

Terminal output has internal command-surface padding and scrolls vertically and horizontally. Git file rows have a minimum height (60dp), a checkbox, a weighted two-line path and status column, and a divider. Confirmation bodies scroll at a maximum height (360dp); the diff viewport has its own maximum height (460dp).

Maintain Android's minimum interactive target (48dp). Use Material controls or the shared target helpers instead of making small text into a small hit area. Treat this as the system requirement, not a claim that every custom clickable region has been measured on a device.

## Elevation & Depth

The base interface is flat. For the default brand palette, the Material color mapping clears the surface tint; shared alert dialogs explicitly use zero tonal elevation. Separation comes from fills and hairlines, not glass or blur. `OpenCodeSurfaces` defines a hairline (1dp), a restrained raised shadow (1.5dp), and a popover shadow (4dp). These are native elevation values, not CSS shadow recipes. Preserve Material's native menu/dialog behavior rather than inventing a separate animation or floating card treatment for the tools.

## Shapes

Controls and the Terminal output surface use the shared control shape. Shared dialogs use the panel radius and a hairline outline. Cards, panels, and sheets retain their separate shared radii; a capsule exists for specific shared uses but is not the default button shape. Material's theme shape mapping uses small corners for menus and fields. The Browser frame is a rectangular command-fill area with an aspect-fit image; its current implementation does not apply the Terminal surface's rounded clipping.

## Components

### Buttons, fields, and menus

The primary action uses `OpenCodePrimaryButton`: the shared control shape, standard content padding, minimum target height, Material enabled/disabled treatment, and the existing button press behavior. `OpenCodeSecondaryButton` uses a neutral fill plus a hairline. Most tool commands use native `TextButton`; terminal/tab/branch selection uses `DropdownMenu` and `DropdownMenuItem`. Input uses native `OutlinedTextField`, so focus, selection, error/disabled visuals, and IME behavior should follow Material rather than custom web controls.

### Shared tool shell

Refresh is unavailable while busy; Close stays accessible. Busy/loading status, failure copy, and notices remain inside the native shell. The full-screen tool shell uses the standard background; it is distinct from the compact confirmation dialogs it opens. User-facing labels come from string resources.

### Terminal

A dropdown chooses the terminal. New creates one; Finish opens a native destructive confirmation for the selected terminal. A text status distinguishes a live connection from a disconnected one, and an empty state explains the absence of terminals.

Output is selectable and scrollable in both directions; it follows new output while near the bottom and lets the reader move back through history. Special keys are separate native actions. The command field disables capitalization and autocorrect, and exposes an IME Send action. Draft entry and special keys require a connected, idle terminal with no unresolved input. The adjacent action becomes Retry when pending input exists. Raw input remains a separate explicitly labeled command. Do not replace these states with an always-enabled generic send box.

### Git

Branch, upstream, and ahead/behind information precede the file list. Paths have explicit checkbox selection and a separate diff-opening action; the selected count sits above the commit message field. A clean working tree has an explicit text state. Commit requires selected paths and a nonblank message; Discard requires selected paths. Push is unavailable for a detached branch or absent upstream.

Checkout, branch creation, Commit, Discard, and Push all open `OpenCodeAlertDialog` confirmations. Their text names the affected branch, selected paths, message, or upstream as appropriate. Only Discard's confirmation action uses the destructive role. The diff opens in a native, selectable, scrollable dialog.

### Browser

The Browser tool presents a remote image frame inside a native control surface. It is not a WebView shell. The image keeps its aspect ratio and is fit within the available frame; tap coordinates exclude letterboxed areas.

A tab dropdown and explicit Take Over/Release action precede the URL field. The status text distinguishes read-only viewing from control. Navigation, scrolling, frame taps and drags, text injection, and key actions require a control lease and an idle state. An empty Browser state provides a native Open Browser action. Preserve these explicit states; merely displaying a frame does not grant control. Code establishes these behaviors; active browser-host visuals were unavailable for this capture.

## Do's and Don'ts

### Do:

- **Do** reuse `OpenCodeTheme`, `OpenCodeSurfaces`, shared shapes, and native Material controls.
- **Do** keep the flat neutral hierarchy, compact spacing, and native minimum touch targets.
- **Do** preserve readable connection, busy, empty, failure, selection, and browser-control states.
- **Do** keep destructive Git operations and terminal termination behind their implemented native confirmations.
- **Do** preserve Android back, IME, TalkBack semantics, font scaling, and the shared reduced-motion behavior.

### Don't:

- **Don't** introduce glass, blur, tonal card stacks, or a WebView as the app shell.
- **Don't** replace the shared small-radius controls with Material's default capsule buttons.
- **Don't** hardcode one palette or flatten selection, link, focus, and primary-action roles into one color.
- **Don't** animate typing, filtering, repeated tool updates, or view swaps; preserve native dialog/menu motion and existing shared motion roles.
- **Don't** imply browser control before explicit takeover or claim active host visuals have been verified from unavailable evidence.
