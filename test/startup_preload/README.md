# Android startup asset checks

Use the same Stage host and HAP with two complete Release SDKs. Build one APK per SDK.
Keep the module layout, compression and signing configuration identical.

## Engine selection and native dependencies

Run `python3 check_adapter.py --baseline old.jar --candidate new.jar` on the adapter
JARs. For a running fixture that packages and extracts the Ace NDK library, run
`python3 check_ndk.py --serial SERIAL --package PACKAGE --expect unmapped` before
any explicit NDK call. Repeat with `--expect mapped` in a fixture that calls it.
The default SDK should load the library only on demand.

## Replacing an asset manager

Use two test APK asset managers A and B, with two distinct, nonempty files at
the same module paths in both. Give each file a distinct byte sequence.

1. Set the manager to A and register both paths with SetAssetsFileRelativePaths.
   Read the first file through GetAbcPathBuffer to populate the directory cache.
2. Start preloading and retain a shared buffer for A. Set B, then read both
   paths again. Both reads must return B's bytes. A reader already holding A's
   buffer must still see A's bytes until it releases its reference.
3. Repeat the switch during a read and after the five-second retention interval.
   Check that lookups begun after the switch never return A's bytes. Reinstalling
   the same manager should preserve its existing providers.

## Bounding speculative reads

Add a second module with an ets directory. Test it once with a module.json in
its root and once without. Observe the preloader's asset opens independently
of ordinary reads, for example with a recording asset manager in a native test.
The undeclared directory must remain readable on demand without being preloaded.
Register the manifest both before and after the abc paths to check list ordering.

On a 4 GiB system with 4 KiB pages, try a 64 MiB + 1 byte entry and a 16 MiB
entry with no other candidates. Only the smaller entry fits. Also check that
failed memory queries disable preloading and that total successful reads stay
within the smaller of 128 MiB and 1/64 of physical memory, rounded down to pages.
On timeout or short read, verify ordinary package reads still return the original
data. Repeat navigation and worker creation after the preload thread exits.
