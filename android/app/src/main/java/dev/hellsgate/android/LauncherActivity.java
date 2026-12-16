package dev.hellsgate.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Launcher "Nove Círculos": identidade visual do Inferno (pedra, brasa e
 * dourado), perfis de um toque e motion de entrada, preservando todas as
 * preferências e fluxos do launcher original.
 */
public class LauncherActivity extends Activity {
    private static final int REQUEST_PICK_FOLDER = 1;
    private static final int REQUEST_IMPORT_SAVES = 2;
    private static final int REQUEST_EXPORT_SAVES = 3;
    private static final int REQUEST_IMPORT_DRIVER = 4;

    private static final int EMBER = Color.rgb(255, 106, 0);
    private static final int EMBER_DARK = Color.rgb(140, 28, 0);
    private static final int GOLD = Color.rgb(212, 175, 55);
    private static final int PARCHMENT = Color.rgb(245, 230, 200);
    private static final int ASH = Color.rgb(180, 168, 152);
    private static final int CARD = Color.argb(215, 26, 16, 12);

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    private TextView status;
    private ProgressBar progressBar;
    private Button importButton;
    private Button playButton;
    private Button cancelButton;
    private Button importSavesButton;
    private Button exportSavesButton;
    private TextView driverLabel;
    private volatile boolean importing;
    private ScrollView panel;
    private Typeface displayFont;
    private View home;
    private int stagger;

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable cardBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), Color.argb(120, 212, 175, 55));
        return bg;
    }

    private GradientDrawable emberBackground() {
        GradientDrawable bg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{EMBER_DARK, EMBER, Color.rgb(255, 160, 40)});
        bg.setCornerRadius(dp(16));
        return bg;
    }

    /** Entrada escalonada: sobe e aparece, como brasas subindo. */
    private void enter(View view) {
        view.setAlpha(0f);
        view.setTranslationY(dp(28));
        view.animate().alpha(1f).translationY(0f)
                .setDuration(520)
                .setStartDelay(70L * stagger++)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    private TextView label(String text, float size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            if (displayFont == null) {
                try {
                    displayFont = Typeface.createFromAsset(getAssets(), "Cinzel-Bold.ttf");
                } catch (Exception ignored) {
                    displayFont = Typeface.SERIF;
                }
            }
            view.setTypeface(displayFont, Typeface.BOLD);
        }
        return view;
    }

    private Button actionButton(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(primary ? Color.WHITE : PARCHMENT);
        button.setTextSize(primary ? 20 : 15);
        button.setAllCaps(false);
        if (displayFont == null) {
            try {
                displayFont = Typeface.createFromAsset(getAssets(), "Cinzel-Bold.ttf");
            } catch (Exception ignored) {
                displayFont = Typeface.SERIF;
            }
        }
        button.setTypeface(displayFont, Typeface.BOLD);
        button.setBackground(primary ? emberBackground() : cardBackground());
        button.setPadding(dp(18), dp(12), dp(18), dp(12));
        button.setStateListAnimator(null);
        return button;
    }

    private LinearLayout card(LinearLayout root, String circle, String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBackground());
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, dp(8), 0, dp(8));
        root.addView(card, params);
        card.addView(label(circle, 12, GOLD, true));
        card.addView(label(title, 19, PARCHMENT, true));
        enter(card);
        return card;
    }

    private CheckBox check(LinearLayout parent, String text, String key, boolean def) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextColor(PARCHMENT);
        box.setButtonTintList(android.content.res.ColorStateList.valueOf(EMBER));
        box.setChecked(GamePaths.prefs(this).getBoolean(key, def));
        box.setOnCheckedChangeListener((b, on) ->
                GamePaths.prefs(this).edit().putBoolean(key, on).apply());
        parent.addView(box);
        return box;
    }

    private void applyProfile(String name) {
        android.content.SharedPreferences.Editor edit = GamePaths.prefs(this).edit();
        if ("edge".equals(name)) {
            edit.putBoolean("lock_30fps", true).putBoolean("show_fps", true)
                    .putString("upscaler", "SGSR").putString("aspect", GamePaths.ASPECT_AUTO)
                    .putBoolean("classic_render_passes", false)
                    .putBoolean("protection_shadow", false);
            status.setText("Perfil Edge 30 Ultra aplicado: 30 FPS travado, SGSR e contador de FPS.");
        } else if ("quality".equals(name)) {
            edit.putBoolean("lock_30fps", false).putBoolean("show_fps", false)
                    .putString("upscaler", "SGSR 2")
                    .putBoolean("classic_render_passes", false)
                    .putBoolean("protection_shadow", false);
            status.setText("Perfil Qualidade aplicado: sem trava de FPS e SGSR 2.");
        } else {
            edit.putBoolean("lock_30fps", false).putBoolean("show_fps", true)
                    .putString("upscaler", "SGSR")
                    .putBoolean("classic_render_passes", true)
                    .putBoolean("protection_shadow", false);
            status.setText("Perfil Experimental aplicado: passes rápidos ligados. "
                    + "Se travar ou colorir errado, volte ao perfil Edge 30 Ultra.");
        }
        edit.apply();
        recreate();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        stagger = 0;

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);

        // Arte de fundo em tela cheia (assets/launcher_bg.jpg), com véu escuro.
        try {
            ImageView bg = new ImageView(this);
            bg.setImageBitmap(android.graphics.BitmapFactory.decodeStream(
                    getAssets().open("launcher_bg.jpg")));
            bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(bg, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT));
            // Zoom lento contínuo (Ken Burns) para o fundo respirar.
            bg.animate().scaleX(1.08f).scaleY(1.08f).setDuration(24000)
                    .setInterpolator(new android.view.animation.LinearInterpolator())
                    .start();
        } catch (Exception ignored) {
            GradientDrawable sky = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{Color.rgb(10, 5, 4), Color.rgb(43, 12, 4), Color.rgb(12, 6, 5)});
            frame.setBackground(sky);
        }
        View veil = new View(this);
        veil.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.argb(190, 0, 0, 0), Color.argb(70, 0, 0, 0),
                        Color.argb(150, 0, 0, 0)}));
        frame.addView(veil, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Tela inicial: título e JOGAR à esquerda, menu à direita.
        LinearLayout homeLayout = new LinearLayout(this);
        homeLayout.setOrientation(LinearLayout.HORIZONTAL);
        homeLayout.setPadding(dp(36), dp(28), dp(36), dp(28));
        home = homeLayout;
        frame.addView(homeLayout, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        homeLayout.addView(left, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1.25f));

        TextView kicker = label("DANTE'S INFERNO · PORT ANDROID", 12, GOLD, true);
        left.addView(kicker);
        enter(kicker);

        TextView title = label("HELL'S\nGATE", 72, Color.rgb(232, 197, 120), true);
        title.setLineSpacing(0, 0.95f);
        title.setShadowLayer(dp(8), 0, dp(3), Color.argb(220, 255, 80, 0));
        title.setLetterSpacing(0.04f);
        left.addView(title);
        enter(title);

        TextView subtitle = label("— ABANDONAI TODA A ESPERANÇA —", 13, GOLD, true);
        left.addView(subtitle);
        enter(subtitle);

        status = label("", 14, Color.WHITE, false);
        status.setPadding(0, dp(12), 0, dp(4));
        left.addView(status);
        enter(status);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(1000);
        progressBar.setVisibility(View.GONE);
        progressBar.setProgressTintList(
                android.content.res.ColorStateList.valueOf(EMBER));
        left.addView(progressBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        playButton = actionButton("▶   JOGAR", false);
        playButton.setTextSize(30);
        playButton.setTextColor(Color.rgb(255, 205, 110));
        GradientDrawable playBg = new GradientDrawable();
        playBg.setColor(Color.argb(140, 20, 8, 2));
        playBg.setCornerRadius(dp(10));
        playBg.setStroke(dp(2), Color.rgb(255, 140, 30));
        playButton.setBackground(playBg);
        playButton.setOnClickListener(v -> {
            v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90)
                    .withEndAction(() -> startActivity(
                            new Intent(this, HellsGateActivity.class))).start();
        });
        LinearLayout.LayoutParams playParams = new LinearLayout.LayoutParams(
                dp(340), dp(72));
        playParams.setMargins(0, dp(14), 0, dp(4));
        left.addView(playButton, playParams);
        enter(playButton);
        playButton.animate().scaleX(1.02f).scaleY(1.02f).setDuration(1100)
                .setStartDelay(900).withEndAction(new Runnable() {
                    @Override public void run() {
                        playButton.animate().scaleX(1f).scaleY(1f).setDuration(1100)
                                .withEndAction(() -> playButton.animate()
                                        .scaleX(1.02f).scaleY(1.02f).setDuration(1100)
                                        .withEndAction(this).start()).start();
                    }
                }).start();

        // Menu da direita: cada item abre o painel de ajustes.
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setGravity(Gravity.CENTER_VERTICAL);
        homeLayout.addView(menu, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        String[][] menuDefs = {
                {"⬇", "Importar jogo", "Pasta extraída · default.xex"},
                {"▦", "Driver GPU", "Turnip / Adreno"},
                {"▤", "Saves", "Gerenciar progresso"},
                {"⚙", "Configurações", "Gráficos e desempenho"}};
        for (String[] def : menuDefs) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(18), dp(10), dp(18), dp(10));
            GradientDrawable itemBg = new GradientDrawable();
            itemBg.setColor(Color.argb(165, 12, 7, 5));
            itemBg.setCornerRadius(dp(16));
            itemBg.setStroke(dp(1), Color.argb(140, 212, 175, 55));
            item.setBackground(itemBg);
            item.setClickable(true);
            item.setFocusable(true);
            item.setOnClickListener(v -> showPanel(true));

            TextView icon = label(def[0], 22, GOLD, true);
            icon.setGravity(Gravity.CENTER);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Color.argb(90, 60, 35, 10));
            circle.setStroke(dp(1), Color.argb(160, 212, 175, 55));
            icon.setBackground(circle);
            item.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));

            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(16), 0, 0, 0);
            texts.addView(label(def[1], 21, PARCHMENT, true));
            texts.addView(label(def[2], 13, ASH, false));
            item.addView(texts, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            item.addView(label("›", 28, GOLD, true));

            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(82));
            mp.setMargins(dp(24), dp(7), 0, dp(7));
            menu.addView(item, mp);
            enter(item);
        }

        // HUD superior direito: FPS da tela, temperatura e bateria reais.
        TextView hud = label("", 14, PARCHMENT, true);
        try {
            android.content.Intent battery = registerReceiver(null,
                    new android.content.IntentFilter(
                            android.content.Intent.ACTION_BATTERY_CHANGED));
            int level = battery.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
            int temp = battery.getIntExtra(
                    android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10;
            int hz = Math.round(getWindowManager().getDefaultDisplay().getRefreshRate());
            hud.setText("● " + hz + " FPS    🌡 " + temp + "°C    🔋 " + level + "%");
        } catch (Exception ignored) {
            hud.setText("");
        }
        GradientDrawable hudBg = new GradientDrawable();
        hudBg.setColor(Color.argb(165, 12, 7, 5));
        hudBg.setCornerRadius(dp(28));
        hudBg.setStroke(dp(1), Color.argb(140, 212, 175, 55));
        hud.setBackground(hudBg);
        hud.setPadding(dp(20), dp(10), dp(20), dp(10));
        FrameLayout.LayoutParams hudParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        hudParams.setMargins(0, dp(18), dp(28), 0);
        frame.addView(hud, hudParams);
        enter(hud);

        TextView version = label("v0.8.8-beta · Hell's Gate fan port", 11, ASH, false);
        FrameLayout.LayoutParams versionParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        versionParams.setMargins(0, 0, dp(28), dp(14));
        frame.addView(version, versionParams);

        // Painel de ajustes (cartões), oculto até tocar num item do menu.
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(20), dp(22), dp(26));
        root.setBackgroundColor(Color.argb(235, 8, 4, 3));
        Button back = actionButton("‹  Voltar", false);
        back.setOnClickListener(v -> showPanel(false));
        root.addView(back, new LinearLayout.LayoutParams(dp(180),
                LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout profiles = card(root, "I · LIMBO", "Perfis de um toque");
        LinearLayout profileRow = new LinearLayout(this);
        profileRow.setOrientation(LinearLayout.HORIZONTAL);
        String[][] profileDefs = {
                {"Edge 30 Ultra", "edge"}, {"Qualidade", "quality"},
                {"Experimental", "experimental"}};
        for (String[] def : profileDefs) {
            Button b = actionButton(def[0], false);
            b.setTextSize(13);
            b.setOnClickListener(v -> applyProfile(def[1]));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            bp.setMargins(dp(3), dp(8), dp(3), 0);
            profileRow.addView(b, bp);
        }
        profiles.addView(profileRow);
        profiles.addView(label("Edge 30 Ultra: estabilidade e temperatura. "
                + "Experimental: velocidade, com risco de artefato.", 12, ASH, false));

        LinearLayout game = card(root, "II · LUXÚRIA", "O jogo");
        game.addView(label("Traga sua própria cópia: extraia a imagem do disco de Xbox 360 "
                + "no PC, copie a pasta para o celular e importe a pasta que contém "
                + "default.xex e default.xexp.", 13, ASH, false));
        importButton = actionButton("Importar pasta do jogo", false);
        importButton.setOnClickListener(v -> pickFolder());
        game.addView(importButton);
        cancelButton = actionButton("Cancelar importação", false);
        cancelButton.setVisibility(View.GONE);
        cancelButton.setOnClickListener(v -> cancelled.set(true));
        game.addView(cancelButton);

        LinearLayout video = card(root, "III · GULA", "Vídeo e desempenho");
        check(video, "Mostrar contador de FPS no jogo", "show_fps", false);
        check(video, "Travar em 30 FPS (mais estável e frio; menus mais lentos)",
                "lock_30fps", false);
        addChoice(video, "Proporção de tela (mais larga que 16:9 amplia a visão)",
                "aspect", GamePaths.ASPECT_OPTIONS, GamePaths.ASPECT_AUTO);
        addChoice(video, "Upscaler (SGSR 2 é temporal; SGSR é mais nítido)",
                "upscaler", GamePaths.UPSCALER_OPTIONS, GamePaths.UPSCALER_OFF);
        addChoice(video, "Nitidez do SGSR", "sgsr_sharpness",
                GamePaths.SHARPNESS_OPTIONS, GamePaths.SHARPNESS_DEFAULT);

        LinearLayout driver = card(root, "IV · AVAREZA", "Driver de GPU");
        driverLabel = label("", 13, PARCHMENT, false);
        driver.addView(driverLabel);
        LinearLayout driverRow = new LinearLayout(this);
        driverRow.setOrientation(LinearLayout.HORIZONTAL);
        Button importDriverButton = actionButton("Importar driver (.zip)", false);
        importDriverButton.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_IMPORT_DRIVER);
        });
        driverRow.addView(importDriverButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button systemDriverButton = actionButton("Usar driver do sistema", false);
        systemDriverButton.setOnClickListener(v -> {
            GpuDriver.useSystem(this);
            updateDriverLabel();
            refresh();
        });
        driverRow.addView(systemDriverButton, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        driver.addView(driverRow);
        updateDriverLabel();

        driver.addView(label("Flags de depuração do Turnip (TU_DEBUG, só driver "
                + "customizado; ex.: sysmem, nolrz, noubwc, syncdraw; separadas por "
                + "vírgula; vazio para nenhuma)", 12, ASH, false));
        EditText tuDebugField = new EditText(this);
        tuDebugField.setSingleLine(true);
        tuDebugField.setTextColor(PARCHMENT);
        tuDebugField.setHint("nenhuma");
        tuDebugField.setHintTextColor(Color.DKGRAY);
        tuDebugField.setText(GamePaths.prefs(this).getString("tu_debug", ""));
        tuDebugField.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                GamePaths.prefs(LauncherActivity.this).edit()
                        .putString("tu_debug", s.toString().replaceAll("\\s", "")).apply();
            }
        });
        driver.addView(tuDebugField);

        LinearLayout experimental = card(root, "V · IRA", "Experimental");
        check(experimental, "Renderização rápida (passes clássicos; pode colorir "
                + "errado ou travar)", "classic_render_passes", false);
        check(experimental, "Rastreamento rápido de memória (ganho grande, mas "
                + "causa artefatos gráficos)", "protection_shadow", false);

        LinearLayout saves = card(root, "VI · HERESIA", "Saves e diagnóstico");
        importSavesButton = actionButton("Importar saves", false);
        importSavesButton.setOnClickListener(v -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQUEST_IMPORT_SAVES));
        saves.addView(importSavesButton);
        exportSavesButton = actionButton("Exportar saves (backup)", false);
        exportSavesButton.setOnClickListener(v -> startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQUEST_EXPORT_SAVES));
        saves.addView(exportSavesButton);
        check(saves, "Diagnóstico: perfilar threads lentas (só para relatos de bug)",
                "profiler", false);
        check(saves, "Diagnóstico: registrar tempo de GPU por passe (só para "
                + "relatos de bug)", "gpu_timing", false);
        saves.addView(label("Arquivo de log: " + DiagLog.displayPath, 12, ASH, false));

        panel = new ScrollView(this);
        panel.setFillViewport(true);
        panel.addView(root);
        panel.setVisibility(View.GONE);
        frame.addView(panel, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        // Portão de abertura: véu escuro que se dissipa revelando o launcher.
        View gate = new View(this);
        gate.setBackgroundColor(Color.BLACK);
        gate.setOnClickListener(v -> gate.animate().alpha(0f).setDuration(150)
                .withEndAction(() -> frame.removeView(gate)).start());
        frame.addView(gate, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        gate.animate().alpha(0f).setDuration(700).setStartDelay(250)
                .withEndAction(() -> frame.removeView(gate)).start();

        setContentView(frame);
        refresh();
    }

    private void showPanel(boolean show) {
        if (show) {
            panel.setVisibility(View.VISIBLE);
            panel.setAlpha(0f);
            panel.setTranslationX(dp(60));
            panel.animate().alpha(1f).translationX(0f).setDuration(320)
                    .setInterpolator(new DecelerateInterpolator()).start();
            home.setVisibility(View.GONE);
        } else {
            panel.setVisibility(View.GONE);
            home.setVisibility(View.VISIBLE);
            home.setAlpha(0f);
            home.animate().alpha(1f).setDuration(280).start();
        }
    }

    @Override
    public void onBackPressed() {
        if (panel != null && panel.getVisibility() == View.VISIBLE) {
            showPanel(false);
        } else {
            super.onBackPressed();
        }
    }

    private void refresh() {
        boolean ready = GamePaths.isGameImported(this);
        playButton.setEnabled(ready && !importing);
        importButton.setEnabled(!importing);
        importSavesButton.setEnabled(!importing);
        exportSavesButton.setEnabled(!importing);
        if (!importing) {
            String text = ready ? "Jogo importado. Pronto para jogar." : "Nenhum jogo importado ainda.";
            if (GpuDriver.lastRunLostDevice(this)) {
                text += "\nA última execução travou: o driver de GPU (" + GpuDriver.describe(this)
                        + ") travou a GPU. Se acontecer de novo, toque em Usar driver do sistema.";
            }
            status.setText(text);
        }
    }

    /** A label and a row of radio buttons stored as the string preference {@code key}. */
    private void addChoice(LinearLayout root, String label, String key, String[] options,
            String defaultOption) {
        TextView labelView = new TextView(this);
        labelView.setText(label);
        labelView.setTextColor(PARCHMENT);
        labelView.setPadding(0, dp(10), 0, 0);
        root.addView(labelView);

        android.widget.RadioGroup group = new android.widget.RadioGroup(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        String current = GamePaths.prefs(this).getString(key, defaultOption);
        for (String option : options) {
            android.widget.RadioButton button = new android.widget.RadioButton(this);
            button.setText(option);
            button.setTextColor(PARCHMENT);
            button.setButtonTintList(android.content.res.ColorStateList.valueOf(EMBER));
            button.setId(View.generateViewId());
            group.addView(button);
            if (option.equals(current)) button.setChecked(true);
            button.setOnCheckedChangeListener((b, on) -> {
                if (on) GamePaths.prefs(this).edit().putString(key, option).apply();
            });
        }
        root.addView(group);
    }

    private void updateDriverLabel() {
        driverLabel.setText("Driver de GPU: " + GpuDriver.describe(this)
                + "\n(Turnip é o driver aberto da Mesa para Adreno: importe o .zip para testar. "
                + "Se o jogo não abrir ou desenhar errado, toque em Usar driver do sistema.)");
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(intent, REQUEST_PICK_FOLDER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == REQUEST_PICK_FOLDER) {
            startImport(data.getData());
        } else if (requestCode == REQUEST_IMPORT_DRIVER) {
            final Uri file = data.getData();
            status.setText("Importando driver de GPU...");
            new Thread(() -> {
                String msg;
                try {
                    msg = GpuDriver.importFrom(this, file);
                } catch (Exception e) {
                    msg = "Falha ao importar driver: "
                            + (e.getMessage() != null ? e.getMessage() : e.toString());
                }
                DiagLog.line("GPU driver: " + msg);
                final String m = msg;
                ui.post(() -> {
                    status.setText(m);
                    updateDriverLabel();
                });
            }, "driver-import").start();
        } else if (requestCode == REQUEST_IMPORT_SAVES || requestCode == REQUEST_EXPORT_SAVES) {
            final boolean export = requestCode == REQUEST_EXPORT_SAVES;
            final Uri tree = data.getData();
            status.setText(export ? "Exportando saves..." : "Importando saves...");
            new Thread(() -> {
                String msg;
                try {
                    msg = export ? SaveTransfer.exportSaves(this, tree)
                                 : SaveTransfer.importSaves(this, tree);
                } catch (Exception e) {
                    msg = (export ? "Falha ao exportar: " : "Falha ao importar: ")
                            + (e.getMessage() != null ? e.getMessage() : e.toString());
                }
                DiagLog.line("Saves: " + msg);
                final String m = msg;
                ui.post(() -> status.setText(m));
            }, "save-transfer").start();
        }
    }

    private void startImport(Uri treeUri) {
        importing = true;
        cancelled.set(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        cancelButton.setVisibility(View.VISIBLE);
        status.setText("Analisando pasta...");
        refresh();

        final File destination = GamePaths.game(this);
        new Thread(() -> {
            String result;
            try {
                GameImporter.importTree(this, treeUri, destination,
                        (copied, total, file) -> ui.post(() -> {
                            if (total > 0) {
                                progressBar.setProgress((int) (copied * 1000 / total));
                            }
                            status.setText(String.format("Copiando %s\n%d / %d MB", file,
                                    copied >> 20, total >> 20));
                        }),
                        cancelled);
                result = null;
            } catch (Exception e) {
                result = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final String error = result;
            ui.post(() -> {
                importing = false;
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                progressBar.setVisibility(View.GONE);
                cancelButton.setVisibility(View.GONE);
                refresh();
                if (error != null) {
                    status.setText("Falha na importação: " + error);
                }
            });
        }, "game-import").start();
    }
}
