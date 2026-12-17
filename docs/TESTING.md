# Testing

Run commands from the repository root with JDK 17 and an Android SDK configured.

## Automated gates

Run the fast JVM suite:

```bash
./gradlew testDebugUnitTest --stacktrace
```

Run Android lint and build both variants:

```bash
./gradlew lintDebug assembleDebug assembleRelease --stacktrace
```

Run the same complete gate used by CI:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease --stacktrace
```

Reports are written under `app/build/reports/`. APKs are written under `app/build/outputs/apk/`.

## Localization and RTL

The JVM localization contract checks that production Compose copy uses Android resources, resource names are unique, multi-argument formats use indexed placeholders, plurals define `one` and `other`, and translatable values are nonempty. Android lint separately checks hardcoded text, missing translations, and invalid resource formats.

Run `uv run --no-project python -B -m unittest discover -s scripts -p 'test_*.py'` to verify Crowdin draft scope, approved/existing wording precedence, sensitive-message fallbacks, placeholder validation, and archive filtering. On a device, run `TranslationContributionTest`, then check the Home notice and Settings link in a rollout language at large font sizes. Dismiss the notice, restart the app, and verify it stays dismissed for that language while the Settings link still opens the matching Crowdin page.

```bash
./gradlew testDebugUnitTest --tests com.voyagerfiles.ui.LocalizationResourceContractTest lintDebug --stacktrace
```

Run the locale-resolution instrumentation on a connected device:

```bash
ANDROID_SERIAL=DEVICE ./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.ui.text.UiTextTest --stacktrace
```

Use the forced-RTL commands and cleanup procedure in [TRANSLATING.md](TRANSLATING.md) for visual review. Always restore `debug.force_rtl` to `0` and restart the debug app after testing.

## Storage analysis

`StorageAnalysisTest` verifies cached directory totals, snapshot invalidation, review groups, age boundaries and the large-file threshold. `IndexedDuplicatesTest` checks single-traversal reuse, matching-size-only hashing, stale entries, links, Trash and cancellation. `StorageAnalysisSelectionTest` records haptic feedback when entering review selection and verifies later toggles stay quiet. `StorageAnalysisNavigationTest` exercises Home card visibility and navigation, large files, folder navigation and Back, confirmed duplicate deletion, archive review/removal and refresh with disposable shared files. Run it with `DuplicatesScreenTest` and `StorageCategoryIndexAndroidTest` on an emulator with `MANAGE_EXTERNAL_STORAGE` allowed for the debug package. Grant notification permission on Android 13+ before UI tests so the existing transfer prompt does not interrupt assertions. The existing `HomeLayoutSettingsTest` also checks each card’s toggle, persistence, ordering and reset. Actual removable-volume behavior requires SD/USB hardware.

## Quick Access sorting and hidden files

Run the sorting, visibility-name, and row-menu JVM checks with:

```bash
./gradlew testDebugUnitTest --tests com.voyagerfiles.data.model.CategorySortTest --tests com.voyagerfiles.data.model.LocalFileVisibilityTest --tests com.voyagerfiles.ui.screens.FileRowMenuModelTest
```

On a connected device with full storage access enabled for the debug app, run `CategoryScreenTest`, `CategorySortingTest`, `StorageCategoryIndexAndroidTest`, and `BrowserHiddenFilesTest`. These exercise category sort choices and direction, new and partial results, persistence through ViewModel recreation, independence from browser sorting, stale entries, hidden-file visibility, file and folder round trips, Grid selection actions, and collisions that must preserve both files. Device fixtures use dedicated temporary directories and restore changed preferences.

For a manual check, choose Date and descending order in a Home category, restart the app, and confirm the setting remains selected. In List or Compact, hide a disposable local file from its row menu, enable Show hidden files, and unhide it. Repeat with a folder and through Grid's single-selection menu. Confirm both versions survive when the visible and dot-prefixed destination names already exist. Check portrait and landscape menu scrolling and a minified build.

## Device instrumentation

Incoming file sharing is covered by `IncomingShareTest`, `IncomingShareActivityTest`, and `IncomingShareNavigationTest`: single/multiple streams, ClipData fallback, unsafe URI rejection, Activity recreation, cancellation, destination selection, and saving via document upload. Run these with `UploadSourceFactoryTest` and `DocumentUploadTest` after granting the debug app full storage access. Manually share single and multiple photos, videos, audio, and documents from another app; choose local, SAF, and disposable remote folders, then Save here. Check Back, session switching, conflicts, cancellation, and an unreadable or revoked source. Text-only shares are intentionally unsupported.

`IncomingShareLifetimeTest` starts a sender Activity and non-exported source provider in the separate test APK UID. It verifies that unread source grants survive removal of the receiving task, compares exact local/SAF/authenticated WebDAV destination bytes including empty and unknown-size files, closes the remote browser session during upload, cancels a stalled source, revokes a later source, rejects revoked grants before Save, and checks service-grant release. Its disposable fixtures require no external server. Run it alongside the incoming-share and document-upload classes above.

Connect an Android device through USB or wireless debugging and confirm that `adb devices` reports it as `device` rather than `offline` or `unauthorized`.

```bash
adb mdns services
adb connect DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT
ANDROID_SERIAL=DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT ./gradlew connectedDebugAndroidTest --stacktrace
```

Instrumentation installs the debug package `com.voyagerfiles.debug`. The current tests exercise direct Android file-open and WebDAV playback intents, seekable read-only WebDAV proxy descriptors, the explicit playback-download fallback and Open with chooser, APK installer permission, document upload metadata, generated SFTP public-key export, image, bounded video and embedded OOXML previews, Trash payload previews, first-page PDF, and embedded local APK thumbnails, Android TV initial focus, held-select and protocol-menu keyboard behavior, pull-to-refresh in list/grid/empty/error states, same-path session switches during refresh, bookmark persistence and removal, forward/Back theme-background rendering, byte totals, transfer speed, determinate and indeterminate operation progress, archive naming, direct and selection-based ZIP extraction, archive-tap confirmation and cancellation, unavailable-storage presentation, saved-connection and file-delete confirmations, single and multiple share intents, contextual selection actions, first-selection haptic dispatch, selection-toolbar contrast, permanent local deletion, compact-view persistence, file details, parent navigation after using search, selection-control accessibility labels, and Android Keystore encryption.

Run the issue-focused device coverage with:

```bash
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.playback.WebDavPlaybackProviderTest,com.voyagerfiles.ui.screens.WebDavPlaybackFlowTest,com.voyagerfiles.util.FileSharingTest,com.voyagerfiles.util.UploadSourceFactoryTest,com.voyagerfiles.ui.components.ApkThumbnailLoaderTest,com.voyagerfiles.ui.components.FileThumbnailTest,com.voyagerfiles.ui.components.GeneratedPublicKeyDialogTest,com.voyagerfiles.ui.components.PdfThumbnailLoaderTest,com.voyagerfiles.ui.components.RemoteSelectKeyHandlerTest,com.voyagerfiles.ui.screens.BrowserOperationProgressTest,com.voyagerfiles.ui.screens.BrowserSelectionActionsTest,com.voyagerfiles.ui.screens.BrowserTvFocusTest,com.voyagerfiles.viewmodel.ArchiveOperationsTest,com.voyagerfiles.viewmodel.DocumentUploadTest --stacktrace
```

Category indexing has JVM coverage in `StorageCategoryIndexTest` for mixed file types across multiple volume roots, `.m4a` audio classification, hidden-file inclusion, unreadable and disconnected locations, overlapping roots, depth/result limits, stale or replaced files, permission denial/revocation and cancellation. `StorageCategoryIndexAndroidTest` checks actual device files, existing APK/video fixtures, Android MIME resolution, file-open intent creation and removal. Its live scan case requires the test package’s `MANAGE_EXTERNAL_STORAGE` appop set to `allow` before instrumentation starts; it discovers a temporary file through the real volume adapter, revalidates removal and clears the ViewModel on an access-loss signal. A denied run skips that one case. `CategoryScreenTest` covers explicit counts, paths, cancellation, refresh and permission recovery. Run the device cases with `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.data.index.StorageCategoryIndexAndroidTest,com.voyagerfiles.ui.screens.CategoryScreenTest`. Multi-volume JVM fixtures cover mounted and read-only roots; a physical removable volume is needed to verify an actual SD/USB mount on a device.

`StorageFilenameSearchTest` covers case-insensitive file and folder name matching across volumes, hidden entries, links, permissions, result limits, folder replacement, category isolation and cancellation. `StorageSearchViewModelTest` covers explicit submission, replacement, cancellation and stale results. `StorageSearchScreenTest` checks duplicate names with distinct paths, opening a folder result itself, per-volume coverage, removed results, permission recovery, main-thread file opening and handler failures. `StorageSearchNavigationTest` verifies combined file/folder results, the browser menu's shared-storage search with its current query, Open folder and Back through the real MainActivity. Run these with the category device cases using `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.viewmodel.StorageSearchViewModelTest,com.voyagerfiles.ui.screens.StorageSearchScreenTest,com.voyagerfiles.ui.screens.StorageSearchNavigationTest,com.voyagerfiles.data.index.StorageCategoryIndexAndroidTest,com.voyagerfiles.ui.screens.CategoryScreenTest`. The live shared-storage case requires full storage access for the debug package.

## Recent files

`FileRowOperationsTest.indexedLocalRenameAndArchivesUseTheirOwnFolder` checks local snapshot rename, compression and extraction independently of the displayed folder. `RecentFileFilterTest` checks case-insensitive search and exact folder filtering. `RecentPeriodTest` checks calendar-day grouping across week, year and daylight-saving boundaries. `RecentFilesAndroidTest` indexes disposable shared files through Android's real MediaStore, checks modification order and scope, and rejects removed results. `RecentFilesNavigationTest` exercises Home thumbnail previews, card visibility, folder filters, search, List/Compact/Grid preferences, Home preview long-press selection, selection restoration and browser toolbar parity, the shared clipboard, Cut opening the source folder with Paste/Cancel and preserving the source on cancellation, details, containing-folder navigation and Back, confirmed permanent deletion and automatic refresh. The existing `HomeLayoutSettingsTest` also checks each card’s toggle, persistence, ordering and reset. Run the device tests on an emulator with `MANAGE_EXTERNAL_STORAGE` allowed for the debug package:

```bash
ANDROID_SERIAL=emulator-5582 ./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.data.recents.RecentFilesAndroidTest,com.voyagerfiles.ui.screens.RecentFilesNavigationTest,com.voyagerfiles.viewmodel.FileRowOperationsTest
```

On Android 13+, grant the debug app’s notification permission before instrumentation so the existing transfer notification prompt does not interrupt the UI assertions. Recents intentionally covers MediaStore-indexed files only. Check the permission prompt, empty state and Refresh on a device with no indexed shared files as well as a populated library.

## September browser feedback regression coverage

`BrowserFeedbackRegressionTest` checks stationary long presses across toolbar layout changes, intentional range selection, list/grid scroll restoration after parent navigation and refresh, independent session positions, rejection of late scroll updates, compact and bottom search, and selected-folder bookmark/shortcut/duplicate actions. `BrowserLocationSheetTest` checks recent bookmarks, Show all, system Back, in-place sessions, and Home navigation. `PreferenceWriteReloadTest` verifies that unrelated preference writes do not reload a directory. `BookmarkMigrationTest` opens a version-2 database with saved bookmarks and connections through Room version 3 and verifies their preservation and subsequent recent-use updates. `SplashThemeTest` checks the explicit Voyager icon and day/night background resources. Huawei-specific launcher rendering still requires confirmation on an affected EMUI device.

## Per-file row menus

`BrowserFileRowMenuTest` covers single-file targets, Copy/Cut clipboard contents, rename, delete confirmation for row targets and retained extraction folders, ZIP contents, extraction, unsupported-archive feedback, folder actions, details, selection hiding, List/Compact/Grid behavior, the full-height trailing touch target, and TV focus. `FileRowOperationsTest` checks that explicit-path clipboard operations preserve another selection while selection-based copying still clears it. `WebDavPlaybackFlowTest` verifies that a row's Open with action preserves a selection made while playback preparation is pending. `RemoteSelectKeyHandlerTest` covers D-pad right to the row button, left back to the row, and short and held row activation.

```bash
ANDROID_SERIAL=DEVICE ./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.ui.screens.BrowserFileRowMenuTest,com.voyagerfiles.viewmodel.FileRowOperationsTest,com.voyagerfiles.ui.components.RemoteSelectKeyHandlerTest,com.voyagerfiles.ui.screens.WebDavPlaybackFlowTest,com.voyagerfiles.ui.screens.BrowserSelectionActionsTest,com.voyagerfiles.ui.screens.BrowserTvFocusTest,com.voyagerfiles.viewmodel.ArchiveOperationsTest --stacktrace
```

## October browser maintenance

`BrowserKeyboardLayoutTest` launches the real MainActivity and verifies that bottom search keeps the toolbar, file list, and search field visible while the keyboard is open. `WebDavPlaybackFlowTest` checks that SFTP taps wait for Download, Cancel performs no read and creates no file, and direct WebDAV opening remains available. `DuplicatesScreenTest` verifies saved folder exclusions, clearing stale results after editing exclusions, and loading those exclusions in a new ViewModel. Run these cases with `BrowserFeedbackRegressionTest` on a connected device; the real-Activity case requires full storage access for the debug package.

## Protocol integration tests

Duplicate discovery has focused JVM coverage in `DuplicateScannerTest` and `DuplicateRemovalTest` for size/hash discrimination, empty files, unreadable/changed/missing coverage, cancellation, link/Trash exclusions, scan limits, keeper revalidation, and Trash move/restore. `DuplicatesScreenTest` uses disposable device files to verify explicit permanent deletion, keeper preservation, missing-keeper rejection, navigation paths containing spaces and plus signs, system Back, and foreground-service startup failure recovery.

Tone instrumentation has separate granted and denied `WRITE_SETTINGS` cases. Configure the debug package appop externally before instrumentation. Tests that set tones must save both original ringtone and notification URIs, restore them in teardown, and independently read them back afterward. Never revoke the storage appop from inside instrumentation. Use disposable audio and preserve the production package and its data.

`RootMountNamespaceTest` checks the global-namespace request through a local `su` fixture.

The reporter of [issue #117](https://github.com/AlanHuang99/Voyager/issues/117) confirmed the root-browsing fix on October 7, 2026, using Android 16 and KernelSU Next 3.3. This report covers browsing with the global mount namespace; the disposable command and editor fixtures below cover individual file operations.

Root access has JVM coverage for literal quoted and newline-bearing names, bounded output, command timeouts and session closure, error propagation, path aliases, stale saves, mode preservation, symlink and hard-link rejection, and interrupted writes. Adversarial fixtures replace the staging payload, staging directory, or parent directory and verify unrelated files remain intact. Lifecycle tests block readers and writers, use children that ignore TERM, and check that cancellation prevents delayed mutations and removes command runtime files. Its isolated Docker test uses a digest-pinned Alpine container with a root-only disposable directory and a read-only root filesystem. It proves UID 0 can operate where UID 65534 is denied, and that a failed read-only save preserves the original:

```bash
VOYAGER_RUN_DOCKER_TESTS=true ./gradlew testDebugUnitTest --tests '*Root*Test'
```

Run `RootFileProviderAndroidTest` and `RootAccessUiTest` for Android toybox compatibility, child-process timeout/cancellation and blocked-stream cleanup, explicit root confirmation, visible denial, ordinary local browsing, staged editor saves, discard, and permanent-delete confirmation. `RootEditorOperationGateTest` blocks a real move after its destination captures the source bytes, then verifies that Save cannot overwrite that source; it also verifies that service-start failure keeps the draft and supports retry. The command compatibility and editor fixtures deliberately use an unprivileged shell in the debug app cache; they do not claim successful superuser access. Successful privileged Android operation must also be checked on a rooted disposable device, including SELinux labels and owner/mode preservation. On the September 8 K60, `su -c id` returned `Permission denied`; only denial and unprivileged Android command/UI behavior can be verified there.

```bash
ANDROID_SERIAL=DEVICE ./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.data.repository.RootFileProviderAndroidTest,com.voyagerfiles.ui.screens.RootAccessUiTest
```

Folder-shortcut launch instrumentation has separate granted and denied storage-access cases. Set the debug package’s `MANAGE_EXTERNAL_STORAGE` appop before starting instrumentation; changing it during a test can kill the instrumentation process. Run `FolderShortcutLaunchTest` once with `allow` and once with `ignore`, then restore the prior mode externally. Each run skips the cases requiring the other access mode. The granted cases cover repeated intents, Activity recreation, and a removed destination; the denied case verifies the access prompt. Native pin confirmation and launching the resulting icon also require a launcher check.

The JVM suite starts isolated local FTP, SFTP, and WebDAV servers. It covers authentication, list and metadata operations, recursive copy and delete, exact terminal progress for known and unknown sizes, time and byte publication thresholds, bounded-memory streams, WebDAV HTTP request-body upload progress, WebDAV transport URLs, and SFTP host-key pinning and rotation rejection.

Playback JVM tests cover stable private identities across store recreation, source replacement with existing readers, revocation across source generations, and exact-range retries after interrupted response bodies. `WebDavPlaybackProviderTest` verifies stable URIs with fresh sources and continued reads beyond the idle timeout. `PlaybackLifetimeStoreTest` covers pending-launch expiry, long read silence, multiple readers, probe reopening, generation rollback, startup failures, and separate media/data lifetimes. `WebDavPlaybackLifetimeTest` checks actual foreground promotion, detached native descriptors, startup denial and missing-promotion rollback, and document-service timeout isolation. Run its detached-descriptor case with notification permission both granted and denied; restore the debug package’s original grant afterward.

Remote image previews have JVM coverage for transfer caps, cancellation, session closure, global concurrency, IO dispatch, and authenticated FTP/SFTP/WebDAV readers. Run the opt-in Samba preview fixture with `VOYAGER_RUN_DOCKER_TESTS=true ./gradlew testDebugUnitTest --tests '*SmbDockerIntegrationTest.thumbnailReader*'`. On Android, `RemoteImageThumbnailTest` checks sampled decoding, image validation, cache limits and session separation; `RemoteImageBrowserTest` serves an authenticated WebDAV image and verifies list, grid and compact rendering while an oversized image remains unopened. Run both with `./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.ui.components.RemoteImageThumbnailTest,com.voyagerfiles.ui.screens.RemoteImageBrowserTest`.

For a physical-device WebDAV playback check, serve disposable audio and video fixtures from an authenticated server reachable over the device's Wi-Fi network. First verify the server returns `206 Partial Content`, an exact `Content-Range`, and the requested byte count for a request such as `Range: bytes=1-3`. Install the universal debug APK, connect Voyager to that endpoint, and tap both fixtures and a seekable PDF document. In the external player, seek forward and backward and confirm the server records authenticated nonsequential range requests. With mpv-android's Save position on quit enabled, exit partway through a video and reopen it from Voyager; verify the URI remains the same and playback resumes. Confirm that neither Android's Downloads folder nor Voyager's app cache gains a complete media copy. A server that ignores ranges must produce Voyager's `Direct opening unavailable` dialog; Cancel leaves the file untouched, while Download starts the existing transfer flow.


An opt-in Docker test restricts an OpenSSH-backed SFTP container to the `mlkem768x25519-sha256`, `sntrup761x25519-sha512`, and `sntrup761x25519-sha512@openssh.com` hybrid post-quantum key exchanges. It verifies that an SSH key generated by Voyager authenticates, uploads and downloads a probe file with exact byte equality, and creates and extracts a ZIP through the production remote provider:

```bash
VOYAGER_RUN_DOCKER_TESTS=true ./gradlew testDebugUnitTest --tests com.voyagerfiles.data.remote.sftp.SftpDockerIntegrationTest --stacktrace
```

The test uses the `atmoz/sftp:alpine` image, publishes a random loopback port, validates the restricted `sshd` configuration before startup, and always force-removes its uniquely named container during teardown.

SMB tests require a disposable writable share. Set every required variable before running the focused suite:

```bash
export VOYAGER_SMB_HOST=server.example
export VOYAGER_SMB_PORT=445
export VOYAGER_SMB_SHARE=test-share
export VOYAGER_SMB_USERNAME=tester
export VOYAGER_SMB_PASSWORD='test-password'
export VOYAGER_SMB_DOMAIN='optional-domain'
./gradlew testDebugUnitTest --tests com.voyagerfiles.data.remote.smb.SmbFileProviderTest --stacktrace
```

The SMB test creates a uniquely named directory and removes it during teardown. Use a test share, not irreplaceable data.

Run the digest-pinned authenticated Samba discovery and binary-compatibility gate with:

```bash
VOYAGER_RUN_DOCKER_TESTS=true ./gradlew testDebugUnitTest --tests com.voyagerfiles.data.remote.smb.SmbDockerIntegrationTest --stacktrace
```

The test starts `dperson/samba@sha256:66088b78a19810dd1457a8f39340e95e663c728083efa5fe7dc0d40b2478e869` on a random loopback port, discovers two writable disk shares through RPC, verifies exact bytes, exercises direct-share mode, reconnects repeatedly, and always force-removes its uniquely named container. To verify the same RPC path on an Android device, expose an equivalent disposable Samba fixture to the device and pass its address to the opt-in instrumentation test:

```bash
ANDROID_SERIAL=DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT ./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.voyagerfiles.data.remote.smb.SmbAndroidIntegrationTest -Pandroid.testInstrumentationRunnerArguments.smbHost=SERVER_ADDRESS -Pandroid.testInstrumentationRunnerArguments.smbPort=SERVER_PORT --stacktrace
```

Run `SmbConnectionRecoveryAndroidTest` with the same `smbHost` and `smbPort` arguments to check directory creation, uploads, and reloads in direct-share and discovery modes, activity background/foreground transitions, and recovery after closing the cached share or browser transport. It uses the same disposable `media` share and test account as `SmbAndroidIntegrationTest`.

## SAF write regression

Use Android's document-tree picker to create or select a disposable `VoyagerSafTest` folder. From a direct-local browser session, copy a small file and a directory containing a nested file, switch to the document-tree session, and paste them. Repeat with Cut so the source is removed only after the destination completes. Verify exact file bytes at the destination, no existing item is overwritten, a deliberately interrupted transfer leaves no partial destination, and logcat contains neither `rbDocOpen` nor `EPERM`. Remove all disposable fixtures when finished.

## Manual Android regression matrix

Use disposable files and keep device orientation unlocked unless a case calls for a fixed orientation.

For external editing, open a writable local text file with an editor through Open with, save changes, and verify the source bytes. A read-only local file must not receive write permission, and Share must remain read-only. The remote-key instrumentation fixture explicitly leaves touch mode before requesting focus so its result does not depend on whether earlier tests used touch input.

| Area | Cases |
| --- | --- |
| Permission | Deny full access, continue in limited mode, open a SAF tree, open a remote screen, return to Settings, then grant full access. |
| Storage | Browse internal storage, an available removable volume, and an unavailable or unmounted volume if one is present. |
| Navigation | Enter nested directories, use breadcrumbs and Back, switch sessions during a slow load, rotate the device, and confirm the latest location remains visible. |
| Search and filters | Search case-insensitively, combine search with each type filter, select all visible results, clear filters, and test an empty result. |
| File opening and thumbnails | Open a local or SAF file, choose an Android handler as the default where the OS offers that choice, reopen the file, and confirm the default is honored; use Open with on one selected file and confirm the chooser appears; open an APK, allow Voyager as an installation source if prompted, confirm the system package installer opens, then cancel installation; verify image and first-page PDF thumbnails in list and grid layouts, including invalid PDF fallback; verify a readable local APK shows its embedded application icon while corrupt, SAF, and remote APKs retain the generic Android icon. |
| File operations | Create, rename, copy, move, and delete files and directories; share one and several local or SAF files; inspect Details; attempt a duplicate destination and a move into a descendant; verify the source survives failures; copy and move both a file and a nested directory into a disposable SAF tree; verify determinate byte progress and speed for known sizes and indeterminate progress without `0%` for unknown totals. |
| Archives | Create ZIP files from one file, several items, an empty directory, and a nested directory; tap a supported archive and verify Cancel leaves the folder unchanged while Extract creates a new extraction root; extract ZIP, TAR, TGZ/TAR.GZ, TBZ2/TAR.BZ2, GZ, and BZ2 fixtures; repeat on a SAF or disposable remote provider; verify conflicts do not overwrite data; extract a ZIP with many small entries and a large TAR.GZ and verify the bar shows overall progress, not per-file progress; cancel extraction and compression mid-way and during the final WebDAV upload and verify no partial folder or archive remains; verify the final completed-entry count for a TAR with many small files; extract an archive that ends early and verify the result keeps the files written so far and Remove extracted files opens the usual delete confirmation for the folder; extract an archive with names that differ only in case into shared storage and verify Details lists the renamed entries, then into a case-sensitive remote folder and verify every name is kept, and into a case-insensitive FTP, SFTP or WebDAV server, such as one on Windows, and verify the clashing file is renamed rather than overwriting the first; extract one with unreadable entries and verify Details lists them; verify corrupt, encrypted, traversal, link, and RAR inputs fail with an actionable message and leave no partial extraction root. |
| Trash | For a direct-local selection, verify both Trash and permanent choices; move a file to Trash, restore it, create a restore conflict, permanently delete an entry, empty Trash, and repeat with Trash disabled. |
| Error recovery | Remove or unmount a location while browsing, deny a SAF operation, open an unsupported file, use a bad remote hostname, and verify retry or actionable feedback. |
| Remote | Generate an SFTP key, copy and save its public key, authenticate with it while leaving the password blank, verify first-use pinning and changed-key rejection, verify FTP cleartext confirmation, HTTPS WebDAV on a custom port, HTTP warning, HTTPS WebDAV signed by a disposable user-installed CA succeeds for the matching hostname and fails for a hostname mismatch, direct WebDAV audio and video playback seeks through authenticated ranges without creating a complete Downloads or cache copy, a no-range server offers Download or Cancel, uploads and recursive downloads report filename, item count, bytes, and speed, and deleting a saved connection requires confirmation. |
| Layout and accessibility | Test portrait and landscape, large font and display sizes, List, Compact list, and Grid persistence, TalkBack labels, 48 dp touch targets, loading indicators, empty states, selection mode, view menus, details sheets, dialogs, and keyboard focus where available; on Android TV, verify List, Compact list, and Grid initially focus the first visible file, D-pad Up still reaches search, a short center or Enter press opens the item, and a held press enters selection exactly once without also opening it; in each layout, verify that the first selected item produces one haptic response and later selection changes do not, then apply a low-chroma gray dynamic palette and confirm the selection close button, count, actions, and overflow icon remain readable. |

## Useful device commands

Install the universal debug APK without clearing app data:

```bash
adb -s DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT install -r app/build/outputs/apk/debug/app-universal-debug.apk
```

Open Android's app-specific all-files access page through Voyager's own permission flow. For a dedicated test device only, the equivalent app-op can be controlled directly:

```bash
adb -s DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT shell appops set com.voyagerfiles.debug MANAGE_EXTERNAL_STORAGE allow
adb -s DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT shell appops set com.voyagerfiles.debug MANAGE_EXTERNAL_STORAGE deny
```

Capture a screenshot and UI hierarchy for a visual or accessibility review:

```bash
adb -s DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT exec-out screencap -p > /tmp/voyager.png
adb -s DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT shell uiautomator dump /sdcard/window.xml
adb -s DEVICE_ADDRESS:WIRELESS_DEBUGGING_PORT pull /sdcard/window.xml /tmp/voyager-window.xml
```

The opt-in `SmbDockerIntegrationTest` matrix checks optional encryption, required SMB3 encryption, and SMB2-only servers, including wrong-password rejection, discovery, direct shares, and exact read/write bytes. On September 8, 2026, the K60 SMB instrumentation also passed against a disposable Samba 4.12.2 server with `server min protocol = SMB3_00` and `smb encrypt = required`.

## Shizuku access

Start Shizuku on a disposable or connected test device and grant the debug Voyager package through Settings → Storage access → Open Shizuku session. Run `ShizukuFileProviderAndroidTest` and `ShizukuServiceFileOperationsTest` with instrumentation argument `shizuku=true`. The metadata tests compare raw-name listing and canonical resolution with the shell, enforce the 4 MiB output limit, and verify stalled and cancelled reads release their operation slots. The service tests cover staged replacement (mode and SELinux context kept, a changed original kept, aborted writes leave no staging folder), FIFOs and symbolic links refused for reads and writes, recursive deletion that removes links without following them, listings above the Binder transaction limit, the text editor round trip, and actual Binder client-process death. The death fixture kills a signature-protected instrumentation service process, then checks that the original survives, the stage disappears, and all eight operation slots can be reused. The opt-in tests verify actual shell/root UID, file byte equality, quoted and newline-bearing names, restricted shared-storage directories, cross-provider streams, independent connection lifetimes, and reopening a closed session. Shell-mode checks also verify that app-private storage remains denied. Test fixtures use unique subdirectories and are removed in teardown. Test denial and a stopped service separately through the connection dialog, and smoke-test the minified release build with the same service. `ShizukuFileIdentityTest` covers source identity and local path aliases on the JVM.

Run `ShizukuTransferLifecycleTest` and `ShizukuServiceMetadataTest` without a Shizuku grant to exercise the same file and pipe implementation in the debug app's cache. `ShizukuServiceMetadataTest` compares the service's path resolution with toybox `readlink -f` across links, dangling links, loops and missing components, compares its listing byte for byte with the shell listing, and checks that names that aren't valid UTF-8 fail instead of aliasing. It covers interrupted commit waits, abort/commit races, the death callback, explicit commit after EOF, idle-writer expiry, producer failures, large-file content fingerprints, metadata permission errors, and replaced staging payloads and parent directories.

For comparable performance measurements, run `ShizukuIoBenchmarkTest` with `shizuku=true` and `shizukuBenchmark=true`. It alternates the original shell backend and service backend on the same connection, verifies every file's bytes, and logs raw timing records under `VoyagerShizukuBenchmark`. Defaults are three repetitions, a 128 KiB file, and three 4 KiB new files in a disposable debug-test `Android/data` directory. Instrumentation arguments `benchmarkRepetitions`, `benchmarkBytes`, and `benchmarkSmallFiles` adjust the workload. Retain the device/runtime, APK revision, raw records, failures, and skips with each comparison.

## November maintenance regressions

`DialogValidationTest` verifies untouched empty fields, validation after editing and disabled invalid submissions. `BrowserFileRowMenuTest.lastRowRemainsAboveCreateButtonInEveryLayout` checks the final row above the create button in List, Compact and Grid, including touch access to row menus.

## Additional archive codecs

`ArchiveCodecsAndroidTest` exercises raw XZ, LZ4 and Zstandard plus their TAR variants with exact-byte output, truncated compressor footers, path traversal and cancellation cleanup. Run these on the device and repeat extraction in a minified build, including Zstandard JNI loading. JVM archive tests cover the XZ decoder memory limit and incomplete compressed TAR footers.

## TV launcher

`TvLauncherTest` verifies the installed Leanback activity, banner and optional TV/touchscreen features. Check the launcher tile on an Android TV or Google TV device when available.
