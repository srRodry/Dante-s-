package dev.hellsgate.android;

import android.app.Activity;
import android.media.*;
import android.os.Handler;
import android.os.Looper;

/** Original procedural ambience. Never mixes with the game activity. */
final class InfernalAudio {
    private static final int RATE=24000, SECONDS=32;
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
        else if(change==AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK){if(track!=null)track.setVolume(.10f);}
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
        if(track!=null){track.setVolume(.30f);return;}
        if(pcm==null||!wanted)return;
        try{
            track=new AudioTrack.Builder().setAudioAttributes(attributes)
              .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
              .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.length*2).build();
            if(track.getState()==AudioTrack.STATE_UNINITIALIZED||track.write(pcm,0,pcm.length)!=pcm.length||track.getState()!=AudioTrack.STATE_INITIALIZED||track.setLoopPoints(0,pcm.length,-1)!=AudioTrack.SUCCESS){releaseTrack();return;}
            track.setVolume(.30f);track.play();
        }catch(RuntimeException ex){releaseTrack();}
    }
    private void releaseTrack(){if(track!=null){try{track.stop();}catch(RuntimeException ignored){}track.release();track=null;}}
    void close(){running(false);closed=true;pcm=null;}
    // Original harmonic score, not a transcription or sample of the reference.
    // D minor / B-flat / G minor / A suspended: restrained, slow, no percussion or noise.
    private static final int[][] CHORDS={
        {38,45,50,53,57}, {34,41,46,50,53},
        {31,43,50,55,58}, {33,45,52,55,57}
    };
    private static double hz(int midi){return 440*Math.pow(2,(midi-69)/12.0);}
    private static double smooth(double x){
        x=Math.max(0,Math.min(1,x));return x*x*(3-2*x);
    }
    static short[] generate(){
        final int n=RATE*SECONDS;
        final double tau=2*Math.PI;
        float[] mix=new float[n];
        // Sine-bank bowed/choral pads with soft 2s overlaps, circular timeline.
        for(int k=0;k<CHORDS.length;k++){
            int start=(k*8-1)*RATE;
            for(int voice=0;voice<CHORDS[k].length;voice++){
                double f=hz(CHORDS[k][voice]), p=voice*.93+k*.41;
                double amp=voice==0?.105:voice==1?.063:.039;
                for(int i=0;i<10*RATE;i++){
                    double time=i/(double)RATE;
                    double env=smooth(time/2)*smooth((10-time)/2);
                    double vibrato=.13*Math.sin(tau*(.17+voice*.027)*time+p);
                    double phase=tau*f*time+p+vibrato;
                    double sample=Math.sin(phase)+.22*Math.sin(2*phase+.7)
                        +.07*Math.sin(3*phase+1.1)+.13*Math.sin(tau*f*1.002*time-p);
                    int at=(start+i+n)%n;
                    mix[at]+=(float)(amp*env*sample*(.9+.1*Math.sin(tau*.11*time+p)));
                }
            }
        }
        // Sparse distant resonances, no attack clicks or continuous hiss.
        final int[] bells={69,65,67,64};
        for(int k=0;k<4;k++){
            int start=(k*8+3)*RATE;
            double f=hz(bells[k]);
            for(int i=0;i<5*RATE;i++){
                double time=i/(double)RATE;
                double env=smooth(time/.38)*Math.exp(-time*.85)*smooth((5-time)/.6);
                double tone=Math.sin(tau*f*time)+.17*Math.sin(tau*f*2.01*time)+.07*Math.sin(tau*f*3.02*time);
                mix[(start+i)%n]+=(float)(.035*env*tone);
            }
        }
        short[] data=new short[n];
        for(int i=0;i<n;i++){
            double edge=smooth(Math.min(i,n-1-i)/(RATE*.16));
            data[i]=(short)(Math.max(-.9,Math.min(.9,mix[i]*edge))*32767);
        }
        return data;
    }
}
