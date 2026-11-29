# Release verification

Baseline: v0.12.3 (5c9fbf3). Application ID: com.facelapse.app. The repository contains no AGENTS.md. The historical build log is not evidence of the current build.

## Audit findings

* The 11-byte mobilefacenet.tflite file contained the text “dummy model”. Removed that unusable identity-tracking option and its TensorFlow dependencies. Bundled ML Kit detection, spatial alignment and manual per-photo selection remain.
* The previous importer stored temporary picker URIs, launched one copy per selection concurrently and committed only at the end. Imports now make local copies sequentially and commit each accepted frame. Projects retain existing source URIs through the migration.
* Two released schemas used Room version 4. The migration to version 5 inspects the previous columns and preserves project and photo rows in both cases. Historical migration 2 to 3 now preserves child rows when replacing their parent table.
* The old MP4 path retained a full-canvas bitmap for every distinct date and supplied a zero frame rate at speeds below one photo per second. The new renderer reuses the same framing logic for preview, GIF and JPEG intermediates for Media3 MP4 encoding. Resolution and speed are independent.
* The old release workflow built an unsigned release and published debug APKs. Tagged builds now require credentials and a matching certificate fingerprint.

## Release gates

Physical-device Google Photos selection, manual TalkBack, tablet and large-text checks, low-storage recovery, year-sized import performance, cross-app playback, a production-signed upgrade and Play internal-track update require recorded results before publication. A test using MediaMetadataRetriever checks the file independently of the FaceLapse player but does not exercise another app's UI. Debug signing does not establish the existing production signing identity.

GitHub Actions run 46319464678 built both debug variants and the instrumentation APK. Both debug lint checks and both variant unit-test tasks passed. The debug APK was uploaded. Device execution stopped before installation because sdkmanager was absent from PATH. The workflow now resolves it from the Android SDK.

On API 35, the frame pipeline test passed with the portrait, two-face image, rotated blank frame and MP4 decoder. The migration fixture failed before opening the database because the instrumentation package directory was unavailable. The fixture now uses an isolated test database under the target app.
