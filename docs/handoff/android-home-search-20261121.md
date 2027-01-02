# Android Traveler Home Search handoff (2026-11-21)

## Scope and current user decision

Implemented a dedicated Home > Cari route. Result types are **Semua, Lokasi, Spot, Koleksi**. The user's latest correction removes Open Trip from this new Search flow only. Existing Open Trip marketplace/tab/detail and existing Spot/Location detail recommendation rails are unchanged.

References: Figma file `ifQcOxbjGTXw9aNH2JGl9g`, Home `1606:14930`, Search `1620:15246`. The Open Trip Search reference `1628:15254` is excluded by the later user instruction. No full Home redesign is claimed in this batch.

## Behavior

- Home launcher opens Cari without switching to Explorer. Native Back route returns Home; Home scroll is retained by the existing Compose saveable-state mechanism.
- Query, selected type and named area are retained in a separate ViewModel while a result detail is open. Search and area-picker reads cancel on exit and reject stale results immediately when criteria change.
- All four supported choices use the same keyword and area. The server receives `kinds` and `location_scope` before its result cap. Explicit area requests fail closed when the response lacks a valid/matching scope echo. No global fallback is labeled as scoped.
- Trimming and the three-character minimum count Unicode scalar pairs rather than UTF-16 units. Typing is debounced; keyboard submission runs immediately.
- Loading, confirmed empty, transport failure/retry and the initial state are distinct. Changing criteria removes results from the old criteria. Semua groups results under localized kind headings and never labels API-capped hits as a total.
- Named area selection/clear is available. Category vocabulary has no public canonical endpoint in the pinned contract, so this batch does not invent category/tag choices. Radius, Quest search, Open Trip Search and unsupported facets are absent.
- Search depends only on catalog and identity repositories. It has no Open Trip query/cursor/service dependency. Detail recommendations that predate this change remain outside the Search flow.
- Six Figma SVG exports are packaged locally; mapped Search/Back icons, design-system controls/tokens and Indonesian/English strings are reused.

## Isolation and application

Original checkout: `C:\Users\Dekaulitz\Projects\floopel\floopel-mobile-apps`.
Isolated worktree: `C:\Users\Dekaulitz\Projects\floopel\floopel-home-search-20261121`.
Local branch: `dot/android-home-search-20261121`.
Git HEAD: `0d4c75701275bea667df526829ce3ce6fe152439`.
Baseline source tree: `a879e3233aa497fdccb62f0300cf466a3d742af2`.

The original checkout had substantial uncommitted native Android Developer work. Its current tracked/nonignored source was snapshotted before implementation; ignored secrets/build outputs were not copied. The feature patch is relative to that **current source tree**, not to clean HEAD alone. The worktree's ordinary index intentionally records the preexisting snapshot. Do not commit its staged baseline or reset the original checkout. No commit, push, merge, deploy or backend change was made.

Search-only delivery patch: `..\home-search-evidence-20261121\android-home-search.patch`.
Review it before integrating. From the original checkout, only after confirming no newer conflicting edits:

```powershell
git apply --check ..\home-search-evidence-20261121\android-home-search.patch
git apply ..\home-search-evidence-20261121\android-home-search.patch
```

Do not repeat the feature implementation or apply the old publication patch. This file and the tests/assets are included in the Search-only patch.

## Verification

The actual Gradle tasks were discovered with `tasks --all`. The final combined command is:

```powershell
.\gradlew.bat :shared:features:traveler:testAndroidHostTest :apps:android:traveler:assembleDevelopmentDebug :apps:android:traveler:lintDevelopmentDebug :apps:android:traveler:assembleDevelopmentDebugAndroidTest
```

Final results and artifact checksums are recorded alongside the patch in `verification-summary.txt`. Host tests include ten new Search state/navigation cases and three adapter regressions: supported types/scope, Unicode minimum, stale query/type, Borobudur response while Magelang is still debouncing, identity reset, no-match/error/retry, detail Back and no Search-origin marketplace read.

Four Android instrumentation tests compile in `TravelerHomeSearchTest`: real bindings/native Back/Home scroll, scoped query/type/detail return and clear, empty/error/retry, loading/clear, and a separate existing marketplace smoke (the first test covers several steps). Screenshots are captured by those tests into the app external-files `home-search-audit` directory when executed.

**NOT RUN:** Android instrumentation/runtime screenshots. `adb devices -l` found no devices. The existing AVD `Floopel_Iteration_20261104` failed with `Cannot find AVD system path`; its Android 35 Google Play image is absent. The two other existing AVDs reference Android 29 images, also absent; the active SDK has no `system-images` directory. No AVD or SDK image was installed or changed. A working emulator/device is needed before pixel/native-Back acceptance can be claimed.

Suggested device command once a valid target is available:

```powershell
.\gradlew.bat :apps:android:traveler:connectedDevelopmentDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.floopel.traveler.TravelerHomeSearchTest
```

**NOT RUN:** iOS framework/Xcode host verification. The canonical implementation lives in Traveler `commonMain`, so it also affects shared iOS UI/data. No iOS host file was changed. Android success is not proof of iOS success.

**NOT RUN:** live backend/provider searches. All new regressions use read-only deterministic fixtures. No private backend account/business mutation is performed.

## Primary changed files

- `presentation/search/HomeSearchViewModel.kt`: retained read-only state and cancellation/version guards.
- `presentation/search/HomeSearchScreen.kt`: Search launcher, four types, area picker, result groups and state UI.
- `presentation/TravelerRoot.kt`, `TravelerState.kt`, `home/TravelerHomeContent.kt`: dedicated route and retained Home/Search UI state.
- `domain/model/CatalogSearch.kt`, `domain/repository/TravelerCatalogRepositories.kt`, `data/repository/AppsTravelerCatalog.kt`: scalar-aware minimum, optional server kind/scope and scope-echo validation.
- `composeResources`: exact SVG assets and localized strings.
- `HomeSearchViewModelTest`, `AppsTravelerCatalogTest`, `TravelerHomeSearchFixture`, `TravelerHomeSearchTest`: focused host/data/device coverage.
