package com.undefeated.volvisionmods;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Runs Watch_Dogs (Disrupt Engine, Win64, DX11) via Clean-Room Cranelift Lazy JIT:
 * SDL3 hosts the Vulkan surface, input and audio; libmain.so hosts the Win64 runtime,
 * Cranelift ARM64 JIT, XAudio2/WASAPI audio sink, libadrenotools Vulkan loader, and Direct3D 11 via DXVK Native.
 */
public class WdActivity extends SDLActivity {
    private PadView padView;
    private String touchMode = "auto";
    private TextView fpsView;
    private long fpsLastPresents, fpsLastT, fpsLastMade;
    private final Runnable fpsPoll = new Runnable() {
        @Override public void run() {
            if (fpsView == null) return;
            try {
                long[] st = nativeBootStats();
                long now = android.os.SystemClock.elapsedRealtime();
                if (st != null && st.length >= 3 && st[2] > 0 && fpsLastT > 0 && now > fpsLastT) {
                    long fps = Math.round((st[2] - fpsLastPresents) * 1000.0 / (now - fpsLastT));
                    long made = st.length >= 5 ? Math.round((st[4] - fpsLastMade) * 1000.0 / (now - fpsLastT)) : 0;
                    fpsView.setText(made > 0 ? (fps + made) + " (" + fps + "+" + made + ")" : fps + " FPS");
                }
                if (st != null && st.length >= 5) fpsLastMade = st[4];
                if (st != null && st.length >= 3) fpsLastPresents = st[2];
                fpsLastT = now;
            } catch (Throwable ignored) { }
            bootHandler.postDelayed(this, 500);
        }
    };
    private LinearLayout bootOverlay;
    private TextView bootTitleView, bootSubView;
    private final Handler bootHandler = new Handler(Looper.getMainLooper());
    private final Runnable bootPoll = new Runnable() {
        @Override public void run() {
            if (bootOverlay == null) return;
            long[] st = null;
            try { st = nativeBootStats(); } catch (Throwable ignored) { }
            if (st != null && st.length >= 3) {
                if (st[2] > 0) {
                    bootOverlay.setVisibility(View.GONE);
                    return;
                }
                long comp = st[0], cached = st[1];
                long total = st.length >= 4 ? st[3] : 0;
                long all = st.length >= 7 ? st[5] : 0, ready = st.length >= 7 ? st[6] : 0;
                if (all > 1000 && ready < all) {
                    bootSubView.setText(getString(R.string.boot_ahead, (int) (ready * 100 / all)));
                } else if (total > 0 && comp < total * 98 / 100) {
                    bootSubView.setText(getString(R.string.boot_jit_again, (int) (comp * 100 / total)));
                } else if (comp > 0) {
                    bootSubView.setText(getString(R.string.boot_jit_compiling, comp, cached));
                } else if (cached > 0) {
                    bootSubView.setText(getString(R.string.boot_jit_cached, cached));
                }
            }
            bootHandler.postDelayed(this, 400);
        }
    };

    @Override protected String[] getLibraries() {
        return new String[] { "SDL3", "main" };
    }

    static boolean hasBundledAot(android.content.Context ctx) {
        try {
            String[] list = ctx.getAssets().list("aot");
            if (list != null) {
                for (String f : list) {
                    if (f != null && f.endsWith(".bin")) return true;
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    static void seedBundledAotCache(android.content.Context ctx, File cacheDir) {
        if (ctx == null || cacheDir == null) return;
        try {
            String[] list = ctx.getAssets().list("aot");
            if (list == null || list.length == 0) return;
            if (!cacheDir.exists()) cacheDir.mkdirs();
            byte[] buf = new byte[262144];
            for (String name : list) {
                if (name == null || !name.endsWith(".bin")) continue;
                File out = new File(cacheDir, name);
                long assetLen = -1;
                try (android.content.res.AssetFileDescriptor afd = ctx.getAssets().openFd("aot/" + name)) {
                    assetLen = afd.getLength();
                } catch (Throwable ignored) { }
                if (out.exists() && assetLen > 0 && out.length() >= assetLen) continue;
                File tmp = new File(cacheDir, name + ".tmp");
                try (InputStream is = ctx.getAssets().open("aot/" + name);
                     FileOutputStream fos = new FileOutputStream(tmp)) {
                    int n;
                    while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
                }
                if (out.exists()) out.delete();
                if (tmp.renameTo(out)) {
                    Log.i("WDRecomp", "Seeded bundled ARM64 AOT bundle: " + out.getName() + " (" + (out.length() >> 20) + " MiB)");
                }
            }
        } catch (Throwable t) {
            Log.w("WDRecomp", "seedBundledAotCache failed: " + t);
        }
    }

    @Override protected String[] getArguments() {
        String g = getIntent() != null ? getIntent().getStringExtra("game_dir") : null;
        String u = getIntent() != null ? getIntent().getStringExtra("user_dir") : null;
        String userPath = u != null ? u : Launcher.userDir(this).getAbsolutePath();
        seedBundledAotCache(this, new File(userPath, "jit_cache"));
        return new String[] {
            g != null ? g : Launcher.gameDir(this).getAbsolutePath(),
            userPath
        };
    }

    /**
     * The picture settings, as the Engine.ini that Unreal reads from the player's profile (a shipping game takes no
     * settings from its command line). The heavy Unreal 5 parts are off in every preset: Lumen, virtual shadow maps,
     * Nanite and temporal super resolution cost more than a phone's GPU has.
     */
    static boolean modded, decalsOff;
    static int lastScale;
    static int resWidth;                                  /* the width the game draws at (0: the screen's, with the preset's scale) */
    static void writeEngineIni(File user, String preset, boolean small, int fps, int mali, boolean made, boolean weakest) {
        boolean low = "low".equals(preset), high = "high".equals(preset);
        int scale = low ? 70 : high ? 100 : 80;
        if (mali == Gpu.WEAK) scale = low ? 50 : high ? 80 : 65;
        /* Frame generation needs time on the graphics chip as well (0.2.2's log: Balanced with it 96 % busy, every third
         * made picture too late) */
        if (made && !low) scale = scale * 5 / 6;
        if (small) scale = scale * 3 / 4;
        if (resWidth > 0) scale = 100;                       /* (the size picked is the size drawn: the phone scales it up) */
        String[] all = {
            "r.DynamicGlobalIlluminationMethod=0", "r.ReflectionMethod=0", "r.Lumen.DiffuseIndirect.Allow=0", "r.Lumen.Reflections.Allow=0",
            "r.Shadow.Virtual.Enable=0", "r.Nanite=0", "r.MegaLights.Allow=0", "r.HairStrands.Enable=0", "r.RayTracing=0",
            /* NVIDIA's sharpening upscaler, a plugin that the game turns on: 2 to 4 ms of every picture, a fifth of all the graphics
             * work (0.2.0's log: the compute work that reads two 2x64 tables). The engine's own way costs a tenth of it. */
            /* "Is it hidden?" is asked for each object and by default the render thread waits for the answers from the picture just
             * before: a chain through every thread and the chip, in which nothing is busy and 30 a second are not reached. With 2 it
             * takes the answers from one picture earlier, as Unreal does on phones. */
            /* (3 from 60 to 120: there the made pictures sit between the game's on the chip, the answers come later, and 0.3.4 waited
             * up to a quarter of the time for them.) */
            "r.NumBufferedOcclusionQueries=" + (made && fps == 60 ? 3 : 2),
            "r.NIS.Enable=" + (high ? 1 : 0), "r.NIS.Upscaling=" + (high ? 1 : 0), "r.Upscale.Quality=3",
            /* The glow around lights is a Fourier transform here, 2 to 3 ms of every picture: at half the size nobody sees it. */
            "r.Bloom.ScreenPercentage=" + (high ? 50 : 25), "r.TranslucencyLightingVolumeDim=" + (high ? 64 : 32),
            "r.VSync=0", "r.FinishCurrentFrame=0", "r.MotionBlurQuality=0", "r.DepthOfFieldQuality=0", "r.LightShaftQuality=0",
            "r.AntiAliasingMethod=" + (low ? 1 : 2), "r.ScreenPercentage=" + scale,
            /* UNDEFEATED 0.2.0: the frame rate is held at Present (STEADY, the frame pacer). Unreal's own limit on top of it slept the main
             * thread to its own clock as well, and the two together made uneven pictures (0.1.9's log: the main thread asleep 7 to 15 % of
             * the time while pictures came late). No hardware queries for each hidden-or-not test on Low and Balanced: the depth picture
             * answers them, and each query was a draw of its own on the render thread. */
            "t.MaxFPS=0", "r.HZBOcclusion=" + (high ? 0 : 1),
            "r.VolumetricFog=" + (high ? 1 : 0), "r.VolumetricCloud=" + (low ? 0 : 1),
            "r.DistanceFieldAO=0", "r.DistanceFieldShadowing=0", "r.SSR.Quality=" + (high ? 1 : 0),
            "r.AmbientOcclusionLevels=" + (low ? 0 : 1), "r.BloomQuality=" + (low ? 1 : 3),
            "r.ShadowQuality=" + (low ? 0 : high ? 3 : 2), "r.Shadow.MaxResolution=" + (high ? 2048 : 1024),
            "r.Shadow.MaxCSMResolution=" + (high ? 2048 : 1024), "r.Shadow.CSM.MaxCascades=" + (low ? 1 : high ? 2 : 1),
            "r.ViewDistanceScale=" + (low ? "0.3" : high ? "0.9" : "0.4"), "foliage.DensityScale=" + (low ? "0.2" : high ? "0.7" : "0.3"),
            "r.SkeletalMeshLODBias=" + (low ? 2 : high ? 0 : 1), "r.MaxAnisotropy=" + (low ? 1 : high ? 4 : 2),
            "r.ContactShadows=0", "r.CapsuleShadows=0", "r.SceneColorFringeQuality=0", "r.LocalExposure=0", "r.EyeAdaptation.MethodOverride=2",
            "a.URO.Enable=1", "tick.AllowBatchedTicks=1", "r.Shadow.RadiusThreshold=" + (high ? "0.02" : low ? "0.05" : "0.1"),
            /* shadows took 7 to 9 ms in a crowded street on Balanced (0.2.5's log: 960 objects, 2 million corners) */
            "r.Shadow.DistanceScale=" + (high ? "1.0" : "0.5"),
            "r.StaticMeshLODDistanceScale=" + (low ? "4.0" : high ? "1.0" : "2.5"), "r.DetailMode=" + (low ? 0 : high ? 2 : 1),
            "fx.Niagara.QualityLevel=" + (low ? 0 : high ? 2 : 1), "r.ParticleLODBias=" + (low ? 2 : high ? 0 : 1),
            "r.Streaming.PoolSize=" + (low ? 300 : high ? 500 : 400),
            /* UNDEFEATED 0.1.4: the render thread is what the pictures wait for (0.1.3's log, 1300 to 3200 draws on Low). No depth pass of
             * its own on Low and Balanced: every object is handed over once instead of twice. The texture pool is not cut to what the driver calls
             * video memory (0.1.9: smaller again, 500 MB on Low, and free to shrink, for a screen recorder beside the game), and textures are looked at over 10 pictures instead of 5: fewer textures made again. */
            "r.EarlyZPass=" + (high ? 3 : 0), "r.Streaming.LimitPoolSizeToVRAM=0", "r.Streaming.FramesForFullUpdate=10",
            /* UNDEFEATED 0.2.3 (0.2.0's log, the city: 2000 to 3100 draws, the main thread 40 to 50 ms and the render thread 30 ms of each
             * picture). The game's decals still ask for a depth pass of every object (865 objects drawn twice): small ones are left out of
             * it, they are drawn once all the same. Fewer sparks and smoke on Low. */
            "r.MinScreenRadiusForDepthPrepass=" + (high ? "0.03" : low ? "0.3" : "0.15"), "r.EmitterSpawnRateScale=" + (low ? "0.5" : high ? "1.0" : "0.75"),
        };
        /* Low: what the graphics chip does without being missed at this resolution (all of them exist in this game's engine) */
        String[] lighter = {
            "r.SkyAtmosphere.SampleCountMax=16", "r.SkyAtmosphere.FastSkyLUT.SampleCountMax=16", "r.SkyAtmosphere.AerialPerspectiveLUT.SampleCountMaxPerSlice=1",
            "r.Tonemapper.Quality=1", "r.LensFlareQuality=0", "r.RefractionQuality=0", "r.FastBlurThreshold=0", "r.Filter.SizeScale=0.7",
            "r.SSS.Quality=0", "r.SSS.Scale=0", "r.SubsurfaceScattering=0", "r.TranslucencyLightingVolumeDim=24", "r.TranslucencyVolumeBlur=0",
            "r.Forward.LightGridSizeZ=16", "r.HeterogeneousVolumes=0", "r.Water.SingleLayer.Reflection=0", "r.ParticleLightQuality=0",
            "r.MinScreenRadiusForLights=0.06", "r.LightMaxDrawDistanceScale=0.5", "r.Tonemapper.Sharpen=0.7",
            /* Trees and leaves were three quarters of the picture's time in the park (0.1.0's log): simpler shapes sooner, small ones
             * left out earlier, no second pass for how their leaves move (only TAA needs it, Low uses FXAA) */
            "foliage.LODDistanceScale=0.35", "foliage.MinimumScreenSize=0.03", "foliage.CullDistanceScale=0.6", "foliage.DitheredLOD=0", "grass.Enable=0",
            "r.Velocity.EnableVertexDeformation=0", "r.Velocity.EnableLandscapeGrass=0", "r.FXAA.Quality=1", "r.SeparateTranslucencyScreenPercentage=50",
            /* (Hidden-or-not boxes 16 to a draw: w64_jit.c, boxes_in_groups. r.HZBOcclusion=2, one test for everything, in 0.1.3: no
             * faster, and the graphics driver stopped after 3 minutes.) No echo of the sound: a filter that always runs. */
            "au.DisableReverbSubmix=1", "au.DisableEnvelopeFollowing=1", "au.DisableBinauralSpatialization=1", "au.DisableStereoSpread=1",
            /* Small physics on bodies (cloth, dangling parts): work on every core for something this resolution hardly shows. */
            "p.RigidBodyNode=0", "p.AnimDynamics=0", "p.ClothPhysics=0",
            "r.SceneColorFormat=3",                       /* 32 instead of 64 bits a pixel, what Unreal's own low setting has */
        };
        /* Mali: every pixel of a step goes out to the phone's memory and back, and the geometry stage (light volumes) is slow. */
        String[] onMali = {
            /* (64 bits a pixel, also on Low: every GPU must be able to blend and write into that format, not into the 32-bit one) */
            "r.SceneColorFormat=4", "r.TranslucencyLightingVolumeDim=24", "r.TranslucencyVolumeBlur=0", "r.VolumetricFog=0", "r.SSR.Quality=0",
            "r.HeterogeneousVolumes=0", "r.RefractionQuality=0", "r.SubsurfaceScattering=0", "r.SSS.Quality=0", "r.SSS.Scale=0",
        };
        /* a small one: fewer, smaller textures as well (each is converted for it when it is loaded), nearly no far detail */
        String[] onSmall = {
            "r.Streaming.PoolSize=350", "r.Streaming.MipBias=1", "r.MaxAnisotropy=1", "r.VolumetricCloud=0", "r.AmbientOcclusionLevels=0",
            "r.Shadow.MaxResolution=512", "r.Shadow.MaxCSMResolution=512", "r.Shadow.CSM.MaxCascades=1", "r.ViewDistanceScale=0.4",
            "foliage.DensityScale=0.2", "r.BloomQuality=1", "r.Tonemapper.Quality=0", "fx.Niagara.QualityLevel=0", "r.DetailMode=0",
        };
        /* "Low-end phone": less for the processor as well, which has to prepare each object, before the graphics chip draws it */
        String[] least = {
            "r.SkeletalMeshLODBias=2", "r.StaticMeshLODDistanceScale=3.0", "r.ViewDistanceScale=0.3", "foliage.DensityScale=0.1",
            "r.MinScreenRadiusForLights=0.1", "r.LightMaxDrawDistanceScale=0.3", "r.LocalFogVolume=0", "r.VolumetricFog=0",
            "r.BloomQuality=0", "r.Tonemapper.Quality=0", "r.SkyLightingQuality=0", "r.ParticleLODBias=3", "fx.Niagara.QualityLevel=0",
            "r.Streaming.PoolSize=350", "r.Streaming.MipBias=1",
        };
        File dir = new File(user, "C/Users/Player/AppData/Local/UNDEFEATED/Saved/Config/WindowsNoEditor");
        dir.mkdirs();
        StringBuilder b = new StringBuilder("[SystemSettings]\r\n");
        /* one line for each setting: a later list wins */
        java.util.LinkedHashMap<String, String> set = new java.util.LinkedHashMap<>();
        /* a mod pak (a new hero model and its textures) comes on top of the game's memory, which is near Android's limit on a phone
         * already: Android closed the game with Superman at 3 GB. Smaller textures make room for it. */
        /* UNDEFEATED 0.2.7, a test the player turns on (GRAPHICS > Decals: Off): the game's decals ask for a depth pass of every object
         * (r.DBuffer, which makes the early depth pass "all objects" whatever r.EarlyZPass says): in 0.2.0's log about half of the
         * 2000-3000 draws of a picture were depth only. Without decals each object is handed over once. If the world looks wrong or
         * the game does not start, it goes back on. */
        String[] noDecals = { "r.DBuffer=0", "r.EarlyZPass=0", "r.EarlyZPassMovable=0" };
        lastScale = scale;
        String[] withMods = { "r.Streaming.PoolSize=" + (low ? 200 : 300), "r.Streaming.MipBias=1", "r.Streaming.LimitPoolSizeToVRAM=1" };
        for (String[] list : new String[][] { all, low ? lighter : null, mali != Gpu.NOT_MALI ? onMali : null, mali == Gpu.WEAK ? onSmall : null, weakest ? least : null, modded ? withMods : null, decalsOff ? noDecals : null }) {
            if (list != null) for (String v : list) if (!ue5Only(v)) set.put(v.substring(0, v.indexOf('=')), v);
        }
        for (String v : set.values()) b.append(v).append("\r\n");
        /* The main thread read 995 files in 30 s itself (689 ms of the main thread, 0.2.0's log, the city): Unreal's own loading thread
         * takes them, as on consoles. */
        /* (0.2.3 turned Unreal's loading thread on; 0.2.3 crashed after some minutes, so it is off again until a log shows it is safe) */
        if (decalsOff) b.append("\r\n[/Script/Engine.RendererSettings]\r\nr.DBuffer=False\r\nr.EarlyZPass=0\r\n");
        b.append("\r\n[/Script/WindowsTargetPlatform.WindowsTargetSettings]\r\nDefaultGraphicsRHI=DefaultGraphicsRHI_DX11\r\n" + (low ? "AudioMaxChannels=" + (weakest ? 12 : 20) + "\r\n" : ""));
        try (FileOutputStream o = new FileOutputStream(new File(dir, "Engine.ini"))) {
            o.write(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException e) { Log.w("WDRecomp", "Engine.ini: " + e); }
        /* UNDEFEATED (UE 4.18) keeps its own quality choice in GameUserSettings.ini, Epic (3) by default: the scalability groups that
         * Engine.ini does not name (post processing, effects, textures, foliage, view distance) followed it. Each start gets the
         * launcher's preset instead (Low 0, Balanced 1, High 2); resolution stays with r.ScreenPercentage above. */
        int sg = low || weakest ? 0 : high ? 2 : 1;
        StringBuilder g = new StringBuilder("[ScalabilityGroups]\r\nsg.ResolutionQuality=100\r\n");
        for (String k : new String[] { "ViewDistance", "AntiAliasing", "Shadow", "PostProcess", "Texture", "Effects", "Foliage" })
            g.append("sg.").append(k).append("Quality=").append(k.equals("Texture") && mali != Gpu.WEAK && !weakest ? Math.max(sg, 1) : sg).append("\r\n");
        g.append("\r\n[/Script/Engine.GameUserSettings]\r\nbUseVSync=False\r\nFrameRateLimit=0.000000\r\n");
        try (FileOutputStream o = new FileOutputStream(new File(dir, "GameUserSettings.ini"))) {
            o.write(g.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException e) { Log.w("WDRecomp", "GameUserSettings.ini: " + e); }
    }

    /** UNDEFEATED is Unreal Engine 4.18: settings that only Unreal Engine 5 (GALVAN) knows are left out of Engine.ini. */
    private static final String[] UE5_ONLY = { "r.Lumen", "r.Nanite", "r.Shadow.Virtual", "r.DynamicGlobalIlluminationMethod", "r.ReflectionMethod",
        "r.VolumetricCloud", "r.LocalFogVolume", "r.SkyAtmosphere", "r.HeterogeneousVolumes", "r.Water.", "r.Velocity.Enable", "fx.Niagara" };
    private static boolean ue5Only(String v) { for (String k : UE5_ONLY) if (v.startsWith(k)) return true; return false; }

    static native void nativeSetPad(int buttons, int lt, int rt, int lx, int ly, int rx, int ry);
    static native void nativeTap(float x, float y);
    static native void nativeMouse(int what, float x, float y);    // 0 goes there, 1 goes there and presses, 2 goes there and lets go, 3 lets go where it is
    static native void nativeBattery(int tenths);                  // its temperature, tenths of a degree
    private final android.content.BroadcastReceiver battery = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, android.content.Intent i) {
            int t = i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0);
            if (t > 0) try { nativeBattery(t); } catch (UnsatisfiedLinkError e) { Log.w("WDRecomp", "battery: " + e); }
        }
    };
    static native boolean nativePointer();                         // the game shows its mouse pointer: a menu
    static native void nativeLook(float dx, float dy);
    static native void nativeKey(int vk, boolean down);
    static native void nativeType(String text);
    static native int[] nativeUnlock(int what);             // what: 0 only tell, 1 unlock, 2 the others too. game_unlock.c: { 0 nothing 1 at work 2 done 3 not in the game yet 4 did not work, unlocked, all }

    /* ---- typing: a bar at the top for the game's own text boxes (its console opens with Z) ---- */
    private LinearLayout typeBar;
    private android.widget.EditText typeText;
    private void press(int vk) {
        nativeKey(vk, true);
        bootHandler.postDelayed(() -> nativeKey(vk, false), 90);
    }
    private TextView typeButton(String label, Runnable does) {
        float d = getResources().getDisplayMetrics().density;
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(13f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Math.round(13 * d), 0, Math.round(13 * d), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF1E3A16); g.setCornerRadius(9 * d); g.setStroke(Math.max(1, Math.round(1.4f * d)), 0xFF41C41F);
        t.setBackground(g);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(40 * d));
        p.leftMargin = Math.round(6 * d);
        t.setLayoutParams(p);
        t.setOnClickListener(v -> does.run());
        return t;
    }
    private void say(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show(); }
    /** the keyboard button: opens the bar, or closes it */
    void typing() {
        if (mLayout == null) return;
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        SharedPreferences prefs = getSharedPreferences(Launcher.PREFS, MODE_PRIVATE);
        if (typeBar != null) {
            prefs.edit().putString("typed", typeText.getText().toString()).apply();
            im.hideSoftInputFromWindow(typeText.getWindowToken(), 0);
            mLayout.removeView(typeBar);
            typeBar = null; typeText = null;
            if (mSurface != null) mSurface.requestFocus();
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            return;
        }
        float d = getResources().getDisplayMetrics().density;
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);     // the picture keeps its size
        typeBar = new LinearLayout(this);
        typeBar.setGravity(Gravity.CENTER_VERTICAL);
        typeBar.setPadding(Math.round(8 * d), Math.round(6 * d), Math.round(8 * d), Math.round(6 * d));
        typeBar.setBackgroundColor(0xF0101410);
        typeBar.setClickable(true);
        typeText = new android.widget.EditText(this);
        typeText.setSingleLine(true);
        /* no corrections, no capital at the start: a code goes in as it is */
        typeText.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        typeText.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN | android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        typeText.setTextColor(Color.WHITE);
        typeText.setHintTextColor(0xFF9AA59A);
        typeText.setTextSize(15f);
        typeText.setHint(R.string.type_hint);
        typeText.setText(prefs.getString("typed", ""));
        typeText.setSelection(typeText.getText().length());
        typeBar.addView(typeButton("Z", () -> press('Z')));
        typeBar.addView(typeText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        typeBar.addView(typeButton(Words.t("TYPE IT"), () -> nativeType(typeText.getText().toString())));
        typeBar.addView(typeButton(Words.t("ENTER"), () -> press(0x0D)));
        typeBar.addView(typeButton(Words.t("DEL"), () -> press(0x08)));
        typeBar.addView(typeButton("\u2715", this::typing));
        RelativeLayout.LayoutParams p = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        mLayout.addView(typeBar, p);
    }
    static native long[] nativeBootStats();

    @Override protected void attachBaseContext(android.content.Context c) { super.attachBaseContext(Words.wrap(c)); Words.load(c); }

    @Override protected void onCreate(Bundle b) {
        JavaCrash.install(this);
        JavaCrash.survive();
        super.onCreate(b);
        registerReceiver(battery, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
        if (mSurface == null) return;
        android.content.Intent in = getIntent();
        SharedPreferences prefs = getSharedPreferences(Launcher.PREFS, MODE_PRIVATE);
        touchMode = (in != null && in.hasExtra("touch_mode")) ? in.getStringExtra("touch_mode") : prefs.getString(Launcher.PREF_TOUCH, "auto");
        if (mLayout != null) {
            padView = new PadView(this, touchMode);
            mLayout.addView(padView,
                    new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            boolean meter = (in != null && in.hasExtra("fps_meter")) ? in.getBooleanExtra("fps_meter", false) : prefs.getBoolean(Launcher.PREF_FPSMETER, false);
            if (meter) {
                fpsView = new TextView(this);
                fpsView.setTextColor(0xFF7DFF3A);
                fpsView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                fpsView.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
                fpsView.setBackgroundColor(0x99000000);
                fpsView.setPadding(18, 6, 18, 6);
                fpsView.setText("-- FPS");
                fpsView.setClickable(false);
                RelativeLayout.LayoutParams flp = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                flp.leftMargin = Math.round(Math.max(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * 0.27f); flp.topMargin = 16;   /* right of the game's mission list */
                mLayout.addView(fpsView, flp);
                bootHandler.postDelayed(fpsPoll, 1000);
            }

            /* Non-blocking first-boot JIT compilation indicator; hides automatically on first Vulkan Present */
            bootOverlay = new LinearLayout(this);
            bootOverlay.setOrientation(LinearLayout.HORIZONTAL);
            bootOverlay.setGravity(Gravity.CENTER_VERTICAL);
            bootOverlay.setClickable(false);
            bootOverlay.setFocusable(false);
            int padH = Math.round(18 * getResources().getDisplayMetrics().density);
            int padV = Math.round(12 * getResources().getDisplayMetrics().density);
            bootOverlay.setPadding(padH, padV, padH, padV);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.argb(205, 12, 16, 22));
            bg.setCornerRadius(14 * getResources().getDisplayMetrics().density);
            bg.setStroke(2, Color.argb(140, 0, 200, 232));
            bootOverlay.setBackground(bg);

            ProgressBar spinner = new ProgressBar(this);
            int spSize = Math.round(28 * getResources().getDisplayMetrics().density);
            LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(spSize, spSize);
            spLp.rightMargin = Math.round(14 * getResources().getDisplayMetrics().density);
            bootOverlay.addView(spinner, spLp);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            bootTitleView = new TextView(this);
            bootTitleView.setText(R.string.boot_jit_title);
            bootTitleView.setTextColor(Color.WHITE);
            bootTitleView.setTextSize(14f);
            bootSubView = new TextView(this);
            bootSubView.setText(R.string.boot_jit_init);
            bootSubView.setTextColor(Color.argb(210, 200, 205, 215));
            bootSubView.setTextSize(12f);
            col.addView(bootTitleView);
            col.addView(bootSubView);
            bootOverlay.addView(col);

            RelativeLayout.LayoutParams olp = new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            olp.addRule(RelativeLayout.CENTER_IN_PARENT);
            mLayout.addView(bootOverlay, olp);
            bootHandler.postDelayed(bootPoll, 500);
        }

        /* Accessible saves in Android/media/<pkg>/saves */
        String saveDir = (in != null && in.hasExtra("save_dir")) ? in.getStringExtra("save_dir") : Launcher.saveDir(this).getAbsolutePath();
        nativeSetenv("W64_SAVEDIR", saveDir);

        final boolean weak = in != null && in.getBooleanExtra("weak", false);
        /* Graphics preset & FPS cap */
        String preset = (in != null && in.hasExtra("gfx_preset")) ? in.getStringExtra("gfx_preset") : prefs.getString(Launcher.PREF_PRESET, "balanced");
        int fpsCap = (in != null && in.hasExtra("fps_cap")) ? in.getIntExtra("fps_cap", Launcher.FPS_STEADY) : prefs.getInt(Launcher.PREF_FPS, Launcher.FPS_STEADY);
        boolean steady = fpsCap == Launcher.FPS_STEADY;   /* 60, 48, 40 or 30, as the phone can keep it up (steady.c) */
        if (steady) fpsCap = 60;
        /* Frame generation: an even 30 from the game, one made picture between each two */
        String fg = in != null ? in.getStringExtra("fg_model") : null;
        if (fg != null) {
            boolean twice = in.getBooleanExtra("fg_twice", false);   /* or an even 60, shown at 120; 30 shown at 60 while the phone cannot hold it */
            steady = twice;
            fpsCap = twice ? 60 : 30;
            nativeSetenv("W64_FG_TWICE", twice ? "1" : "0");
            android.graphics.Point px = new android.graphics.Point();
            getWindowManager().getDefaultDisplay().getRealSize(px);
            nativeSetenv("W64_VIEW", Math.max(px.x, px.y) + "x" + Math.min(px.x, px.y));
            nativeSetenv("W64_FG_MODEL", fg);
            if (in.getStringExtra("fg_dll") != null) nativeSetenv("W64_FG_DLL", in.getStringExtra("fg_dll"));
        }
        nativeSetenv("W64_FG", fg != null ? "1" : "0");
        nativeSetenv("W64_FPS_STEADY", steady ? "1" : "0");
        nativeSetenv("W64_GFX_PRESET", preset);
        String resMode = (in != null && in.hasExtra("res_mode")) ? in.getStringExtra("res_mode") : prefs.getString(Launcher.PREF_RES, "720");
        resMode = Launcher.normRes(resMode);
        resWidth = resMode.startsWith("w") ? Integer.parseInt(resMode.substring(1)) : 0;
        String gpu = Gpu.name(this);
        int mali = Gpu.mali(gpu);
        nativeSetenv("W64_GPU_KIND", (mali == Gpu.NOT_MALI ? "not a Mali" : mali == Gpu.WEAK ? "small Mali" : mali == Gpu.MID ? "middle Mali" : "large Mali") + " (" + gpu + ")");
        if (mali != Gpu.NOT_MALI) {
            nativeSetenv("W64_LOOK_STEPS", "1");              /* a black picture: the log tells which step turned black (hp_look.cpp) */
            nativeSetenv("DXVK_ASYNC", "0");                  /* no step is left out while its program is still being made */
        }
        File[] paks = new File(getArguments()[0], "UNDEFEATED/Content/Paks").listFiles();
        modded = false;
        if (paks != null) for (File x : paks) if (Launcher.isMod(x)) { modded = true; android.util.Log.i("WDRecomp", "mod pak: " + x.getName() + " " + (x.length() >> 20) + " MB"); }
nativeSetenv("W64_MEMLITE", modded ? "10" : "30");
        if (modded) nativeSetenv("W64_MOD_GUARD_MB", "2500");                     /* (memory every 30 s in the log: what fills it before Android closes the game) */
        decalsOff = in != null && in.getBooleanExtra("decals_off", false);
        writeEngineIni(new File(getArguments()[1]), preset, "540".equals(resMode), fpsCap, mali, fg != null, weak);
        nativeSetenv("W64_SCALE", String.valueOf(lastScale));
        nativeSetenv("W64_WEAK", weak ? "1" : "0");
        nativeSetenv("SE64_JIT_TSO", String.valueOf(in != null ? in.getIntExtra("memory", 3) : 3));
        String args = "-dx11 -nosplash -nomoviestartup";
        nativeSetenv("W64_ARGS", args);
        nativeSetenv("W64_FPS_CAP", String.valueOf(fpsCap));
        android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
        /* Most 120 Hz OLED panels reject 30 Hz and fall back to 120 Hz; request 60 Hz (exact 2x divider) for 30 FPS. */
        float hz = 60f;
        for (android.view.Display.Mode m : getWindowManager().getDefaultDisplay().getSupportedModes()) hz = Math.max(hz, m.getRefreshRate());
        nativeSetenv("W64_DISPLAY_HZ", String.valueOf(Math.round(hz)));
        lp.preferredRefreshRate = steady ? (hz >= 110f ? 120f : 60f) : (fpsCap <= 30) ? 60f : (float) fpsCap;
        getWindow().setAttributes(lp);

        /* Vulkan driver selection (Auto / Bundled Turnip / System / Custom .zip/.so) */
        File vkTmp = new File(getCacheDir(), "adrenotools");
        vkTmp.mkdirs();
        nativeSetenv("WD_VK_TEMP_DIR", vkTmp.getAbsolutePath());
        File mesaCache = new File(getCacheDir(), "mesa_cache");
        mesaCache.mkdirs();
        nativeSetenv("WD_MESA_CACHE_DIR", mesaCache.getAbsolutePath());
        String vkMode = (in != null && in.hasExtra("vk_driver")) ? in.getStringExtra("vk_driver") : null;
        if ("custom".equals(vkMode)) {
            nativeSetenv("WD_VK_DRIVER", "custom");
            nativeSetenv("WD_VK_DRIVER_DIR", in.getStringExtra("vk_dir"));
            nativeSetenv("WD_VK_DRIVER_LIB", in.getStringExtra("vk_lib"));
            nativeSetenv("WD_VK_DRIVER_NAME", in.getStringExtra("vk_name"));
        } else if (vkMode != null) {
            nativeSetenv("WD_VK_DRIVER", vkMode);
        } else {
            VulkanDriverManager.CustomDriver cd = VulkanDriverManager.findSelected(this, prefs);
            if (cd != null) {
                nativeSetenv("WD_VK_DRIVER", "custom");
                nativeSetenv("WD_VK_DRIVER_DIR", cd.dirPath);
                nativeSetenv("WD_VK_DRIVER_LIB", cd.libName);
                nativeSetenv("WD_VK_DRIVER_NAME", cd.name);
            } else {
                nativeSetenv("WD_VK_DRIVER", prefs.getString(VulkanDriverManager.PREF_DRIVER_MODE, "auto"));
            }
        }

        /* Internal render resolution scaling (preserving exact device aspect ratio) */
        if (!"native".equals(resMode)) {
            int maxW = "900".equals(resMode) ? 1600 : "1080".equals(resMode) ? 1920 : 1280;
            DisplayMetrics dm = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            int w = Math.max(dm.widthPixels, dm.heightPixels), h = Math.min(dm.widthPixels, dm.heightPixels);
            if (w > maxW) {
                int sw = maxW, sh = Math.round((float) h * maxW / w / 4f) * 4;
                Log.i("WDRecomp", "render surface " + sw + "x" + sh + " (display " + w + "x" + h + ")");
                mSurface.setLayoutParams(new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                mSurface.getHolder().setFixedSize(sw, sh);
                nativeSetenv("W64_RENDER_SIZE", sw + "x" + sh);
                /* the game keeps the size it had last time in its settings: larger than a smaller surface */
                nativeSetenv("W64_ARGS", args.replace("-dx11", "-dx11 -ResX=" + sw + " -ResY=" + sh));
            }
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int kc = event.getKeyCode();
        if (kc == KeyEvent.KEYCODE_BACK) {
            if (typeBar != null) { if (event.getAction() == KeyEvent.ACTION_UP) typing(); return true; }
            if (event.getAction() == KeyEvent.ACTION_DOWN) nativeKey(0x1B /* VK_ESCAPE */, true);
            else if (event.getAction() == KeyEvent.ACTION_UP) nativeKey(0x1B /* VK_ESCAPE */, false);
            return true;
        }
        if ("auto".equals(touchMode) && padView != null && event.getDeviceId() > 0
                && kc != KeyEvent.KEYCODE_VOLUME_UP && kc != KeyEvent.KEYCODE_VOLUME_DOWN && kc != KeyEvent.KEYCODE_VOLUME_MUTE) {
            InputDevice d = event.getDevice();
            if (d != null && ((d.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    || (d.getSources() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)) {
                padView.hideForGamepad();
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if ("auto".equals(touchMode) && padView != null && event.getDeviceId() > 0
                && (event.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) {
            padView.hideForGamepad();
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override protected void onDestroy() {
        bootHandler.removeCallbacks(bootPoll);
        try { unregisterReceiver(battery); } catch (IllegalArgumentException e) { Log.w("WDRecomp", "battery: " + e); }
        super.onDestroy();
        /* Clean native process teardown so relaunch never hits SDL single-window state */
        Process.killProcess(Process.myPid());
    }
}
