/*
 * modules_lazy.c - Module layout table for the UNDEFEATED (Unreal Engine 4.18, Win64, D3D11) Lazy JIT build.
 * Loads the game's PE modules from the user's own PC copy at runtime. All DLLs link at 0x180000000 and get relocated.
 * Optional DLLs missing from the game folder are skipped; only the executable is required.
 */
#ifdef W64_LAZY_JIT
#include "w64_gen.h"

static const uint32_t k_zero_disp = 0;

const w64_modspec_t w64_modspecs[] = {
    { "UNDEFEATED-Win64-Shipping", "UNDEFEATED/Binaries/Win64/UNDEFEATED-Win64-Shipping.exe", 0x140000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "libogg_64", "Engine/Binaries/ThirdParty/Ogg/Win64/VS2015/libogg_64.dll", 0x18e000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "libvorbis_64", "Engine/Binaries/ThirdParty/Vorbis/Win64/VS2015/libvorbis_64.dll", 0x191000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "libvorbisfile_64", "Engine/Binaries/ThirdParty/Vorbis/Win64/VS2015/libvorbisfile_64.dll", 0x193000000ull, NULL, &k_zero_disp, NULL, 0 },
    /* UE 4.18's PhysX and APEX: the game's own DLLs, loaded like the exe (the game asks for them by full path; the name is enough).
     * Dependencies first. Each has 16 MB of address room (the biggest, APEX_Legacy, is 3.3 MB). */
    { "PxFoundation_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/PxFoundation_x64.dll", 0x1a0000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PxPvdSDK_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/PxPvdSDK_x64.dll", 0x1a1000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PhysX3Common_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/PhysX3Common_x64.dll", 0x1a2000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PhysX3_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/PhysX3_x64.dll", 0x1a3000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "PhysX3Cooking_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/PhysX3Cooking_x64.dll", 0x1a4000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "NvCloth_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/NvCloth_x64.dll", 0x1a5000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "ApexFramework_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/ApexFramework_x64.dll", 0x1a6000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "APEX_Legacy_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/APEX_Legacy_x64.dll", 0x1a7000000ull, NULL, &k_zero_disp, NULL, 0 },
    { "APEX_Clothing_x64", "Engine/Binaries/ThirdParty/PhysX/Win64/VS2015/APEX_Clothing_x64.dll", 0x1a8000000ull, NULL, &k_zero_disp, NULL, 0 },
};

const int w64_nmodspecs = (int)(sizeof(w64_modspecs) / sizeof(w64_modspecs[0]));
#endif /* W64_LAZY_JIT */
