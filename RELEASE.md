# Android release

## Application ID

The application namespace and application ID are `badfox.logic.gamerchat`.

## Signing key

The release signing key is stored outside the repository:

`D:\ANDROID\KEYSTORE\badfoxlogic.jks`

The key alias is `badfoxlogic`. Keep the JKS file and its passwords in a secure backup. The signing key is not committed to Git.

## Build a signed release APK

Run `build-release.cmd` from the project directory. The script requests the keystore and key passwords through hidden console input, builds the release variant, verifies the APK signature with Android SDK Build Tools, and prints the SHA-256 hash.

The resulting file is:

`app\build\outputs\apk\release\app-release.apk`

The file is suitable for publication as a GitHub Release asset.

## Signing configuration

Gradle reads the signing configuration from these environment variables:

- `BADFOX_RELEASE_STORE_FILE`
- `BADFOX_RELEASE_STORE_PASSWORD`
- `BADFOX_RELEASE_KEY_ALIAS`
- `BADFOX_RELEASE_KEY_PASSWORD`

The build script supplies the values for the current build process and clears them when the build finishes.
