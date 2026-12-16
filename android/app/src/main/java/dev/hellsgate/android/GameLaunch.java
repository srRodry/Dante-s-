package dev.hellsgate.android;

import android.content.Context;
import android.content.Intent;
import java.io.File;

/** Snapshot preferences in the launcher, before crossing the process boundary. */
final class GameLaunch {
    private GameLaunch() {}

    static Intent intent(Context context) {
        PerformanceProfile profile = PerformanceProfile.read(GamePaths.prefs(context));
        return new Intent(context, HellsGateActivity.class)
                .putExtra("arguments", arguments(context))
                .putExtra("profile", profile.title)
                .putExtra("driver", GpuDriver.describe(context))
                .putExtra("profiler", GamePaths.prefs(context).getBoolean("profiler", false))
                .putExtra("prefer60", profile.lock30 && GamePaths.prefs(context).getBoolean("prefer60", true));
    }

    static String mode(Context context, PerformanceProfile profile) {
        if (profile.size.equals("960x540")) return "async";
        String selected = GamePaths.prefs(context).getString("pipeline_" + profile.size, "sync");
        if ("async".equals(selected)) return selected;
        if ("sysmem".equals(selected) && GpuDriver.library(context) != null) return selected;
        return "sync";
    }

    static String[] arguments(Context context) {
        PerformanceProfile profile = PerformanceProfile.read(GamePaths.prefs(context));
        GamePaths.userData(context).mkdirs();
        boolean hd = profile.size.equals("1120x630") || profile.size.equals("1280x720");
        boolean classic = profile.size.equals("1280x720")
                ? !GamePaths.prefs(context).getBoolean("dynamic_720", false)
                : GamePaths.prefs(context).getBoolean("classic_render_passes", false);
        String mode = mode(context, profile);
        boolean async = mode.equals("async");
        File cache = GamePaths.cache(context);
        if (hd || !async) {
            File driver = GpuDriver.library(context);
            String key = driver == null ? "system" : "custom-" + driver.length() + "-" + driver.lastModified();
            cache = new File(cache, (async ? "hd7/" : "pixel9/" + mode + "/") + profile.size + "/" + key + (classic ? "-classic" : "-dynamic"));
        }
        cache.mkdirs();
        // The SDK defaults to <executable folder>/logs, which is the read-only native lib dir.
        File logs = new File(GamePaths.root(context), "logs");
        logs.mkdirs();
        java.util.ArrayList<String> args = new java.util.ArrayList<>(java.util.Arrays.asList(
                "--game_data_root=" + GamePaths.game(context).getAbsolutePath(),
                "--user_data_root=" + GamePaths.userData(context).getAbsolutePath(),
                "--cache_root=" + cache.getAbsolutePath(),
                "--pixel_serial_frames=" + hd,
                "--log_file=" + new File(logs, "dantes_inferno.log").getAbsolutePath(),
                // Empty (the default) disables GPU emulation entirely.
                "--gpu_plugin=xenos",
                // Diagnostic that scans every draw's indices on the CPU and logs hundreds of
                // warnings per second in this game; far too costly on a phone.
                "--vfetch_oob_trace=false",
                // Sparse binding is unreliable on Adreno drivers; allocate the 512 MB guest
                // shared-memory buffer up front instead of binding pages as levels stream in.
                "--vulkan_sparse_shared_memory=false",
                "--protection_shadow=" + GamePaths.prefs(context).getBoolean("protection_shadow", false),
                // Preserve the upstream 32 x 256-sample queue (~171 ms at 48 kHz).
                "--audio_maxqframes=32",
                // The game simulates at the guest video refresh rate: 30 gives a true 30 fps mode.
                "--video_mode_refresh_rate=" + profile.fps(),
                "--target_fps=" + (profile.lock30 && GamePaths.prefs(context).getBoolean("vblank60", false) ? "60" : "0"),
                "--pixel_stereo=" + GamePaths.prefs(context).getBoolean("stereo", false),
                "--vulkan_submit_on_primary_buffer_end=" + !GamePaths.prefs(context).getBoolean("batch", false),
                "--render_resolution=" + profile.size,
                "--async_shader_compilation=" + async,
                "--vulkan_pipeline_creation_threads=" + (async ? profile.workers : "0"),
                // Classic render passes avoid a large per-vkCmdBeginRendering driver allocation
                // on Adreno (faster), but are experimental here: optional, off by default.
                "--vulkan_dynamic_rendering="
                        + !classic,
                "--show_fps_overlay=" + GamePaths.prefs(context).getBoolean("show_fps", false),
                // Launcher diagnostics option: GPU timestamps around every render pass.
                "--gpu_timing=" + GamePaths.prefs(context).getBoolean("gpu_timing", false),
                // Wider than 16:9 widens the game's view and fills the screen to that shape.
                "--ultrawide_target_aspect="
                        + String.format(java.util.Locale.ROOT, "%.4f", GamePaths.targetAspect(context)),
                // Upscaling from the game's 720p frame to the screen: bilinear, or Snapdragon
                // Game Super Resolution 1 (spatial) or 2 (temporal).
                "--present_effect=" + GamePaths.presentEffect(context),
                "--present_sgsr_edge_sharpness=" + GamePaths.sgsrSharpness(context)));
        // Custom Vulkan driver (Turnip) loaded with libadrenotools. Only passed when one is
        // imported: an empty value would swallow the next argument.
        File driver = GpuDriver.library(context);
        if (driver != null) {
            args.add("--vulkan_custom_driver=" + driver.getAbsolutePath());
            String tuDebug = mode.equals("sysmem") ? "sysmem" : GamePaths.prefs(context).getString("tu_debug", "");
            if (!tuDebug.isEmpty()) args.add("--vulkan_custom_driver_tu_debug=" + tuDebug);
        }
        return args.toArray(new String[0]);
    }
}
