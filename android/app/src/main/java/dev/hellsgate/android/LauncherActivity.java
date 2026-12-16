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
    private static final int BG = 0xff110c09, CARD = 0xff241812, LINE = 0xff62422b;
    private static final int INK = 0xfffff2df, MUTED = 0xffc4b5ac, GOLD = 0xffecaf66;
    private static final int FULL = -1, WRAP = -2;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final TextView[] tabs = new TextView[4];
    private FrameLayout frame, modal;
    private ProgressBar progress;
    private TextView working;
    private SharedPreferences prefs;
    Typeface titleFont;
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

        FrameLayout root=new FrameLayout(this);
        frame=new FrameLayout(this);
        modal=new FrameLayout(this);
        modal.setVisibility(View.GONE);
        modal.setClickable(true);
        modal.setBackgroundColor(0xf0100805);
        root.addView(frame);root.addView(modal);
        ambient=new InfernalAudio(this);
        setContentView(root);
        show(state==null?0:state.getInt("page"));
        if(state==null&&gate!=null)gate.post(()->{if(gate!=null&&!starting)gate.transition(null);});
    }
    EmberScene gate;
    private InfernalBackdrop atmosphere;
    private InfernalAudio ambient;
    private boolean resumed;
    private void syncAtmosphere(){
        boolean active=resumed&&hasWindowFocus()&&!starting&&task==0;
        if(atmosphere!=null)atmosphere.running(active);
        if(gate!=null)gate.running(active);
        if(ambient!=null)ambient.running(active&&prefs.getBoolean("ambient_sound_v15",false));
    }
    protected void onSaveInstanceState(Bundle b){
        b.putInt("page",page);b.putParcelable("pendingTree",pendingTree);super.onSaveInstanceState(b);
    }
    protected void onResume(){
        super.onResume();
        resumed=true;
        if(starting){starting=false;show(0);}
        if(gate!=null)gate.running(hasWindowFocus());
        syncAtmosphere();
    }
    protected void onPause(){
        resumed=false;syncAtmosphere();
        if(gate!=null){gate.running(false);if(!starting||gate.anim!=null)gate.reset();}
        super.onPause();
    }
    protected void onStop(){
        if(starting&&gate!=null){frame.removeAllViews();gate=null;}
        super.onStop();
    }
    @Override protected void onDestroy(){
        if(ambient!=null)ambient.close();
        super.onDestroy();
    }
    public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);
        if(focus)getWindow().getDecorView().setSystemUiVisibility(5894);
        if(gate!=null)gate.running(focus&&resumed&&!starting);
        syncAtmosphere();
    }
    public void onBackPressed(){
        if(starting)return;
        if(task!=0){if(task==GAME)cancelled.set(true);}
        else if(page!=0)show(page>=6?1:0);
        else super.onBackPressed();
    }
    public boolean dispatchKeyEvent(android.view.KeyEvent e){
        int k=e.getKeyCode();
        if(k==96||k==97||k==23||k==66||k==108){
            if(e.getAction()==0&&e.getRepeatCount()==0&&!starting){
                if(gate!=null&&gate.anim!=null)gate.anim.end();
                else if(k==97)onBackPressed();
                else if(task!=0)return true;
                else if(frame.findFocus()!=null&&frame.findFocus().isClickable())frame.findFocus().performClick();
                else frame.requestFocus(View.FOCUS_DOWN);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    void show(int index){
        if(task!=0||starting)return;
        int offset=index==page&&scroll!=null?scroll.getScrollY():0;
        boolean changed=index!=page;
        frame.removeAllViews();gate=null;atmosphere=null;scroll=null;page=index;
        if(page==0){home();syncAtmosphere();return;}
        atmosphere=new InfernalBackdrop(this,page);
        frame.addView(atmosphere,new FrameLayout.LayoutParams(FULL,FULL));
        String[] titles={"","Configurações","Importar jogo","Diagnóstico","Driver GPU","Saves","Limbo · Vídeo","Ira · Desempenho","Heresia · Experimental"};
        LinearLayout panel=column();
        panel.setBackgroundColor(0x30110c09);
        int margin=dp(24);
        LinearLayout head=row();
        head.setPadding(margin,0,margin,0);
        head.setBackground(shape(0xd91b100b,0x995c3822,0));
        head.addView(action("‹ Voltar",false,v->onBackPressed()),dp(90),dp(42));
        TextView label=text(titles[page],18,INK,false);label.setTypeface(titleFont);label.setGravity(Gravity.CENTER);
        head.addView(label,flex());head.addView(text("PIXEL CODE",12,GOLD,true),dp(90),WRAP);
        panel.addView(head,FULL,dp(56));panel.addView(rule(),FULL,1);
        ScrollView sc=new ScrollView(this);scroll=sc;
        LinearLayout body=column();body.setPadding(margin,dp(14),margin,dp(28));sc.addView(body);
        panel.addView(sc);frame.addView(panel);
        syncAtmosphere();
        if(changed&&atmosphere.motion()){
            panel.setAlpha(.25f);panel.setTranslationX(dp(12));
            panel.animate().alpha(1f).translationX(0f).setDuration(240).start();
            atmosphere.flare();
        }
        switch(page){
            case 1:config(body);break;
            case 2:files(body);break;
            case 3:diagnostics(body);break;
            case 4:drivers(body);break;
            case 5:saves(body);break;
            default:performance(body);
        }
        if(offset>0)sc.post(()->sc.scrollTo(0,offset));
    }
    ScrollView scroll;
    TextView button(String name, float size, View.OnClickListener action){
        TextView v=text(name,size,INK,true);
        v.setGravity(Gravity.CENTER);v.setSingleLine();
        v.setAutoSizeTextTypeUniformWithConfiguration(8,(int)size,1,2);
        v.setFocusable(true);v.setOnClickListener(b->{feedback(b);action.onClick(b);});
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44ffaa66),null,null));
        return v;
    }
    void feedback(View v){if(prefs.getBoolean("haptics",true))v.performHapticFeedback(1);}
    void home(){
        EmberScene g=new EmberScene(this);gate=g;frame.addView(g);
        boolean ready=GamePaths.isGameImported(this);
        g.play=button("▶   Jogar",30,v->{if(ready)launchGame(false);else show(2);});
        g.play.setTypeface(titleFont);g.play.setAllCaps(true);g.play.setTextColor(0xffffd994);
        g.place(g.play,.148f,.658f,.276f,.124f);
        PerformanceProfile profile=PerformanceProfile.read(prefs);
        g.place(button(ready?profile.title+"   ·   "+profile.summary():"Importe o jogo para começar",12,v->show(ready?1:2)),.11f,.79f,.35f,.10f);
        String[] names={"Importar jogo","Driver GPU","Saves","Configurações"};
        String[] sub={ready?"Gerenciar instalação":"Pasta extraída · Xbox 360",GpuDriver.describe(this).split(" Vulkan")[0],"Gerenciar progresso","Vídeo e desempenho"};
        String[] icons={"⇩","▣","▤","⚙"};
        int[] links={2,4,5,1};
        for(int i=0;i<4;i++){
            LinearLayout card=row();int link=links[i];
            InfernalIcon icon=new InfernalIcon(this,i);icon.setContentDescription(icons[i]);
            card.addView(icon,new LinearLayout.LayoutParams(0,FULL,.235f));
            LinearLayout info=column();info.setGravity(Gravity.CENTER_VERTICAL);
            TextView name=text(names[i],16,INK,false);name.setTypeface(Typeface.SERIF);
            name.setSingleLine();name.setAutoSizeTextTypeUniformWithConfiguration(10,16,1,2);
            TextView note=text(sub[i],11,MUTED,false);note.setSingleLine();note.setEllipsize(TextUtils.TruncateAt.END);
            info.addView(name);info.addView(note);
            card.addView(info,new LinearLayout.LayoutParams(0,FULL,.65f));
            card.addView(text("›",24,GOLD,false),new LinearLayout.LayoutParams(0,WRAP,.115f));
            clickable(card,0xdc190f0c,0xaa99653c,v->show(link));
            g.cards[i]=card;g.place(card,.692f,.196f+.166f*i,.273f,.142f);
        }
        g.stats=button("Diagnóstico",13,v->show(3));
        g.stats.setContentDescription("Diagnóstico · FPS da última partida e bateria atual");
        g.stats.setBackground(shape(0xdb100907,0xff82562f,30));
        g.place(g.stats,.70f,.04f,.265f,.1f);
        g.place(button("Diagnóstico",13,v->show(3)),.018f,.881f,.16f,.11f);
        if(ready)g.place(button("Testar padrão oficial   ›",12,v->launchGame(true)),.75f,.88f,.23f,.11f);
        new Thread(()->{
            String report=SessionReport.read(this);
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("Média (?:estimada de )?([0-9.,]+) FPS").matcher(report);
            String avg=m.find()?m.group(1):"—";
            String data=SessionRecord.battery(this);
            runOnUiThread(()->{if(gate==g)g.stats.setText(avg+" FPS méd.    │    "+data);});
        }).start();
        if(hasWindowFocus())g.running(true);
        if(!g.isInTouchMode())g.play.requestFocus();
    }
    void config(LinearLayout body){
        LinearLayout groups=row();
        String[] names={"Limbo","Ira","Heresia"},details={"Vídeo","Desempenho","Experimental"},numbers={"I","V","VI"};
        for(int i=0;i<3;i++){
            int target=6+i;
            LinearLayout box=row();box.setPadding(dp(9),0,dp(6),0);
            TextView badge=text(numbers[i],19,GOLD,false);badge.setTypeface(titleFont);
            badge.setGravity(Gravity.CENTER);badge.setBackground(shape(0xff482310,GOLD,40));
            box.addView(badge,dp(46),dp(46));
            LinearLayout titles=column();titles.setPadding(dp(9),0,0,0);
            TextView name=text(names[i],17,INK,true);name.setTypeface(titleFont);
            titles.addView(name);titles.addView(text(details[i],12,GOLD,false));box.addView(titles,flex());
            clickable(box,CARD,LINE,v->show(target));
            if(i>0)groups.addView(new View(this),dp(8),1);
            groups.addView(box,new LinearLayout.LayoutParams(0,dp(77),1));
        }
        body.addView(groups);gap(body,14);
        PerformanceProfile profile=PerformanceProfile.read(prefs);
        section(body,"Perfil   ·   "+profile.title+"   ·   "+profile.summary());
        LinearLayout quick=row();
        String[] presets={"Edge 30 Ultra","Qualidade","Experimental"};
        String[] subtitles={"540p · 30 FPS\nSistema · SGSR","720p · 30 FPS\nDriver atual · SGSR","540p · 60 FPS\nTurnip · Passes rápidos"};
        for(int i=0;i<3;i++){
            int which=i;
            LinearLayout box=column();box.setPadding(dp(11),dp(9),dp(8),dp(9));
            box.addView(text(presets[i],15,INK,true));box.addView(text(subtitles[i],12,MUTED,false));
            clickable(box,profile.title.equals(presets[i])?0xff462612:CARD,profile.title.equals(presets[i])?GOLD:LINE,v->{
                if(PerformanceProfile.quick(this,which))show(1);
                else new AlertDialog.Builder(this).setTitle("Turnip necessário").setMessage("Importe um driver Turnip identificado. O perfil atual foi mantido.")
                    .setPositiveButton("Driver GPU",(d,k)->show(4)).setNegativeButton("Voltar",null).show();
            });
            if(i>0)quick.addView(new View(this),dp(8),1);
            quick.addView(box,flex());
        }
        body.addView(quick);gap(body,9);
        toggle(body,"Animações e inclinação","motion");toggle(body,"Resposta tátil","haptics");
        toggle(body,"Ambiência sonora do launcher","ambient_sound_v15");
        toggle(body,"Ícones de ações nos controles","touch_action_icons");
        section(body,"Áudio do jogo");
        choice(body,"Saída SDL","game_audio_backend",new String[]{"auto","AAudio","openslES"},
                new String[]{"Automática (original)","AAudio (teste)","OpenSL ES (teste)"},"auto");
        choice(body,"Fila de áudio","game_audio_queue",new String[]{"32","48","64"},
                new String[]{"32 quadros (original)","48 quadros (teste)","64 quadros (teste)"},"32");
        toggle(body,"Silenciar jogo (diagnóstico)","game_audio_mute");
        hint(body,"Teste uma opção por vez. Se não houver áudio ou o jogo falhar, retorne à saída automática. O modo padrão oficial ignora esses ajustes.");
        hint(body,"Use o direcional para navegar, A para confirmar e B para voltar. Em Ira, compare as cinco resoluções e acesse o perfil Original.");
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
        syncAtmosphere();
        gate.running(false);
        gate.transition(()->{startActivity(GameLaunch.intent(this,reference));overridePendingTransition(0,0);});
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
                show(page);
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
        if(page==8){experiments(body,profile);return;} if(page==6){video(body,profile);return;}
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
                show(page);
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
        choice(body, "Threads de compilação Vulkan", PerformanceProfile.workerKey(profile.size), PerformanceProfile.WORKERS,
                new String[]{"Automático","1","2","3","4"}, profile.workers);
        if (profile.lock30) toggle(body, "Preferir tela a 60 Hz ao limitar a 30 FPS", profile.displayKey());
        toggle(body, "Reaproveitar cache Vulkan na primeira execução", "seed_cache");
        hint(body, "Ao reduzir a resolução ou testar outro modo abaixo de 720p, pode copiar o cache do mesmo driver após uma saída pelo menu. Mantém o cache de cada modo separado.");
    }
    void video(LinearLayout body,PerformanceProfile profile){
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
        toggle(body, "Contador de FPS no jogo", "show_fps");
    }
    void drivers(LinearLayout body){
        section(body,"Selecionado · "+GpuDriver.describe(this));
        LinearLayout buttons=row();
        pair(buttons,action("Usar sistema",GpuDriver.library(this)==null,v->{
            GpuDriver.useSystem(this,true);prefs.edit().putBoolean("classic_render_passes",false).apply();show(4);
        }),action("Importar driver",false,v->pick(DRIVER)));
        body.addView(buttons);gap(body,16);
        if(GpuDriver.installed(this)!=null){
            hint(body,"Pacote instalado · "+GpuDriver.name(this));
            body.addView(action("Usar driver importado",GpuDriver.library(this)!=null,v->{GpuDriver.useSystem(this,false);show(4);}),FULL,dp(48));
        }
        hint(body,"Use um pacote ZIP ou biblioteca ARM64 de origem confiável. Voltar ao sistema mantém o driver importado.");
    }
    void experiments(LinearLayout body,PerformanceProfile profile){
        section(body, "Experimental");
        hint(body, "Estes ajustes podem causar travamentos ou falhas gráficas. O perfil Original desativa esses ajustes.");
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
        section(body,"Espaço livre · "+(GamePaths.root(this).getUsableSpace()/100000000L)/10.0+" GB");
        hint(body,"Reserve cerca de 8 GB. O tamanho da pasta será conferido antes de copiar.");
        section(body, "Arquivos do jogo");
        hint(body, "Selecione a pasta extraída da sua cópia de Xbox 360 com default.xex. O TU2 separado só é solicitado quando necessário. "
                + "Uma nova importação substitui a pasta anterior e preserva os saves.");
        body.addView(action(GamePaths.isGameImported(this) ? "Substituir pasta do jogo" : "Importar pasta",
                true, v -> pick(GAME)), FULL, dp(48));
        gap(body, 20);
    }
    void saves(LinearLayout body){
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

    static String failure(String report){
        if(report.contains("Perda do dispositivo Vulkan"))return "Perda do dispositivo Vulkan";
        if(report.contains("Falha na fila de comandos"))return "Fila Vulkan";
        if(report.contains("NATIVE_CRASH"))return "Falha nativa";
        if(report.contains("JAVA_CRASH"))return "Falha no aplicativo";
        if(report.contains("Android · ANR"))return "Aplicativo sem resposta";
        return null;
    }
    private void share(){
        new Thread(()->{
            Uri uri=null;
            try{
                android.content.ContentValues data=new android.content.ContentValues();
                data.put("_display_name","HellsGate-"+System.currentTimeMillis()+".zip");
                data.put("mime_type","application/zip");
                data.put("relative_path","Download/HellsGate");
                data.put("is_pending",1);
                uri=getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,data);
                if(uri==null)throw new java.io.IOException();
                DiagLog.export(this,uri);
                data.clear();data.put("is_pending",0);
                getContentResolver().update(uri,data,null,null);
                Intent send=new Intent(Intent.ACTION_SEND).setType("application/zip")
                        .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                send.setClipData(android.content.ClipData.newRawUri("Diagnóstico",uri));
                runOnUiThread(()->{if(!isDestroyed())startActivity(Intent.createChooser(send,"Compartilhar diagnóstico"));});
            }catch(Exception e){
                if(uri!=null)try{getContentResolver().delete(uri,null,null);}catch(Exception ignored){}
                runOnUiThread(()->Toast.makeText(this,"Falha ao criar ZIP. Use Exportar diagnóstico.",Toast.LENGTH_LONG).show());
            }
        }).start();
    }
    private void diagnostics(LinearLayout body) {
        body.addView(action("Compartilhar log",true,v->share()),FULL,dp(48));
        hint(body,"Cria um ZIP em Downloads/HellsGate e abre o compartilhamento do Android.");
        section(body, "Desempenho da partida");
        TextView report = text("Lendo o registro…", 14, INK, false);
        report.setLineSpacing(dp(4), 1);
        report.setBackground(shape(CARD, LINE, 12));
        report.setPadding(dp(16), dp(12), dp(16), dp(12));
        body.addView(report, FULL, WRAP);
        new Thread(() -> {
            String current = SessionReport.read(this);
            String error = failure(current);
            if(error==null&&SessionRecord.hasPrevious(this))error=failure(SessionReport.read(this,true));
            String summary = current+"\n\nÚltima falha · "+(error==null?"Nenhuma identificada nos registros disponíveis":error);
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
                    show(page);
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
        syncAtmosphere();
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
                    syncAtmosphere();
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
        control.setChecked(prefs.getBoolean(key, key.equals("motion") || key.equals("haptics") || key.equals("prefer60") || key.equals("seed_cache") || key.equals("touch_action_icons")));
        control.setText(title);
        control.setTextSize(15);
        control.setTextColor(INK);
        control.setMinHeight(dp(51));
        control.setPadding(dp(10),0,dp(10),0);
        control.setBackground(shape(0x60241610,0,6));
        control.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{GOLD,0xff96877b}));
        control.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xff86431e,0xff493a32}));
        control.setOnCheckedChangeListener((v, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            if(key.equals("motion")||key.equals("ambient_sound_v15"))syncAtmosphere();
            if (key.equals("vblank60") || key.equals("batch") || key.equals("protection_shadow")
                    || key.equals("classic_render_passes") || key.equals("show_fps")) show(page);
        });
        parent.addView(control, FULL, WRAP);
        parent.addView(rule(), FULL, 1);
    }

    private void setting(LinearLayout parent, String title, String value, View.OnClickListener onClick) {
        LinearLayout setting = row();
        setting.setMinimumHeight(dp(51));
        setting.setPadding(dp(10),0,dp(10),0);
        setting.addView(text(title, 15, INK, false), flex());
        TextView field = text(value + "    ›", 14, GOLD, true);
        field.setMaxWidth(dp(215));
        field.setEllipsize(TextUtils.TruncateAt.END);
        field.setSingleLine(true);
        setting.addView(field);
        setting.setFocusable(true); setting.setOnClickListener(onClick);
        setting.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffab63), shape(0x6b24130e,0,6), null));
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
        view.setOnClickListener(v->{feedback(v);listener.onClick(v);});
    }

    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        if(color==CARD)d.setColors(new int[]{0xd12d1b12,0xb5180e0a});
        else d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private View rule() {
        View v = new View(this);
        v.setBackgroundColor(0x9962422b);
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
}
