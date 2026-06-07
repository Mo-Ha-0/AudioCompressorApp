# Requirement 1: Input Audio File and Display in Workspace

**Original Text:**
> إمكانية إدخال الملف الصوتي وعرضه داخل مساحة العمل من خلال: الواجهة الرسومية، السحب والإفلات

**Translation:** Ability to input audio file and display it in the workspace through: GUI interface, drag-and-drop.

---

## Code Overview

Three files work together:
1. **`LeftPanel.java`** — provides the Open File button and drag-and-drop zone
2. **`MainFrame.java`** — receives the file and loads audio data
3. **`AudioPlayer.java`** — reads the audio file into `float[]` samples
4. **`WaveformPanel.java`** — draws the waveform visualization

---

## 1.1 Open File Button (GUI)

**File:** `src/ui/LeftPanel.java`

```java
// Line 60
loadBtn = createStyledButton("Open File", ACCENT);
// ...
loadBtn.addActionListener(e -> selectFile());
```

When clicked, `selectFile()` opens a file chooser:

```java
// Line 218
private void selectFile() {
    JFileChooser fc = new JFileChooser();
    fc.setDialogTitle("Select Audio File");
    fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
        "Audio Files (*.wav, *.mp3, *.ogg, *.flac, *.au, *.aiff)",
        "wav", "mp3", "ogg", "flac", "au", "aiff", "aif"));
    if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
        if (onFileSelected != null) onFileSelected.accept(fc.getSelectedFile());
    }
}
```

**Explanation:**
- `JFileChooser` is a standard Swing dialog for selecting files
- The file filter limits visible files to supported audio formats (wav, mp3, ogg, flac, au, aiff)
- When the user selects a file, `onFileSelected.accept(file)` calls back to `MainFrame.loadAudioFile(file)`
- `onFileSelected` is a `Consumer<File>` that was set in the constructor when `LeftPanel` was created

---

## 1.2 Drag-and-Drop

**File:** `src/ui/LeftPanel.java`

The drop panel is created in `createDropPanel()` (line 89). It's a `JPanel` with a dashed border drawn in `paintComponent()`:

```java
// Line 133 - setting up drop target
new DropTarget(panel, new DropTargetAdapter() {
    public void drop(DropTargetDropEvent dtde) {
        dtde.acceptDrop(DnDConstants.ACTION_COPY);
        Transferable t = dtde.getTransferable();
        if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            try {
                List<File> files = (List<File>) t.getTransferData(DataFlavor.javaFileListFlavor);
                if (!files.isEmpty() && onFileSelected != null)
                    onFileSelected.accept(files.get(0));
            } catch (Exception e) { e.printStackTrace(); }
        }
        dtde.dropComplete(true);
    }
});
```

**Explanation:**
- `DropTarget` attaches drag-and-drop capability to any Swing component
- `DropTargetAdapter` overrides `drop()` to handle the dropped content
- The data is transferred as `DataFlavor.javaFileListFlavor` — a list of files from the OS
- The first file in the list is passed to `onFileSelected.accept()` — same path as Open File
- `dragEnter()` / `dragExit()` change the background color for visual feedback

---

## 1.3 Audio Loading Pipeline

**File:** `src/ui/MainFrame.java`

```java
// Line 108
private void loadAudioFile(File file) {
    if (file == null || !file.exists()) return;
    currentFile = file;
    originalSamples = null;
    leftPanel.setAudioInfo(null);
    leftPanel.showLoading();
    leftPanel.clearAll();
    compressionPanel.cleanUp();

    SwingWorker<Void, Void> worker = new SwingWorker<Void, Void>() {
        protected Void doInBackground() {
            try {
                originalSamples = AudioPlayer.extractSamples(file);
                return null;
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    JOptionPane.showMessageDialog(MainFrame.this,
                        "Error loading audio: " + e.getMessage());
                });
                return null;
            }
        }

        protected void done() {
            if (originalSamples == null || originalSamples.length == 0) return;
            try {
                AudioFileFormat aff = AudioSystem.getAudioFileFormat(file);
                AudioFormat fmt = aff.getFormat();
                originalSampleRate = (int) fmt.getSampleRate();
                if (originalSampleRate <= 0) originalSampleRate = 44100;

                leftPanel.setAudio(originalSamples, originalSampleRate, file);
                compressionPanel.setOriginal(originalSamples, originalSampleRate, file);

                String[] info = extractProperties(file, aff);
                leftPanel.setAudioInfo(info);

                audioPlayer.close();
                try { audioPlayer.load(file); } catch (Exception e) {}
            } catch (Exception e) {
                JOptionPane.showMessageDialog(MainFrame.this,
                    "Error reading audio: " + e.getMessage());
            }
        }
    };
    worker.execute();
}
```

**Explanation:**
- Uses `SwingWorker` so audio loading runs in a **background thread** — the UI doesn't freeze
- `doInBackground()` calls `AudioPlayer.extractSamples(file)` to get the audio data
- `done()` runs on the **Event Dispatch Thread** (UI thread) after loading completes
- In `done()`:
  - Reads audio properties via `AudioSystem.getAudioFileFormat(file)`
  - Passes samples to `leftPanel.setAudio()` — shows waveform
  - Passes samples to `compressionPanel.setOriginal()` — enables compression
  - Passes properties to `leftPanel.setAudioInfo()` — shows metadata
  - Loads the file into `audioPlayer` for system playback

---

## 1.4 Audio Extraction

**File:** `src/audio/AudioPlayer.java`

```java
// Line 94
public static float[] extractSamples(File file)
    throws UnsupportedAudioFileException, IOException {

    AudioInputStream ais = AudioSystem.getAudioInputStream(file);
    AudioFormat format = ais.getFormat();
    int sampleSize = format.getSampleSizeInBits();
    int numChannels = format.getChannels();
    boolean isBigEndian = format.isBigEndian();
    AudioFormat.Encoding enc = format.getEncoding();
    boolean isSigned = enc.equals(AudioFormat.Encoding.PCM_SIGNED);

    // If not PCM (e.g., MP3, OGG), decode to PCM on-the-fly
    if (enc != AudioFormat.Encoding.PCM_SIGNED
        && enc != AudioFormat.Encoding.PCM_UNSIGNED) {
        AudioFormat pcm = new AudioFormat(
            AudioFormat.Encoding.PCM_SIGNED,
            format.getSampleRate(), 16,
            format.getChannels(),
            format.getChannels() * 2,
            format.getSampleRate(), false);
        ais = AudioSystem.getAudioInputStream(pcm, ais);
        format = pcm;
        sampleSize = 16;
        isBigEndian = false;
        isSigned = true;
    }

    byte[] allBytes = ais.readAllBytes();
    ais.close();

    int totalSamples = allBytes.length / ((sampleSize/8) * numChannels);
    float[] samples = new float[totalSamples];

    for (int i = 0; i < totalSamples; i++) {
        double sum = 0;
        for (int ch = 0; ch < numChannels; ch++) {
            // Read raw bytes, handle endianness
            // Normalize to [-1.0, 1.0]
            // ...
        }
        samples[i] = (float) Math.max(-1.0, Math.min(1.0, sum / numChannels));
    }
    return samples;
}
```

**Explanation:**
- `AudioSystem.getAudioInputStream(file)` reads the audio file using Java Sound API
- If the format is **not PCM** (like MP3 or OGG), it creates a decoding pipeline: `AudioSystem.getAudioInputStream(pcmFormat, originalStream)` — this uses the SPI libraries (jlayer, mp3spi, vorbisspi) transparently
- All raw bytes are read, then converted sample-by-sample:
  - Supports 8-bit, 16-bit, 24-bit, 32-bit sample sizes
  - Handles big-endian and little-endian byte order
  - Handles signed and unsigned formats
  - **Averages multiple channels** into mono (sum / numChannels)
  - **Normalizes** to the range [-1.0, 1.0]

---

## 1.5 Waveform Display

**File:** `src/ui/WaveformPanel.java`

```java
// Line 28
public void setSamples(float[] samples, double durationSec) {
    this.samples = samples;
    this.durationSec = durationSec;
    repaint();
}
```

The actual drawing in `paintComponent()` (line 41):

```java
private void drawBars(Graphics2D g2, int drawW, int drawH, int midY, int padLeft) {
    int totalPixels = drawW;
    int samplesPerPixel = Math.max(1, samples.length / totalPixels);
    double scale = (drawH / 2.0) * 0.92;

    for (int x = 0; x < totalPixels; x++) {
        int start = x * samplesPerPixel;
        int end = Math.min(start + samplesPerPixel, samples.length);

        float max = 0;
        for (int i = start; i < end; i++) {
            float abs = Math.abs(samples[i]);
            if (abs > max) max = abs;
        }

        int barHeight = Math.max(1, (int) (max * scale));
        int px = padLeft + x;
        g2.drawLine(px, midY - barHeight, px, midY + barHeight);
    }
}
```

**Explanation:**
- Audio might have 100,000+ samples but the panel is only ~600 pixels wide
- `samplesPerPixel` groups multiple samples into each horizontal pixel
- For each pixel column, it finds the **peak absolute value** among all samples in that range
- Draws a vertical bar from center (zero) to that peak height
- This shows the classic waveform envelope — the loudness over time
- `drawGrid()` adds horizontal lines, `drawTimeScale()` adds time labels along the bottom
