# Sorae Editorial UI — 1.13.0 (51)

## User-approved design
Editorial + modular, variable density, magazine and asymmetric home, taste-ranked Discover mosaic, personal radio magazine, personal library gallery, promoted editorial search, mixed photo/text treatment, chapter snapping, existing chrome with its existing scroll collapse.

## Implementation
- Android root tabs opt into EditorialPresentation. Desktop / secondary routes keep existing defaults.
- Home: enlarged original Top Picks covers with original motion and handlers; card shelves are magazine pages of three. Retain all tracks, shelves, hide/order controls, video rows, Speed Dial, Recents, sign-in and Intelligence.
- Discover: preserve existing distinct category keys and original duotone art; rank by exact local genre-name matches and existing recommended mood params; every category remains available. No guesses for missing signals.
- Radio: personal mixes lead; original station artwork, feature artwork and mood groups remain; all mix routes/menus preserved.
- Library: place a real saved collection in front of management modules; rank actual saved/on-device preview cards using Replay's current-month play/time rank, exact IDs/names and explicit pin order first. Keep original full shelf Show all, new/import playlist tiles, Replay, folders, sign-in and all source actions. No synthetic cards.
- Search: promote server-provided TopTrack or first Browse only when it is genuinely first and no promoted track exists; retain filtered/list/typeahead, history, source switcher, long-press, swipe and playlist buttons. Do not use taste to alter query relevance.
- Existing palette, iconography, type families, Liquid Glass, shader, chrome dimensions, bottom inset, and player engine remain unchanged. Existing GlassNavBar collapse behavior is reused. Horizontal editorial pages snap; vertical flings only align nearby feature boundaries, with reduce motion disabling vertical snaps. No forced paging of dense lists.
- Editorial snapshot reads existing Replay aggregates on tab visits, does not transmit them. Server order is the fallback. Genre matching is exact normalized text and existing mood IDs, not an external classifier. 
- Version bumped to 1.13.0/51. Release publication remains manual.

## Verification
Check and release workflows run PrimaryTabLayoutTest and EditorialLayoutTest in addition to app unit tests, signed stage and existing icon/release checks. Test no card loss, duplicate preservation, pin order, rank fallback, responsive widths, large fonts, boundary snapping. Device visual tests still needed: narrow/large phone/tablet, font scale 1.0/1.3/2.0, both themes/glass modes, sign-in/offline/error/loading, actual local/library sources, all long press/swipe, keyboard/IME, pagination, home custom order, play and queue, and accessibility. No release auto-publish.
