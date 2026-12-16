package dev.hellsgate.android;

import android.app.Activity;
import android.media.*;
import android.os.Handler;
import android.os.Looper;

/** Original procedural ambience. Never mixes with the game activity. */
final class InfernalAudio {
    private static final int RATE=16000, SECONDS=8;
    private final AudioManager manager;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final AudioAttributes attributes=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private final AudioFocusRequest request;
    private AudioTrack track;
    private short[] pcm;
    private boolean wanted,preparing,closed,focused;
    InfernalAudio(Activity a){
        manager=a.getSystemService(AudioManager.class);
        request=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes).setOnAudioFocusChangeListener(this::focusChanged,main).build();
    }
    private void focusChanged(int change){
        if(change==AudioManager.AUDIOFOCUS_GAIN){focused=true;if(wanted)play();}
        else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){if(track!=null)track.setVolume(.09f);}
        else {focused=false;releaseTrack();if(change==AudioManager.AUDIOFOCUS_LOSS){wanted=false;}}
    }
    void running(boolean run){
        if(closed)return;
        if(!run){wanted=false;releaseTrack();if(manager!=null)manager.abandonAudioFocusRequest(request);focused=false;return;}
        wanted=true;
        if(pcm==null){
            if(preparing)return;preparing=true;
            new Thread(()->{short[] data=generate();main.post(()->{
                preparing=false;if(closed)return;pcm=data;if(wanted)start();
            });},"infernal-ambience").start();
        }else start();
    }
    private void start(){
        if(!wanted||closed||manager==null)return;
        if(!focused)focused=manager.requestAudioFocus(request)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if(focused)play();
    }
    private void play(){
        if(track!=null){track.setVolume(.24f);return;}
        if(pcm==null||!wanted)return;
        try{
            track=new AudioTrack.Builder().setAudioAttributes(attributes)
              .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
              .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length*2).build();
            if(track.getState()==AudioTrack.STATE_UNINITIALIZED||track.write(pcm,0,pcm.length)!=pcm.length||track.getState()!=AudioTrack.STATE_INITIALIZED||track.setLoopPoints(0,pcm.length,-1)!=AudioTrack.SUCCESS){releaseTrack();return;}
            track.setVolume(.24f);track.play();
        }catch(RuntimeException ex){releaseTrack();}
    }
    private void releaseTrack(){if(track!=null){try{track.stop();}catch(RuntimeException ignored){}track.release();track=null;}}
    void close(){running(false);closed=true;pcm=null;}
    static short[] generate(){
        short[] data=new short[RATE*SECONDS];java.util.Random rng=new java.util.Random(9182);
        double low=0,previous=0;
        for(int i=0;i<data.length;i++){
            double t=i/(double)RATE, envelope=.65+.22*Math.sin(2*Math.PI*t/4);
            double noise=rng.nextDouble()*2-1;low=low*.985+noise*.015;
            double crack=noise-previous;previous=noise;
            double rumble=(Math.sin(2*Math.PI*48*t)+.45*Math.sin(2*Math.PI*73*t)+.32*Math.sin(2*Math.PI*146*t))*.12;
            double wind=low*.75+crack*.0025;
            double pulse=.028*Math.sin(2*Math.PI*97*t)*Math.sin(2*Math.PI*t/8);
            double edge=Math.min(1,Math.min(i,data.length-1-i)/(RATE*.12));
            data[i]=(short)(Math.max(-1,Math.min(1,(rumble+wind+pulse)*envelope*edge))*32767);
        }
        return data;
    }
}
