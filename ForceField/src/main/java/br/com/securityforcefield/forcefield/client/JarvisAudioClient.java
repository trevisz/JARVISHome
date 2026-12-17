package br.com.securityforcefield.forcefield.client;

import br.com.securityforcefield.forcefield.network.ForceFieldNetwork;
import javazoom.jl.player.Player;

import javazoom.jl.decoder.JavaLayerException;
import javazoom.jl.player.JavaSoundAudioDevice;

import javax.sound.sampled.Control;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class JarvisAudioClient {
    private static final Object LOCK = new Object();
    private static final Set<String> GREETED_CONTROLLERS =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static final Queue<AudioClip> QUEUE = new ArrayDeque<AudioClip>();
    private static volatile Player activePlayer;
    private static boolean workerRunning;
    private static long lastAccessDeniedAt;

    private JarvisAudioClient() { }

    public static void playStartupOnce(int dimension, int x, int y, int z) {
        String key = dimension + ":" + x + ":" + y + ":" + z;
        if (GREETED_CONTROLLERS.add(key)) enqueue("JarvisStart.mp3", 0.0F, null);
    }

    public static void playAccessDenied() {
        synchronized (LOCK) {
            long now = System.currentTimeMillis();
            if (now - lastAccessDeniedAt < 1500L) return;
            lastAccessDeniedAt = now;
        }
        enqueue("AcessoNegado.mp3", 0.0F, new Runnable() {
            @Override public void run() { ForceFieldNetwork.notifyAccessAudioFinished(); }
        });
    }

    public static void playTargetLocked() { enqueue("AlvoTravado.mp3", 2.5F, null); }

    public static void playLegionAudio(int clip, double x, double y, double z) {
        String filename;
        long delayBeforeMillis = 0L;
        switch (clip) {
            case 0: filename = "ChamarLegiao.mp3"; break;
            case 1: filename = "JarvisChegada.mp3"; break;
            case 2: filename = "DispensarLegiao.mp3"; break;
            case 3: filename = "JarviRetornando.mp3"; break;
            case 4: filename = "ChamandoTraje.mp3"; break;
            case 5:
                filename = "RespostaJarvis.mp3";
                delayBeforeMillis = 1800L;
                break;
            default: return;
        }
        net.minecraft.client.entity.EntityClientPlayerMP player =
                net.minecraft.client.Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        double dx = player.posX - x, dy = player.posY + player.getEyeHeight() - y, dz = player.posZ - z;
        double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        float attenuation = (float) Math.min(24.0D, Math.max(0.0D, distance - 8.0D) * 0.38D);
        enqueue(filename, attenuation, null, delayBeforeMillis);
    }

    private static void enqueue(String filename, float attenuationDb, Runnable finished) {
        enqueue(filename, attenuationDb, finished, 0L);
    }

    private static void enqueue(String filename, float attenuationDb, Runnable finished, long delayBeforeMillis) {
        synchronized (LOCK) {
            QUEUE.add(new AudioClip(filename, attenuationDb, finished, delayBeforeMillis));
            if (workerRunning) return;
            workerRunning = true;
        }
        Thread thread = new Thread(new Runnable() {
            @Override public void run() { playQueue(); }
        }, "Jarvis-Audio-Queue");
        thread.setDaemon(true);
        thread.start();
    }

    private static void playQueue() {
        while (true) {
            AudioClip clip;
            synchronized (LOCK) {
                clip = QUEUE.poll();
                if (clip == null) {
                    activePlayer = null;
                    workerRunning = false;
                    return;
                }
            }

            if (clip.delayBeforeMillis > 0L) {
                try { Thread.sleep(clip.delayBeforeMillis); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    finish(clip);
                    continue;
                }
            }

            InputStream stream = JarvisAudioClient.class.getResourceAsStream(
                    "/assets/forcefield/sounds/" + clip.filename);
            if (stream == null) {
                finish(clip);
                continue;
            }

            Player player = null;
            try {
                player = new Player(stream, clip.attenuationDb > 0.0F ? new DistantAudioDevice(clip.attenuationDb) : null);
                synchronized (LOCK) { activePlayer = player; }
                player.play();
            } catch (Exception ignored) {
                try { stream.close(); } catch (Exception ignoredClose) { }
            } finally {
                if (player != null) {
                    player.close();
                    synchronized (LOCK) { if (activePlayer == player) activePlayer = null; }
                }
                finish(clip);
            }
        }
    }

    private static void finish(AudioClip clip) {
        if (clip.finished == null) return;
        try { clip.finished.run(); } catch (RuntimeException ignored) { }
    }

    private static final class AudioClip {
        final String filename;
        final float attenuationDb;
        final Runnable finished;
        final long delayBeforeMillis;
        AudioClip(String filename, float attenuationDb, Runnable finished, long delayBeforeMillis) {
            this.filename = filename;
            this.attenuationDb = attenuationDb;
            this.finished = finished;
            this.delayBeforeMillis = delayBeforeMillis;
        }
    }

    private static final class DistantAudioDevice extends JavaSoundAudioDevice {
        private final float attenuationDb;
        private boolean softened;

        DistantAudioDevice(float attenuationDb) { this.attenuationDb = attenuationDb; }

        @Override protected void writeImpl(short[] samples, int offset, int length) throws JavaLayerException {
            super.writeImpl(samples, offset, length);
            if (softened) return;
            softened = true;
            try {
                Field sourceField = JavaSoundAudioDevice.class.getDeclaredField("source");
                sourceField.setAccessible(true);
                Object value = sourceField.get(this);
                if (!(value instanceof SourceDataLine)) return;
                SourceDataLine line = (SourceDataLine) value;
                for (Control control : line.getControls()) {
                    if (control instanceof FloatControl && control.getType() == FloatControl.Type.MASTER_GAIN) {
                        FloatControl gain = (FloatControl) control;
                        gain.setValue(Math.max(gain.getMinimum(), gain.getValue() - attenuationDb));
                        return;
                    }
                }
            } catch (Exception ignored) { }
        }
    }
}
