package dev.hellsgate.android;

import android.app.ActivityManager;
import android.app.Application;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Saved before SDL loads, so a native crash or a system kill cannot erase the launch request. */
final class SessionRecord {
    static final int TEST_NUMBER = 15;
    static final String BUILD = "0.8.8-pixel." + TEST_NUMBER;

    private SessionRecord() {}

    private static AtomicFile record(Context context, boolean previous) {
        return new AtomicFile(new File(context.getFilesDir(), previous ? "previous-run.properties" : "last-run.properties"));
    }

    static AtomicFile pointer(Context context, boolean previous) {
        return new AtomicFile(new File(context.getFilesDir(), previous ? "previous-game-log.uri" : "last-game-log.uri"));
    }

    private static void write(AtomicFile destination, byte[] data) throws IOException {
        FileOutputStream stream = destination.startWrite();
        try {
            stream.write(data);
            destination.finishWrite(stream);
        } catch (IOException failure) {
            destination.failWrite(stream);
            throw failure;
        }
    }

    private static void rotate(AtomicFile source, AtomicFile previous) {
        previous.delete();
        try {
            if (source.getBaseFile().isFile()) write(previous, source.readFully());
        } catch (IOException failure) {
            android.util.Log.w("HellGate", "Cannot archive prior session metadata", failure);
        } finally {
            source.delete();
        }
    }

    static void rotate(Context c) {
        rotate(record(c, false), record(c, true));
        rotate(pointer(c, false), pointer(c, true));
    }

    static boolean hasPrevious(Context c) {
        return SessionReport.file(c, true).isFile() || record(c, true).getBaseFile().isFile()
                || pointer(c, true).getBaseFile().isFile();
    }

    static String battery(Context c){
        try {
            Intent i=c.registerReceiver(null,new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if(i!=null){
                int t=i.getIntExtra("temperature",-999), l=i.getIntExtra("level",-1), s=i.getIntExtra("scale",0);
                return (t==-999?"—":String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.1f °C",t*.1))
                        +"   │   "+(l>=0&&s>0?Math.round(l*100f/s)+"%":"—");
            }
        }catch(RuntimeException ignored){}
        return "—";
    }
    static void start(Context c, Intent intent) {
        Properties props = new Properties();
        props.setProperty("battery", battery(c));
        props.setProperty("build", BUILD);
        props.setProperty("process", Application.getProcessName());
        props.setProperty("pid", Integer.toString(android.os.Process.myPid()));
        props.setProperty("start", Long.toString(System.currentTimeMillis()));
        for (String key : new String[]{"size", "profile", "driver", "audio_backend"}) {
            String value = intent.getStringExtra(key);
            if (value != null) props.setProperty(key, value);
        }
        props.setProperty("reference", Boolean.toString(intent.getBooleanExtra("reference", false)));
        props.setProperty("prefer60", Boolean.toString(intent.getBooleanExtra("prefer60", false)));
        String[] args = intent.getStringArrayExtra("arguments");
        if (args != null) {
            for (String arg : args) {
                int eq = arg.indexOf('=');
                if (eq > 2 && arg.startsWith("--") && !arg.contains("/"))
                    props.setProperty(arg.substring(2, eq), arg.substring(eq + 1));
            }
        }
        save(c, props);
    }

    // Returning to the launcher can leave the primary process alive for hours.
    // A later Android kill of that process is not a crash during this game.
    static void peak(Context c,int tenths) {
        Properties p=read(c,false);
        if(!Integer.toString(android.os.Process.myPid()).equals(p.getProperty("pid")))return;
        p.setProperty("battery_peak",String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.1f °C",tenths*.1));
        save(c,p);
    }

    static void finished(Context c) {
        Properties p = read(c, false);
        if (!Integer.toString(android.os.Process.myPid()).equals(p.getProperty("pid"))) return;
        p.setProperty("activity_finished", Long.toString(System.currentTimeMillis()));
        save(c, p);
    }

    private static void save(Context c, Properties props) {
        try {
            java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
            props.store(data, null);
            write(record(c, false), data.toByteArray());
        } catch (IOException failure) {
            android.util.Log.w("HellGate", "Cannot save launch metadata", failure);
        }
    }

    static Properties read(Context c, boolean previous) {
        Properties props = new Properties();
        try (java.io.FileInputStream in = record(c, previous).openRead()) {
            props.load(in);
        } catch (IOException | IllegalArgumentException ignored) {
            props.clear();
        }
        return props;
    }

    static String summary(Context c, boolean previous) {
        Properties p = read(c, previous);
        if (p.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        out.append("Solicitado · ").append(p.getProperty("profile", "—")).append(" · ")
                .append(p.getProperty("size", "—")).append(" · ")
                .append(p.getProperty("video_mode_refresh_rate", "—")).append(" FPS");
        if(p.containsKey("battery"))out.append("\nBateria ao iniciar · ").append(p.getProperty("battery"));
        if(p.containsKey("battery_peak"))out.append("\nTemperatura máxima da bateria · ").append(p.getProperty("battery_peak"));
        if (p.containsKey("driver")) out.append("\nDriver selecionado · ").append(p.getProperty("driver"));
        if (p.containsKey("activity_finished")) return out.append("\nAtividade finalizada.").toString();
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                int pid = Integer.parseInt(p.getProperty("pid", "0"));
                long start = Long.parseLong(p.getProperty("start", "0"));
                long end = previous ? Long.parseLong(read(c, false).getProperty("start", "0")) : Long.MAX_VALUE;
                ActivityManager am = c.getSystemService(ActivityManager.class);
                if (am != null && pid > 0 && start > 0) {
                    for (ApplicationExitInfo exit : am.getHistoricalProcessExitReasons(c.getPackageName(), pid, 8)) {
                        if (exit.getPid() != pid || !p.getProperty("process", "").equals(exit.getProcessName())
                                || exit.getTimestamp() < start || exit.getTimestamp() >= end) continue;
                        out.append("\nAndroid · ").append(DiagLog.reasonName(exit.getReason()))
                                .append(" · status ").append(exit.getStatus())
                                .append(" · ").append((exit.getTimestamp() - start) / 1000).append(" s");
                        break;
                    }
                }
            } catch (RuntimeException ignored) { /* exit history can be unavailable */ }
        }
        return out.toString();
    }

    static byte[] details(Context c, boolean previous) {
        Properties p = read(c, previous);
        StringBuilder out = new StringBuilder();
        for (String key : new java.util.TreeSet<>(p.stringPropertyNames())) {
            out.append(key).append('=').append(p.getProperty(key)).append('\n');
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }
}
