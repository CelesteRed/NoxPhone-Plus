# NoxPhone+ — 1.18.2-plus.10.31

Minecraft Java 26.4.1 / Fabric / Java 25. Based on NoxPhone by noxcoded (Nox), with the Plus improvements and selected upstream integration. The project retains the original phone mod ID `phone`: install only one version.

## Highlights
- Phone and tablet, Camera and Photos, local Music, Maps and waypoints, Statistics, Calculator, Tasks, Notes, Contacts and Messages.
- Improved phone rendering, microphone processing, media loading and Instacraft reels; SnapCraft restored with snaps, stories, Memories, filters and existing Messages integration.
- Selfie camera: the shot follows where you look, like a phone held at arm's length. In Selfie mode the arrow keys move your head around the shot to show more of the scene behind you (Shift+Left/Right switches camera modes there). Your hand holds the phone at the side of the shot and moves with it.
- Videos: optional YouTube ad blocker (Settings > Block YouTube ads, on by default). With Rinku, the browser identifies as Google Chrome, so Google sign-in and YouTube treat it as Chrome instead of an unsupported browser. Holding the phone in third person (F5) no longer darkens the screen edges. Advanced noise suppression (nnnoiseless/DFN3) loads the shipped native libraries again.
- TikTok: your own feed on the phone, laid out like the phone app. Swipe with your finger, the wheel or the arrow keys; like, comment, save, follow, search and open profiles. Runs in your Chrome or Edge, hidden, with a separate profile (asked once); you sign in on TikTok's own page. See the README for details.
- Phone camera: stars, the sun and moon and the horizon no longer turn see-through in the camera picture, and clouds no longer stutter in it.
- Connects to the NoxPhone+ relay over verified TLS by default; the original community relay, a self-hosted relay or Local only can be chosen in Settings > Relay Server. Optional authenticated TLS transport. Legacy connections are unencrypted. Optional Videos/YouTube integration uses a compatible Rinku/MCEF installation.
- Experimental group voice calls and consented limited phone-screen sharing are implemented for the new authenticated relay capability only. They do not work on unmodified Nox relay servers. All participants must use compatible updated clients, be mutual contacts and accept the fixed roster; leaving ends the call. No group camera video, dynamic invites or full desktop/game capture in this candidate. See relay-addon/README.md for private-staging instructions.

## Why some settings are off by default
Fresh installations use the original wallpaper/appearance, automatic performance profile, Medium camera/video quality, Basic suppression, default audio devices and neutral settings. Existing users keep their saved preferences. The mod does not ship a personal settings file, account cache, contacts, saved media or a private test configuration.

- **Relay**: fresh installs connect to the NoxPhone+ relay (`tls://nox.ender.best:25590`) for messaging, calls, Instacraft and SnapCraft. To use the original community relay or your own, open Settings > Relay Server, pick it or enter an address, choose Save and connect, and restart Minecraft after an address change. The original community relay is run by a third party and sends traffic unencrypted. Existing installs keep a relay they already chose; installs that never set one get the NoxPhone+ address but keep their Local only setting.
- **Local only**: off for fresh installs. Turn it on to keep the phone offline; local camera, music, maps and utility apps still work. Local only also disables external video/browser fetches.
- **Tablet mode**: off on fresh installations. If migrating an older profile and the phone opens as a tablet, disable Tablet in Settings > Size & Position.
- **Microphone**: off until enabled in Settings > Microphone. Enable it only if you want to send voice or record microphone audio. Choose an input and output device if Auto/default is wrong; microphone test, suppression and talk mode are configurable. Muting or leaving revokes microphone capture. Advanced DFN3 modes are opt-in because they consume extra resources and depend on supported native libraries.
- **Share my server / Nearby public screen**: off. They disclose server presence and limited phone content to nearby users; never necessary for ordinary local use. Nearby screen sharing is restricted to approved non-private apps. Group screen sharing is separately opt-in, not controlled by the nearby setting.
- **UDP next login**: off for compatibility and privacy. Ordinary calls use TCP by default; enable only for a compatible legacy relay and reconnect. TLS/group calls use encrypted TCP, not legacy UDP.
- **Safe Camera**: manual compatibility fallback, with automatic renderer safeguards. Keep normal camera unless you see black screens/crashes; enable Safe Camera when needed. Some secondary-camera effects may be unavailable on unsupported graphics backends.
- **FPS/debug information**: off. Automatic performance chooses a suitable profile; lower it to Performance for struggling devices.

## If something does not work
| Problem | Try first |
|---|---|
| Mod crashes | Confirm Fabric, Java 25, Minecraft 26.4.1 and compatible Fabric API; remove duplicate NoxPhone versions. Test the mod in a separate minimal instance, then add performance mods one by one. Send latest.log and crash report with personal information redacted. |
| Camera black or blurry | Enable Settings > Camera > Safe Camera; temporarily test without shaders/motion blur, or with a supported renderer. Send launcher, GPU, renderer, mod list and logs. Vulkan/mobile support is experimental, not guaranteed. |
| Messages/social feeds unavailable | Check Local only, relay address, restart requirement, login and connection status; try the same relay with the intended contacts. Do not mix relay accounts or bypass TLS verification. |
| Reels stuck or laggy | Retry, test multiple reels and provide latest.log. Existing relay may need an entire clip downloaded first. Slow server responses and corrupt/missing uploads can still fail. |
| Calls have no audio | Enable Microphone only if sending voice; check OS microphone permission, input/output device and volume, test both directions. Try default/Independent input if Simple Voice Chat integration fails. Verify push-to-talk is held if selected. Disable legacy UDP and reconnect if unreliable. |
| Group calls unavailable | Requires the separately upgraded, authenticated TLS relay and every participant's compatible client; old relay/clients cannot use this capability. Make all participants mutual contacts, create a group, tap the call icon and accept the complete roster. |
| Group screen share blank | Both sides must explicitly agree to share/view. Sharer must open Calculator or Clock and wait for transition/notifications to clear. Putting the phone away stops sharing. Private apps, desktop, and camera sharing in groups are not supported here. |
| Videos app does not open or has no sound | Install a compatible optional Rinku/MCEF dependency from its official page, disable Local only if using online playback, check app/device volume; test with and without the optional dependency. Not all browsers/sites/codecs are supported. |
| TikTok does not open or play | Install Google Chrome or Microsoft Edge, turn Local only off, and close other Minecraft windows that have TikTok open. If TikTok asks you to sign in, enter a birthday or solve a puzzle, that prompt comes from TikTok. The QR code is the simplest way to sign in. |
| SnapCraft cannot send | A compatible connected relay and mutual contacts are required. Offline camera and Memories remain usable. Received media is not guaranteed to disappear or be impossible to capture. |

## Known limitations and privacy
Legacy relay media-access, persistence and moderation hardening needs cooperation with the operator. TLS protects the connection to the relay, not against the relay itself; no end-to-end encryption claim. The experimental group protocol and limited sharing must be verified on a private upgraded relay before being advertised as supported. Actual support for all combinations of Sodium, Iris, VulkanMod, motion blur, replay mods and Android Java launchers is not established. Browser playback depends on the optional engine and site policies. No telemetry or contact/media privacy guarantees beyond tested behavior should be claimed.

## Release verification
This version compiled and passed its automated regression suite on Linux; the native Windows noise filters were not re-tested. Live compatibility, relay staging, native-library provenance and redistribution notices require separate verification. TikTok was tested in game on Linux and its hidden browser on Windows with Chrome and Edge, using the guest feed; actions that need a signed-in account were tested against a local copy of the page layout only.
