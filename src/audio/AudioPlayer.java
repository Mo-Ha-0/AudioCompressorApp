package mmproject.audio;

import javax.sound.sampled.*;
import java.io.File;
import java.io.IOException;

public class AudioPlayer {
    private volatile boolean playing = false;
    private Thread playThread;
    private SourceDataLine line;
    private AudioInputStream currentStream;
    private AudioFormat currentFormat;

    public void load(File file) throws UnsupportedAudioFileException, IOException {
        close();
        currentStream = AudioSystem.getAudioInputStream(file);
        currentFormat = currentStream.getFormat();
    }

    public void play() {
        if (currentStream == null || playing) return;
        playing = true;

        playThread = new Thread(() -> {
            try {
                AudioFormat pcmFormat = currentFormat;
                AudioInputStream stream = currentStream;

                if (pcmFormat.getEncoding() != AudioFormat.Encoding.PCM_SIGNED
                        && pcmFormat.getEncoding() != AudioFormat.Encoding.PCM_UNSIGNED) {
                    AudioFormat decoded = new AudioFormat(
                            AudioFormat.Encoding.PCM_SIGNED,
                            pcmFormat.getSampleRate(),
                            16,
                            pcmFormat.getChannels(),
                            pcmFormat.getChannels() * 2,
                            pcmFormat.getSampleRate(),
                            false);
                    stream = AudioSystem.getAudioInputStream(decoded, stream);
                    pcmFormat = decoded;
                }

                DataLine.Info info = new DataLine.Info(SourceDataLine.class, pcmFormat);
                line = (SourceDataLine) AudioSystem.getLine(info);
                line.open(pcmFormat);
                line.start();

                byte[] buffer = new byte[4096];
                int bytesRead;

                while (playing && (bytesRead = stream.read(buffer)) != -1) {
                    line.write(buffer, 0, bytesRead);
                }

                if (playing) line.drain();
                playing = false;
            } catch (Exception e) {
                playing = false;
                e.printStackTrace();
            } finally {
                if (line != null) {
                    line.close();
                    line = null;
                }
            }
        });
        playThread.start();
    }

    public void stop() {
        playing = false;
        if (line != null) {
            line.stop();
            line.close();
            line = null;
        }
        if (playThread != null) {
            try { playThread.join(1000); } catch (InterruptedException ignored) {}
            playThread = null;
        }
    }

    public void close() {
        stop();
        if (currentStream != null) {
            try { currentStream.close(); } catch (IOException e) { e.printStackTrace(); }
            currentStream = null;
        }
        currentFormat = null;
    }

    public boolean isPlaying() { return playing; }

    public static float[] extractSamples(File file) throws UnsupportedAudioFileException, IOException {
        AudioInputStream ais = AudioSystem.getAudioInputStream(file);
        AudioFormat format = ais.getFormat();

        int sampleSize = format.getSampleSizeInBits();
        int numChannels = format.getChannels();
        boolean isBigEndian = format.isBigEndian();
        AudioFormat.Encoding enc = format.getEncoding();
        boolean isSigned = enc.equals(AudioFormat.Encoding.PCM_SIGNED);

        if (enc != AudioFormat.Encoding.PCM_SIGNED && enc != AudioFormat.Encoding.PCM_UNSIGNED) {
            AudioFormat pcm = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    format.getSampleRate(), 16,
                    format.getChannels(),
                    format.getChannels() * 2,
                    format.getSampleRate(), false);
            ais = AudioSystem.getAudioInputStream(pcm, ais);
            format = pcm;
            sampleSize = 16;
            numChannels = format.getChannels();
            isBigEndian = false;
            isSigned = true;
        }

        int bytesPerSample = Math.max(1, sampleSize / 8);
        byte[] allBytes = ais.readAllBytes();
        ais.close();

        int totalSamples = allBytes.length / (bytesPerSample * numChannels);
        if (totalSamples == 0) return new float[0];

        float[] samples = new float[totalSamples];

        for (int i = 0; i < totalSamples; i++) {
            double sum = 0;
            for (int ch = 0; ch < numChannels; ch++) {
                int byteIndex = i * bytesPerSample * numChannels + ch * bytesPerSample;
                if (byteIndex + bytesPerSample > allBytes.length) break;

                long raw = 0;
                for (int b = 0; b < bytesPerSample; b++) {
                    int srcIdx = isBigEndian ? (byteIndex + b) : (byteIndex + bytesPerSample - 1 - b);
                    raw = (raw << 8) | (allBytes[srcIdx] & 0xFF);
                }

                double normalized;
                if (sampleSize <= 8) {
                    if (isSigned) {
                        normalized = (raw < 128 ? raw : raw - 256) / 128.0;
                    } else {
                        normalized = (raw - 128) / 128.0;
                    }
                } else {
                    if (isSigned) {
                        long signBit = 1L << (sampleSize - 1);
                        if ((raw & signBit) != 0) raw |= ~((1L << sampleSize) - 1);
                    }
                    normalized = raw / (double) (1L << (sampleSize - 1));
                }
                sum += normalized;
            }
            samples[i] = (float) Math.max(-1.0, Math.min(1.0, sum / numChannels));
        }

        return samples;
    }
}
