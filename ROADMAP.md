# Roadmap

## 0 — baseline
- Recover source, build, verify 3 bundled audio libraries, all mixins and original resources. Confirm K/J, calls, messages, camera, app store and existing local data on isolated test profiles. No fake compatibility claims. Compare original and fork startup logs and FPS/frame time.
- Request the author's source and relay code. Prefer original source over reconstructed code when available; preserve attribution.

## 1 — safety, reliability and performance
- `net/RelayClient`, `net/Frames`, `net/MediaClient`: audit length checks, frame limits, JSON validation, queue bounds, reconnect backoff, cancellation, socket shutdown, timeouts, rate limits and safe logging. Measure before changing. TLS with authenticated certificates requires a matching relay; never disable verification or silently downgrade. Add explicit protocol version negotiation and migration plan. Keep default relay untouched without operator consent.
- `data/Settings`, `net/Net`, `net/Nearby`: make location/server sharing opt-in; inspect defaults and presence data; blocking/muting, friend approval, media validation, limits and clear data deletion controls. Keep relay authentication required; coordinate reporting and moderation with relay operator.
- `call/AudioIO`, `call/CallManager`, `media/ViewCapture`, `media/Video`: profile voice latency, dropped frames, GPU readbacks, memory, CPU, bandwidth, allocation and queues. Add selectable quality, adaptive frame rate, noise suppression/echo cancellation only after measuring and checking library licensing. Test on a separate client instance and with slow network simulation.
- E2EE: separate design with established cryptographic protocols, authenticated key management and security review; don't invent crypto. Requires coordinated relay/client changes.

## 2 — low-risk local apps and polish
- `api/App`, `api/PhoneApi`, `apps/AppStoreApp`, `apps/BaseApp`: add apps following the existing pattern, using existing G/Theme helpers and assets. Verify actual API lifecycle. Calculator, crafting reference, notes/tasks, local waypoints/death bookmarks, server favorites/status, simple offline games, themes, app icon customization and accessibility. Keep design consistent. Add controls for low-power mode and profile on real hardware.

## 3 — cross-player features (requires relay work where noted)
- GamePigeon-style games (chess, Connect Four, Battleship); shared tasks, friend invites, shared albums, temporary and explicit Find My Friends location sharing, group chat polish, voice mail and reactions only where absent. Server hub, shop/economy integration via supported server APIs, no fabricated economy access.
- Group calls/video, screen sharing, voice rooms, listening parties, cross-device sync, Discord bridge and desktop companion. Confirm what's already implemented before duplicating. Use versioned authenticated protocol, explicit consent and private relay staging. Discord integration must use an authorized bot/OAuth, not selfbots or account tokens.
- Optional AI crafting helper: opt-in, transparent provider settings, no automatic sending of private messages, credentials or coordinates.

## 4 — own relay and extensions
- Obtain original relay source or independently implement a documented compatible protocol for an authorized private network. Validate auth, media handling, abuse controls, persistence, backups, quotas, TLS and load tests. Start local; only then consider public deployment. Consider Tailscale for private friends-only tests.
- Document the app extension API, version compatibility, examples, and a release/test process. Do not download or execute untrusted Java app code from the app store.

## 5 — offline-first phone and optional self-hosted networking (community suggestion, 2026-12-14)
- Goal: the local phone must remain fully usable without an externally hosted relay or any developer-controlled service. Do not make a relay account, remote login, telemetry, or network availability prerequisites for local apps.
- Provide a clearly labeled Offline / Local only mode, with no mod-initiated external connections (including DNS lookups, reconnect timers, presence, remote media, update checks, browser startup, and telemetry). This governs the phone mod, not Minecraft itself or other mods. Local notes, tasks, calculator, clock, settings, camera, photos, locally available music, visited-terrain maps, local waypoints, statistics and offline games continue to work where supported by the game and renderer. Network-only apps show a clear offline state; do not fabricate content or silently connect.
- Offer optional multiplayer networking via a user-selected self-hosted relay (private LAN or authenticated remote deployment) or an explicitly selected community/official relay. Preserve local data and legacy interoperability where safe. Authenticate peers, validate relay identity, provide secure transport, never silently fall back to an external default or accept an untrusted relay redirect. Treat browsing/external media and integrations as separate opt-in capabilities; explain that internet content requires a connection.
- Centralize network policy and enforce it at connection, retry, transport, browser/media, and sharing boundaries. Switching to local-only must close sockets and cancel pending network work, stop sharing/calls and prevent automatic reconnection. Preserve local drafts and assets; separate accounts/relay-scoped remote state to avoid cross-relay disclosure. Design and document migration, backup and self-hosting without production changes.
- Acceptance: test fresh install and saved settings, switching modes during a call/upload, reconnect attempts, no external socket/DNS traffic in local-only mode (using isolated network observation), local app functionality with relay unreachable, and two clients on a private relay without an official relay. Verify visible status and permissions, never conflate offline-first with offline cross-player communication. Implement after the combined baseline is stable, while ensuring current integration does not introduce mandatory external dependencies.

## 6 — selectable phone hardware designs (community suggestion, 2026-12-14)
- Offer cosmetic phone models inspired by iPhone (retain current default), Samsung Galaxy, Xiaomi and classic Nokia designs; use original assets and fictional names rather than copying brand logos. Start with exterior shapes, cases, bezels and camera arrangements; optional matching themes later.
- Add a model selector in Settings with preview and persistent selection. All models share the same apps, data, networking, permissions and capabilities. Do not duplicate phone logic or make local functionality depend on networking.
- Preserve screen proportions or adapt layout, touch/click hitboxes, first/third-person rendering, animations, tablet mode and capture behavior as needed. Reuse current rendering/caching infrastructure and verify performance and renderer compatibility for each model.
- Post-release customization milestone; not a blocker for the initial release. No model implemented yet.

## 7 — player-list phone badges (community suggestion)
- Optional small phone badge in the Tab player list for users who opt in to advertising mod presence. Reuse authorized presence information; do not probe other players or expose private server identity. Provide independent visibility controls and compatibility checks with player-list mods.

## Acceptance
For every feature: isolated commit, clean build, tests, manual test notes, privacy review where relevant, backwards compatibility decision and rollback steps. No broad rewrite. Mark each item as existing / missing / planned only after inspecting source.
