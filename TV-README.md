# SanHeHuey TV
Separate Android TV application ID: `online.sanhehuey.tv`. No subscriber login, billing or Telegram UI. Landscape, D-pad controls, original animated UI, smart/global routing (global default). The first run calls the existing owner-controlled POST /api/team/connect, using the nickname and a stable device ID. Subsequent connections request the device configuration again. The server must issue valid CDN credentials and recognize a dedicated provisioning secret. Any server-side limits or revocation policy remain enforced; configure the family entitlement on your server rather than disabling subscriber authorization.

## Private APK
Use JDK 17, Gradle 8.11.1 and Android SDK platform 36. Run `bash build-tv.sh` and enter the server's TV provisioning secret at the hidden prompt. Do not publish or share the APK: the embedded secret is extractable. Use a dedicated revocable TV-only secret or scope it to this device on the server. CI only compiles with an empty secret, never publishes an operational APK. First installation requires Android's VPN permission. Android TV support is not tested on physical hardware. ARM only (arm64-v8a and armeabi-v7a).

The original main branch is unchanged. The release fixes previously injected during CI have been materialized in this branch.

## Low-memory server: personalize a CI template
Download the uncredentialed `sanhehuey-tv-template` artifact from the successful family-tv Actions run. Install Python 3, zipalign, apksigner and JDK/JRE keytool. Run `bash personalize-tv.sh /path/to/template.zip` on the owner server where `/root/.sanhehuey-tv-secret` exists. The script embeds the dedicated provisioning secret and signs with a persistent private signing key. Transfer only the resulting APK privately. Preserve the signing key for upgrades. The CI artifact is intentionally non-functional until personalized.
