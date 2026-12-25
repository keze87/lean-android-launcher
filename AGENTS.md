# Development Guidelines — El Launcher del Carpincho

## 🎯 Target Platforms & Distribution

- **First-Class Targets**: Android Phones & Tablets (`minSdk = 33`, touch + gesture + keyboard navigation, low-RAM friendly, adaptive window orientation on phones and tablets).

---

## 🧉 Identity & Tone

- User-facing UI copy, logs, and scripts embrace an authentic, friendly Argentine tone (_"ojo al piojo"_, _"joyita"_, _"cortala de una"_, _"más manija"_).
- Internal Kotlin code remains clean, modular, and strongly typed.
- Every file/script must have a header comment explaining what it does (`Qué hace`) and how to use it (`Cómo se usa`).
- Every comment must be in Argentine Spanish.
- Carpincho-inspired warm amber/dark colorscheme + dynamic wallpaper palette.
- Conventional commits with title AND body in Argentine Spanish (friendly Argentine tone); never add `Co-Authored-By` or AI attribution.
- One UI-inspired ergonomic principles (clear hierarchy, generous spacing, reachable primary actions, grouped surfaces) are welcome; never copy proprietary branding, icons, or visual elements from One UI / iOS.

---

## 🏗️ Architecture & Technical Overview

Lightweight, ad-free phone home launcher built with **Kotlin + Jetpack Compose** (iOS-style home layout + Material 3 components).

- **Domain** (`app/src/main/java/ar/carpincho/launcher/domain/`): Pure Kotlin engines (`GridEngine`, `FolderEngine`, `DockEngine`, `AppSearchEngine`) and immutable state models.
- **Data** (`app/src/main/java/ar/carpincho/launcher/data/`): Atomic JSON persistence with `.bak` recovery (`LauncherStateStore`, `LauncherStateSerializer`), app discovery & adaptive icon cache (`AppRepository`, `AdaptiveIconCache`), weather (`WttrApi`, `WeatherCache`), and wallpapers (`WallhavenApi`, `WallhavenCache`, `WallpaperStorage`).
- **State** (`app/src/main/java/ar/carpincho/launcher/state/`): Shared application state coordinator (`LauncherStateManager`, `WallpaperPalette`, `PendingWallpaperSave`).
- **UI** (`app/src/main/java/ar/carpincho/launcher/ui/`): Compose UI (`LauncherRoot`, `LauncherViewModel`, `HomeGridPage`, `PersistentDock`, `WallpaperParallaxLayer`, sheets & overlays).
- **Widgets** (`app/src/main/java/ar/carpincho/launcher/widgets/`): `AppWidgetHost` integration (`WidgetManagerController`, `NativeWidgetContainer`).
- **ADB Utilities**:
  - `deploy.sh`: builds release APK (incremental, `--force` to rebuild) and installs over ADB (USB/TCP).

---

## ✅ Mandatory Verification & Quality Standards

Whenever changes are made to Kotlin/Android code, **always** execute before finalizing:

1. **Unit Tests**: `./gradlew testDebugUnitTest`
2. **Build**: `./gradlew assembleDebug` (and `./gradlew assembleRelease` when `keystore.properties` is configured)
3. **Lint**: `./gradlew lintDebug`
4. **Security Hygiene**: Never commit `keystore.properties` or `local.properties`.
5. **Commit**: After completing and verifying each change (or phase of changes), create a conventional commit with both title and body in Argentine Spanish (friendly Argentine tone); never add `Co-Authored-By` or AI attribution.

### Force TDD

Whenever changes are about to be made, first create the tests, make sure they fail, and then start implementing the changes.
