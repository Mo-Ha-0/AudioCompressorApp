# Requirement 2: Play Audio for Preview Before Compression

**Original Text:**
> إمكانية تشغيل الملف الصوتي للمعاينة قبل تنفيذ عمليات الضغط

**Translation:** Ability to play the audio file for preview before executing compression operations.

---

## Code Overview

Two playback paths exist:
1. **`LeftPanel.java`** — plays the original `float[]` samples directly (for preview)
2. **`AudioPlayer.java`** — plays the original file via Java Sound (alternative path)

---

## 2.1 LeftPanel Playback

**File:** `src/ui/LeftPanel.java`

```java
// Line 60-64: Button creation
playBtn = createStyledButton("Play", new Color(40, 180, 90));
playBtn.setEnabled(false);
stopBtn = createStyledButton("Stop", new Color(220, 70, 60));
stopBtn.setEnabled(false);

playBtn.addActionListener(e -> playOriginal());
stopBtn.addActionListener(e -> stopPlayback());
```

Buttons are created disabled — they enable only after `setAudio()` is called (line 229):

```java
public void setAudio(float[] samples, int sampleRate, File file) {
    this.originalSamples = samples;
    this.originalSampleRate = sampleRate;
    this.currentFile = file;
    // ...
    playBtn.setEnabled(true);
    stopBtn.setEnabled(true);
}
```

### The playOriginal() method (line 253):

```java
private void playOriginal() {
    if (originalSamples == null) return;
    stopPlayback();
    playing = true;
    int rate = originalSampleRate;
    float[] src = originalSamples;

    playThread = new Thread(() -> {
        try {
            AudioFormat fmt = new AudioFormat(rate, 16, 1, true, false);
            byte[] pcm = new byte[src.length * 2];

            // Convert float[] to 16-bit PCM bytes
            for (int i = 0; i < src.length; i++) {
                short v = (short) (Math.max(-1f, Math.min(1f, src[i])) * 32767);
                pcm[i*2] = (byte) v;
                pcm[i*2+1] = (byte) (v >> 8);
            }

            DataLine.Info inf = new DataLine.Info(SourceDataLine.class, fmt);
            playLine = (SourceDataLine) AudioSystem.getLine(inf);
            playLine.open(fmt);
            playLine.start();

            int off = 0;
            while (playing && off < pcm.length) {
                int chk = Math.min(4096, pcm.length - off);
                playLine.write(pcm, off, chk);
                off += chk;
            }

            if (playing) playLine.drain();
        } catch (Exception e) { e.printStackTrace(); }
        finally {
            if (playLine != null) { playLine.close(); playLine = null; }
            playing = false;
        }
    });
    playThread.start();
}
```

**Step-by-step explanation:**

1. **Convert float[] to PCM bytes:**
   ```java
   short v = (short) (Math.max(-1f, Math.min(1f, src[i])) * 32767);
   pcm[i*2] = (byte) v;       // low byte (little-endian)
   pcm[i*2+1] = (byte) (v >> 8); // high byte
   ```
   - Each float (-1.0 to 1.0) is clamped and scaled to a 16-bit short (-32768 to 32767)
   - Split into two bytes in **little-endian** order (low byte first)

2. **Open audio output line:**
   - `AudioFormat(rate, 16, 1, true, false)` = sampleRate, 16-bit, mono, signed, little-endian
   - `SourceDataLine` is Java's interface to the sound card output
   - `AudioSystem.getLine(inf)` gets an available line
   - `line.open(fmt)` reserves the sound device

3. **Stream in background thread:**
   - Data is written in 4KB chunks (`chk = Math.min(4096, ...)`)
   - A `volatile boolean playing` flag allows `stopPlayback()` to interrupt from another thread
   - `line.drain()` waits for all queued data to play before closing

4. **Stop:**
   ```java
   private void stopPlayback() {
       playing = false;               // stops the while loop
       if (playLine != null) { playLine.stop(); playLine.close(); playLine = null; }
       if (playThread != null) { try { playThread.join(500); } catch (Exception e) {} playThread = null; }
   }
   ```
   - Sets `playing = false` to break the streaming loop
   - `line.stop()` immediately stops audio output
   - `line.close()` releases the sound device
   - `playThread.join(500)` waits up to 500ms for the thread to finish

---

## 2.2 Alternative: AudioPlayer Playback

**File:** `src/audio/AudioPlayer.java`

`MainFrame.loadAudioFile()` also prepares the `AudioPlayer`:

```java
audioPlayer.close();
try { audioPlayer.load(file); } catch (Exception e) {}
```

The `AudioPlayer.play()` method (line 20) has the advantage of **auto-decoding non-PCM formats**:

```java
public void play() {
    if (currentStream == null || playing) return;
    playing = true;

    playThread = new Thread(() -> {
        try {
            AudioFormat pcmFormat = currentFormat;
            AudioInputStream stream = currentStream;

            // Auto-decode MP3/OGG to PCM
            if (pcmFormat.getEncoding() != AudioFormat.Encoding.PCM_SIGNED
                    && pcmFormat.getEncoding() != AudioFormat.Encoding.PCM_UNSIGNED) {
                AudioFormat decoded = new AudioFormat(
                    AudioFormat.Encoding.PCM_SIGNED,
                    pcmFormat.getSampleRate(), 16,
                    pcmFormat.getChannels(),
                    pcmFormat.getChannels() * 2,
                    pcmFormat.getSampleRate(), false);
                stream = AudioSystem.getAudioInputStream(decoded, stream);
            }

            // Same SourceDataLine streaming as above...
        }
    });
}
```

The key difference: `AudioPlayer` works with the **original file stream**, so it can decode compressed formats (MP3, OGG) on-the-fly. The `LeftPanel.playOriginal()` works with the already-decoded `float[]`.
