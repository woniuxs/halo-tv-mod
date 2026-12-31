# Phosphor Icons in HaloTV

The source is [Phosphor Icons core 2.1.1](https://github.com/phosphor-icons/core/tree/2b75f3ad12b420c9504ef05df8d2564a28f8500e).
Copyright (c) 2023 Phosphor Icons. The [MIT terms](../../app/src/main/assets/licenses/Phosphor-MIT.txt) ship in all three packages.
The manifest in `icons.tsv` lists every original SVG path and its SHA-256 digest.

From the project root, with a local checkout containing the pinned commit, run

```sh
python3 third_party/phosphor/import_icons.py /path/to/phosphor-icons-core
```

Only production Kotlin references select resources. The importer reads SVG files with Git, validates a single untransformed path in a 256-unit viewport, copies the original path into a white VectorDrawable, and prunes stale generated files. The build needs neither the checkout nor an icon SDK. The default weight is Regular. The three Wi-Fi levels, disconnected Wi-Fi and power use Bold.

* `app/src/main/res/drawable/ph_*.xml` holds the only source copies. Lite syncs its subset in Gradle. Keep the exclusions in sync with any new full-only features.
* `Glyph.kt` maps shared UI roles. `ControlSymbols.kt` caches bounded untinted masks. Each view or composable applies its own focus tint. Keep USB slightly inset at render time because the original shaft meets both sides of the viewport.
* Lite on API 14–20 reads the same path via its existing parser. The Android 5+ path uses native VectorDrawable. Local phone pages embed the needed paths as SVG symbols from the same resources without external requests.
* Run the three release unit test suites sequentially with `--max-workers=1` to avoid contention between local server tests. PhosphorTest checks tint, edge pixels, legacy parsing, control mappings, path uniqueness and the local web symbol references.
