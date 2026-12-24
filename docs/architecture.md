# Arquitectura e ingeniería — Carpincho Launcher

Documentación técnica de la arquitectura interna, decisiones de ingeniería y verificación local del proyecto.

---

## Stack y requisitos de compilación

- **Lenguaje y UI**: Kotlin + Jetpack Compose (`composeBom = 2026.12.00`) + Material 3.
- **SDK**: `minSdk = 33` (Android 13+), `targetSdk = 37`, `compileSdk = 37.1`, Java 21.
- **Dependencias principales**: AndroidX Core, Activity Compose, Biometric, Lifecycle, Coil 3 (`coil-compose`, `coil-network-okhttp`), `kotlinx-collections-immutable`, ProfileInstaller y Macrobenchmark (`:benchmark` para Baseline Profile).
- **Catálogo de versiones**: centralizado en [`gradle/libs.versions.toml`](../gradle/libs.versions.toml).

---

## Estructura del proyecto

- **`domain/`**: motores puros sin dependencias de Android (`GridEngine`, `FolderEngine`, `DockEngine`, `AppSearchEngine`) y modelos inmutables (`GridModels.kt`, `ThemeModels.kt`, `LauncherState`, `AppModels.kt`, `WallhavenModels.kt`, `WeatherModels.kt`).
- **`data/`**:
  - Persistencia atómica JSON con respaldo `.bak` (`LauncherStateStore`, `LauncherStateSerializer`, `AtomicJsonFileCache`, `LayoutTransfer`).
  - Descubrimiento de apps y pipeline de íconos (`AppRepository`, `AdaptiveIconCache`, `IconPipelineEngine` en `IconLoadingScheduler.kt`, `IconDiskCache`).
  - Clima (`WttrApi`, `WeatherCache`, `WeatherSyncCoordinator`).
  - Fondos de pantalla (`WallhavenApi`, `WallhavenCache`, `WallhavenSyncCoordinator`, `WallpaperStorage`, `AndroidNetworkPolicy`).
  - Seguridad y diagnóstico (`BiometricAuthHelper`, `HiddenAppsLockStore`, `CrashLogStore`).
- **`ui/`**: pantallas y componentes Compose (`LauncherRoot`, `HomeGridPage`, `PersistentDock`, `WallpaperParallaxLayer`, `GlassSurface`, `SystemEffectsState` en `GlassEffectsState.kt`, `FolderOverlay`, `AppSearchOverlay`, `WeatherDetailSheet`, `WidgetPickerSheet`, `SettingsActivity`, `SettingsComponents.kt`, `SettingsSections.kt`, `WallpaperSettingsSection.kt`).
- **`widgets/`**: ciclo de vida, transacciones pendientes y vistas de widgets nativos (`WidgetManagerController`, `LauncherAppWidgetHost`, `LauncherAppWidgetHostView`, `PendingWidgetTransactionStore`).
- **`benchmark/`**: módulo `:benchmark` para generar el Baseline Profile del launcher.

---

## Decisiones de arquitectura e ingeniería

1. **Grilla y perfiles adaptativos por dimensiones reales de ventana**
   - `LayoutProfile.resolve` alterna sin pérdida de datos entre `COMPACT_PORTRAIT`, `COMPACT_LANDSCAPE`, `EXPANDED_PORTRAIT` y `EXPANDED_LANDSCAPE`.
   - `AdaptiveWindowMetrics.resolve` acota el ancho útil de la grilla y del dock (tope `1120dp` en ventanas expandidas).
   - `computeGridCellMetrics` ajusta espaciados y celdas para evitar recortes incluso en grillas `10×10`, split-screen o escalado tipográfico al `200%`.
   - `MainActivity` y `SettingsActivity` responden a los límites reales de la ventana sin bloquear orientación por tipo de dispositivo.

2. **Pipeline de íconos propio con prioridad (`AdaptiveIconCache` + `IconPipelineEngine`)**
   - Prioriza `VISIBLE_HOME`, `DOCK`, `OPEN_FOLDER` y `FOREGROUND_OVERLAY` por encima de `ADJACENT_PAGE` y `PREWARM`.
   - Consulta primero `LauncherApps.resolveActivity` con caché LRU acotada (`BoundedActivityInfoCache`), recurriendo a `getActivityList` / `PackageManager` solo cuando hace falta y sin compartir `Drawable` mutables entre hilos.
   - Soporta formas configurables (`SQUIRCLE`, `CIRCLE`, `ROUNDED_SQUARE`, `TEARDROP`), íconos monocromáticos y fallback para íconos legacy con muestreo de color de borde.
   - Incluye deduplicación in-flight por `(clave, generación)`, invalidación por `PackageGenerationTracker`, cooldown tras fallos de render y recorte de memoria en `onTrimMemory`.
   - **Coil 3 + `coil-network-okhttp`** se reserva para fondos de Wallhaven y miniaturas de galería.

3. **Cristal líquido, contraste WCAG y degradación reactiva**
   - Tres estilos de superficie (`SurfaceStyle`): `STANDARD`, `FROSTED` y `LIQUID_CRYSTAL` con `RenderEffect` y shaders AGSL propios.
   - `SystemEffectsState` / `resolveReducedGlassEffects` observa en vivo `PowerManager` (ahorro de batería), escala de animaciones, contraste del sistema (`UiModeManager.getContrast()`), texto en alto contraste, `isLowRamDevice` y la preferencia `reduceGlassEffects`.
   - Los overlays flotantes capturan el backdrop en `GraphicsLayer` (`sceneBackdropLayer`) solo cuando el vidrio está activo y no está reducido.
   - `WallpaperColorExtractor` calcula luminancia relativa sRGB linealizada por zonas (`top`, `center`, `bottom`) y `computeGlassContrastTintAlpha` refuerza el alfa mínimo del vidrio cuando el tema choca con el fondo.

4. **Persistencia atómica JSON**
   - `LauncherStateStore` escribe de forma atómica con archivo `.bak` automático y conserva configuraciones independientes por `LayoutProfile`.
   - `LayoutTransfer` exporta e importa el layout en JSON omitiendo credenciales sensibles como `apiKey` y `seed` de Wallhaven.

5. **Ajustes adaptativos y accesibilidad**
   - `SettingsTokens` define una columna acotada a `720dp` en ventanas compactas y diseño de dos paneles (`320dp` + detalle acotado a `760dp`) desde `840dp`.
   - Áreas táctiles mínimas de `48dp`, semántica unificada, navegación espacial por teclado/D-pad y atajos `Escape` / `Enter` / `Ctrl+F`.

---

## Verificación, compilación y despliegue local

```bash
# Tests unitarios en JVM
./gradlew testDebugUnitTest

# Build debug + lint + compilación de androidTest
./gradlew assembleDebug lintDebug compileDebugAndroidTestKotlin

# Tests de instrumentación Compose en dispositivo/emulador
./gradlew connectedDebugAndroidTest

# Generar Baseline Profile (requiere dispositivo/emulador)
./gradlew :app:generateBaselineProfile

# Desplegar APK release por ADB (USB o TCP)
./deploy.sh
```

> Para compilar `assembleRelease` localmente copiá [`keystore.properties.example`](../keystore.properties.example) como `keystore.properties` (ignorado por Git) y completalo con tu firma. En `debug`, `versionCode` se mantiene determinista (`1`) para preservar la caché de Gradle; en `release`, se calcula automáticamente a partir de la fecha UTC.
