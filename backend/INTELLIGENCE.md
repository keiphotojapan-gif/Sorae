# Intelligence 2.0 / Phase 1 (private developer beta)

This adds a shared bounded provider HTTP transport, configuration status, and a
server-only Gemini 3.1 Flash-Lite adapter. Existing MusicBrainz/YouTube/
Ticketmaster/Apple/official editorial adapters retain their paths and semantics.
No new paid dependency or deployment is required.

## Free-only activation (operator checklist)
Google's free-tier eligibility and quota vary by project. A key cannot prove
the billing tier. Use a dedicated **Free Tier** project with billing disabled,
no prepay credits, and an API key restricted to the Gemini API. Confirm the
model still has free quota, region and use are permitted, and the private
developer test accounts are eligible under the current terms:
https://ai.google.dev/gemini-api/terms
https://ai.google.dev/gemini-api/docs/pricing
https://aistudio.google.com/rate-limit
Do not enable for public consumer distribution or ineligible users. If the
project is ineligible, leave disabled; never activate paid billing as a fallback.

On the existing Oracle VM, configure **/etc/sorae-providers.env**, root-owned
0600, using backend/.env.example as a template (do not commit the actual file).
Set GEMINI_API_KEY, SORAE_GEMINI_ALLOWED_USERS (comma-separated existing
authenticated Sorae profile IDs, available in the signed-in profile API),
SORAE_GEMINI_FREE_TIER_CONFIRMED=true and SORAE_GEMINI_ENABLED=true only after
the checks above. The systemd unit reads this environment file; quota storage
defaults to /var/lib/sorae-social/gemini-quota.json. Restart sorae-jam after
configuration. Existing social authentication must be configured and the APK
must already point to your own HTTPS backend using LISTEN_TOGETHER_SERVER.
Do not place the key in an APK, chat, Gradle property or GitHub workflow.
Render's ephemeral free service remains disabled. Do not use a shared or
upstream server you do not administer.

Default application cap: 20 provider attempts per rolling 24h, 3/minute,
one in flight; configure daily limit 1–100 at or below the project quota.
Attempts are reserved atomically before sending, including failed requests.
One-hour bounded cache of non-personal preset results. No automatic retries,
model substitution, search grounding, paid fallback or extra billing.
Store corruption/unavailability fails closed. This is designed for one server
instance and an exclusively used free project; quotas are not an independent
billing guarantee. Keep the quota file across restarts and do not reset it
to evade limits. Provider 429 and errors fall back to local behavior.

## Endpoints
- GET /api/providers/status: configuration flags only, not a connectivity probe.
- POST /api/intelligence/dj: authenticated, allowlisted private beta; body
  {"cue":"personal","language":"ja"}; response {"intro":"...","source":"gemini"}.
  The existing Android DJ UI offers an explicit optional action, using the
  server only for a generic radio greeting; the real song announcement is
  assembled locally using existing offline TTS. If unavailable use local intro.
- POST /api/intelligence/interpret: same auth and allowlist; body
  {"cue":"morning","language":"ja","count":10}. Returns validated supported
  local-engine intent. Phase 2 will connect richer music-only queries and catalog
  verification; this endpoint intentionally does not accept free text.

Accepted cues: personal, morning, afternoon, evening, night, favorites,
unplayed, recent. Language ja/en. No freeform prompt, title, artist, history,
device ID, precise timestamp, or profile identity is sent to Gemini. The
Sorae server receives the existing session for authentication but does not
forward it. Provider errors are sanitized; no model content is logged or
persisted. Cached responses are anonymous and generic. No new taste sync
is performed. No actual online song playback is added.

## Verification
Run go build ./..., go vet ./..., go test ./... in backend. Tests use mock
upstream HTTP servers; never contact Gemini or require a real key. Android CI
checks compilation/regressions. Real provider access, Oracle deployment,
free-tier eligibility and actual device DJ behavior remain separate checks.
