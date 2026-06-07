# Requirement 9: Reset Original Audio Values

**Original Text:**
> إعادة ضبط القيم الأصلية للملف الصوتي

**Translation:** Reset the original values of the audio file.

---

## Code Overview

Two levels of reset:
1. **`CompressionPanel.resetAll()`** — resets the compression panel only
2. **`MainFrame.resetAll()`** — resets the entire application (called from the "Reset All" button)

---

## 9.1 CompressionPanel.resetAll()

**File:** `src/ui/CompressionPanel.java`, line 1008

```java
public void resetAll() {
    stopPlayback();              // 1. Stop any audio playing
    cancelCompression();         // 2. Cancel any running compression
    compressedData = null;       // 3. Clear compressed data
    decompressedSamples = null;  // 4. Clear decompressed data
    currentAlgo = null;          // 5. Clear algorithm reference
    lastMetrics = null;          // 6. Clear quality metrics
    lastAlgoName = null;
    lastAlgoParams = null;
    compressTimeMs = 0;

    // 7. Reset parameter spinners to defaults
    algoCombo.setSelectedIndex(0);      // NLQ
    nlLevelsSpinner.setValue(256);
    dpcmLevelsSpinner.setValue(16);
    admStepSpinner.setValue(0.01);
    dmStepSpinner.setValue(0.01);
    pdcLevelsSpinner.setValue(16);

    // 8. Reset rate combo
    rateCombo.removeAllItems();
    rateCombo.addItem("Original");

    // 9. Clear all displays
    waveformPanel.clear();
    clearCompInfo();             // size, ratio, bitrate, time = "—"
    clearMetrics();              // hide metrics panel
    monitorPanel.clearData();

    // 10. Hide/reset UI elements
    progressBar.setVisible(false);
    progressBar.setValue(0);
    cancelBtn.setVisible(false);
    saveBtn.setEnabled(false);
    reportBtn.setEnabled(false);
    playBtn.setEnabled(false);
    stopBtn.setEnabled(false);
    compressBtn.setEnabled(false);
    statusLabel.setText(" ");
}
```

**What each step does:**

| # | What | Why |
|---|------|-----|
| 1 | `stopPlayback()` | Stops any audio currently playing through CompressionPanel |
| 2 | `cancelCompression()` | If compression is running, cancels the SwingWorker |
| 3–6 | Clear data fields | Frees memory, prevents stale data from being used |
| 7 | Reset spinners | Returns algorithm parameters to defaults |
| 8 | Reset rate combo | Clears sample rate options (will be repopulated when new audio loads) |
| 9 | Clear displays | Waveform, info row, metrics, monitor graphs — all blank |
| 10 | Reset buttons | All action buttons disabled, progress hidden |

The `resetBtn` in the button bar calls this:
```java
resetBtn.addActionListener(e -> resetAll());    // line 252
```

---

## 9.2 MainFrame.resetAll() — Full Application Reset

**File:** `src/ui/MainFrame.java`, line 92

```java
private void resetAll() {
    audioPlayer.close();              // 1. Close audio player
    originalSamples = null;           // 2. Clear audio data
    originalSampleRate = 0;
    currentFile = null;
    leftPanel.clearAll();             // 3. Reset left panel
    compressionPanel.resetAll();      // 4. Reset compression panel
}
```

Called from the red "Reset All" button in the top-right corner:
```java
// Line 62
JButton resetBtn = createResetButton();
resetBtn.addActionListener(e -> resetAll());
```

---

## 9.3 LeftPanel.clearAll()

**File:** `src/ui/LeftPanel.java`, line 289

```java
public void clearAll() {
    stopPlayback();
    originalSamples = null;
    originalSampleRate = 0;
    currentFile = null;
    waveformPanel.clear();            // clear waveform
    centerCards.show(centerWrapper, "drop");  // switch back to drop zone
    fileNameLabel.setText(" ");
    playBtn.setEnabled(false);
    stopBtn.setEnabled(false);
    setAudioInfo(null);               // set all properties to "—"
}
```

**Explanation:**
- Stops any playback happening in the left panel
- Clears audio data references
- Switches the center display from waveform back to the **drag-and-drop zone**
- Resets file name and metadata labels to their initial state
