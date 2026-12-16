package dev.hellsgate.android;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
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

    @Test public void presetsAndManualSettingsReachNativeFlags() {
        for (PerformanceProfile p : PerformanceProfile.PRESETS) {
            settings.edit().putBoolean("protection_shadow", true).apply();
            p.apply(settings);
            assertSame(p, PerformanceProfile.read(settings));
            List<String> args = Arrays.asList(GameLaunch.arguments(context));
            assertTrue(args.contains("--render_resolution=" + p.size));
            assertTrue(args.contains("--video_mode_refresh_rate=" + p.fps()));
            assertTrue(args.contains("--vulkan_pipeline_creation_threads=" + (p.size.equals("960x540") ? p.workers : "0")));
            HashSet<String> names = new HashSet<>();
            for (String arg : args) assertTrue(names.add(arg.split("=", 2)[0]));
        }
        settings.edit().putString("render_size", "640x360").putString("upscaler", "SGSR 2").apply();
        assertEquals("Personalizado", PerformanceProfile.read(settings).title);
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--present_effect=sgsr2"));
        settings.edit().putString("render_size", "1920x1080").putString("workers", "32").apply();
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
        PerformanceProfile.COMPARISON[2].apply(settings);
        settings.edit().putString("pipeline_1280x720","sysmem").apply();
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--vulkan_custom_driver_tu_debug=sysmem"));
        assertEquals("example", settings.getString("tu_debug", ""));
        GpuDriver.useSystem(context, true);
        assertEquals("sync", GameLaunch.mode(context, PerformanceProfile.read(settings)));
        GpuDriver.useSystem(context, false);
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
        LauncherActivity a = Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        find(root, "Importar jogo").performClick();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, shadowOf(a).getNextStartedActivity().getAction());
        find(root, "Desempenho").performClick();
        ((View) find(root, "Qualidade").getParent()).performClick();
        assertSame(PerformanceProfile.PRESETS[2], PerformanceProfile.read(settings));
        find(root, "Arquivos").performClick();
        assertNotNull(find(root, "Exportar saves"));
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
        LauncherActivity a = Robolectric.buildActivity(LauncherActivity.class).setup().get();
        View root = a.findViewById(android.R.id.content);
        assertNotNull(find(root, "Vídeo"));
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

    @Test public void pacingAndAudioAreIndependentOfSimulationAndResetWithPreset() {
        PerformanceProfile.PRESETS[2].apply(settings);
        settings.edit().putBoolean("vblank60", true).putBoolean("batch", true).putBoolean("stereo", true).apply();
        List<String> args = Arrays.asList(GameLaunch.arguments(context));
        assertTrue(args.contains("--target_fps=60"));
        assertTrue(args.contains("--video_mode_refresh_rate=30"));
        assertTrue(args.contains("--render_resolution=1280x720"));
        assertTrue(args.contains("--pixel_stereo=true"));
        assertTrue(args.contains("--vulkan_submit_on_primary_buffer_end=false"));
        settings.edit().putBoolean("lock_30fps", false).apply();
        assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--target_fps=0"));
        PerformanceProfile.PRESETS[2].apply(settings);
        args = Arrays.asList(GameLaunch.arguments(context));
        assertTrue(args.contains("--target_fps=0"));
        assertTrue(args.contains("--pixel_stereo=false"));
        assertTrue(args.contains("--vulkan_submit_on_primary_buffer_end=true"));
    }

    @Test public void comparisonPreservesResolutionAndIsolatesHdQueues() {
        java.util.List<String> baseline = null;
        for (PerformanceProfile profile : PerformanceProfile.COMPARISON) {
            profile.apply(settings);
            assertSame(profile, PerformanceProfile.read(settings));
            java.util.List<String> args = new java.util.ArrayList<>(Arrays.asList(GameLaunch.arguments(context)));
            assertTrue(args.remove("--render_resolution=" + profile.size));
            assertTrue(args.contains("--video_mode_refresh_rate=30"));
            boolean hd = profile != PerformanceProfile.PRESETS[0];
            assertTrue(args.remove("--async_shader_compilation=" + !hd));
            assertTrue(args.remove("--vulkan_pipeline_creation_threads=" + (hd ? "0" : "2")));
            assertTrue(args.remove("--pixel_serial_frames=" + hd));
            assertTrue(args.remove("--vulkan_dynamic_rendering=" + !profile.size.equals("1280x720")));
            assertTrue(args.removeIf(arg -> arg.startsWith("--cache_root=") &&
                    (hd ? arg.contains("/pixel9/sync/" + profile.size + "/") : !arg.contains("/hd7/"))));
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
        assertEquals(3, paths.size());
        settings.edit().putBoolean("classic_render_passes", true).apply();
        List<String> args = Arrays.asList(GameLaunch.arguments(context));
        assertTrue(args.contains("--render_resolution=1280x720"));
        assertTrue(args.contains("--vulkan_dynamic_rendering=false"));
        assertTrue(args.contains("--pixel_serial_frames=true"));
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

    @Test public void hdUsesClassicByDefaultAndCanSwitchWithoutChangingSize() {
        for (PerformanceProfile p : new PerformanceProfile[] {PerformanceProfile.PRESETS[2],
                PerformanceProfile.PRESETS[3], PerformanceProfile.COMPARISON[2]}) {
            p.apply(settings);
            List<String> args = Arrays.asList(GameLaunch.arguments(context));
            assertTrue(args.contains("--vulkan_dynamic_rendering=false"));
            assertTrue(args.contains("--render_resolution=1280x720"));
            assertTrue(args.stream().anyMatch(a -> a.endsWith("-classic")));
            settings.edit().putBoolean("dynamic_720", true).apply();
            args = Arrays.asList(GameLaunch.arguments(context));
            assertTrue(args.contains("--vulkan_dynamic_rendering=true"));
            assertTrue(args.contains("--render_resolution=1280x720"));
            assertTrue(args.stream().anyMatch(a -> a.endsWith("-dynamic")));
        }
        assertTrue(SessionReport.parse("PIXEL Vulkan render_path=classic first_target=1280x2048")
                .contains("passes clássicos"));
    }

    @Test public void resolutionModesAreIndependentAndKeepOriginalSize() {
        for (String size : PerformanceProfile.SIZES) {
            settings.edit().putString("render_size", size).apply();
            List<String> args = Arrays.asList(GameLaunch.arguments(context));
            assertTrue(args.contains("--render_resolution=" + size));
            assertTrue(args.contains("--async_shader_compilation=" + size.equals("960x540")));
            settings.edit().putString("pipeline_" + size, "async").apply();
            assertTrue(Arrays.asList(GameLaunch.arguments(context)).contains("--async_shader_compilation=true"));
        }
        assertTrue(SessionReport.parse("PIXEL Vulkan pipeline workers=0 logical_processors=8 async=false")
                .contains("Compilação síncrona"));
    }
}
