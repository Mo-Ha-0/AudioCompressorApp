# Requirement 3: Display Audio File Properties

**Original Text:**
> عرض خصائص الملف الصوتي تلقائيا وتشمل: حجم الملف، المدة الزمنية، معدل أخذ العينات، عدد القنوات الصوتية، معدل البت، نوع الترميز

**Translation:** Automatically display audio file properties including: file size, duration, sample rate, number of channels, bit rate, encoding type.

---

## Code Overview

Properties are extracted in `MainFrame.extractProperties()` and displayed in `LeftPanel.setAudioInfo()`.

---

## 3.1 Property Extraction

**File:** `src/ui/MainFrame.java`, line 156

```java
private String[] extractProperties(File file, AudioFileFormat aff) {
    AudioFormat fmt = aff.getFormat();
    Map<String, Object> props = aff.properties();

    float sampleRate = fmt.getSampleRate();
    int sampleSize = fmt.getSampleSizeInBits();
    int channels = fmt.getChannels();
    long totalFrames = aff.getFrameLength();
    float frameRate = fmt.getFrameRate();

    // --- Duration ---
    double durationSec = 0;
    if (totalFrames > 0 && frameRate > 0) {
        durationSec = totalFrames / frameRate;
    }
    // Fallback: try "duration" metadata property (for MP3/OGG)
    Object durProp = props.get("duration");
    if (durationSec <= 0 && durProp instanceof Long) {
        durationSec = ((Long) durProp) / 1000000.0;
    }
    // Last resort: read all bytes and calculate
    if (durationSec <= 0) {
        AudioInputStream ais = AudioSystem.getAudioInputStream(file);
        byte[] all = ais.readAllBytes();
        ais.close();
        int frameSize = fmt.getFrameSize();
        if (frameSize > 0 && frameRate > 0) {
            totalFrames = all.length / frameSize;
            durationSec = totalFrames / frameRate;
        }
    }

    // --- Bit Rate ---
    int bitRate = 0;
    // Try "bitrate" property (from MP3/OGG metadata)
    Object brProp = props.get("bitrate");
    if (brProp instanceof Integer) bitRate = (Integer) brProp;
    // Try "mp3.frame.bitrate" property
    brProp = props.get("mp3.frame.bitrate");
    if (bitRate <= 0 && brProp instanceof Integer) bitRate = (Integer) brProp;
    // Calculate from format (for PCM)
    if (bitRate <= 0 && sampleSize > 0) {
        bitRate = (int) (sampleRate * sampleSize * channels);
    }
    // Estimate from file size / duration
    if (bitRate <= 0 && durationSec > 0) {
        bitRate = (int) (file.length() * 8 / durationSec);
    }

    // --- Encoding Name ---
    String encodingName = fmt.getEncoding().toString();
    if (encodingName.contains("MPEG")) encodingName = "MPEG Layer 3";
    else if (encodingName.contains("PCM")) encodingName = "PCM";
    else if ("VORBIS".equalsIgnoreCase(encodingName)) encodingName = "Vorbis";

    return new String[]{
        formatFileSize(file.length()),      // e.g. "1.2 MB"
        formatDuration(durationSec),        // e.g. "1:30"
        sampleRate > 0 ? String.format("%.0f Hz", sampleRate) : "\u2014",
        channels == 1 ? "Mono" : channels == 2 ? "Stereo" : channels + " ch",
        bitRate > 0 ? bitRate + " bps (" + (bitRate / 1000) + " kbps)" : "\u2014",
        encodingName
    };
}
```

**Explanation of each property:**

| Property | Extraction | Fallback Chain |
|----------|-----------|----------------|
| **File Size** | `file.length()` → `formatBytes()` | None |
| **Duration** | `totalFrames / frameRate` | → metadata `"duration"` → read all bytes |
| **Sample Rate** | `fmt.getSampleRate()` | → default 44100 if ≤ 0 |
| **Channels** | `fmt.getChannels()` | → "Mono"/"Stereo"/"N ch" |
| **Bit Rate** | `fmt.getSampleSizeInBits()` calculation | → `"bitrate"` metadata → `"mp3.frame.bitrate"` → file-based estimate |
| **Encoding** | `fmt.getEncoding()` | → human-readable name |

---

## 3.2 Property Display

**File:** `src/ui/LeftPanel.java`

The info panel is created in `createInfoPanel()` (line 156) as a `GridBagLayout` with 6 rows:

```java
// Line 167
String[][] fields = {
    {"Size:", "-"}, {"Duration:", "-"},
    {"Sample Rate:", "-"}, {"Channels:", "-"},
    {"Bit Rate:", "-"}, {"Encoding:", "-"}
};
JLabel[] vals = new JLabel[6];  // stored as fields: fileSizeVal, durationVal, etc.

for (int i = 0; i < fields.length; i++) {
    int col = i < 3 ? 0 : 2;   // Two columns: 3 items in left, 3 in right
    int row = i < 3 ? i : i - 3;
    // ... add label (key) and value side by side
}
```

When properties arrive:

```java
// Line 240
public void setAudioInfo(String[] values) {
    JLabel[] labels = {fileSizeVal, durationVal, sampleRateVal,
                       channelsVal, bitRateVal, encodingVal};
    if (values == null) {
        for (JLabel l : labels) l.setText("\u2014");   // dash = empty
    } else {
        for (int i = 0; i < Math.min(values.length, labels.length); i++)
            labels[i].setText(values[i]);
    }
}
```

**Explanation:**
- The panel uses 2 columns × 3 rows layout
- Keys are in bold, values in plain text
- Initially all values show `"—"` (em dash) until a file is loaded
- `setAudioInfo(null)` resets to dashes (used in `clearAll()` and during loading)
- The values are `JLabel` references stored as class fields for direct updating

---

## 3.3 Helper Formatters

**File:** `src/ui/MainFrame.java`

```java
// Line 235
private String formatFileSize(long bytes) {
    if (bytes < 1024) return bytes + " B";
    if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
    return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
}

// Line 241
private String formatDuration(double seconds) {
    if (seconds <= 0) return "\u2014";
    return String.format("%d:%02d", (int)(seconds/60), (int)(seconds%60));
}
```

These produce clean human-readable strings like `"1.23 MB"` and `"1:30"`.
