package dev.hellsgate.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/** Pixel Code launcher. Runs in landscape and does not load the game libraries. */
public class LauncherActivity extends Activity {
    private static final int GAME = 1, RESTORE = 2, BACKUP = 3, DRIVER = 4, REPORT = 5, UPDATE = 6, REPAIR = 7, PREVIOUS_REPORT = 8;
    private Uri pendingTree;
    private static final int BG = 0xff0e0e13, CARD = 0xff1b191e, LINE = 0xff393338;
    private static final int INK = 0xfffff2df, MUTED = 0xffc4b5ac, GOLD = 0xffffab63;
    private static final int FULL = -1, WRAP = -2;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final TextView[] tabs = new TextView[4];
    private FrameLayout frame, modal;
    private ProgressBar progress;
    private TextView working;
    private SharedPreferences prefs;
    private Typeface titleFont;
    private int page, task;
    private boolean starting;
    private float density;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) pendingTree = state.getParcelable("pendingTree");
        density = getResources().getDisplayMetrics().density;
        prefs = GamePaths.prefs(this);
        PerformanceProfile.initialize(prefs);
        try {
            titleFont = new Typeface.Builder(getAssets(), "cinzel.ttf")
                    .setFontVariationSettings("'wght' 600").build();
        } catch (RuntimeException ignored) {}
        if (titleFont == null) titleFont = Typeface.SERIF;

        LinearLayout shell = column();
        shell.setBackgroundColor(BG);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            shell.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets cut = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                view.setPadding(cut.left, cut.top, cut.right, cut.bottom);
                return insets;
            });
        }
        boolean compact = getResources().getConfiguration().screenWidthDp < 680;
        LinearLayout bar = row();
        int margin = dp(compact ? 12 : 26);
        bar.setPadding(margin, 0, margin, 0);
        bar.addView(new Mark(), dp(29), dp(29));
        TextView brand = text(compact ? "" : "PIXEL CODE", 13, INK, true);
        brand.setSingleLine(true);
        brand.setEllipsize(TextUtils.TruncateAt.END);
        brand.setLetterSpacing(.14f);
        brand.setPadding(dp(9), 0, 0, 0);
        bar.addView(brand, flex());
        String[] names = compact ? new String[]{"Início","Vídeo","Arquivos","Logs"}
                                 : new String[]{"Início","Desempenho","Arquivos","Diagnóstico"};
        for (int i = 0; i < names.length; ++i) {
            int index = i;
            TextView tab = text(names[i], compact ? 12 : 14, MUTED, true);
            tab.setGravity(Gravity.CENTER);
            tab.setSingleLine(true);
            tab.setPadding(dp(compact ? 10 : 17), 0, dp(compact ? 10 : 17), 0);
            tab.setOnClickListener(v -> show(index));
            tab.setBackground(new RippleDrawable(ColorStateList.valueOf(0x32ffab63), null, null));
            bar.addView(tab, WRAP, FULL);
            tabs[i] = tab;
        }
        shell.addView(bar, FULL, dp(compact ? 48 : 54));
        shell.addView(rule(), FULL, 1);
        frame = new FrameLayout(this);
        shell.addView(frame, new LinearLayout.LayoutParams(FULL, 0, 1));
        FrameLayout root = new FrameLayout(this);
        root.addView(shell);
        modal = new FrameLayout(this);
        modal.setClickable(true);
        modal.setFocusable(true);
        modal.setBackgroundColor(0xe60d0d13);
        modal.setVisibility(View.GONE);
        root.addView(modal);
        setContentView(root);
        show(state == null ? 0 : state.getInt("page"));
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("page", page);
        out.putParcelable("pendingTree", pendingTree);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() {
        super.onResume();
        if (starting) {
            starting = false;
            if (task == 0) show(page);
        }
    }

    @Override public void onBackPressed() {
        if (task != 0) {
            if (task == GAME) cancelled.set(true);
        } else if (page != 0) show(0);
        else super.onBackPressed();
    }

    private void show(int index) {
        if (task != 0 || starting) return;
        int scrollY = page == index && frame.getChildCount() > 0
                ? frame.getChildAt(frame.getChildCount() - 1).getScrollY() : 0;
        page = index;
        frame.removeAllViews();
        for (int i = 0; i < tabs.length; ++i) {
            tabs[i].setSelected(i == page);
            tabs[i].setTextColor(i == page ? GOLD : MUTED);
            GradientDrawable line = new GradientDrawable();
            line.setColor(GOLD);
            line.setSize(dp(24), dp(2));
            tabs[i].setCompoundDrawablesWithIntrinsicBounds(null, null, null, i == page ? line : null);
            tabs[i].setCompoundDrawablePadding(dp(4));
            tabs[i].setPadding(tabs[i].getPaddingLeft(), i == page ? dp(6) : 0,
                    tabs[i].getPaddingRight(), 0);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = column();
        scroll.addView(content);
        if (page == 0) {
            frame.addView(new EmberScene(this));
            home(content);
        } else {
            int x = dp(getResources().getConfiguration().screenWidthDp >= 750 ? 42 : 20);
            content.setPadding(x, dp(18), x, dp(32));
            if (page == 1) performance(content);
            if (page == 2) files(content);
            if (page == 3) diagnostics(content);
        }
        frame.addView(scroll);
        if (scrollY > 0) scroll.post(() -> scroll.scrollTo(0, scrollY));
    }

    private void home(LinearLayout body) {
        boolean ready = GamePaths.isGameImported(this);
        boolean compact = getResources().getConfiguration().screenHeightDp < 380;
        int margin = dp(getResources().getConfiguration().screenWidthDp < 660 ? 24 : 44);
        body.setPadding(margin, dp(12), margin, dp(14));
        body.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout label = row();
        View dash = new View(this);
        dash.setBackgroundColor(GOLD);
        label.addView(dash, dp(29), dp(2));
        TextView kicker = text("   HELL’S GATE", 11, GOLD, true);
        kicker.setLetterSpacing(.22f);
        label.addView(kicker);
        body.addView(label);
        gap(body, compact ? 7 : 11);
        TextView title = text("DANTE’S\nINFERNO", compact ? 39 : 47, INK, false);
        title.setTypeface(titleFont);
        title.setLetterSpacing(.048f);
        title.setIncludeFontPadding(false);
        title.setLineSpacing(0, .94f);
        body.addView(title, WRAP, WRAP);
        gap(body, compact ? 6 : 12);
        LinearLayout state = row();
        View led = new View(this);
        led.setBackground(shape(ready ? 0xff81dfaa : GOLD, 0, 5));
        state.addView(led, dp(7), dp(7));
        TextView labelState = text(ready ? "Pronto para jogar" : "Importe a pasta extraída do jogo", 14, MUTED, false);
        labelState.setPadding(dp(9), 0, 0, 0);
        state.addView(labelState);
        body.addView(state);
        if (ready) {
            new Thread(() -> {
                if (SessionReport.read(this).contains("Perda do dispositivo Vulkan")) {
                    runOnUiThread(() -> {
                        labelState.setText("Falha Vulkan anterior. Ver diagnóstico  ›");
                        labelState.setTextColor(GOLD);
                        state.setOnClickListener(v -> show(3));
                    });
                }
            }, "last-driver").start();
        }
        gap(body, compact ? 13 : 19);
        LinearLayout actions = row();
        TextView launch = action(ready ? "▶   Jogar" : "Importar jogo", true, v -> launchGame(false));
        actions.addView(launch, dp(153), dp(52));
        actions.addView(new View(this), dp(10), 1);
        PerformanceProfile profile = PerformanceProfile.read(prefs);
        LinearLayout card = column();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(15), 0, dp(15), 0);
        card.addView(text(profile.title, 14, INK, true));
        card.addView(text(profile.summary(), 12, MUTED, false));
        clickable(card, 0xdd201b1e, 0xff53413b, v -> show(1));
        card.setContentDescription("Alterar perfil. " + profile.title + ". Meta " + profile.summary());
        actions.addView(card, WRAP, dp(52));
        body.addView(actions);
        if (ready) {
            TextView reference = text("Testar padrão oficial   ›", 14, GOLD, true);
            reference.setGravity(Gravity.CENTER_VERTICAL);
            reference.setContentDescription("Jogar em 720p nativo com os ajustes do oficial, sem alterar o perfil salvo");
            reference.setOnClickListener(v -> launchGame(true));
            reference.setBackground(new RippleDrawable(ColorStateList.valueOf(0x32ffab63), null, null));
            body.addView(reference, WRAP, dp(48));
        }
    }

    private void launchGame(boolean reference) {
        if (starting || task != 0) return;
        if (!GamePaths.isGameImported(this)) {
            pick(GAME);
            return;
        }
        try {
            BootPair.prepare(GamePaths.game(this));
        } catch (java.io.IOException error) {
            new AlertDialog.Builder(this).setTitle("Verifique o executável e o TU2")
                    .setMessage(error.getMessage())
                    .setPositiveButton("Trocar XEX", (d, i) -> pick(REPAIR))
                    .setNeutralButton("Reimportar", (d, i) -> pick(GAME))
                    .setNegativeButton("Voltar", null).show();
            return;
        }
        starting = true;
        startActivity(GameLaunch.intent(this, reference));
    }

    private void comparisonRow(LinearLayout body, PerformanceProfile profile, PerformanceProfile[] choices) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        boolean compact = getResources().getConfiguration().screenWidthDp < 680;
        row.addView(text(choices[0].fps() + " FPS", compact ? 12 : 14, MUTED, true), dp(compact ? 54 : 76), WRAP);
        for (PerformanceProfile candidate : choices) {
            if (row.getChildCount() > 1) row.addView(new View(this), dp(compact ? 4 : 8), 1);
            String label = candidate.size.substring(candidate.size.indexOf('x') + 1) + "p";
            boolean selected = candidate == profile && PerformanceProfile.cleanOptions(prefs);
            TextView button = action(label, selected, v -> {
                candidate.applyComparison(prefs);
                show(1);
            });
            button.setContentDescription("Comparar " + label + " a " + candidate.fps() + " FPS");
            button.setSelected(selected);
            if (compact) {
                button.setTextSize(13);
                button.setPadding(dp(2), 0, dp(2), 0);
            }
            row.addView(button, new LinearLayout.LayoutParams(0, FULL, 1));
        }
        body.addView(row, FULL, dp(48));
    }

    private void performance(LinearLayout body) {
        PerformanceProfile profile = PerformanceProfile.read(prefs);
        section(body, "Perfil de execução · " + profile.title + " · " + profile.summary());
        LinearLayout presets = row();
        for (PerformanceProfile p : PerformanceProfile.PRESETS) {
            LinearLayout item = column();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(11), dp(11), dp(9), dp(11));
            boolean selected = profile == p;
            item.setSelected(selected);
            item.addView(text(p.title, 14, selected ? GOLD : INK, true));
            gap(item, 3);
            item.addView(text(p.summary(), 12, MUTED, false));
            clickable(item, selected ? 0xff35231f : CARD, selected ? GOLD : LINE, v -> {
                p.apply(prefs);
                show(1);
            });
            if (presets.getChildCount() > 0) presets.addView(new View(this), dp(8), 1);
            presets.addView(item, flex());
        }
        body.addView(presets);
        hint(body, "Original usa 720p nativo, proporção automática e o driver selecionado. Desliga o contador, a análise avançada e o TU_DEBUG.");
        section(body, "Comparar resoluções");
        comparisonRow(body, profile, PerformanceProfile.COMPARISON);
        gap(body, 7);
        comparisonRow(body, profile, PerformanceProfile.COMPARISON_60);
        hint(body, "Usa os ajustes do perfil Original e mantém o driver. A escolha define a resolução e a meta de FPS.");
        section(body, "Imagem e processamento");
        choice(body, "Resolução interna", "render_size", PerformanceProfile.SIZES,
                new String[]{"640 × 360","800 × 450","960 × 540","1120 × 630","1280 × 720"}, profile.size);
        setting(body, "Meta de quadros", profile.fps() + " FPS", v -> options("Meta de quadros",
                new String[]{"30 FPS","60 FPS"}, profile.lock30 ? 0 : 1,
                i -> prefs.edit().putBoolean("lock_30fps", i == 0).apply()));
        choice(body, "Proporção", "aspect", GamePaths.ASPECT_OPTIONS,
                new String[]{"Automática","16:9","20:9","21:9"}, GamePaths.ASPECT_AUTO);
        choice(body, "Ampliação", "upscaler", GamePaths.UPSCALER_OPTIONS,
                new String[]{"Bilinear","SGSR","SGSR 2 · temporal"}, GamePaths.UPSCALER_OFF);
        if (profile.filter.equals("SGSR")) choice(body, "Nitidez do SGSR", "sgsr_sharpness",
                GamePaths.SHARPNESS_OPTIONS, new String[]{"Suave","Normal","Alta"}, "Normal");
        choice(body, "Threads de compilação Vulkan", PerformanceProfile.workerKey(profile.size), PerformanceProfile.WORKERS,
                new String[]{"Automático","1","2","3","4"}, profile.workers);
        toggle(body, "Contador de FPS no jogo", "show_fps");
        if (profile.lock30) toggle(body, "Preferir tela a 60 Hz ao limitar a 30 FPS", profile.displayKey());
        toggle(body, "Reaproveitar cache Vulkan na primeira execução", "seed_cache");
        hint(body, "Ao reduzir a resolução ou testar outro modo abaixo de 720p, pode copiar o cache do mesmo driver após uma saída pelo menu. Mantém o cache de cada modo separado.");
        section(body, "Driver Vulkan");
        hint(body, "Selecionado para a próxima execução · " + GpuDriver.describe(this));
        LinearLayout drivers = row();
        TextView importDriver = action("Importar driver", false, v -> pick(DRIVER));
        if (GpuDriver.installed(this) == null) {
            drivers.addView(importDriver, FULL, dp(48));
        } else {
            pair(drivers, importDriver, action(GpuDriver.library(this) == null
                    ? "Usar personalizado" : "Usar sistema", false, v -> {
                GpuDriver.useSystem(this, GpuDriver.library(this) != null);
                show(1);
            }));
        }
        body.addView(drivers);
        hint(body, "Use somente bibliotecas ARM64 de origem confiável. O driver do sistema fica disponível para retorno.");
        section(body, "Experimental");
        hint(body, "Estes ajustes podem causar travamentos ou falhas gráficas. Um perfil predefinido desliga todos.");
        if (profile.lock30) {
            toggle(body, "VBlank a 60 Hz com meta de 30 FPS", "vblank60");
            hint(body, "Teste se o jogo fica preso em 15 FPS. Desative se o movimento ou o áudio acelerar.");
        }
        toggle(body, "Agrupar envios Vulkan", "batch");
        toggle(body, "Render passes clássicos", "classic_render_passes");
        toggle(body, "Rastreamento rápido de memória", "protection_shadow");
        if (GpuDriver.library(this) != null) {
            setting(body, "Turnip · TU_DEBUG", prefs.getString("tu_debug", "").isEmpty()
                    ? "Desligado" : prefs.getString("tu_debug",""), v -> editDebug());
        }
    }

    private void files(LinearLayout body) {
        section(body, "Arquivos do jogo");
        hint(body, "Selecione a pasta extraída da sua cópia de Xbox 360 com default.xex. O TU2 separado só é solicitado quando necessário. "
                + "Uma nova importação substitui a pasta anterior e preserva os saves.");
        body.addView(action(GamePaths.isGameImported(this) ? "Substituir pasta do jogo" : "Importar pasta",
                true, v -> pick(GAME)), FULL, dp(48));
        gap(body, 20);
        section(body, "Progresso");
        hint(body, "Para restaurar, escolha uma pasta com o diretório 454108CF. O aplicativo mantém uma cópia dos saves anteriores.");
        LinearLayout saves = row();
        pair(saves, action("Importar saves", false, v -> pick(RESTORE)),
                action("Exportar saves", false, v -> pick(BACKUP)));
        body.addView(saves);
        gap(body, 20);
        section(body, "Hell’s Gate   /   Pixel Code");
        hint(body, "0.8.8 Pixel " + SessionRecord.TEST_NUMBER + "   ·   ARM64   ·   ReXGlue / Xenos Vulkan\nProjeto original de florinp93. Adaptação Android da Pixel Code.");
    }

    private void diagnostics(LinearLayout body) {
        section(body, "Desempenho da partida");
        TextView report = text("Lendo o registro…", 14, INK, false);
        report.setLineSpacing(dp(4), 1);
        report.setBackground(shape(CARD, LINE, 12));
        report.setPadding(dp(16), dp(12), dp(16), dp(12));
        body.addView(report, FULL, WRAP);
        new Thread(() -> {
            String summary = SessionReport.read(this);
            runOnUiThread(() -> report.setText(summary));
        }, "pixel-summary").start();
        gap(body, 10);
        body.addView(action("Exportar diagnóstico ZIP", true, v -> pick(REPORT)), FULL, dp(48));
        if (SessionRecord.hasPrevious(this)) {
            gap(body, 8);
            body.addView(action("Exportar partida anterior", false, v -> pick(PREVIOUS_REPORT)), FULL, dp(48));
        }
        hint(body, "O ZIP reúne os logs do jogo e do Android. Pode conter nomes de arquivos e dados do dispositivo. "
                + "A média usa os intervalos completos registrados pelo jogo.");
        PowerManager power = getSystemService(PowerManager.class);
        String[] levels = {"Normal","Leve","Moderado","Alto","Crítico","Emergência","Desligamento"};
        int level = power == null ? -1 : power.getCurrentThermalStatus();
        section(body, "Dispositivo");
        hint(body, Build.MODEL + "   ·   Android " + Build.VERSION.RELEASE + "   ·   Estado térmico: "
                + (level >= 0 && level < levels.length ? levels[level] : "Indisponível"));
        body.addView(action("Usar diagnóstico leve", false, v -> {
            prefs.edit().putBoolean("gpu_timing", false).putBoolean("profiler", false).apply();
            show(3);
        }), FULL, dp(48));
        toggle(body, "Analisar threads e capturar logcat", "profiler");
        toggle(body, "Medir tempo de GPU por passe", "gpu_timing");
        hint(body, "As duas medições avançadas aumentam a carga. Use-as apenas para investigar problemas.");
    }

    private void editDebug() {
        EditText edit = new EditText(this);
        edit.setSingleLine();
        edit.setText(prefs.getString("tu_debug", ""));
        edit.setHint("Vazio para desativar");
        new AlertDialog.Builder(this).setTitle("Turnip · TU_DEBUG").setView(edit)
                .setPositiveButton("Salvar", (d, i) -> {
                    prefs.edit().putString("tu_debug", edit.getText().toString().replaceAll("\\s", "")).apply();
                    show(1);
                }).setNegativeButton("Cancelar", null).show();
    }

    private void pick(int request) {
        if (task != 0) return;
        Intent i;
        if (request == REPORT || request == PREVIOUS_REPORT) {
            i = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE, "HellsGate-Pixel-" + (request == PREVIOUS_REPORT ? "anterior-" : "") + System.currentTimeMillis() + ".zip");
        } else if (request == DRIVER || request == UPDATE || request == REPAIR) {
            i = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        } else i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(i, request);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null || task != 0) return;
        Uri uri = data.getData();
        if (request == UPDATE) {
            Uri tree = pendingTree;
            pendingTree = null;
            if (tree != null) begin(GAME, tree, uri);
            return;
        }
        if (request == GAME && GamePaths.isGameImported(this)) {
            new AlertDialog.Builder(this).setTitle("Substituir os arquivos do jogo?")
                    .setMessage("Os saves serão mantidos. A cópia atual será substituída se a importação terminar.")
                    .setPositiveButton("Substituir", (d, i) -> begin(request, uri))
                    .setNegativeButton("Cancelar", null).show();
        } else begin(request, uri);
    }

    private void begin(int request, Uri uri) {
        begin(request, uri, null);
    }

    private void begin(int request, Uri uri, Uri update) {
        task = request;
        cancelled.set(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        modal.removeAllViews();
        LinearLayout dialog = column();
        dialog.setGravity(Gravity.CENTER);
        working = text(request == GAME ? "Verificando a pasta…" : "Processando arquivos…", 17, INK, true);
        working.setGravity(Gravity.CENTER);
        dialog.addView(working);
        gap(dialog, 16);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setIndeterminate(true);
        dialog.addView(progress, dp(310), dp(12));
        if (request == GAME) {
            gap(dialog, 14);
            dialog.addView(action("Cancelar importação", false, v -> cancelled.set(true)), dp(210), dp(48));
        }
        modal.addView(dialog);
        modal.setVisibility(View.VISIBLE);
        modal.requestFocus();
        new Thread(() -> {
            try {
                String message;
                switch (request) {
                    case GAME:
                        GameImporter.importTree(this, uri, GamePaths.game(this), (done, total, file) ->
                                runOnUiThread(() -> {
                                    if (total > 0) {
                                        progress.setIndeterminate(false);
                                        progress.setProgress((int) (done * 1000 / total));
                                    }
                                    working.setText(file + "\n" + (done >> 20) + " / " + (total >> 20) + " MB");
                                }), cancelled, update);
                        message = "Jogo importado.";
                        break;
                    case REPAIR:
                        BootPair.replace(GamePaths.game(this), getContentResolver().openInputStream(uri));
                        message = "Assinatura compatível. Toque em Jogar.";
                        break;
                    case RESTORE: message = SaveTransfer.importSaves(this, uri); break;
                    case BACKUP: message = SaveTransfer.exportSaves(this, uri); break;
                    case DRIVER: message = GpuDriver.importFrom(this, uri); break;
                    case REPORT:
                    case PREVIOUS_REPORT:
                        DiagLog.export(this, uri, request == PREVIOUS_REPORT);
                        message = "Diagnóstico exportado.";
                        break;
                    default: throw new IllegalArgumentException("Operação desconhecida.");
                }
                runOnUiThread(() -> finishTask(message, true));
            } catch (GameImporter.MissingUpdate missing) {
                runOnUiThread(() -> {
                    if (isDestroyed() || isFinishing()) return;
                    task = 0;
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    modal.setVisibility(View.GONE);
                    if (cancelled.get()) return;
                    new AlertDialog.Builder(this).setTitle("Adicionar atualização TU2")
                            .setMessage("Encontrei default.xex. Selecione default.xexp ou o ZIP portátil 0.8.8-beta do Hell’s Gate. Não precisa descompactar o ZIP.")
                            .setPositiveButton("Selecionar TU2", (d, i) -> { pendingTree = uri; pick(UPDATE); })
                            .setNegativeButton("Cancelar", null).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> finishTask(e.getMessage() != null ? e.getMessage() : e.toString(), false));
            }
        }, "pixel-transfer").start();
    }

    private void finishTask(String message, boolean success) {
        int completed = task;
        task = 0;
        if (isDestroyed() || isFinishing()) return;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        modal.setVisibility(View.GONE);
        show(success && completed == GAME ? 0 : page);
        if (success || cancelled.get()) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        else new AlertDialog.Builder(this).setTitle("Não foi possível concluir")
                .setMessage(message).setPositiveButton("Fechar", null).show();
    }

    private void choice(LinearLayout body, String title, String key, String[] values, String[] labels, String def) {
        int checked = Math.max(0, java.util.Arrays.asList(values).indexOf(prefs.getString(key, def)));
        setting(body, title, labels[checked], v -> options(title, labels, checked,
                i -> prefs.edit().putString(key, values[i]).apply()));
    }

    private void options(String title, String[] labels, int checked, java.util.function.IntConsumer save) {
        new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(labels, checked, (d, i) -> {
            save.accept(i);
            d.dismiss();
            show(page);
        }).setNegativeButton("Cancelar", null).show();
    }

    private void toggle(LinearLayout parent, String title, String key) {
        Switch control = new Switch(this);
        control.setChecked(prefs.getBoolean(key, key.equals("prefer60") || key.equals("seed_cache")));
        control.setText(title);
        control.setTextSize(15);
        control.setTextColor(INK);
        control.setMinHeight(dp(51));
        control.setOnCheckedChangeListener((v, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            if (key.equals("vblank60") || key.equals("batch") || key.equals("protection_shadow")
                    || key.equals("classic_render_passes") || key.equals("show_fps")) show(page);
        });
        parent.addView(control, FULL, WRAP);
        parent.addView(rule(), FULL, 1);
    }

    private void setting(LinearLayout parent, String title, String value, View.OnClickListener onClick) {
        LinearLayout setting = row();
        setting.setMinimumHeight(dp(51));
        setting.addView(text(title, 15, INK, false), flex());
        TextView field = text(value + "    ›", 14, GOLD, true);
        field.setMaxWidth(dp(215));
        field.setEllipsize(TextUtils.TruncateAt.END);
        field.setSingleLine(true);
        setting.addView(field);
        setting.setOnClickListener(onClick);
        setting.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffab63), null, null));
        parent.addView(setting, FULL, WRAP);
        parent.addView(rule(), FULL, 1);
    }

    private void section(LinearLayout parent, String title) {
        TextView view = text(title, 19, INK, true);
        view.setPadding(0, dp(3), 0, dp(10));
        parent.addView(view);
    }

    private void hint(LinearLayout parent, String value) {
        TextView view = text(value, 14, MUTED, false);
        view.setLineSpacing(dp(2), 1);
        view.setPadding(0, dp(6), 0, dp(14));
        parent.addView(view);
    }

    private TextView action(String title, boolean primary, View.OnClickListener onClick) {
        TextView view = text(title, 15, primary ? 0xff28130b : INK, true);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(8), 0, dp(8), 0);
        clickable(view, primary ? GOLD : CARD, primary ? 0xffffc078 : LINE, onClick);
        return view;
    }

    private void clickable(View view, int bg, int border, View.OnClickListener listener) {
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40ffffff), shape(bg, border, 12), null));
        view.setFocusable(true);
        view.setOnClickListener(listener);
    }

    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private View rule() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        return v;
    }

    private TextView text(String value, float size, int color, boolean medium) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(medium ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return t;
    }

    private void pair(LinearLayout parent, View first, View second) {
        parent.addView(first, new LinearLayout.LayoutParams(0, dp(48), 1));
        parent.addView(new View(this), dp(10), 1);
        parent.addView(second, new LinearLayout.LayoutParams(0, dp(48), 1));
    }

    private int dp(float value) { return Math.round(value * density); }
    private void gap(LinearLayout parent, int height) { parent.addView(new View(this), 1, dp(height)); }
    private LinearLayout.LayoutParams flex() { return new LinearLayout.LayoutParams(0, WRAP, 1); }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private final class Mark extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        Mark() { super(LauncherActivity.this); setContentDescription("Pixel Code"); }
        @Override protected void onDraw(Canvas c) {
            int[] rows = {30, 17, 21, 17, 30, 16};
            float u = getWidth() / 6f;
            for (int y = 0; y < rows.length; ++y) {
                for (int x = 0; x < 5; ++x) {
                    if ((rows[y] & (16 >> x)) == 0) continue;
                    ink.setColor(y == 2 && x == 2 ? INK : GOLD);
                    c.drawRect(x * u, y * u, (x + 1) * u - .8f, (y + 1) * u - .8f, ink);
                }
            }
        }
    }
}
