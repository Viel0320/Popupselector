# PopupSelector

[![Maven Central](https://img.shields.io/maven-central/v/io.github.viel0320/popupselector.svg)](https://central.sonatype.com/artifact/io.github.viel0320/popupselector)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
[![Platform](https://img.shields.io/badge/Platform-Android%20%7C%20Desktop%20%7C%20iOS-green.svg)](https://github.com/Viel0320/Popupselector)

A sleek, fluid morphing popup selector component for **Compose Multiplatform** (Android, JVM/Desktop, iOS).

---

## 🎬 Preview

<div align="center">
  <img src="Preview/preview.gif" width="480" alt="PopupSelector Preview" style="max-width: 100%; border-radius: 8px;" />
  <p>
    📦 <a href="Preview/PopupSelector%20Demo.apk"><b>Download Demo APK</b></a>
  </p>
</div>

---

## ✨ Features

- 🪶 **Zero External Dependencies**: Built exclusively on Compose Foundation and Material 3.
- 🪄 **Fluid Morphing Animation**: Seamless continuous transition between the collapsed button and the expanded floating surface.
- 🛫 **Flying Selected Item**: The selected item visibly flies from the trigger button into its position inside the expanded list.
- 🧭 **Smart Direction Resolution**: Each axis picks its side from the available space — centring on the current selection, hugging the leading edge, or pinning an explicit side (`Top`/`Bottom`, `Start`/`End`) via `PopupVerticalAlignment` / `PopupHorizontalAlignment`.
- ⌨️ **Keyboard Navigation**: Arrow keys move the cursor, `Enter`/`Space` select, `Esc` dismisses. Fully operable on desktop.
- 🎨 **Deep Customization**: Fully customizable colors, corner radius, heights, widths, and item slots.
- 🧩 **Pluggable Surface Material (`PopupSurface`)**: Configure symmetric collapsed/expanded fills, corners, borders, elevation, clipping, and frosted-glass blur (Haze / miuix-blur) with continuous morph interpolation.
- 🧱 **Fully Overridable Metrics**: Every size, spacing and animation threshold is a plain data class you can replace wholesale.

---

## 📦 Installation

In your module's `build.gradle.kts` (e.g., `commonMain`):

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("io.github.viel0320:popupselector:3.1.0")
        }
    }
}
```

> [!NOTE]
> Ensure `mavenCentral()` is declared in your root `settings.gradle.kts` repositories block.

> [!NOTE]
> Material 3 is not exposed transitively at compile time. The library reads your
> `MaterialTheme` for its default colors, but if your module uses Material 3 APIs itself
> (as most Compose apps do), declare the `compose.material3` dependency explicitly.

### GitHub Packages (alternative)

The library is also published to [GitHub Packages](https://github.com/Viel0320/Popupselector/packages).
GitHub's Maven registry requires authentication even for public packages, so declare the
repository with credentials (a GitHub username plus a token with `read:packages`) in your
`settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        maven {
            url = uri("https://maven.pkg.github.com/Viel0320/Popupselector")
            credentials {
                username = findProperty("gpr.user") as String? ?: System.getenv("GITHUB_ACTOR")
                password = findProperty("gpr.key") as String? ?: System.getenv("GITHUB_TOKEN")
            }
        }
    }
}
```


---

## 🚀 Usage Guide

### 1. Basic Text Selector with Count Badges

```kotlin
import androidx.compose.runtime.*
import com.viel.compose.popupselector.*

@Composable
fun FilterSelector() {
    var expanded by remember { mutableStateOf(false) }
    var selectedIndex by remember { mutableStateOf<Int?>(0) }

    val items = remember {
        listOf(
            textPopupItem(key = "all", label = "All Items", count = 128),
            textPopupItem(key = "favorites", label = "Favorites", count = 12),
            textPopupItem(key = "archived", label = "Archived", count = 3),
            textPopupItem(key = "trash", label = "Trash", enabled = false),
        )
    }

    PopupSelector(
        items = items,
        expanded = expanded,
        selectedIndex = selectedIndex,
        onExpandedChange = { expanded = it },
        onSelect = { selectedIndex = it },
        layout = PopupLayout(width = PopupWidth.Wrap),
    )
}
```

---

### 2. Custom Item Layout

You can provide fully customized item composables for each option:

```kotlin
val items = remember {
    listOf(
        PopupItem(
            key = "daily",
            count = { Text("7:00 AM", style = MaterialTheme.typography.bodySmall) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Today, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Daily Digest")
            }
        },
        PopupItem(key = "weekly") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DateRange, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Weekly Summary")
            }
        },
    )
}

PopupSelector(
    items = items,
    expanded = expanded,
    selectedIndex = selectedIndex,
    onExpandedChange = { expanded = it },
    onSelect = { selectedIndex = it },
    layout = PopupLayout(width = PopupWidth.Fixed(280.dp)),
)
```

---

### 3. Width Strategies (`PopupWidth`)

Set via `PopupLayout(width = ...)`. Three strategies are available:


| Strategy                  | Description                                                                                                                           |
| :-------------------------- | :-------------------------------------------------------------------------------------------------------------------------------------- |
| `PopupWidth.Wrap`         | *(Default)* Fits the natural intrinsic width of the widest row item (constrained by screen margins), never narrower than the trigger. |
| `PopupWidth.MatchAnchor`  | Expands to the exact measured width of the collapsed trigger button.                                                                  |
| `PopupWidth.Fixed(width)` | Uses an explicit fixed width (e.g.`PopupWidth.Fixed(260.dp)`).                                                                        |

> [!NOTE]
> With `MatchAnchor` or a narrow `Fixed` width, overflowing labels marquee-scroll, but the
> trailing count slot is laid out at its shared section width and can be clipped if the panel is
> narrower than the content and count sections combined. Prefer `PopupWidth.Wrap` when items
> carry counts.

---

### 4. Expansion Origin (Popup Alignments)

Set via `PopupLayout(verticalAlignment = ..., horizontalAlignment = ...)`. The two axes resolve
independently, so the panel can, say, open downward while hugging the trailing edge.

**Vertical** — `PopupVerticalAlignment`:

- `Auto`: *(Default)* With a selection, aligns the selected row's vertical centre with the trigger's centre, so the current selection stays put as the panel opens. Without a selection, compares the room above and below and picks the side that fits.
- `Top` / `Bottom`: Pin the panel to that side of the trigger.

**Horizontal** — `PopupHorizontalAlignment`:

- `Auto`: *(Default)* Hugs the trigger's leading side when both sides fit; opens toward the only side with room. Mirrors with the layout direction.
- `Start` / `End`: Pin a direction-aware side (mirrors in RTL).

Both axes also offer `Inherit`, which follows the matching component of `LocalPopupAlignment` —
the ambient alignment a subtree provides with `CompositionLocalProvider` (typically alongside a
`Box(contentAlignment = ...)`), falling back to `Auto` when none is provided.

Explicit placements are honoured whether or not an item is selected. Only `Auto` repositions the
panel vertically to match the selection.

---

### 5. Custom Collapsed Trigger Button (Menu Mode)

You can customize the content inside the collapsed button (ideal for dropdown action menus).
`collapsedContent` is the last parameter, so it can be passed as a trailing lambda:

```kotlin
PopupSelector(
    items = menuItems,
    expanded = expanded,
    onExpandedChange = { expanded = it },
    onSelect = { index -> handleMenuAction(index) },
) {
    Text("Actions Menu", fontWeight = FontWeight.Bold)
}
```

---

### 6. Custom Surface & Frosted Glass / Background Blur (Optional)

Container chrome (background, corner radius, shadow, border, and blur) is configured via `PopupDefaults.surface(...)` (or `PopupSurface` directly when not using theme defaults). To use real-time blur or glass libraries like [Haze 2.1](https://github.com/chrisbanes/haze) or `miuix-blur`, wrap your root layout in `PopupOverlayContainer` and pass the material overload of `PopupDefaults.surface(...)`:

> [!IMPORTANT]
> **Dual-State Background Sampling Setup (Avoiding Color Flickering / Flashing)**
>
> - **`anchor`**: Optional modifier for the collapsed trigger, sampling a local background source (`hazeSource`) beneath the button. Omit it (`null`) for panel-only materials — the panel's material layer then fades smoothly with the morph while the collapsed container fades out.
> - **`panel`**: Samples a screen-level background source (`hazeSource`) and receives a live `shape: () -> RoundedCornerShape` provider when dynamic corner geometry is needed (e.g. `{ shape -> ... }` for Haze Glass or `miuix-blur`, or simply `{ Modifier.hazeBlur(...) }` for standard blur). Set `clipShell = false` for materials that draw their own outer shadows or refraction halos. Overlay hosts prewarm `panel` on demand when the user presses, hovers, or focuses the collapsed trigger ahead of first expansion.

```kotlin
val rootHazeState = rememberHazeState()
val parentHazeState = rememberHazeState()
val blurStyle = HazeMaterials.ultraThin()

PopupOverlayContainer(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .hazeSource(rootHazeState)
            .padding(16.dp)
    ) {
        Box(
            modifier = Modifier
                .background(Color.Blue.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                .hazeSource(parentHazeState)
                .padding(16.dp)
        ) {
            PopupSelector(
                items = items,
                expanded = expanded,
                selectedIndex = selectedIndex,
                onExpandedChange = { expanded = it },
                onSelect = { selectedIndex = it },
                surface = PopupDefaults.surface(
                    expandedCorner = 14.dp,
                    anchor = { Modifier.hazeBlur(HazeInput.Sources(parentHazeState), blurStyle) },
                    panel = { Modifier.hazeBlur(HazeInput.Sources(rootHazeState), blurStyle) },
                ),
            )
        }
    }
}
```

---

## 🛠️ API Reference

### `PopupSelector` Parameters


| Parameter          | Type                                 | Default                 | Description                                                                                              |
| :------------------- | :------------------------------------- | :------------------------ | :--------------------------------------------------------------------------------------------------------- |
| `items`            | `List<PopupItem>`                    | *(Required)*            | List of options to display in the selector.                                                              |
| `expanded`         | `Boolean`                            | *(Required)*            | Whether the floating panel is currently expanded.                                                        |
| `onExpandedChange` | `(Boolean) -> Unit`                  | *(Required)*            | Callback when the expansion state changes.                                                               |
| `onSelect`         | `(index: Int) -> Unit`               | *(Required)*            | Callback invoked when an item is selected.                                                               |
| `modifier`         | `Modifier`                           | `Modifier`              | Modifier applied to the outer layout container.                                                          |
| `selectedIndex`    | `Int?`                               | `null`                  | Index of the currently selected option.                                                                  |
| `style`            | `PopupStyle`                         | `PopupDefaults.style()`   | Visual configuration: foreground colors, metrics, timing, typography, animation.                         |
| `layout`           | `PopupLayout`                        | `PopupLayout()`           | Layout configuration: width, max height, alignment, host.                                                |
| `surface`          | `PopupSurface`                       | `PopupDefaults.surface()` | Shell configuration owning background, corners, clipping, shadow, border, and blur effects.              |
| `collapsedContent` | `(@Composable RowScope.() -> Unit)?` | `null`                    | Custom composable slot for the collapsed trigger button. Last, so it can be passed as a trailing lambda. |

### `PopupSurface`, `PopupSurfaceStyle` & `PopupMaterial`

`PopupSurface` continuously interpolates container fill, corner radius, border color/width, and elevation between two symmetric `PopupSurfaceStyle` endpoints, with an optional `PopupMaterial` for backdrop shaders. `PopupDefaults.surface(...)` provides two theme-aligned overloads — a plain overload (`corner`, `collapsedCorner`, `expandedCorner`) preserving Material 3 colors/elevation, and a material overload (`clipShell`, `anchor`, `panel`) with transparent fills and automatic outline fallback:

| Field       | Type                | Default (`PopupDefaults.surface()`)                    | Description                                                                        |
| :---------- | :------------------ | :----------------------------------------------------- | :--------------------------------------------------------------------------------- |
| `collapsed` | `PopupSurfaceStyle` | transparent + 8dp corner + 1dp theme `outline`         | Resting trigger chrome (`container`, `corner`, `border`, `borderWidth`, `elevation`). |
| `expanded`  | `PopupSurfaceStyle` | theme `surfaceContainerHigh` + 8dp corner + 6dp shadow | Expanded panel chrome (`container`, `corner`, `border`, `borderWidth`, `elevation`).  |
| `material`  | `PopupMaterial?`    | `null`                                                 | Optional backdrop material (`clipShell`, `anchor`, `panel`).                       |

### `PopupLayout`


| Field                 | Type                       | Default                       | Description                                                                                                          |
| :---------------------- | :--------------------------- | :------------------------------ | :--------------------------------------------------------------------------------------------------------------------- |
| `width`               | `PopupWidth`               | `PopupWidth.Wrap`             | Panel width strategy: `Wrap`, `MatchAnchor`, or `Fixed(width)`.                                                      |
| `maxHeight`           | `PopupMaxHeight`           | `PopupMaxHeight.Fraction(0.6f)` | Panel max height strategy: `Fraction(fraction)` or `Fixed(height)`.                                                  |
| `verticalAlignment`   | `PopupVerticalAlignment`   | `Auto`                        | Vertical placement: `Auto`, `Top`, `Bottom`, `Inherit`. See [Expansion Origin](#4-expansion-origin-popup-alignments). |
| `horizontalAlignment` | `PopupHorizontalAlignment` | `Auto`                        | Horizontal placement: `Auto`, `Start`, `End`, `Inherit`.                                                             |
| `host`                | `PopupHostPolicy`          | `PopupHostPolicy.Overlay()`   | Where the panel is hosted: `Window` or `Overlay(state?)`.                                                            |

### `PopupStyle`


| Field           | Type                   | Default                                    | Description                                                                                                         |
| :-------------- | :--------------------- | :----------------------------------------- | :------------------------------------------------------------------------------------------------------------------ |
| `colors`        | `PopupColors`          | *(Required)* — `PopupDefaults.colors()`    | Foreground `content` and `activeContent` (selected row content color, defaulting to theme primary).                 |
| `metrics`       | `PopupMetrics`         | `PopupMetrics.Default`                     | Layout sizing and spacing values shared by both states.                                                             |
| `timing`        | `PopupTiming`          | `PopupTiming()`                            | Chevron fade, stagger constants, and anchor press highlight duration.                                               |
| `textStyle`     | `TextStyle?`           | `null`                                     | Typography for labels. Defaults to ambient `LocalTextStyle`.                                                        |
| `animationSpec` | `AnimationSpec<Float>` | spring (damping 0.9, medium-low stiffness) | Main morph animation spec; also drives the collapsed anchor's resize animation so both layers share the same physics.|
| `autoMarquee`   | `Boolean`              | `true`                                     | Whether overflowing rows scroll with a marquee.                                                                     |

### `PopupMetrics`

All values are `@Immutable` data class fields, so you can override any subset:

`collapsedHeight` (32.dp) · `rowHeight` (48.dp) · `rowCorner` (8.dp) · `rowVerticalSpacing` (4.dp) ·
`panelVerticalPadding` (8.dp) · `horizontalPadding` (12.dp) · `chevronLeadingPadding` (8.dp) ·
`countSpacing` (12.dp) · `chevronSize` (18.dp) · `rowEnterTranslation` (14.dp) ·
`edgeMargin` (8.dp) · `disabledAlpha` (0.38f)

### `PopupTiming`

`chevronFadeSpan` (0.25f) · `staggerBase` (0.15f) · `staggerStep` (0.06f) ·
`staggerMax` (0.6f) · `anchorHighlightFadeMillis` (90 ms)

### `PopupItem`


| Field     | Type                                 | Default | Description                                 |
| :---------- | :------------------------------------- | :-------- | :-------------------------------------------- |
| `key`     | `Any?`                               | `null`  | Stable identity for the option.             |
| `enabled` | `Boolean`                            | `true`  | Whether the option can be selected.         |
| `count`   | `(@Composable RowScope.() -> Unit)?` | `null`  | Optional trailing slot, e.g. a count badge. |
| `content` | `@Composable RowScope.() -> Unit`    | —      | Primary row content.                        |

---

### Keyboard & Accessibility

The expanded panel takes focus automatically and supports:


| Key               | Action                                      |
| :------------------ | :-------------------------------------------- |
| `↓` / `Tab`       | Move the cursor to the next enabled option. |
| `↑` / `Shift+Tab` | Move the cursor to the previous option.     |
| `Enter` / `Space` | Select the focused option and dismiss.      |
| `Esc`             | Dismiss without changing the selection.     |

Disabled options are skipped by arrow-key navigation. While the panel collapses, its rows leave
the accessibility tree, and the surface unmounts entirely once collapsed, so the fading panel is
never announced. The collapsed trigger announces its expansion state via `stateDescription`
("Expanded" / "Collapsed"); Compose currently has no localizable expanded-state semantic property,
so these strings are supplied by the library in English.

---

## ⚡ Performance Note (Debug vs. Release)

> [!TIP]
> **Animation & State Handoff in Debug Builds**
>
> Due to Compose runtime overhead and unoptimized recompositions in **Debug** builds, the 1-frame transition/handoff interval between the collapsed anchor and the morphing surface may occasionally be amplified.
>
> In **Release** builds (with R8 / compiler optimizations enabled), this handoff is seamless and transitions run smoothly at full frame rate. Always evaluate animation fluidity on Release builds.

---

## 📄 License

```
Copyright 2026 Viel

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```
