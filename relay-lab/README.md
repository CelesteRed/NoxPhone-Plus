# Loopback communication checks

Run `.\gradlew.bat --offline loopbackTest` or a normal build. The fixture binds only to the loopback interface on an OS-assigned port and closes both sockets and workers after the run. It has no configurable destination. Only the checks source set includes it.

Two simulated clients use ephemeral test identities and per-connection test credentials. They run a ping, a message with receipt, decline, acceptance, two-way synthetic Opus, mute, duplicate, stale and unauthorized media checks, hangup and unexpected peer exit. The test uses production Frames serialization and the bundled codec. It does not open audio hardware, read Minecraft credentials or contact any remote service. This fixture does not implement production sign-in and cannot serve as a regular Minecraft client relay.

## Shared checklist experiment

The two simulated clients can advertise `checklist/1` during their fixture handshake. The loopback relay uses its test session identities to handle invite, accept, add, mark and close operations. It issues a fresh list ID and sends both participants the revised snapshot after each accepted edit. A separate simulated legacy peer receives no invitation. The list lives in memory and is discarded on disconnect. The phone's Tasks app stays local. There is no production identity provider, persistence, public service, phone UI for sharing or new game client message. Removing this directory and its checks wiring rolls back the experiment.

A future authenticated relay could negotiate `checklist/1` after verifying both identities and their contact and block rules. Identity must come from the server session. Never use a client-supplied author field. Legacy peers without the capability remain on protocol 1. Do not send invitations to them.

The owner invites one peer. The invitee must accept before reading or editing. Each mutation supplies the last seen revision. A stale edit fails without changing the list. Either party can close the session. Invites expire after five minutes, and sessions after one hour. Limit each checklist to 64 entries of 120 characters. No chat, location or arbitrary media fields.

Before wiring this into a private service, supply test identities, a TLS endpoint and authenticated session adapter. Add per-user invitation quotas, block and revocation handling on each request, schema and size validation, encrypted persistence policy, rate limits, audit redaction and reconnect reconciliation. Verify two distinct client processes, failed capability negotiation, malformed traffic, replay, cancellation, disconnect and migration rollback in staging. Do not route the prototype through the default relay.
