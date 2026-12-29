# Spatial discovery providers

All routes fail closed without configured, authorized data sources. Never put keys or rights-cleared content into Git. Set environment variables on the existing HTTPS backend, not on the Android device.

- SORAE_MUSICBRAINZ_USER_AGENT: identify Sorae and maintainer contact. Enable only within permitted MusicBrainz usage (commercial license if needed). Recording search presents candidates for explicit user confirmation; lookup includes work-level credit relations. At most one upstream request per 1.1 seconds; bounded 10-minute cache.
- SORAE_TICKETMASTER_KEY: authorized Discovery API key. Music events by country, city, keyword. Results link to the provider. Japan coverage is incomplete. No ticket purchasing or invented prices.
- SORAE_APPLE_MUSIC_TOKEN: valid Apple Music developer token; rotate before expiry. Actual catalog chart rank and genre IDs. Historical rankings are not inferred.
- SORAE_YOUTUBE_DATA_KEY: authorized public video API key.
- SORAE_EDITORIAL_STORE: path to a curator-maintained JSON array. Each entry has kind (clip/interview/feature/behind/upcoming), artistId (existing YouTube Music browse id), trackId (where relevant), title, summary (original/licensed copy only), source (rights holder HTTPS URL), date (YYYY-MM-DD for releases). For a clip add videoId, channelId, and vertical=true after verifying the official channel and portrait format with the rights holder. Videos API checks the actual channel, public state, duration (1–180s), and non-live status. Playback goes to the official YouTube page; no downloading or scraping. No fabricated seed catalog.
- Upcoming releases and editorial require real authorized entries. No automatic pre-save or remote push notifications. Explicitly opt in to a local, cancellable WorkManager reminder (approximately 09:00 local time on the supplied date, subject to Android scheduling and notification permission), or use the calendar handoff.
- The user is not asked for a location; explicit country and city filters only. Queries contain public music metadata, not history or credentials. Provider failures and unconfigured states are explicit.

GET /api/discovery/{kind}: recordings (title,artist), dna (id), events (country,q,city), charts/genres (region,genre), clips/interview/feature/behind/upcoming (artist,track).

Sources: https://musicbrainz.org/doc/MusicBrainz_API ; https://developer.ticketmaster.com/products-and-docs/apis/discovery-api/ ; https://developer.apple.com/documentation/applemusicapi/charts ; https://developers.google.com/youtube/data/reference/rest/v3/videos/list .
