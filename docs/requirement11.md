# Requirement 11: Save Compressed Audio to Disk

**Original Text:**
> حفظ الملف الصوتي بعد الضغط على القرص الصلب

**Translation:** Save the compressed audio file to the hard disk.

---

## Code Overview

After compression, the **"Save As"** button opens a `JFileChooser` with four format options:
- `.compressed` — saves the raw compressed bytes
- `.wav` — saves decompressed audio as WAV
- `.aiff` — saves decompressed audio as AIFF
- `.au` — saves decompressed audio as AU

---

## 11.1 Save Button

**File:** `src/ui/CompressionPanel.java`

```java
// Line 242-243
saveBtn = btn("Save As", new Color(180, 130, 50));
saveBtn.setEnabled(false);          // disabled until compression done

// Line 255
saveBtn.addActionListener(e -> saveAs());
```

Enabled after compression or after loading a `.compressed` file:
```java
// In done() after compression:  line 553
saveBtn.setEnabled(true);

// In loadCompressedFile():      line 800
saveBtn.setEnabled(true);
```

---

## 11.2 The saveAs() Method

**File:** `src/ui/CompressionPanel.java`, line 861

```java
private void saveAs() {
    if (compressedData == null || currentFile == null) return;

    JFileChooser fc = new JFileChooser(currentFile.getParent());
    String n = currentFile.getName();
    int d = n.lastIndexOf('.');
    String baseName = d > 0 ? n.substring(0, d) : n;
    fc.setDialogTitle("Save As");

    // Define four format filters
    javax.swing.filechooser.FileNameExtensionFilter compFilter =
        new FileNameExtensionFilter("Compressed Audio (*.compressed)", "compressed");
    javax.swing.filechooser.FileNameExtensionFilter wavFilter =
        new FileNameExtensionFilter("WAV Audio (*.wav)", "wav");
    javax.swing.filechooser.FileNameExtensionFilter aiffFilter =
        new FileNameExtensionFilter("AIFF Audio (*.aiff)", "aiff");
    javax.swing.filechooser.FileNameExtensionFilter auFilter =
        new FileNameExtensionFilter("AU Audio (*.au)", "au");

    fc.addChoosableFileFilter(compFilter);
    fc.addChoosableFileFilter(wavFilter);
    fc.addChoosableFileFilter(aiffFilter);
    fc.addChoosableFileFilter(auFilter);
    fc.setFileFilter(wavFilter);              // default: WAV
    fc.setSelectedFile(new File(baseName + ".wav"));  // default name

    if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
        File out = fc.getSelectedFile();
        javax.swing.filechooser.FileFilter sel = fc.getFileFilter();
        try {
            if (sel == compFilter) {
                // Save as .compressed — write raw bytes
                File f = out.getName().toLowerCase().endsWith(".compressed")
                    ? out : new File(out.getPath() + ".compressed");
                java.nio.file.Files.write(f.toPath(), compressedData);
                statusLabel.setText("Saved: " + f.getName());

            } else if (sel == aiffFilter) {
                File f = out.getName().toLowerCase().endsWith(".aiff")
                    ? out : new File(out.getPath() + ".aiff");
                writeAudioFile(f, AudioFileFormat.Type.AIFF);
                statusLabel.setText("Saved: " + f.getName());

            } else if (sel == auFilter) {
                File f = out.getName().toLowerCase().endsWith(".au")
                    ? out : new File(out.getPath() + ".au");
                writeAudioFile(f, AudioFileFormat.Type.AU);
                statusLabel.setText("Saved: " + f.getName());

            } else {  // default: WAV
                File f = out.getName().toLowerCase().endsWith(".wav")
                    ? out : new File(out.getPath() + ".wav");
                writeAudioFile(f, AudioFileFormat.Type.WAVE);
                statusLabel.setText("Saved: " + f.getName());
            }
        } catch (Exception e) {
            statusLabel.setText("Save error: " + e.getMessage());
        }
    }
}
```

**Explanation:**
- Opens a save dialog in the **same directory** as the original file
- Generates a default filename based on the original (e.g., `song.wav`)
- Automatically appends the correct extension if the user omitted it
- For `.compressed`: writes the `byte[]` directly using `Files.write()`
- For audio formats: calls `writeAudioFile()` to convert float[] to PCM and encode

---

## 11.3 Writing Audio Files (WAV/AIFF/AU)

**File:** `src/ui/CompressionPanel.java`, line 911

```java
private void writeAudioFile(File out, AudioFileFormat.Type type) throws Exception {
    if (decompressedSamples == null) throw new Exception("No decompressed audio available");

    int rate = selectedSampleRate > 0 ? selectedSampleRate : 44100;

    // Define format: 16-bit PCM, mono, signed, little-endian
    AudioFormat fmt = new AudioFormat(rate, 16, 1, true, false);

    // Convert float[] to 16-bit PCM byte array
    byte[] pcm = new byte[decompressedSamples.length * 2];
    for (int i = 0; i < decompressedSamples.length; i++) {
        short v = (short) (Math.max(-1f, Math.min(1f, decompressedSamples[i])) * 32767);
        pcm[i*2] = (byte) v;          // low byte (little-endian)
        pcm[i*2+1] = (byte) (v >> 8); // high byte
    }

    // Create AudioInputStream and write
    java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(pcm);
    AudioSystem.write(new AudioInputStream(bais, fmt, decompressedSamples.length), type, out);
}
```

**Step-by-step:**

1. **Format definition:** `AudioFormat(rate, 16, 1, true, false)` means:
   - `rate` = sample rate (e.g., 44100)
   - `16` = bits per sample
   - `1` = mono channel
   - `true` = signed PCM
   - `false` = little-endian byte order

2. **Float-to-PCM conversion:**
   ```java
   short v = (short) (Math.max(-1f, Math.min(1f, decompressedSamples[i])) * 32767);
   pcm[i*2] = (byte) v;          // low byte first (little-endian)
   pcm[i*2+1] = (byte) (v >> 8); // high byte
   ```
   - Clamps each sample to [-1.0, 1.0] (prevents overflow)
   - Scales to 16-bit range: multiply by 32767 (max positive short)
   - Splits into little-endian bytes

3. **`AudioSystem.write()`** handles the file format encoding:
   - `.wav` → `AudioFileFormat.Type.WAVE`
   - `.aiff` → `AudioFileFormat.Type.AIFF`
   - `.au` → `AudioFileFormat.Type.AU`

---

## 11.4 Summary of Save Paths

```
User clicks "Save As"
        │
        ├── Filter = "Compressed Audio" → Files.write(compressedData)
        │      Saves the raw compressed bytes directly
        │
        ├── Filter = "WAV" → writeAudioFile(Type.WAVE)
        │      float[] → PCM bytes → AudioSystem.write → .wav
        │
        ├── Filter = "AIFF" → writeAudioFile(Type.AIFF)
        │      float[] → PCM bytes → AudioSystem.write → .aiff
        │
        └── Filter = "AU" → writeAudioFile(Type.AU)
               float[] → PCM bytes → AudioSystem.write → .au
```
