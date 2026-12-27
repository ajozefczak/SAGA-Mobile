# Development

## Build and test

JDK 17, Android SDK 35 and Gradle 8.11.1.

```bash
gradle assembleRelease testReleaseUnitTest
```

The interface test needs Chrome and `playwright-core`:

```bash
npm install --no-save playwright-core@1.55.0
```

```bash
node smoke.cjs
```

## Project layout

| Path | Contents |
|---|---|
| `app/src/main/java/` | Library database, playback, desktop connection, sync and updates |
| `app/src/main/assets/` | The interface in plain HTML, CSS and JavaScript |
| `app/src/test/` | Unit tests, including database upgrades |
| `smoke.cjs` | Interface test in a phone-sized browser |

Pages, colours and themes come from [saga-player](https://github.com/ajozefczak/saga-player). The phone layout is in `phone.css` and `phone.js`, and fonts are in `fonts.css`. When you copy `style.css` from saga-player, remove the whole `@import` line: a leftover fragment invalidates the colour palette.

## Releases

Every push to `main` builds the APK and publishes it as `build-<number>`, which the in-app updater reads. This needs a public repository and two Actions secrets:

| Secret | Value |
|---|---|
| `SAGA_KEYSTORE` | PKCS12 file in base64, key alias `saga` |
| `SAGA_KEYSTORE_PASSWORD` | Its password |

Keep a backup of the key. Without it, existing installations cannot accept further updates. Without the secrets the APK is only a build artifact.
