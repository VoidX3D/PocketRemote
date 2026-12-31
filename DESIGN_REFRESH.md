# PocketRemote UI redesign

## Design goals
- Full-width responsive page with a stable header, clear primary navigation, and a real footer.
- Stronger typography hierarchy using Manrope headings and DM Sans body copy, with larger responsive headlines and readable body text.
- Consistent inline SVG icon system for navigation, connection status, device pairing, settings, desktop view, trackpad, keyboard, and actions. No emoji-as-icon controls.
- Dark Material 3 Expressive-inspired palette: lavender primary, mint status/secondary, warm tertiary accent, accessible contrast, rounded surfaces and restrained depth.
- Clear flow: introduction and trust signals → sign-in or quick pairing → device administration → desktop stream and input controls.
- Desktop-first workspace grid that collapses cleanly for tablet and mobile, with touch-sized controls.
- Focus-visible keyboard states, reduced-motion support, and accessible labels on icon-only controls.
- Android Compose screens use a consistent header/footer, larger page typography, icon-led actions, clearer host cards, and icon-supported permission rows.

## Compatibility and verification
- Existing JavaScript element IDs and data attributes are preserved for login, pairing, device management, settings, screen streaming, trackpad, keyboard and disconnect flows.
- Python tests: 14 passed.
- `node --check web/app.js`: passed.
- HTML parsing, duplicate-ID check, JS static-ID check, and CSS brace-balance check: passed.
- Android compilation and physical-device visual QA could not be run because Gradle is unavailable in this environment.
- The design refresh does not claim that unfinished remote-control capabilities have been implemented.
