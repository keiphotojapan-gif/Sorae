# Sorae brand asset handoff

The visible product temporarily uses a neutral generic music-note glyph and a graphite background, not a final Sorae logo. Replace the temporary artwork when the maintainer supplies approved assets. Do not copy the upstream mark into active resources.

## Assets to supply

- Primary symbol: SVG with transparent background, preferably paths rather than embedded fonts or raster images.
- App icon: square 1024 x 1024 PNG or vector source. Supply foreground separately from the background for Android adaptive icon masking. Keep important foreground content inside the central safe zone (66 x 66 of the 108 x 108 dp canvas).
- Monochrome symbol: transparent SVG or PNG; for themed icons and notifications, the opaque silhouette must remain readable at 24 dp.
- Optional wordmark: transparent SVG, with light and dark variants if necessary. The interim Home header uses ordinary Sorae text, not a final wordmark.
- Optional store artwork: 512 x 512 PNG and feature graphic. TV artwork can be supplied separately if needed.

## Integration points

| Surface | Resource |
| --- | --- |
| Phone launcher and themed icon | app/src/main/res/drawable/ic_launcher_foreground.xml, ic_launcher_background.xml; mipmap-anydpi/ic_launcher.xml and ic_launcher_round.xml |
| Notifications | app/src/main/res/drawable/ic_notification_logo.xml |
| Shared in-app mark | sharedUi/src/commonMain/composeResources/drawable/ic_logo.xml |
| Android in-app mark | app/src/main/res/drawable/ic_logo.xml |
| Legacy asset consumers | app/src/main/assets/Logo.svg, LogoTransparent.svg |
| Wear launcher and notifications | wearos/src/main/res/drawable/ic_launcher_foreground.xml, ic_launcher_background.xml, ic_logo.xml, ic_notification.xml |
| TV banner | tv/src/main/res/drawable/tv_banner.xml |

## Preservation

Original legal notices remain unchanged. The historic README's Logo.png and Banner.png are located alongside licenses/UPSTREAM_NOTICE.md so its relative links remain valid. The earlier store icon is archived under licenses/upstream-assets; other originals remain available in Git history. These are not active product artwork.

## UI design rules

Use the existing shared controls, semantic theme colors, real content, existing navigation, and artwork-driven Now Playing. Design changes must not change playback, authentication, queue behavior, permissions or user settings. Validate light/dark modes, screen sizes, font scaling, keyboard insets and reduced motion on a physical device. New final accent colors are intentionally deferred until the approved logo and palette are supplied.
