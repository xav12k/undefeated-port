# Changelog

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
