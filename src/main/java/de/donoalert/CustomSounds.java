package de.donoalert;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Spielt eigene Sound-Dateien (MP3, OGG, WAV) aus config/donoalert/sounds ab. */
public final class CustomSounds {
    private static final int MAX_SECONDS = 30;
    private static final AtomicInteger GENERATION = new AtomicInteger();
    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "DonoAlert-Sound");
        t.setDaemon(true);
        return t;
    });

    private CustomSounds() {}

    public static Path dir() {
        Path p = FabricLoader.getInstance().getConfigDir().resolve("donoalert").resolve("sounds");
        try { Files.createDirectories(p); } catch (Exception ignored) {}
        return p;
    }

    public static boolean isSupported(Path p) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        return n.endsWith(".mp3") || n.endsWith(".ogg") || n.endsWith(".wav");
    }

    public static List<String> list() {
        List<String> out = new ArrayList<>();
        try (var s = Files.list(dir())) {
            s.filter(Files::isRegularFile).filter(CustomSounds::isSupported)
                    .map(p -> p.getFileName().toString())
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(out::add);
        } catch (Exception e) {
            DonoAlertClient.LOG.warn("[DonoAlert] Sound-Ordner nicht lesbar", e);
        }
        return out;
    }

    /** Kopiert Dateien in den Sound-Ordner. @return Anzahl kopierter Dateien */
    public static int importFiles(List<Path> files) {
        int n = 0;
        for (Path f : files) {
            if (!Files.isRegularFile(f) || !isSupported(f)) continue;
            try {
                Files.copy(f, dir().resolve(f.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                n++;
            } catch (Exception e) {
                DonoAlertClient.LOG.warn("[DonoAlert] Konnte {} nicht kopieren", f, e);
            }
        }
        return n;
    }

    public static boolean exists(String name) {
        return name != null && !name.isBlank() && Files.isRegularFile(dir().resolve(name));
    }

    /** Stoppt alle laufenden eigenen Sounds. */
    public static void stopAll() { GENERATION.incrementAndGet(); }

    public static void play(String name, float volume) {
        if (!exists(name) || volume <= 0) return;
        Path file = dir().resolve(name);
        int gen = GENERATION.get();
        POOL.submit(() -> {
            try {
                Pcm pcm = decode(file);
                if (pcm == null || pcm.samples.length == 0) return;
                AudioFormat fmt = new AudioFormat(pcm.rate, 16, pcm.channels, true, false);
                SourceDataLine line = AudioSystem.getSourceDataLine(fmt);
                line.open(fmt);
                line.start();
                byte[] buf = new byte[4096];
                int i = 0;
                float vol = Math.min(1f, volume);
                while (i < pcm.samples.length && gen == GENERATION.get()) {
                    int n = 0;
                    while (n + 1 < buf.length && i < pcm.samples.length) {
                        int v = Math.round(pcm.samples[i++] * vol);
                        buf[n++] = (byte) v;
                        buf[n++] = (byte) (v >> 8);
                    }
                    line.write(buf, 0, n);
                }
                if (gen == GENERATION.get()) line.drain(); else line.flush();
                line.close();
            } catch (Throwable e) {
                DonoAlertClient.LOG.warn("[DonoAlert] Sound {} konnte nicht abgespielt werden: {}", name, e.toString());
            }
        });
    }

    private record Pcm(short[] samples, int rate, int channels) {}

    private static Pcm decode(Path file) throws Exception {
        String n = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (n.endsWith(".ogg")) return decodeOgg(file);
        if (n.endsWith(".mp3")) return decodeMp3(file);
        return decodeWav(file);
    }

    private static Pcm decodeOgg(Path file) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer ch = stack.mallocInt(1), rate = stack.mallocInt(1);
            ShortBuffer data = STBVorbis.stb_vorbis_decode_filename(file.toAbsolutePath().toString(), ch, rate);
            if (data == null) return null;
            try {
                int max = rate.get(0) * ch.get(0) * MAX_SECONDS;
                short[] out = new short[Math.min(data.remaining(), max)];
                data.get(out);
                return new Pcm(out, rate.get(0), ch.get(0));
            } finally {
                MemoryUtil.memFree(data);
            }
        }
    }

    private static Pcm decodeMp3(Path file) throws Exception {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(file))) {
            Bitstream bs = new Bitstream(in);
            Decoder dec = new Decoder();
            ShortList out = new ShortList();
            int rate = 44100, ch = 2;
            Header h;
            while ((h = bs.readFrame()) != null) {
                SampleBuffer sb = (SampleBuffer) dec.decodeFrame(h, bs);
                rate = dec.getOutputFrequency();
                ch = dec.getOutputChannels();
                out.add(sb.getBuffer(), sb.getBufferLength());
                bs.closeFrame();
                if (out.size > rate * ch * MAX_SECONDS) break;
            }
            bs.close();
            return new Pcm(out.toArray(), rate, ch);
        }
    }

    private static Pcm decodeWav(Path file) throws Exception {
        try (AudioInputStream src = AudioSystem.getAudioInputStream(file.toFile())) {
            AudioFormat f = src.getFormat();
            AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, f.getSampleRate(), 16, f.getChannels(),
                    f.getChannels() * 2, f.getSampleRate(), false);
            try (AudioInputStream pcm = AudioSystem.getAudioInputStream(target, src)) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                long max = (long) f.getSampleRate() * f.getChannels() * 2 * MAX_SECONDS;
                int r;
                while ((r = pcm.read(buf)) > 0 && bos.size() < max) bos.write(buf, 0, r);
                byte[] b = bos.toByteArray();
                short[] s = new short[b.length / 2];
                for (int i = 0; i < s.length; i++) s[i] = (short) ((b[2 * i] & 0xFF) | (b[2 * i + 1] << 8));
                return new Pcm(s, (int) f.getSampleRate(), f.getChannels());
            }
        }
    }

    private static final class ShortList {
        short[] data = new short[1 << 16];
        int size;
        void add(short[] src, int len) {
            if (size + len > data.length) data = java.util.Arrays.copyOf(data, Math.max(data.length * 2, size + len));
            System.arraycopy(src, 0, data, size, len);
            size += len;
        }
        short[] toArray() { return java.util.Arrays.copyOf(data, size); }
    }
}
