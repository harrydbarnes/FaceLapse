# FaceLapse

Make a face-aligned timelapse from photos you already have. Choose a year of baby photos, progress pictures or selfies, check the subject in each frame, then save or share the video. FaceLapse runs on Android 8.0 (API 26) and later.

## From photos to video

1. Choose **Create timelapse** on the home screen or **Choose photos** in the skippable introduction. Android opens its system picker. Google Photos appears when the device and selected cloud media provider support it. Cloud-only originals must be available to download.
2. FaceLapse copies readable photos into private storage and aligns faces on-device. The first face is selected by size, then subsequent faces by proximity to the previous face. For group photos, open the frame or face review and select the intended face. A frame without a detection uses a centred crop.
3. Photos are ordered by EXIF capture date, then provider capture date when available. Import time is the fallback. Arrow controls reorder individual photos. Once the timeline is manually out of date order, additional imports append. Tap the project title to rename it. Swipe a project on the home screen to delete it.
4. Use the filmstrip to play the sequence, step through frames, correct the face and choose MP4 resolution. **Format → Framing, speed and file type** controls aspect ratio, face size, date overlay, speed and output format. Audio is optional for video. Preview frames and encoded frames use the same crop and date renderer. Interactive preview also spends time decoding each image, so playback can be slower than the finished file.
5. **Export** renders a local H.264 MP4 or animated GIF. The resulting player previews the actual file. **Save** writes to a destination chosen with Android's document picker. **Share** grants the destination app temporary read access. Keep the app open during processing. Cancel and retry from the project if needed.

### Editing a film

Open an album or tap its play button. Scrub the centred filmstrip, tap a frame to jump, or hold a thumbnail and drag to change the order. The comparison button switches between the original photo and the aligned frame.

* **Photos** adds pictures, opens the review grid or creates a Growth edit.
* **Align** lets you choose a face, review group shots and adjust the crop with two fingers. Apply crop saves the adjustment for preview and export.
* **Style** applies one of six editable combinations of timing, face size, music and dates. Applying a preset replaces those choices and starts playback.
* **Music** controls pacing, piano scores and other audio. GIFs are silent.
* **Format** selects MP4 resolution and opens the remaining output settings.

Settings offers wallpaper colours on Android 12 and newer. The default indigo palette follows the system light or dark preference.

## Storage and privacy

Room stores project settings, frame order, source locations and selected face rectangles. DataStore stores app defaults. Newly imported photos are copied once per selection into private project storage. This needs free space but permits offline reopening if the original provider is unavailable. Deleting the project removes its copies. Previously created projects retain their original URI references and may need unavailable photos reimported. Previously committed frames survive an interrupted import. MP4 rendering also needs temporary space for compressed frames and the output file.

Face detection uses the bundled ML Kit detector. Processing needs no account or upload. The GitHub edition contacts GitHub when checking or downloading updates. Sharing and saving use the app or destination you select. App-managed data is excluded from backup. Uninstalling removes projects and private copies. Save finished videos separately.

## Installation and updates

The two distribution builds share the existing application ID, `com.facelapse.app`. A normal Android upgrade requires a higher version code and compatible signing identity. Preserve your original release key. A debug APK from a previous CI runner may have a different signing key. Uninstalling to switch keys erases local projects.

* **GitHub** uses the stable release asset `FaceLapse.apk`. Settings shows release notes, downloads the APK and checks the package name, version code and signer against the installed app before offering Android's installer. The user approves installation and any necessary unknown-source permission.
* **Google Play** uses the Play App Update API. Its release bundle is intended for an authorised Play Console upload. Verify this channel with two signed internal-track releases and an account enrolled in that track.

## Development

Use JDK 17, the Android SDK, and the checked-in Gradle wrapper. Install SDK Platform 37.2 and Build Tools 37.0.0. The app targets API 36. The minimum remains API 26 to preserve support for existing installations and the app's use of java.time and file APIs.

```sh
./gradlew clean assembleDebug lintGithubDebug lintPlayDebug testGithubDebugUnitTest testPlayDebugUnitTest
./gradlew assembleGithubDebugAndroidTest connectedGithubDebugAndroidTest
./gradlew installGithubDebug
```

Debug APKs are under `app/build/outputs/apk/{github,play}/debug/`. Device tests require a running emulator or connected Android device. The regression fixtures include a NASA portrait, a generated two-face group and a rotated blank frame. The device suite also seeds both historical version-4 database layouts.

## Release

Pushes to `main` build a signed GitHub update and publish it as a stable release. The workflow allocates the next patch version above the highest stable tag and the 1.1.0 baseline. Run **Publish FaceLapse update** on `main` to retry, or push a higher `vMAJOR.MINOR.PATCH` tag to choose the version. Each component ranges from 0 to 999. The version code is `major * 1000000 + minor * 1000 + patch`. Check the version code against Play Console before uploading the Play bundle.

Configure repository secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEY_ALIAS`, `ANDROID_STORE_PASSWORD` and `ANDROID_KEY_PASSWORD`. Set the repository variable `ANDROID_CERT_SHA256` to the known signing certificate fingerprint. The workflow builds a GitHub APK and Play AAB with the configured key, verifies both, checks the APK certificate, uploads the signed build artifacts and publishes the APK with generated release notes. The configured key must be accepted as the Play upload key to submit the bundle. Google Play may use a separate app signing key for installation.

For a local signed build, set `SIGNING_STORE` (absolute keystore path), `SIGNING_ALIAS`, `SIGNING_PASSWORD` and `SIGNING_KEY_PASSWORD`, then run:

```sh
./gradlew -PreleaseVersion=1.1.0 assembleGithubRelease bundlePlayRelease
```

[Verification record](VERIFICATION.md)

## Growth edit

Select images in Google Photos and share them to FaceLapse to start a project, or use the Android picker to add photos to an existing project. Check the selected face in group photos first. **Growth edit** chooses one aligned portrait per populated day, Monday-based week or calendar month in capture order. Choose an optional favourite to keep it and favour similar colours around the edges of other photos. This is a visual approximation. It cannot identify people or places. Missing dates can put photos in the wrong period.

Use **Skip** to omit a chosen frame, the filmstrip to scrub and **Clear edit** to restore the full timeline. The selected sequence is saved on this device. Adding photos preserves the selection. Rebuild it with Growth edit to include new pictures and confirmed group portraits. Clear edit removes the saved selection and leaves every source photo intact.

New projects with a complete first batch of 12 or more photos automatically try a daily, weekly or monthly edit based on the spread of dates. At least two populated periods are needed. Group shots with multiple detected faces wait for confirmation. Use Choose faces or open a specific picture, then rebuild. On older projects run Align faces once to collect eye positions and flag groups. Eye alignment levels modest head tilts and keeps the crop within the picture. Missing or implausible eye landmarks use the original crop. Growth MP4s at up to 10 fps include a brief blended frame per change. This requires additional temporary storage. For a first pass try weekly at 5 fps in portrait MP4.

## Pace and music

Open Music in the editor. Steady uses one speed. Gentle rise, Ballad and Time flies hold the opening and closing pictures and accelerate through the middle. Options sets peak speed. Pacing and piano choices save immediately per project.

First light, Little footsteps and Afterglow are original synthesised piano arrangements. Listen renders the score locally. Main notes follow selected photo changes and the last chord starts on the last photo. MP4 includes the score. Interactive frame preview is silent and decoding can slow it down. Play the exported result for the combined film. GIF uses the speed curve without sound. Other audio files keep their original timing.
