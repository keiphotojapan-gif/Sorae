# Primary tab layout — 1.12.2

Scope: Home, Explore, Radio (Mixes), Library, Search. No changes to theme palettes, Liquid Glass, nav/mini-player, blur, artwork filters, audio engine, data sources, or actions. Shared title typography only, using the existing font and colors. Other title variants and search's pinned field remain in place. The shared section header opts into consistent sizing only for the primary feed shelves.

- Root title baseline: shared top chrome padding, 16 dp page gutter, 32 sp title / 38 sp line height, 4 dp top and 16 dp bottom. Home retains its Sorae heading, subtitle, seasonal action and Replay.
- Shared shelf headings retain their existing colors and action affordances, with 20 sp titles and 12 dp shelf spacing / 20 dp section gap in the edited shelves.
- Explore and Radio grids fit available width and system font scale. Keep stable short-row widths and matching Explore loading placeholders. No cards removed.
- Library folder links have a flexible 56 dp minimum. Home and Library category chips have flexible 48 dp minimum height. Search keeps all sources and filter controls, gives suggestions a 48 dp minimum and allows Top Result action buttons to wrap.
- Shared components may also be reused by secondary feed screens. No modifications to their navigation or data.
- Existing bottom chrome safety padding, keyboard handling, screen transitions and Liquid Glass effects are retained. Avoid coupling content inset to every frame of glass collapse animation.
- Version 1.12.2 (50). First approved signed 1.12.1 build was validated but not published when work began. Release publication remains explicit.

## Verification
Run Android tests and sharedUi JVM tests, signed production staging. Check root tabs at 320/360/412/600/840 dp, 1.0/1.3/2.0 font scale, gesture and three-button navigation, keyboard open/closed, signed in/out, loading/error/success, mini-player present/absent, Glass on/off and light/dark. Real device visual verification required before claiming pixel-perfect behavior.
