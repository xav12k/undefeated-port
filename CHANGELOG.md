# Changelog

## v0.2.9

- PLAY checks the game's pak first. A player's copy (Mali-G720) had a 292 MB UNDEFEATED-WindowsNoEditor.pak instead of 1837 MB; Unreal
  stopped at "Trailing magic number ... Verify your installation" and it looked like a crash. Now the launcher says the file is
  incomplete, how big it is and how big it should be, and does not start the game.

## v0.2.8

- Graphics memory under HyperOS's 1.5 GB watch (0.2.7's log on High: 2.39 GB, "Error occurred", the game closed): texture pool
  300 / 400 / 500 MB on Low / Balanced / High (was 400 / 600 / 900; 200 / 300 with a mod), DXVK keeps 32 MB of empty device memory
  per memory type (was 64). The DXVK prof line says the graphics memory in use every 10 s.
- That watch's RemoteServiceException ("GpuMemory ... greater than the monitoring threshold") is caught on the game's main thread
  and written to the log instead of closing the game.
- Checked against GALVAN's newest code (main = upscaler branch 143229a) with tools/galvan_diff: every general fix is in; what
  differs is GALVAN's own game (aliens, crystals, Omnitrix, cheat codes, menu texts, UE5 file names) and UNDEFEATED's own tuning.

## v0.2.7

- GRAPHICS > Decals: Off (a test, default On): r.DBuffer=0 with no early depth pass. The game's decals force a depth pass of every
  object; in 0.2.0's log about half of the 2000-3000 draws were depth only. If the world looks wrong or the game does not start,
  the switch goes back on.
- The log's Render line says the size the game draws at as well (0.2.6's log: surface 1280x576, drawn at 632x284 on 540p Balanced
  with frame generation).

## v0.2.6

- GRAPHICS > CPU mode: Safe (default, as before), Fast or Fastest, the translator's memory order (SE64_JIT_TSO 3/2/1). The launcher
  showed the setting but never passed it on, so every build ran Safe: an ordered load and store on every memory access.
  Fast keeps ordered stores only; Fastest orders only what the game itself locks (quickest, may crash). The first start after a
  change translates the game's code again.

## v0.2.5

- Crash fix (0.2.3's log, signal 11 at 0x10 in the game right after IXAVoice::DestroyVoice, a second game thread in the same sound
  object): DestroyVoice now waits, as XAudio2 does, until the mixer thread is not inside a callback into the game (OnBufferEnd,
  pass start/end), at most 0.3 s; OnBufferEnd is no longer called for a voice destroyed meanwhile.
- Resolution: back to 540p, 720p, 900p, 1080p and native (0.2.3's width steps are gone; a saved one becomes 720p).
- Unreal's loading thread is off again (on in 0.2.3).
- Saves in the log: every write, delete and rename of a file in SaveGames, and in Copy log the save files with size, time and what
  their GVAS header says (engine version, save class).

## v0.2.4

- Mods: the launcher reads a pak's version. UNDEFEATED is Unreal 4.18 (exe: ++UE4+Release-4.18-CL-3832480) and reads pak versions
  1 to 4. A newer pak (the Superman2025 mod: version 11, Oodle compression, packages cooked by 4.26 or later) is not added, and
  one put in Content/Paks by hand goes to UNDEFEATED/ModsOff before the game starts, with the reason. Such a pak made the
  loading screen climb past 3 GB.

## v0.2.3

- Resolution is now the size the game draws at, in steps: 640, 768, 854, 960, 1120, 1280, 1600, 1920 wide, or the screen's (shown as
  width x height for the phone). The phone scales it up, and the game draws at 100 % of it (no second smaller step). Old settings
  become the nearest step (720p -> 854).
- Unreal's own loading thread is on (s.AsyncLoadingThreadEnabled): in 0.2.0's log the main thread read 995 files in 30 s itself.
- Mod guard: with a mod pak, if the game passes 2500 MB in its first 4 minutes (the Superman mod climbed past 3 GB on the black
  loading screen and Android closed the other apps, then the game), the game stops itself and the launcher moves the mods to
  UNDEFEATED/ModsOff and says why.
- Less memory: texture pool 400 MB on Low, 600 on Balanced, 900 on High (250/400 with a mod).
- Fewer objects on Low (view distance 0.3, simpler shapes sooner, fewer plants), small objects left out of the depth pass, fewer
  particles on Low and Balanced.

## v0.2.2

- GAME FILES: "Add mod (.pak)" puts a mod pak in the game's Content/Paks folder (it gets _P at the end of its name so it wins over
  the game's own files; only real Unreal paks go in), and "Remove all mods" takes every pak but the game's own out again.
- Copy log now lists the paks in Content/Paks, and every 30 s how much memory the game uses.
- With a mod in Content/Paks the game keeps smaller textures (pool 300 MB on Low, 450 otherwise, one mip smaller): Android closed
  the game at 3 GB with the Superman mod.

## v0.2.1

- GAME FILES has two new rows: "Add save file (.sav)" puts a save from a PC or another phone where the game reads it (the save there
  before is kept as .bak), and "Export save file" writes the game's save out. Only real Unreal saves (they start with GVAS) go in.

## v0.2.0

From the 0.1.9 log (Low, 720): 23 to 28 fps with uneven pictures, the phone not hot. The main thread and the render thread both
near a full core, the main one asleep or waiting a third of the time, 2000 to 3000 draws a picture.
- One frame limit only: STEADY at Present. Unreal's own (t.MaxFPS, FrameRateLimit) is off, so the main thread no longer sleeps to a
  second clock.
- Short waits are shorter: a poll (Sleep 0) yields 12 times before it sleeps, and then 50 us instead of 100 to 300 us.
- Low and Balanced: hidden-or-not answers from the depth picture (r.HZBOcclusion) instead of one hardware query, a draw of its own,
  for each object.

## v0.1.9

From the 0.1.8 log: while the game and a screen recorder ran, Android closed the launcher for too little memory (the game held about
3 GB), and the recorder stopped with an error. The game itself did not crash.
- The launcher's page and its WebView helper (about 400 MB) are taken down when the game starts, and made again on the way back.
- Less memory held by the game: texture pool 500 MB on Low (was 800), 700 on Balanced, 1000 on High, and free to shrink again;
  graphics memory kept for reuse up to 64 MB per kind (was 128).

## v0.1.8

- Touch buttons COMIC, the first style: comic-book hexagons, deep navy with a thick red edge and a dark red shadow, white line
  pictures. Each button does what it does in the game: MELEE (X, the big one), JUMP / FLY (A), RANGED (Y), HELP (B), SPEED (LB),
  FLY UP (RT), FLY DOWN (LT), LOCK ON (RB), CAMERA (R3), HERO RANK and SLOW-MO (D-pad up and down). Places start fresh once.
- New launcher, "Skyline": Shadow Xavier's picture of the hero over the city by day, the name at the top right under a red beam,
  the six menu rows down the right side in frosted glass (red when chosen), settings and updates on light cards. The game's trailer
  pictures are no longer read.
- New app icon from the game's cover picture.

## v0.1.7

- New touch buttons, HERO, the first style now: round ice-blue glass with a white edge and a soft electric glow, white line pictures
  of the hero's moves. One big PUNCH bottom right (X), around it JUMP (A), DASH (B), GRAB (Y) and POWER (RT), AIM (LT) and RB above,
  LB top left; move with the left half of the screen, look with the right half. What each button presses can be changed (pencil).
  The star still switches to the whole gamepad, and GLASS PAD is still under STYLE.

## v0.1.6

From the 0.1.5 log (Balanced, no frame generation): graphics memory is no longer asked for again and again (2 to 7 times in 30 s,
was 800), but the game closed with a Java error that left no trace, and the prime core went back and forth between two threads.
- A Java crash writes its stack to user/crash-java.txt, and the copied log shows it. An error in the touch buttons is caught and
  written there instead of closing the game.
- The prime core: work is counted in clock cycles, the other thread must do a quarter more 3 times in a row, and it stays put 30 s.
- Balanced draws less: shadows nearer (distance 0.5), small objects without shadows sooner, simpler models sooner, less grass, a
  little shorter view.

## v0.1.5

- New touch buttons, GLASS PAD, the first style: see-through frosted glass with a thin light edge, laid out like a gamepad (LT and LB
  top left, RT and RB top right, View and Menu at the top, left stick with L3 above it, four round arrows, A B X Y with green, red,
  blue and yellow letters, right stick with R3). Places and sizes start fresh once; the other styles are still under STYLE.
- Every fix of GALVAN 0.3.23 (speed, bugs, Mali) is already in: the code was taken from it whole. Only the patches made for GALVAN's
  own program (fixed addresses) and its own features (codes, powers) are off.

## v0.1.4

Smoother pictures without frame generation (from the 0.1.3 log: the render thread is the limit, and graphics memory was given back
and asked for again up to 800 times in 30 s, about 8 ms each, up to 7 s of every 30 s).
- Graphics memory is kept: empty memory blocks up to 128 MB per kind, and big textures' own memory for the next texture of the same
  size (HP_DXVK_SPARE_MB changes the amount; given back when the driver runs out).
- The fastest core goes to the busiest game thread (Unreal's render thread here) instead of always the main thread (W64_PRIME_MAIN=1:
  as before).
- Fewer draws on Low and Balanced: no separate depth pass, nearer view distance, simpler models sooner (Low: characters too).
- Texture streaming: a fixed pool of 800 MB on Low, not cut to the driver's video memory, updated over 10 pictures.
- The GPU timing no longer waits for the chip right after a late second.

## v0.1.3

- 0.1.2's log: the game runs. All 13 parts load, Direct3D 11 works, the UE4 logo film, the menus, the save file, sound and the
  tutorial films. It ran at 35 fps in the menus and 25 to 13 in the game: the game's main thread and its render thread were the
  limit (3500 draws a picture), the graphics chip was only half busy.
- The game's own quality choice (GameUserSettings.ini, Epic by default) now follows the launcher's preset: Low 0, Balanced 1, High 2.
  It covered the effects, post processing, textures, foliage and view distance that Engine.ini did not name.
- Balanced: one shadow cascade instead of two, a little less far detail and grass (fewer draws for the render thread).
- Every APK handed out is now signed with the one permanent key (tools/resign_v2.py), so each new build installs over the last one.
- Test builds on GitHub are locked (encrypted) again, like GALVAN's: only the developer can open them.
- STEADY can go down to an even 30 fps now (it stopped at 40, which this game did not hold, and then ran unevenly at 25).

## v0.1.2

- 0.1.1's log: no function was missing any more, Unreal's memory manager went through, and the game went on until it set up
  physics. There it asked for its PhysX and APEX DLLs, did not get them, and stopped.
- The game's own PhysX and APEX DLLs (Engine/Binaries/ThirdParty/PhysX/Win64/VS2015: PxFoundation, PxPvdSDK, PhysX3Common, PhysX3,
  PhysX3Cooking, NvCloth, ApexFramework, APEX_Legacy, APEX_Clothing) are loaded now, like the exe. Nothing is copied.

## v0.1.1

- Phase 2 starts: the 30 functions the game asked for and the app did not have are there now, all at once: strcpy, strcat, wcslen,
  towlower, atol, _getch, the number _Inf, 7 internet functions (they answer "no internet", so the game goes on offline) and 16
  LDAP functions (unused by the game; they answer "no server").
- tools/missing_imports.py looks them up exactly the way the app does; for this game it now says 0 missing.
- When the game crashes, the log also shows the texts found on its stack, such as an error message the game had just written.
  0.1.0 stopped in Unreal's memory manager before the game could show its own error.

## v0.1.0

- First build of the UNDEFEATED port, from the code of the GALVAN port 0.3.23.
- Its own app: package com.undefeated.volvisionmods, name UNDEFEATED, and a launcher design of its own.
- The launcher finds the game files by itself (the UNDEFEATED and Engine folders, with UNDEFEATED-Win64-Shipping.exe,
  UNDEFEATED-WindowsNoEditor.pak and PhysX3_x64.dll), in Download or anywhere on the phone or SD card.
- Once the files are found, the launcher's background shows pictures from the game's own trailer, read from the player's files.
- Off, because they belong to GALVAN: cheat codes, UNLOCK POWERS, GAME MENU and the translation of the game's own texts.
- The game itself does not run yet: that is the next phase.
