package dev.hellsgate.android;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import org.robolectric.shadows.ShadowActivityManager.ApplicationExitInfoBuilder;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = Application.class, qualifiers = "w900dp-h405dp-land-xhdpi")
public class LauncherTest {
    private Context context;
    private SharedPreferences settings;
    private static final String SAMPLE = "PIXEL guest fps=29.8 frames=149 time_us=5000123 "
            + "p95_ms=35 p99_ms=53 max_ms=80.1 over50=2 front=960x540";

    @Before public void init() {
        context = RuntimeEnvironment.getApplication();
        settings = GamePaths.prefs(context);
        settings.edit().clear().commit();
        GameImporter.deleteRecursively(GamePaths.game(context));
    }

    @Test public void launchesWithConservativeDefaultsAndSnapshotsTheSelection() {
        PerformanceProfile.initialize(settings);
        Intent launch = GameLaunch.intent(context);
        PerformanceProfile.PRESETS[1].apply(settings);
        List<String> args = Arrays.asList(launch.getStringArrayExtra("arguments"));
        assertTrue(args.contains("--render_resolution=960x540"));
        assertTrue(args.contains("--vulkan_pipeline_creation_threads=2"));
        assertTrue(args.contains("--video_mode_refresh_rate=30"));
        assertTrue(args.contains("--vulkan_dynamic_rendering=true"));
        assertTrue(args.contains("--protection_shadow=false"));
        assertTrue(args.contains("--gpu_timing=false"));
        assertTrue(launch.getBooleanExtra("prefer60", false));
        assertFalse(launch.getBooleanExtra("profiler", true));
        assertFalse(GameLaunch.intent(context).getBooleanExtra("prefer60", true));
    }

    private static void assertResolution(List<String> args, String size) {
        long overrides = args.stream().filter(a -> a.startsWith("--render_resolution=")).count();
        if (size.equals("1280x720")) {
            assertEquals(0, overrides);
        } else {
            assertEquals(1, overrides);
            assertTrue(args.contains("--render_resolution=" + size));
        }
        assertTrue(args.stream().anyMatch(a -> a.startsWith("--cache_root=") && a.contains("/upstream-088/" + size + "/")));
    }

    @Test public void presetsAndManualSettingsReachNativeFlags() {
        for (PerformanceProfile p : PerformanceProfile.PRESETS) {
            settings.edit().putBoolean("protection_shadow", true).apply();
            p.apply(settings);
            assertSame(p, PerformanceProfile.read(settings));
            List<String> args = Arrays.asList(GameLaunch.arguments(context));
            assertResolution(args, p.size);
            assertTrue(args.contains("--video_mode_refresh_rate=" + p.fps()));
            if (p.size.equals("960x540")) assertTrue(args.contains("--vulkan_pipeline_creation_threads=2"));
            else assertFalse(args.stream().anyMatch(a -> a.startsWith("--vulkan_pipeline_creation_threads=")));
            HashSet<String> names = new HashSet<>();
            for (String arg : args) assertTrue(names.add(arg.split("=", 2)[0]));
        }
        settings.edit().putString("render_size", "640x360").putString("upscaler", "SGSR 2").apply();
        assertEquals("Personalizado", PerformanceProfile.read(settings).title);
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--present_effect=sgsr2"));
        settings.edit().putString("render_size", "1920x1080").putString("workers_960x540", "32").apply();
        assertEquals("960x540", PerformanceProfile.read(settings).size);
        assertEquals("2", PerformanceProfile.read(settings).workers);
    }

    @Test public void existingSettingsSurviveMigration() {
        settings.edit().putBoolean("lock_30fps", false).putString("upscaler", "SGSR").apply();
        PerformanceProfile.initialize(settings);
        PerformanceProfile p = PerformanceProfile.read(settings);
        assertFalse(p.lock30);
        assertEquals("1280x720", p.size);
        assertEquals("SGSR", p.filter);
        assertEquals("-1", p.workers);
    }

    @Test public void diagnosticsUseTheLatestCompleteSampleAndReportFallback() {
        String summary = SessionReport.parse(SAMPLE.replace("29.8", "10.5") + "\n" + SAMPLE
                + "\nPIXEL guest fps=0\nVulkan driver: failed, using the system driver\nGraphics device lost");
        assertTrue(summary.contains("29.8 FPS"));
        assertTrue(summary.contains("P95 35 ms"));
        assertTrue(summary.contains("P99 53 ms"));
        assertTrue(summary.contains("sistema assumiu"));
        assertTrue(summary.contains("Perda do dispositivo"));
        assertFalse(summary.contains("10.5"));
        assertTrue(SessionReport.parse("Vulkan driver: loaded /data/d.so with libadrenotools")
                .contains("carregada: d.so"));
    }

    @Test public void nextSessionDoesNotInheritOldDriverOrFps() throws Exception {
        File log = SessionReport.file(context);
        log.getParentFile().mkdirs();
        Files.write(log.toPath(), (SAMPLE + "\nGraphics device lost").getBytes(StandardCharsets.UTF_8));
        assertTrue(SessionReport.read(context).contains("29.8 FPS"));
        SessionReport.rotate(context);
        assertFalse(SessionReport.read(context).contains("29.8 FPS"));
        assertTrue(new File(log.getParentFile(), "previous-game.log").isFile());
    }

    @Test public void diagnosticsZipExcludesGameAndSaveData() throws Exception {
        File sdk = SessionReport.file(context);
        sdk.getParentFile().mkdirs();
        Files.write(sdk.toPath(), SAMPLE.getBytes(StandardCharsets.UTF_8));
        File zip = new File(context.getCacheDir(), "report.zip");
        DiagLog.export(context, Uri.fromFile(zip));
        try (ZipFile z = new ZipFile(zip)) {
            assertEquals(2, z.size());
            assertNotNull(z.getEntry("dantes_inferno.log"));
            assertNotNull(z.getEntry("resumo.txt"));
            assertTrue(SessionReport.read(context).contains("29.8 FPS"));
        }
    }

    @Test public void driverSwitchCanBeReversedAndBadImportDoesNotRemoveDriver() throws Exception {
        byte[] header = new byte[64];
        header[0] = 127; header[1] = 'E'; header[2] = 'L'; header[3] = 'F';
        header[4] = 2; header[5] = 1; header[16] = 3; header[18] = (byte) 183;
        File archive = new File(context.getCacheDir(), "driver.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(archive.toPath()))) {
            z.putNextEntry(new ZipEntry("vulkan.so"));
            z.write(header);
            z.closeEntry();
            z.putNextEntry(new ZipEntry("meta.json"));
            z.write("{\"name\":\"Sample\",\"libraryName\":\"vulkan.so\"}".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        GpuDriver.importFrom(context, Uri.fromFile(archive));
        assertEquals("Sample", GpuDriver.describe(context));
        File driver = GpuDriver.library(context);
        GpuDriver.useSystem(context, true);
        assertNull(GpuDriver.library(context));
        assertTrue(driver.exists());
        settings.edit().putString("tu_debug", "example").apply();
        for (String arg : GameLaunch.arguments(context)) assertFalse(arg.contains("vulkan_custom_driver"));
        GpuDriver.useSystem(context, false);
        assertEquals(driver, GpuDriver.library(context));
        PerformanceProfile.COMPARISON[4].apply(settings);
        settings.edit().putString("pipeline_1280x720","sysmem").apply();
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--vulkan_custom_driver_tu_debug=example"));
        PerformanceProfile.PRESETS[3].apply(settings);
        for (String size : PerformanceProfile.SIZES) {
            settings.edit().putString("render_size", size).apply();
            List<String> args = Arrays.asList(GameLaunch.arguments(context));
            assertTrue(args.contains("--vulkan_custom_driver=" + driver.getAbsolutePath()));
            assertFalse(args.stream().anyMatch(a -> a.startsWith("--vulkan_custom_driver_tu_debug")));
            assertResolution(args, size);
        }
        header[18] = 62;
        Files.write(archive.toPath(), header);
        assertThrows(IOException.class, () -> GpuDriver.importFrom(context, Uri.fromFile(archive)));
        assertEquals(driver, GpuDriver.library(context));
        assertEquals((byte) 183, Files.readAllBytes(driver.toPath())[18]);
    }

    @Test public void failedCommitRestoresPreviousDirectory() throws Exception {
        File root = context.getCacheDir();
        File dest = new File(root, "original");
        File previous = new File(root, "previous");
        File stage = new File(root, "stage") {
            @Override public boolean renameTo(File to) { return false; }
        };
        assertTrue(dest.mkdir());
        assertTrue(stage.mkdir());
        File marker = new File(dest, "marker");
        assertTrue(marker.createNewFile());
        assertThrows(IOException.class, () -> DirectorySwap.commit(stage, dest, previous));
        assertTrue(marker.exists());
        assertFalse(previous.exists());
    }

    private static View find(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = find(group.getChildAt(i), text);
                if (child != null) return child;
            }
        }
        return null;
    }

    @Test public void navigationAndDocumentPicker() {
        settings.edit().putBoolean("motion",false).apply();
        LauncherActivity a = Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        ((View)find(root,"Importar jogo").getParent().getParent()).performClick();
        find(root,"Importar pasta").performClick();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, shadowOf(a).getNextStartedActivity().getAction());
        a.onBackPressed();
        ((View)find(root,"Configurações").getParent().getParent()).performClick();
        ((View) find(root, "Qualidade").getParent()).performClick();
        assertSame(PerformanceProfile.PRESETS[2], PerformanceProfile.read(settings));
        a.onBackPressed(); ((View)find(root,"Saves").getParent().getParent()).performClick();
        assertNotNull(find(root, "Exportar saves"));a.onBackPressed();
        find(root, "Diagnóstico").performClick();
        find(root, "Exportar diagnóstico ZIP").performClick();
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, shadowOf(a).getNextStartedActivity().getAction());
        a.onBackPressed();
        assertNotNull(find(root, "Importar jogo"));
    }

    @Test @Config(qualifiers = "w600dp-h320dp-land-xhdpi")
    public void compactNavigationAndGameIntent() throws Exception {
        File game = GamePaths.game(context);
        game.mkdirs();
        Files.write(new File(game, "default.xex").toPath(), new byte[]{1});
        assertFalse(GamePaths.isGameImported(context));
        Files.write(new File(game, "default.xexp").toPath(), new byte[]{2});
        makePair(game);
        settings.edit().putBoolean("motion",false).apply();
        LauncherActivity a = Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        assertNotNull(find(root, "Configurações"));
        find(root, "▶   Jogar").performClick();
        Intent intent = shadowOf(a).getNextStartedActivity();
        assertEquals(HellsGateActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals("Estável", intent.getStringExtra("profile"));
    }

    // Synthetic tree. No game executable or title update is used in these tests.
    public static class Documents extends ContentProvider {
        File root;
        boolean update = true, shortRead;
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri uri) { return null; }
        @Override public Uri insert(Uri uri, ContentValues v) { return null; }
        @Override public int delete(Uri uri, String s, String[] a) { return 0; }
        @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
        @Override public Cursor query(Uri uri, String[] cols, String s, String[] a, String sort) {
            MatrixCursor cursor = new MatrixCursor(cols);
            cursor.addRow(new Object[]{"exe","DEFAULT.XEX","application/octet-stream",shortRead ? 8 : new File(root, "exe").length()});
            if (update) cursor.addRow(new Object[]{"tu","Default.xexp","application/octet-stream",1});
            return cursor;
        }
        @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            return ParcelFileDescriptor.open(new File(root, DocumentsContract.getDocumentId(uri)),
                    ParcelFileDescriptor.MODE_READ_ONLY);
        }
    }

    @Test public void importerKeepsWorkingCopyOnCancellationMissingUpdateAndTruncation() throws Exception {
        Documents provider = Robolectric.setupContentProvider(Documents.class, "pixel.test");
        provider.root = context.getCacheDir();
        for (String id : new String[]{"exe", "tu"})
            Files.write(new File(provider.root, id).toPath(), new byte[]{42});
        Uri tree = DocumentsContract.buildTreeDocumentUri("pixel.test", "game");
        File game = GamePaths.game(context);
        GameImporter.Progress progress = (done, total, name) -> {};
        AtomicBoolean cancel = new AtomicBoolean();
        GameImporter.importTree(context, tree, game, progress, cancel);
        assertTrue(GamePaths.hasBootFiles(game));
        File marker = new File(game, "existing");
        assertTrue(marker.createNewFile());
        cancel.set(true);
        assertThrows(IOException.class, () -> GameImporter.importTree(context, tree, game, progress, cancel));
        cancel.set(false);
        provider.update = false;
        assertThrows(GameImporter.MissingUpdate.class, () -> GameImporter.importTree(context, tree, game, progress, cancel));
        File invalid = new File(provider.root, "bad.xexp");
        Files.write(invalid.toPath(), new byte[]{1,2,3});
        assertThrows(IOException.class, () -> GameImporter.importTree(context, tree, game, progress, cancel, Uri.fromFile(invalid)));
        assertTrue(marker.exists());
        provider.update = true;
        provider.shortRead = true;
        assertThrows(IOException.class, () -> GameImporter.importTree(context, tree, game, progress, cancel));
        assertTrue(marker.exists());
    }

    @Test public void separatePortableUpdateWhenFixtureAvailable() throws Exception {
        String source = System.getenv("PIXEL_TU_ZIP");
        org.junit.Assume.assumeTrue(source != null);
        Documents provider = Robolectric.setupContentProvider(Documents.class, "pixel.test");
        provider.root = context.getCacheDir();
        provider.update = false;
        Files.write(new File(provider.root, "exe").toPath(), new byte[]{42});
        File game = GamePaths.game(context);
        Uri tree = DocumentsContract.buildTreeDocumentUri("pixel.test", "game");
        GameImporter.importTree(context, tree, game, (done,total,name) -> {}, new AtomicBoolean(),
                Uri.fromFile(new File(source)));
        assertTrue(GamePaths.hasBootFiles(game));
        assertEquals(2205696L, new File(game, "default.xexp").length());
    }

    private static void makePair(File game) throws Exception {
        game.mkdirs();
        java.nio.ByteBuffer exe = java.nio.ByteBuffer.allocate(512);
        exe.putInt(0, 0x58455832).putInt(8, 320).putInt(16, 24);
        java.nio.ByteBuffer tu = java.nio.ByteBuffer.allocate(128);
        tu.putInt(0, 0x58455832).putInt(8, 80).putInt(20, 1).putInt(24, 0x5ff).putInt(28, 32);
        tu.position(44);
        tu.put(java.security.MessageDigest.getInstance("SHA-1").digest(new byte[256]));
        Files.write(new File(game,"default.xex").toPath(), exe.array());
        Files.write(new File(game,"default.xexp").toPath(), tu.array());
    }

    @Test public void rejectWrongSignatureAndRecoverWithoutReplacingGame() throws Exception {
        File game = GamePaths.game(context);
        makePair(game);
        File exe = new File(game,"default.xex");
        byte[] valid = Files.readAllBytes(exe.toPath());
        byte[] bad = valid.clone();
        bad[32] = 1;
        assertThrows(IOException.class, () -> BootPair.replace(game, new java.io.ByteArrayInputStream(bad)));
        assertArrayEquals(valid, Files.readAllBytes(exe.toPath()));
        Files.write(exe.toPath(), bad);
        assertThrows(IOException.class, () -> BootPair.check(game, exe));
        BootPair.replace(game, new java.io.ByteArrayInputStream(valid));
        BootPair.check(game, exe);
    }

    @Test public void standaloneImportAndMigrationWhenFixtureAvailable() throws Exception {
        String source = System.getenv("PIXEL_STANDALONE_XEX");
        org.junit.Assume.assumeTrue(source != null);
        Documents provider = Robolectric.setupContentProvider(Documents.class, "pixel.test");
        provider.root = context.getCacheDir();
        provider.update = false;
        Files.copy(new File(source).toPath(), new File(provider.root, "exe").toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        File game = GamePaths.game(context);
        Uri tree = DocumentsContract.buildTreeDocumentUri("pixel.test", "game");
        GameImporter.importTree(context, tree, game, (done,total,name) -> {}, new AtomicBoolean());
        assertTrue(GamePaths.hasBootFiles(game));
        BootPair.prepare(game);
        File delta = new File(game,"default.xexp");
        Files.write(delta.toPath(), new byte[]{42});
        BootPair.prepare(game);
        assertFalse(delta.exists());
        assertArrayEquals(new byte[]{42}, Files.readAllBytes(new File(game,"default.xexp.disabled").toPath()));
        BootPair.prepare(game);
        assertTrue(GamePaths.hasBootFiles(game));
        assertArrayEquals(Files.readAllBytes(new File(source).toPath()), Files.readAllBytes(new File(game,"default.xex").toPath()));
    }

    @Test public void experimentalSettingsAreOptInAndObsoletePixelOptionsAreNeverForwarded() {
        PerformanceProfile.PRESETS[2].apply(settings);
        settings.edit().putBoolean("vblank60", true).putBoolean("batch", true).putBoolean("stereo", true).apply();
        List<String> args = Arrays.asList(GameLaunch.arguments(context));
        assertTrue(args.contains("--target_fps=60"));
        assertTrue(args.contains("--video_mode_refresh_rate=30"));
        assertResolution(args, "1280x720");
        assertFalse(args.stream().anyMatch(a -> a.startsWith("--pixel_")));
        assertTrue(args.contains("--vulkan_submit_on_primary_buffer_end=false"));
        settings.edit().putBoolean("lock_30fps", false).apply();
        assertFalse(Arrays.toString(GameLaunch.arguments(context)).contains("--target_fps="));
        PerformanceProfile.PRESETS[2].apply(settings);
        args = Arrays.asList(GameLaunch.arguments(context));
        assertFalse(args.stream().anyMatch(a -> a.startsWith("--target_fps=")
                || a.startsWith("--pixel_") || a.startsWith("--vulkan_submit_on_primary_buffer_end=")));
    }

    @Test public void comparisonChangesOnlyTheSizeAndCache() {
        java.util.List<String> baseline = null;
        for (PerformanceProfile profile : PerformanceProfile.COMPARISON) {
            profile.apply(settings);
            assertSame(profile, PerformanceProfile.read(settings));
            assertFalse(GameLaunch.intent(context).getBooleanExtra("prefer60", true));
            java.util.List<String> args = new java.util.ArrayList<>(Arrays.asList(GameLaunch.arguments(context)));
            assertResolution(args, profile.size);
            assertTrue(args.contains("--video_mode_refresh_rate=30"));
            assertTrue(args.contains("--vulkan_dynamic_rendering=true"));
            assertTrue(args.contains("--present_effect=bilinear"));
            assertFalse(args.stream().anyMatch(a -> a.startsWith("--pixel_") || a.contains("shader_compilation")
                    || a.contains("pipeline_creation_threads")));
            args.removeIf(a -> a.startsWith("--cache_root=") || a.startsWith("--render_resolution="));
            if (baseline == null) baseline = args;
            else assertEquals(baseline, args);
        }
    }

    @Test public void weightsByTimeAndKeepsLastSample() {
        String first = SAMPLE.replace("frames=149", "frames=100").replace("time_us=5000123","time_us=10000000");
        String summary = SessionReport.parse(first + "\n" + SAMPLE);
        assertTrue(summary, summary.contains("16,60 FPS"));
        assertTrue(summary.contains("29,80 FPS"));
        assertTrue(summary.contains("4 de 249"));
    }

    @Test public void previousSessionWhenAvailable() throws Exception {
        String source = System.getenv("PIXEL_TEST5_LOG");
        org.junit.Assume.assumeTrue(source != null);
        File log = SessionReport.file(context);
        log.getParentFile().mkdirs();
        Files.copy(new File(source).toPath(), log.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        String summary = SessionReport.read(context);
        assertTrue(summary, summary.contains("29,53 FPS"));
        assertTrue(summary.contains("29,85 FPS"));
        assertTrue(summary.contains("33 de 8726"));
    }

    @Test public void hdSelectionPersistsAcrossRestartAndCacheSwitches() {
        java.util.Set<String> paths = new HashSet<>();
        for (PerformanceProfile p : PerformanceProfile.COMPARISON) {
            p.apply(settings);
            PerformanceProfile.initialize(settings);
            assertSame(p, PerformanceProfile.read(settings));
            for (String a : GameLaunch.arguments(context)) {
                if (a.startsWith("--cache_root=")) paths.add(a);
            }
        }
        assertEquals(5, paths.size());
        settings.edit().putBoolean("classic_render_passes", true).apply();
        List<String> args = Arrays.asList(GameLaunch.arguments(context));
        assertResolution(args, "1280x720");
        assertTrue(args.contains("--vulkan_dynamic_rendering=false"));
        assertFalse(args.stream().anyMatch(a -> a.startsWith("--pixel_")));
        assertTrue(args.stream().anyMatch(a -> a.endsWith("-classic")));
    }

    @Test public void deviceLossOnSeparateLineIsReported() throws Exception {
        File log = SessionReport.file(context);
        log.getParentFile().mkdirs();
        Files.write(log.toPath(), (SAMPLE + "\nsubmit failed: Protocol error\n (VK_ERROR_DEVICE_LOST) (object 0)").getBytes(StandardCharsets.UTF_8));
        assertTrue(SessionReport.read(context).startsWith("Perda do dispositivo Vulkan"));
        assertTrue(SessionReport.lost("PIXEL Vulkan submit failed result=-4 frame=13"));
        assertFalse(SessionReport.lost("PIXEL Vulkan submit failed result=-42 frame=13"));
    }

    @Test public void stockQueueErrorIsNotAutomaticallyClassifiedAsDeviceLoss() {
        String failure = "Failed to submit a Vulkan command buffer";
        assertTrue(SessionReport.parse(failure).startsWith("Falha na fila"));
        assertFalse(SessionReport.lost(failure));
        assertTrue(SessionReport.parse(failure + "\nVK_ERROR_DEVICE_LOST").startsWith("Perda do dispositivo"));
    }

    @Test public void originalPresetRestoresTheFullUpstreamFlagSetFromDirtySettings() {
        settings.edit().putBoolean("batch", true).putBoolean("gpu_timing", true)
                .putBoolean("show_fps", true).putString("aspect", "21:9")
                .putString("pipeline_1280x720", "sync").putBoolean("stereo", true)
                .putString("sgsr_sharpness", "Sharp").putBoolean("classic_render_passes", true)
                .putString("workers_1280x720", "1").putBoolean("vblank60", true).apply();
        PerformanceProfile.PRESETS[3].apply(settings);
        Intent launch = GameLaunch.intent(context);
        assertEquals("1280x720", launch.getStringExtra("size"));
        assertFalse(launch.getBooleanExtra("prefer60", true));
        List<String> args = Arrays.asList(launch.getStringArrayExtra("arguments"));
        assertResolution(args, "1280x720");
        assertEquals("Auto", settings.getString("aspect", ""));
        assertEquals(Arrays.asList("--gpu_plugin=xenos", "--vfetch_oob_trace=false",
                "--vulkan_sparse_shared_memory=false", "--protection_shadow=false", "--audio_maxqframes=32",
                "--video_mode_refresh_rate=60", "--vulkan_dynamic_rendering=true", "--show_fps_overlay=false",
                "--gpu_timing=false", "--ultrawide_target_aspect=" + String.format(java.util.Locale.ROOT, "%.4f", GamePaths.targetAspect(context)),
                "--present_effect=bilinear", "--present_sgsr_edge_sharpness=2.0"), args.subList(4, args.size()));
    }

    @Test public void manualResolutionSwitchDoesNotCarryOverWorkersOrForce540() {
        PerformanceProfile.PRESETS[0].apply(settings);
        for (String size : new String[]{"1120x630", "1280x720", "640x360", "800x450", "960x540"}) {
            settings.edit().putString("render_size", size).putString("pipeline_" + size, "sync").apply();
            PerformanceProfile.initialize(settings);
            Intent launch = GameLaunch.intent(context);
            assertEquals(size, launch.getStringExtra("size"));
            List<String> args = Arrays.asList(launch.getStringArrayExtra("arguments"));
            assertResolution(args, size);
            assertEquals(size.equals("960x540"), args.contains("--vulkan_pipeline_creation_threads=2"));
            assertFalse(args.stream().anyMatch(a -> a.contains("async_shader_compilation") || a.contains("threads=0")));
        }
    }

    @Test public void upgradeTestNineKeepsHdAndDiscardsOldPipelinePolicyOnce() {
        settings.edit().putString("render_size", "1280x720").putString("workers","3")
                .putString("pipeline_1280x720", "sysmem").putBoolean("dynamic_720", false)
                .putBoolean("classic_render_passes", true).putBoolean("batch", true)
                .putBoolean("lock_30fps", true).putString("upscaler", "SGSR").apply();
        PerformanceProfile.initialize(settings);
        assertSame(PerformanceProfile.PRESETS[2], PerformanceProfile.read(settings));
        List<String> args = Arrays.asList(GameLaunch.arguments(context));
        assertResolution(args, "1280x720");
        assertTrue(args.contains("--vulkan_dynamic_rendering=true"));
        assertFalse(args.stream().anyMatch(a -> a.contains("threads=") || a.contains("sysmem") || a.startsWith("--pixel_")));
        settings.edit().putBoolean("classic_render_passes", true).apply();
        PerformanceProfile.initialize(settings);
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--vulkan_dynamic_rendering=false"));
    }

    @Test public void upgradeTestNinePreservesThe540pPreferenceAndIsolatesTheDisplayHint() {
        settings.edit().putString("render_size", "960x540").putString("workers", "2")
                .putBoolean("lock_30fps", true).putBoolean("prefer60", true).apply();
        PerformanceProfile.initialize(settings);
        assertSame(PerformanceProfile.PRESETS[0], PerformanceProfile.read(settings));
        assertTrue(GameLaunch.intent(context).getBooleanExtra("prefer60", false));
        settings.edit().putString("render_size", "1120x630").apply();
        assertFalse(GameLaunch.intent(context).getBooleanExtra("prefer60", true));
        assertResolution(Arrays.asList(GameLaunch.arguments(context)), "1120x630");
    }

    @Test public void launchButtonsKeepRequestedResolutionAfterRestart() {
        settings.edit().putBoolean("motion",false).apply();
        LauncherActivity a = Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        ((View)find(root,"Configurações").getParent().getParent()).performClick();
        ((View)find(root,"Ira").getParent().getParent()).performClick();
        for (String size : new String[]{"1120x630", "1280x720", "960x540", "1280x720"}) {
            assertTrue(find(root, size.split("x")[1] + "p").performClick());
            PerformanceProfile.initialize(settings);
            assertEquals(size, PerformanceProfile.read(settings).size);
            assertResolution(Arrays.asList(GameLaunch.arguments(context)), size);
        }
    }

    @Test public void officialLogReportsDriverAndResolutionWithoutInventingPercentiles() throws Exception {
        String log = "Vulkan device 'Turnip Adreno (TM) 725': API 1.4.370, vendor 0x5143\n"
                + "Vulkan driver: loaded /data/driver/libvulkan_freedreno.so with libadrenotools\n"
                + "RENDER SIZE: 1280x720 -> 1120x630\n"
                + "PERF: guest 20.0 fps (100 frames in 5.0 s), worst frame 166 ms, 6 over 50 ms\n"
                + "PERF: guest 30.0 fps (300 frames in 10.0 s), worst frame 40 ms, 0 over 50 ms\n"
                + "PERF: guest 3.0 fps (15 frames in ";
        File sdk = SessionReport.file(context);
        sdk.getParentFile().mkdirs();
        Files.write(sdk.toPath(), log.getBytes(StandardCharsets.UTF_8));
        String summary = SessionReport.read(context);
        assertTrue(summary, summary.contains("26,7 FPS"));
        assertTrue(summary.contains("400 quadros"));
        assertTrue(summary.contains("1120x630"));
        assertTrue(summary.contains("6 intervalos"));
        assertTrue(summary.contains("Turnip Adreno"));
        assertTrue(summary.contains("libvulkan_freedreno.so"));
        assertFalse(summary.contains("P95"));
        assertTrue(SessionReport.parse(log + "\n" + SAMPLE).contains("P95 35 ms"));
        assertFalse(SessionReport.parse(log + "\n" + SAMPLE).contains("400 quadros"));
    }

    @Test @Config(application = App.class)
    public void firstGameSharesLauncherProcessAndSecondUsesNewRuntime() throws Exception {
        PerformanceProfile.PRESETS[3].apply(settings);
        Intent first = GameLaunch.intent(context);
        assertEquals(HellsGateActivity.class.getName(), first.getComponent().getClassName());
        assertFalse(App.needsFreshRuntime(context));
        App.markRuntimeStarted(context);
        Intent next = GameLaunch.intent(context);
        assertEquals(FreshGameActivity.class.getName(), next.getComponent().getClassName());
        assertArrayEquals(first.getStringArrayExtra("arguments"), next.getStringArrayExtra("arguments"));
        assertTrue(App.needsFreshRuntime(context));
    }

    @Test public void referenceLaunchLeavesSavedProfileAndSelectedDriverIntact() throws Exception {
        PerformanceProfile.COMPARISON[3].apply(settings);
        File driver = new File(context.getFilesDir(), "gpu_driver/libvulkan_freedreno.so");
        driver.getParentFile().mkdirs();
        Files.write(driver.toPath(), new byte[]{1});
        settings.edit().putString("gpu_driver_library", driver.getName()).putString("gpu_driver_name", "Turnip")
                .putBoolean("show_fps", true).putBoolean("gpu_timing", true).putBoolean("batch", true)
                .putBoolean("protection_shadow", true).putBoolean("classic_render_passes", true)
                .putString("aspect", "21:9").putString("sgsr_sharpness", "Sharp").putString("tu_debug", "sysmem")
                .putString("upscaler", "SGSR 2").putBoolean("profiler", true).apply();
        java.util.Map<String, ?> before = settings.getAll();
        Intent test = GameLaunch.intent(context, true);
        List<String> args = Arrays.asList(test.getStringArrayExtra("arguments"));
        assertEquals(before, settings.getAll());
        assertEquals("1280x720", test.getStringExtra("size"));
        assertEquals("Turnip", test.getStringExtra("driver"));
        assertFalse(test.getBooleanExtra("profiler", true));
        assertTrue(args.get(2).contains("/reference-088/1280x720/"));
        assertEquals(17, args.size());
        assertTrue(args.contains("--vulkan_custom_driver=" + driver.getAbsolutePath()));
        assertTrue(args.contains("--video_mode_refresh_rate=60"));
        assertTrue(args.contains("--show_fps_overlay=false"));
        assertTrue(args.contains("--gpu_timing=false"));
        assertTrue(args.contains("--protection_shadow=false"));
        assertTrue(args.contains("--present_effect=bilinear"));
        assertTrue(args.contains("--present_sgsr_edge_sharpness=2.0"));
        assertTrue(args.contains("--vulkan_dynamic_rendering=true"));
        assertTrue(args.contains("--ultrawide_target_aspect=" + String.format(java.util.Locale.ROOT, "%.4f",
                GamePaths.targetAspect(context, GamePaths.ASPECT_AUTO))));
        assertFalse(args.stream().anyMatch(a -> a.contains("render_resolution") || a.contains("sysmem")));
        List<String> regular = Arrays.asList(GameLaunch.intent(context).getStringArrayExtra("arguments"));
        assertResolution(regular, "1120x630");
        assertTrue(regular.contains("--vulkan_custom_driver_tu_debug=sysmem"));
        assertTrue(regular.contains("--present_effect=sgsr2"));
    }

    @Test public void homeReferenceButtonUsesSameBootChecks() throws Exception {
        makePair(GamePaths.game(context));
        settings.edit().putBoolean("motion",false).apply();
        LauncherActivity a = Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        assertTrue(find(root, "Testar padrão oficial   ›").performClick());
        Intent launch = shadowOf(a).getNextStartedActivity();
        assertTrue(launch.getBooleanExtra("reference", false));
        assertEquals("1280x720", launch.getStringExtra("size"));
        assertSame(PerformanceProfile.PRESETS[0], PerformanceProfile.read(settings));
    }

    @Test public void reportsEarlyExitEvenWithoutASdkLogAndIgnoresStalePid() throws Exception {
        org.robolectric.shadows.ShadowProcess.setPid(13445);
        SessionReport.rotate(context);
        SessionRecord.start(context, GameLaunch.intent(context, true));
        int pid = android.os.Process.myPid();
        long now = System.currentTimeMillis();
        ActivityManager am = context.getSystemService(ActivityManager.class);
        shadowOf(am).addApplicationExitInfo(ApplicationExitInfoBuilder.newBuilder()
                .setTimestamp(now - 10000).setPid(pid).setProcessName(Application.getProcessName())
                .setReason(ApplicationExitInfo.REASON_LOW_MEMORY).build());
        shadowOf(am).addApplicationExitInfo(ApplicationExitInfoBuilder.newBuilder()
                .setTimestamp(now + 1000).setPid(pid).setProcessName("different.process")
                .setReason(ApplicationExitInfo.REASON_ANR).build());
        String summary = SessionReport.read(context);
        assertTrue(summary, summary.contains("1280x720"));
        assertFalse(summary.contains("LOW_MEMORY"));
        assertFalse(summary.contains("ANR"));
        shadowOf(am).addApplicationExitInfo(ApplicationExitInfoBuilder.newBuilder()
                .setTimestamp(now + 1500).setPid(pid).setProcessName(Application.getProcessName())
                .setReason(ApplicationExitInfo.REASON_SIGNALED).setStatus(6).build());
        summary = SessionReport.read(context);
        assertTrue(summary, summary.contains("SIGNALED"));
        assertTrue(summary.contains("status 6"));
        assertFalse(summary.contains("Perda do dispositivo"));
        SessionRecord.finished(context);
        summary = SessionReport.read(context);
        assertFalse(summary.contains("SIGNALED"));
        assertTrue(summary.contains("Atividade finalizada"));
    }

    @Test public void previousCrashIsExportedSeparatelyFromTheNextAttempt() throws Exception {
        File sdk = SessionReport.file(context);
        sdk.getParentFile().mkdirs();
        SessionRecord.start(context, GameLaunch.intent(context, true));
        Files.write(sdk.toPath(), ("VK_ERROR_DEVICE_LOST\n" + SAMPLE).getBytes(StandardCharsets.UTF_8));
        SessionReport.rotate(context);
        PerformanceProfile.COMPARISON[3].apply(settings);
        SessionRecord.start(context, GameLaunch.intent(context));
        assertTrue(SessionRecord.hasPrevious(context));
        assertTrue(SessionReport.read(context).contains("1120x630"));
        assertFalse(SessionReport.read(context).contains("Perda do dispositivo"));
        File file = new File(context.getCacheDir(), "previous.zip");
        DiagLog.export(context, Uri.fromFile(file), true);
        try (ZipFile z = new ZipFile(file)) {
            assertNotNull(z.getEntry("dantes_inferno.log"));
            String report = new String(z.getInputStream(z.getEntry("resumo.txt")).readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(report.contains("Perda do dispositivo"));
            assertTrue(report.contains("1280x720"));
            assertFalse(report.contains("1120x630"));
            String details = new String(z.getInputStream(z.getEntry("partida.txt")).readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(details.contains("reference=true"));
            assertFalse(details.contains("game_data_root"));
            assertFalse(details.contains("user_data_root"));
        }
        SessionReport.rotate(context);
        assertFalse(SessionReport.file(context, true).isFile());
        assertTrue(SessionReport.read(context, true).contains("1120x630"));
    }

    @Test public void upgradingFromTestTenArchivesLegacyLogAndAndroidPointer() throws Exception {
        File sdk = SessionReport.file(context);
        sdk.getParentFile().mkdirs();
        Files.write(sdk.toPath(), SAMPLE.getBytes(StandardCharsets.UTF_8));
        byte[] previous = "content://media/external/downloads/100".getBytes(StandardCharsets.UTF_8);
        Files.write(new File(context.getFilesDir(), "last-game-log.uri").toPath(), previous);
        SessionReport.rotate(context);
        assertArrayEquals(previous, SessionRecord.pointer(context, true).readFully());
        assertFalse(SessionRecord.pointer(context, false).getBaseFile().exists());
        assertTrue(SessionReport.read(context, true).contains("29.8 FPS"));
        assertFalse(SessionReport.read(context).contains("29.8 FPS"));
        settings.edit().putBoolean("motion",false).apply();
        LauncherActivity a = Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        find(root, "Diagnóstico").performClick();
        find(root, "Exportar partida anterior").performClick();
        Intent pick = shadowOf(a).getNextStartedActivity();
        assertTrue(pick.getStringExtra(Intent.EXTRA_TITLE).contains("anterior-"));
    }

    @Test public void allTenComparisonsCarryOnlyTheChosenResolutionAndVideoRate() {
        PerformanceProfile.PRESETS[3].apply(settings);
        List<String> stock = new java.util.ArrayList<>(Arrays.asList(GameLaunch.arguments(context)));
        stock.removeIf(a -> a.startsWith("--cache_root=") || a.startsWith("--video_mode_refresh_rate="));
        HashSet<String> modes = new HashSet<>();
        for (PerformanceProfile[] row : new PerformanceProfile[][] {
                PerformanceProfile.COMPARISON, PerformanceProfile.COMPARISON_60}) {
            for (PerformanceProfile preset : row) {
                settings.edit().putBoolean("protection_shadow", true).putBoolean("classic_render_passes", true)
                        .putString("tu_debug", "sysmem").putString("aspect", "21:9").putBoolean("batch", true)
                        .putBoolean("show_fps", true).putString("sgsr_sharpness", "Sharp")
                        .putBoolean("profiler", true).putBoolean("gpu_timing", true).putBoolean("vblank60", true)
                        .putBoolean("prefer60_" + preset.size, true).apply();
                preset.applyComparison(settings);
                Intent launch = GameLaunch.intent(context);
                List<String> args = new java.util.ArrayList<>(Arrays.asList(launch.getStringArrayExtra("arguments")));
                assertSame(preset, PerformanceProfile.read(settings));
                assertResolution(args, preset.size);
                assertTrue(args.remove("--video_mode_refresh_rate=" + preset.fps()));
                assertFalse(launch.getBooleanExtra("profiler", true));
                assertFalse(launch.getBooleanExtra("prefer60", true));
                assertTrue(modes.add(preset.size + "@" + preset.fps()));
                args.removeIf(a -> a.startsWith("--cache_root=") || a.startsWith("--render_resolution="));
                assertEquals(stock, args);
            }
        }
        assertEquals(10, modes.size());
    }

    @Test public void menuExitRequiresTheShutdownSequenceAndNeverMasksDeviceLoss() {
        String quit = "MENU: quit to desktop selected\n";
        String done = "Execution complete\nTitle terminated; hard-exiting process.";
        assertFalse(SessionReport.menuExit(quit));
        assertFalse(SessionReport.menuExit(done));
        assertFalse(SessionReport.menuExit(done + quit));
        assertTrue(SessionReport.menuExit(quit + done));
        String loss = quit + "VK_ERROR_DEVICE_LOST\n" + done;
        assertFalse(SessionReport.menuExit(loss));
        assertTrue(SessionReport.parse(loss).startsWith("Perda do dispositivo"));
        assertTrue(SessionReport.parse("VulkanPipelineCache: driver pipeline cache loaded (1024 bytes)")
                .contains("Cache Vulkan carregado · 1024 bytes"));
    }

    @Test public void test11RealSessionWhenAvailable() throws Exception {
        String source = System.getenv("PIXEL_TEST11_LOG");
        org.junit.Assume.assumeTrue(source != null);
        File sdk = SessionReport.file(context);
        sdk.getParentFile().mkdirs();
        Files.copy(new File(source).toPath(), sdk.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        String report = SessionReport.read(context);
        assertTrue(report, report.startsWith("Partida encerrada pelo menu."));
        assertTrue(report, report.contains("26,8 FPS"));
        assertTrue(report, report.contains("5495 quadros"));
        assertTrue(report, report.contains("481 intervalos"));
        assertTrue(report, report.contains("Últimos 60 s · 18,6 FPS · 365 intervalos"));
        assertTrue(report, report.contains("Cache Vulkan inicial vazio"));
    }

    private static final String CACHE_NAME = "514307030002_000102030405060708090a0b0c0d0e0f.vkpc";

    private static byte[] driverBlob() {
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(70000).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(32).putInt(1).putInt(0x5143).putInt(0x07030002);
        for (int i = 0; i < 16; ++i) buffer.put((byte)i);
        buffer.putInt(69996, 0x44556677);
        return buffer.array();
    }

    private static File driverCache(Intent launch) {
        for (String arg : launch.getStringArrayExtra("arguments")) {
            if (arg.startsWith("--cache_root=")) return new File(arg.substring("--cache_root=".length()),
                    "shaders/local/" + CACHE_NAME);
        }
        throw new AssertionError("Missing cache path");
    }

    @Test public void seedOnlyValidDriverCacheOnCleanExitAndLeaveHdIntact() throws Exception {
        PerformanceProfile.PRESETS[3].apply(settings);
        Intent hd = GameLaunch.intent(context);
        File source = driverCache(hd);
        source.getParentFile().mkdirs();
        byte[] blob = driverBlob();
        Files.write(source.toPath(), blob);
        Files.write(new File(source.getParentFile(), "other.xpso").toPath(), new byte[]{9});
        SessionRecord.start(context, hd);
        String evidence = "Vulkan device 'Test': API 1.4.370, vendor 0x5143, device 0x7030002, driver version 1\n"
                + "VulkanPipelineCache: saved driver pipeline cache (70000 bytes)\n"
                + "MENU: quit to desktop selected\nExecution complete\nTitle terminated; hard-exiting process.";
        Files.write(SessionReport.file(context).toPath(), evidence.getBytes(StandardCharsets.UTF_8));
        SessionReport.rotate(context);
        PerformanceProfile.COMPARISON_60[3].applyComparison(settings);
        Intent lower = GameLaunch.intent(context);
        File target = driverCache(lower);
        assertNotEquals(source, target);
        assertFalse(target.exists());
        String[] args = lower.getStringArrayExtra("arguments");
        File previous = SessionReport.file(context, true);
        for (String invalid : new String[]{evidence + "\nVK_ERROR_DEVICE_LOST", evidence + "\nusing the system driver",
                evidence.replace("70000", "77000"), evidence.replace("0x5143", "0xABCD"), evidence.substring(0, 120)}) {
            Files.write(previous.toPath(), invalid.getBytes(StandardCharsets.UTF_8));
            PipelineCache.prepare(context, lower, args);
            assertFalse(target.exists());
        }
        Files.write(previous.toPath(), evidence.getBytes(StandardCharsets.UTF_8));
        lower.putExtra("driver", "different");
        PipelineCache.prepare(context, lower, args);
        assertFalse(target.exists());
        lower.putExtra("driver", hd.getStringExtra("driver"));
        PipelineCache.prepare(context, lower, args);
        assertArrayEquals(blob, Files.readAllBytes(target.toPath()));
        assertEquals(1, target.getParentFile().listFiles().length);
        Files.write(target.toPath(), new byte[]{2});
        PipelineCache.prepare(context, lower, args);
        assertArrayEquals(new byte[]{2}, Files.readAllBytes(target.toPath()));
        assertArrayEquals(blob, Files.readAllBytes(source.toPath()));
    }

    @Test public void rejectTruncatedMismatchedOrMalformedPipelineCache() throws Exception {
        File source = new File(context.getCacheDir(), CACHE_NAME);
        File dst = new File(context.getCacheDir(), "seed");
        byte[] blob = driverBlob();
        Files.write(source.toPath(), blob);
        assertFalse(PipelineCache.copy(source.toPath(), dst.toPath(), blob.length - 1));
        for (int offset : new int[]{0, 4, 8, 12, 16, 31}) {
            byte[] bad = blob.clone();
            bad[offset] = 0;
            if (offset != 0 && offset != 4) bad[offset] = (byte) 0xff;
            Files.write(source.toPath(), bad);
            assertFalse(PipelineCache.copy(source.toPath(), dst.toPath(), blob.length));
        }
        assertFalse(dst.exists());
    }

    @Test public void originalReferenceStableAndOptOutDoNotSeed() {
        for (int i : new int[]{0, 2, 3}) {
            PerformanceProfile.PRESETS[i].apply(settings);
            assertFalse(GameLaunch.intent(context).getBooleanExtra("seed_cache", true));
        }
        PerformanceProfile.COMPARISON[3].applyComparison(settings);
        assertTrue(GameLaunch.intent(context).getBooleanExtra("seed_cache", false));
        assertFalse(GameLaunch.intent(context, true).getBooleanExtra("seed_cache", true));
        settings.edit().putBoolean("seed_cache", false).apply();
        assertFalse(GameLaunch.intent(context).getBooleanExtra("seed_cache", true));
    }

    @Test public void quickProfilesRequireTurnipAndPreserveHD() throws Exception {
        PerformanceProfile.PRESETS[3].apply(settings);
        assertFalse(PerformanceProfile.quick(context,2));
        assertSame(PerformanceProfile.PRESETS[3], PerformanceProfile.read(settings));
        File lib=new File(context.getFilesDir(),"gpu_driver/libvulkan_freedreno.so");
        lib.getParentFile().mkdirs();Files.write(lib.toPath(),new byte[]{1});
        settings.edit().putString("gpu_driver_name","Turnip").putString("gpu_driver_library",lib.getName()).apply();
        assertTrue(PerformanceProfile.quick(context,0));
        assertNull(GpuDriver.library(context));
        assertSame(PerformanceProfile.EDGE,PerformanceProfile.read(settings));
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--present_effect=sgsr"));
        assertTrue(PerformanceProfile.quick(context,2));
        assertEquals(lib,GpuDriver.library(context));
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--vulkan_dynamic_rendering=false"));
        assertTrue(PerformanceProfile.quick(context,1));
        assertResolution(Arrays.asList(GameLaunch.arguments(context)),"1280x720");
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--vulkan_dynamic_rendering=true"));
    }

    @Test public void errorsDoNotIncludeMenuExit(){
        assertNull(LauncherActivity.failure("Partida encerrada pelo menu. Android · EXIT_SELF"));
        assertEquals("Falha nativa",LauncherActivity.failure("Android · NATIVE_CRASH"));
    }
    @Test public void controllerOpensSettingsAndReturnsHome(){
        settings.edit().putBoolean("motion",false).apply();
        LauncherActivity a=Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root=a.findViewById(android.R.id.content);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        View card=(View)find(root,"Configurações").getParent().getParent();
        assertTrue(card.requestFocusFromTouch());
        assertSame(card,root.findFocus());
        a.dispatchKeyEvent(new android.view.KeyEvent(0,96));
        assertNotNull(find(root,"Limbo"));
        a.dispatchKeyEvent(new android.view.KeyEvent(0,97));
        assertNotNull(find(root,"▶   Jogar"));
    }

    @Test public void atmosphericSettingsRemainOptional(){
        settings.edit().putBoolean("motion",false).putBoolean("ambient_sound_v15",false).apply();
        LauncherActivity a=Robolectric.buildActivity(LauncherActivity.class).setup().get();
        a.show(1);
        View root=a.findViewById(android.R.id.content);
        android.widget.Switch sound=(android.widget.Switch)find(root,"Trilha ambiente do launcher");
        android.widget.Switch icons=(android.widget.Switch)find(root,"Ícones de ações nos controles");
        assertNotNull(sound);assertFalse(sound.isChecked());
        assertNotNull(icons);assertTrue(icons.isChecked());
        icons.setChecked(false);
        assertFalse(settings.getBoolean("touch_action_icons",true));
        a.show(4);a.show(1);
        assertFalse(((android.widget.Switch)find(root,"Ícones de ações nos controles")).isChecked());
    }
    @Test public void ambienceHasBoundedPcmAndQuietLoopEdges(){
        short[] data=InfernalAudio.generate();
        assertEquals(768000,data.length);
        assertEquals(0,data[0]);
        assertEquals(0,data[data.length-1]);
        int peak=0;
        for(short s:data)peak=Math.max(peak,Math.abs((int)s));
        assertTrue(peak>100);
        assertTrue(peak<32767);
    }

    @Test public void gameAudioDiagnosticsAreValidatedAndReferenceStaysStock(){
        settings.edit().putString("game_audio_backend","openslES").putString("game_audio_queue","64")
                .putBoolean("game_audio_mute",true).apply();
        Intent normal=GameLaunch.intent(context);
        assertEquals("openslES",normal.getStringExtra("audio_backend"));
        List<String> flags=Arrays.asList(normal.getStringArrayExtra("arguments"));
        assertTrue(flags.contains("--audio_maxqframes=64"));
        assertTrue(flags.contains("--audio_mute=true"));
        Intent reference=GameLaunch.intent(context,true);
        assertEquals("auto",reference.getStringExtra("audio_backend"));
        List<String> stock=Arrays.asList(reference.getStringArrayExtra("arguments"));
        assertTrue(stock.contains("--audio_maxqframes=32"));
        assertFalse(stock.contains("--audio_mute=true"));
        settings.edit().putString("game_audio_backend","invalid").putString("game_audio_queue","999").apply();
        assertEquals("auto",GameLaunch.intent(context).getStringExtra("audio_backend"));
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--audio_maxqframes=32"));
    }
    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void homeBackdropIgnoresAnimatedForegroundAlpha(){
        settings.edit().putBoolean("motion",false).putBoolean("ambient_sound_v15",false).apply();
        LauncherActivity a=Robolectric.buildActivity(LauncherActivity.class).setup().get();
        EmberScene scene=a.gate;
        assertNotNull(scene.landscape);
        android.graphics.Bitmap bright=android.graphics.Bitmap.createBitmap(180,81,android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Bitmap after=android.graphics.Bitmap.createBitmap(180,81,android.graphics.Bitmap.Config.ARGB_8888);
        scene.p.setAlpha(255);
        scene.drawBackdrop(new android.graphics.Canvas(bright),180,81);
        // Simulate the last nearly transparent flame from the previous frame.
        scene.p.setColor(0x04ff550c);
        scene.drawBackdrop(new android.graphics.Canvas(after),180,81);
        assertTrue(bright.sameAs(after));
        assertEquals(255,android.graphics.Color.alpha(after.getPixel(100,45)));
        bright.recycle();after.recycle();
    }

    @Test public void skipOpeningDoesNotStartGame(){
        LauncherActivity a=Robolectric.buildActivity(LauncherActivity.class).setup().get();
        a.gate.transition(null);
        android.view.MotionEvent touch=android.view.MotionEvent.obtain(0,0,0,15,15,0);
        a.gate.dispatchTouchEvent(touch);
        touch.recycle();
        assertNull(a.gate.anim);
        assertNull(shadowOf(a).getNextStartedActivity());
    }
}
