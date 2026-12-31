# PocketRemote UI refresh

## Design direction
- Dark Material 3 Expressive-inspired visual system with a lavender primary, mint secondary and warm tertiary accent.
- Larger, more readable type hierarchy; expressive rounded surfaces; consistent pill-shaped actions; responsive layouts.
- Improved focus-visible states and reduced-motion support in the browser dashboard.
- Android Compose uses a cohesive custom Material 3 dark color scheme rather than device-dependent dynamic colors, so screenshots and controls remain visually consistent across phones.
- The Android and web frontends use the same visual direction while respecting platform conventions.

## Notes
The Compose Material 3 BOM is updated to `2025.08.00` to align the project with the newer Material 3 component generation. The UI refresh does not claim that unfinished remote-control capabilities have been implemented. Build and device-level visual QA should be run with Android Studio/Gradle before release.
