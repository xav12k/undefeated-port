# UNDEFEATED - Android port (work in progress)

Android port made by **Shadow Xavier** (https://volvisionmods.com).

This is the code that is meant to let the Windows build of UNDEFEATED, the free open-world hero game made by three students of
Vantan Game Academy Osaka (Unreal Engine 4.18, Direct3D 11), run on ARM64 Android. It starts from the GALVAN Android port
(github.com/xav12k/galvan-port-3): an on-device x86-64 to ARM64 translator (`jit/`), a Win64 runtime in C (`runtime/`),
DXVK-Native for Direct3D 11 on Vulkan (`gfx/`) and the app with its launcher and touch controls (`android/`).

- **There is no game in here.** The player needs their own copy of UNDEFEATED. This port is not made or endorsed by its creators.
- **Phase 1:** the app builds, opens its launcher and finds the game files. It does not run the game yet.

## License
GNU GPL v3 with a credit rule, see `LICENSE` and `NOTICE`. In short: you may use and change this code, but you must keep the
credit "Android port made by Shadow Xavier", say what you changed, and publish the source of your version under the same license.
Parts from other projects keep their own licenses (`NOTICE`, `THIRD_PARTY_NOTICES.md`).

## Build
`./build.sh --lazy` (Docker) makes `out/UndefeatedAndroid-Lazy-<version>.apk`. `tools/jit_test/run.sh` tests the translator.
