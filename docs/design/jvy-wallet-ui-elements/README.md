# Jvy Wallet UI elements kit

Canonical visual reference for Jvy Wallet's Android component library and design tokens. It is maintained alongside the code tokens and covers both themes.

## Files

- [`jvy-wallet-ui-elements.fig`](jvy-wallet-ui-elements.fig) — Figma-compatible file with both editable frames (`Light` and `Dark`).
- [`jvy-wallet-ui-elements.figcraft`](jvy-wallet-ui-elements.figcraft) — native FigCraft source with the full editable layer tree.
- [`jvy-wallet-ui-elements-light.png`](jvy-wallet-ui-elements-light.png) — light reference render, 3800 × 2850.
- [`jvy-wallet-ui-elements-dark.png`](jvy-wallet-ui-elements-dark.png) — dark reference render, 3800 × 2850.

## What it covers

- Colour roles for light and dark: primary, containers, income/secondary, debt/tertiary, error, surfaces, outlines and chart colours.
- Raleway interface typography and Open Sans tabular amounts.
- Buttons, text fields, period chips, filter chip, FAB, switches, spacing and radius scales.
- Home cards: Safe to spend, Account summary, Income / Expenses, Budget insight, Money trends.
- Help dialog, 14 shared Iconoir `JvyIcons` vectors, and the Material icons used by the app.
- Accent surface tokens: selected, positive, debt and error containers.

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
4. Export both PNGs at 2× from the final frames after visual review.
5. This kit is a source-based reconstruction with demo values — it is not a live screenshot or device certification. Candidate renders and device verification remain required for runtime UI changes.

## Related standards

- [Jvy Wallet design language](../JVY-DESIGN-LANGUAGE.md)
- [Mobile UI standards](../../guidelines/Mobile-UI-Standards.md)
