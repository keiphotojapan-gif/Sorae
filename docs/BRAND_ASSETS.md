# Sorae brand asset handoff

The maintainer's approved Sorae Android icon pack is installed. Nine original Android-relevant files are preserved in `branding/assets/` with SHA-256 checksums. The normal foreground/background, monochrome layer and Play Store PNG are byte-for-byte copies. Night-qualified adaptive backgrounds are derived from the supplied dark icon; launcher-specific masking and night-resource support can differ. Home's text heading, the TV banner and the wider UI palette are still interim. Do not copy the upstream mark into active resources.

## Assets to supply

- Primary symbol: SVG with transparent background, preferably paths rather than embedded fonts or raster images.
- App icon: square 1024 x 1024 PNG or vector source. Supply foreground separately from the background for Android adaptive icon masking. Keep important foreground content inside the central safe zone (66 x 66 of the 108 x 108 dp canvas).
- Monochrome symbol: transparent SVG or PNG; for themed icons and notifications, the opaque silhouette must remain readable at 24 dp.
- Optional wordmark: transparent SVG, with light and dark variants if necessary. The interim Home header uses ordinary Sorae text, not a final wordmark.
- Optional store artwork: 512 x 512 PNG and feature graphic. TV artwork can be supplied separately if needed.

## Integration points

| Surface | Resource |
| --- | --- |
| Phone launcher and themed icon | app/src/main/res/drawable-nodpi/ic_launcher_foreground.png, ic_launcher_background.png, ic_launcher_monochrome.png; drawable-night-nodpi/ic_launcher_background.png; mipmap-anydpi/ic_launcher.xml and ic_launcher_round.xml |
| Notifications | app/src/main/res/drawable/ic_notification_logo.xml |
| Shared in-app mark | sharedUi/src/commonMain/composeResources/drawable/ic_logo.xml |
| Android in-app mark | app/src/main/res/drawable/ic_logo.xml |
| Legacy asset consumers | app/src/main/assets/Logo.svg, LogoTransparent.svg |
| Wear launcher and notifications | wearos/src/main/res/drawable-nodpi/ic_launcher_foreground.png, ic_launcher_background.png, ic_launcher_monochrome.png; drawable-night-nodpi/ic_launcher_background.png; drawable/ic_logo.xml and ic_notification.xml |
| TV banner | tv/src/main/res/drawable/tv_banner.xml |

## Preservation

Original legal notices remain unchanged. The historic README's Logo.png and Banner.png are located alongside licenses/UPSTREAM_NOTICE.md so its relative links remain valid. The earlier store icon is archived under licenses/upstream-assets; other originals remain available in Git history. These are not active product artwork.

## UI design rules

Use the existing shared controls, semantic theme colors, real content, existing navigation, and artwork-driven Now Playing. Design changes must not change playback, authentication, queue behavior, permissions or user settings. Validate light/dark modes, screen sizes, font scaling, keyboard insets and reduced motion on a physical device. New final accent colors are intentionally deferred until the approved logo and palette are supplied.

## Official launcher choices

- **Default:** existing approved color icon pack, including its normal/night adaptive backgrounds.
- **Mono:** white background and black/gray ribbon; directly converted from the exact SVG supplied in the Mono asset pack. `branding/mono/logo.svg` is byte-identical to the supplied vector. Its native vector foreground and silhouette preserve the supplied paths and gradients. The raster PNG variant is distinct and can be installed from the original pack if desired.

Only these two choices are visible. The retired glass, neon and earlier monochrome artwork and aliases have been removed from active Android resources. Existing Default/Mono selections retain their aliases. An update receiver and startup check restore Default if a retired alias was previously active. Historical attribution material is not packaged as product icons.
