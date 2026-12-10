# ShieldLock: UI/UX report

## Visual design

- **Palette.** Dark: background `#070D1D` and `#05070D`, primary `#2563EB`, accent `#7C3AED`, red for danger, green for safe. There is also a light theme, and the accent colour can be chosen.
- **Layout.** All views are built in code, with rounded cards, a gradient score ring and status pills. Icons are vector drawables, with no bitmaps.
- **Screenshots.** Rendered from the real UI code with Robolectric (native graphics, 411×891 dp) and stored in `docs/images/app/`. These are not mockups.

| Screen | File |
|---|---|
| Welcome | `01-welcome.png` |
| Lock gate | `05-lock-gate.png` |
| Dashboard, dark and light | `06-dashboard.png`, `46-dashboard-light.png` |
| App list | `11-apps.png` |
| Intruder, anti-theft, protection | `15-…`, `16-…`, `17-…` |
| Reports, emergency, settings | `21-…`, `23-…`, `25-…` |
| Vault, passwords | `40-…`, `43-…` |
| Scan result | `45-scan-result.png` |
| Decoy space | `50-decoy-home.png` |
| Lock over another app | `60-app-lock.png` |

## Usability

- Onboarding takes 4 steps: welcome, lock setup, permissions (each with an explanation and Skip), done.
- Every destructive action (erase all, clear timeline, delete vault item, release device owner) asks for confirmation, and most also need the PIN.
- Empty states explain what to do next. There are no blank screens.
- The dashboard score lists concrete recommendations with the points each one adds.

## Accessibility

- All icon buttons and keypad keys have `contentDescription`. The UI tests find the Confirm button by its description.
- PIN dots and status messages are announced through `accessibilityLiveRegion`.
- Touch targets are at least 44–48 dp. Keypad keys are larger.
- There is a large-text option, and system font scaling is respected because sizes are in sp.
- A reduce-motion option disables animations.
- Colour is never the only signal: status pills also have text.

## Known gaps

- English only. No translations yet. The app says this in Settings.
- Not yet tested with TalkBack on a real device.
- No tablet-specific layout. The single-column layout scales, but it is not optimised for tablets.
