# Requirement 5: Decompress Audio

**Original Text:**
> إمكانية فك ضغط الملف الصوتي

**Translation:** Ability to decompress the audio file.

---

## Code Overview

Decompression happens in two places:
1. **Automatic decompression after compression** — in `CompressionPanel.startCompression()`, the compressed data is immediately decompressed for preview
2. **Loading a `.compressed` file** — via `CompressionPanel.loadCompressedFile()`

---

## 5.1 Loading a .compressed File

**File:** `src/ui/CompressionPanel.java`, line 737

```java
private void loadCompressedFile() {
    JFileChooser fc = new JFileChooser(currentFile != null ? currentFile.getParent() : ".");
    fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
        "Compressed Audio (*.compressed)", "compressed"));
    if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

    try {
        byte[] data = java.nio.file.Files.readAllBytes(fc.getSelectedFile().toPath());
        if (data.length < 12) throw new Exception("File too small");

        resetAll();  // clear current state

        int magic = bytesToInt(data, 0);

        if (magic == MAGIC || magic == MAGIC_OLD) {
            int algoId = bytesToInt(data, 4);
            int nSamples = bytesToInt(data, 8);
            int param = bytesToInt(data, 12);
            boolean oldFmt = magic == MAGIC_OLD;
            int rate = oldFmt ? 44100 : bytesToInt(data, 16);
            selectedSampleRate = rate;

            // Instantiate the correct algorithm based on stored algoId
            switch (algoId) {
                case 1: currentAlgo = new NonlinearQuantization(param); break;
                case 2: currentAlgo = new DPCM(param); break;
                case 3: currentAlgo = new AdaptiveDeltaModulation(param / 100000.0); break;
                case 4: currentAlgo = new DeltaModulation(param / 100000.0); break;
                case 5: currentAlgo = new PredictiveDifferentialCoding(param); break;
                default: throw new Exception("Unknown algorithm ID: " + algoId);
            }
            compressedData = data;
        } else {
            // Old format (no magic number): first 4 bytes = algoId
            int algoId = bytesToInt(data, 0);
            int param = bytesToInt(data, 8);
            selectedSampleRate = 44100;
            // ... same switch to instantiate algorithm ...
            compressedData = data;
        }

        // Decompress and display
        decompressedSamples = decompressCombined(compressedData);
        currentFile = fc.getSelectedFile();

        waveformPanel.setSamples(decompressedSamples,
            decompressedSamples.length / (double) selectedSampleRate);

        // Update info row
        long origBytes = originalSamples != null ? originalSamples.length * 2L : compressedData.length * 10L;
        long compBytes = compressedData.length;
        double ratio = origBytes > 0 ? (double) compBytes / origBytes * 100 : 0;
        compSizeVal.setText(formatBytes(compBytes) + " / " + formatBytes(origBytes));
        compRatioVal.setText(String.format("%.1f%% (%.1f%% saved)", ratio, 100 - ratio));
        compBitRateVal.setText(currentAlgo.getParametersSummary() + " (" + getAlgoBitRate() + " b/sample)");
        compTimeVal.setText("\u2014");

        // Enable buttons
        saveBtn.setEnabled(true);
        reportBtn.setEnabled(false);    // no original to compare
        playBtn.setEnabled(true);
        stopBtn.setEnabled(true);

        // Compare with original if still loaded
        if (originalSamples != null) {
            lastMetrics = new QualityMetrics(originalSamples, decompressedSamples, ...);
            displayMetrics();
        }
    } catch (Exception e) {
        statusLabel.setText("Error: " + e.getMessage());
    }
}
```

**Step-by-step:**
1. Opens a file chooser filtered for `.compressed` files
2. Reads the entire file into a `byte[]`
3. Parses the **magic number** (`0x4D505243` = "MPRC") to determine the format
4. Reads the **algorithm ID** from the header → instantiates the correct algorithm with stored parameters
5. Calls `decompressCombined(data)` to get `float[]` audio
6. Shows the waveform, updates the info row, enables Play/Save

---

## 5.2 The Multi-Block Decompressor

**File:** `src/ui/CompressionPanel.java`, line 683

```java
float[] decompressCombined(byte[] data) {
    int magic = bytesToInt(data, 0);
    if (magic != MAGIC && magic != MAGIC_OLD) {
        // Not a combined file — single block, decompress directly
        if (currentAlgo != null) return currentAlgo.decompress(data);
        throw new RuntimeException("Unknown format");
    }
    boolean oldFmt = magic == MAGIC_OLD;
    int hdrSize = oldFmt ? HEADER_SIZE_OLD : HEADER_SIZE;
    int numBlocks = bytesToInt(data, oldFmt ? 16 : 20);
    selectedSampleRate = oldFmt ? 44100 : bytesToInt(data, 16);

    // Iterate through all blocks
    List<float[]> allBlocks = new ArrayList<>(numBlocks);
    int offset = hdrSize;
    for (int b = 0; b < numBlocks; b++) {
        int blockLen = bytesToInt(data, offset);  // 4-byte length prefix
        offset += 4;
        byte[] blockData = new byte[blockLen];
        System.arraycopy(data, offset, blockData, 0, blockLen);
        offset += blockLen;

        allBlocks.add(currentAlgo.decompress(blockData));  // decompress each block
    }

    // Concatenate all blocks into one float[]
    int total = 0;
    for (float[] blk : allBlocks) total += blk.length;
    float[] result = new float[total];
    int pos = 0;
    for (float[] blk : allBlocks) {
        System.arraycopy(blk, 0, result, pos, blk.length);
        pos += blk.length;
    }
    return result;
}
```

**Explanation:**
- The `.compressed` file may contain **multiple blocks** (the compressor splits long audio into 2–10 blocks)
- Each block has a **4-byte length prefix** followed by the block's compressed bytes
- Each block is decompressed independently using `currentAlgo.decompress()`
- All block results are concatenated into a single `float[]` array
- The algorithm's own `decompress()` method handles its internal format (e.g., mu-law expansion for NLQ, prediction loop for DPCM)

---

## 5.3 Auto-Decompression After Compression

**File:** `src/ui/CompressionPanel.java`, inside `done()` (line 518)

```java
protected void done() {
    // ... worker finished ...
    compressedData = get();  // the compressed byte[]

    // Immediately decompress for preview
    decompressedSamples = decompressCombined(compressedData);
    selectedSampleRate = inputRate;

    // Show waveform of decompressed audio
    waveformPanel.setSamples(decompressedSamples,
        decompressedSamples.length / (double) inputRate);

    // Calculate and display metrics by comparing original vs decompressed
    lastMetrics = new QualityMetrics(originalSamples, decompressedSamples, ...);
    displayMetrics();

    // Enable Play, Save, Report
    playBtn.setEnabled(true);
    saveBtn.setEnabled(true);
    reportBtn.setEnabled(true);
}
```

**Why decompress immediately?** Three reasons:
1. **Show waveform** of the result
2. **Enable playback** so user can hear what was compressed
3. **Compute quality metrics** (MSE, SNR, PSNR) by comparing original vs decompressed
