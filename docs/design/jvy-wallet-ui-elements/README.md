# Jvy Wallet UI elements kit

Canonical visual reference for Jvy Wallet's Android component library and design tokens. It is maintained alongside the code tokens and covers both themes.

## Files

- [`jvy-wallet-ui-elements.fig`](jvy-wallet-ui-elements.fig) — Figma-compatible file with both editable frames (`Light` and `Dark`).
- [`jvy-wallet-ui-elements.figcraft`](jvy-wallet-ui-elements.figcraft) — native FigCraft source with the full editable layer tree.
- [`jvy-wallet-ui-elements-light.png`](jvy-wallet-ui-elements-light.png) — light reference render, 1900 × 2665.
- [`jvy-wallet-ui-elements-dark.png`](jvy-wallet-ui-elements-dark.png) — dark reference render, 1900 × 2665.

## What it covers

- Design System 2.2 colour roles for light and dark: Harbour Blue primary / containers, secondary, tertiary, warning, error, surfaces, outlines and chart colours.
- Raleway headings and Open Sans body, labels and tabular amounts.
- Buttons, filled text fields with validation, period chips, filter button, add action, Material switches, spacing and radius scales.
- Shared bottom navigation matching the screens board: surface container with outlineVariant border, primary selected item, onPrimary selected icon and label, with icons tucked closer to labels.
- Home cards: Safe to spend, Account summary with account-tinted squircle badges and colored icons, Income / Expenses, Spending breakdown with category circles and icons plus the multicolor bar, Money trends with the three-series Balance, Income and Expenses chart, and Monthly budget.
- Forecast panel with dashed projected series; actual recorded history remains solid.
- Empty-state illustration, Help dialog, 14 shared Iconoir `JvyIcons` vectors, and the Material icons used by the app.
- Accent surface tokens: selected, positive, debt, warning and error containers.
- 2.2 refinements band: amount hierarchy, component hierarchy, account squircles, category states, payment timeline, dense transaction rows, financial health assessment, chart interaction rules and custom-accent compatibility.
- Sync additions band: auto-coloured person badges, claim/split status pills, tag chips, attachment metadata, Money coming up, Recent activity, Saved reports, compact Spending breakdown, Wealth score & safety net, Google brand marks (official Google Drive logo and Google G with an outlined Sign in with Google button), and the added Material icon coverage used by the expanded 42-screen board.

## Source of truth

The shipped app is governed by code tokens. The visual kit is the design companion and must not invent competing values.

| Concern | Source of truth |
| --- | --- |
| Typography, shapes, spacing | [`JvyDesign.kt`](../../../shared/ui/core/src/main/java/com/ivy/design/system/JvyDesign.kt) |
| Light / dark / AMOLED colours | [`IvyMaterial3Theme.kt`](../../../shared/ui/core/src/main/java/com/ivy/design/system/IvyMaterial3Theme.kt) |
| Iconoir icons | [`JvyIcons.kt`](../../../shared/ui/core/src/main/java/com/ivy/design/system/JvyIcons.kt) |
| Linked Home/Android widget roles | [`JvyWidgetDesign.kt`](../../../shared/ui/core/src/main/java/com/ivy/design/system/JvyWidgetDesign.kt) |
| Chart series colours | [`JvyChartColors.kt`](../../../shared/ui/core/src/main/java/com/ivy/design/system/JvyChartColors.kt) |
| Component behavior | Current Compose components and feature surfaces |
| Visual reference | This kit (both frames) |

## Maintenance rules

1. Update the kit in the same change whenever a shared token, icon, geometry value or reusable component changes.
2. Keep both `Light` and `Dark` frames in the same file; do not fork per-feature copies.
3. Verify values against code and theme tests before committing. Do not copy demo values into financial logic.
4. Export both PNGs from the final frames after visual review and keep the sizes in the file list current.
5. This kit is a source-based reconstruction with demo values — it is not a live screenshot or device certification. Candidate renders and device verification remain required for runtime UI changes.

## Related standards

- [Jvy Wallet design language](../JVY-DESIGN-LANGUAGE.md)
- [Mobile UI standards](../../guidelines/Mobile-UI-Standards.md)
