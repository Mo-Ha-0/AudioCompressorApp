# Requirement 6: Control Compression Settings Before Execution

**Original Text:**
> إمكانية التحكم بإعدادات الضغط قبل تنفيذه مثل معدل أخذ العينات، عدد مستويات التكميم، نوع الخوارزمية المستخدمة، الخ

**Translation:** Ability to control compression settings before execution, such as sample rate, quantization levels, algorithm type, etc.

---

## Code Overview

All settings are in `CompressionPanel.java` in the top section labeled "Compression Settings".

---

## 6.1 Algorithm Selection

**File:** `src/ui/CompressionPanel.java`

```java
// Line 132
algoCombo = new JComboBox<>(new String[]{
    "Nonlinear Quantization",
    "Differential Pulse Code Modulation",
    "Adaptive Delta Modulation",
    "Delta Modulation",
    "Predictive Differential Coding"
});
algoCombo.addActionListener(e ->
    paramsLayout.show(paramsCard, String.valueOf(algoCombo.getSelectedIndex())));
```

Switching the algorithm changes which parameter panel is visible (via `CardLayout`):

```java
// Line 146-153
paramsLayout = new CardLayout();
paramsCard = new JPanel(paramsLayout);
paramsCard.add(nlqPanel(), "0");   // NLQ params
paramsCard.add(dpcmPanel(), "1");  // DPCM params
paramsCard.add(admPanel(), "2");   // ADM params
paramsCard.add(dmPanel(), "3");    // DM params
paramsCard.add(pdcPanel(), "4");   // PDC params
```

---

## 6.2 Algorithm-Specific Parameter Spinners

Each algorithm has its own panel with a `JSpinner`:

**NLQ Panel** (line 159):
```java
private JPanel nlqPanel() {
    JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    p.add(new JLabel("Levels:"));
    nlLevelsSpinner = new JSpinner(new SpinnerNumberModel(256, 2, 256, 1));
    // Live bit count display:
    JLabel h = new JLabel("bits: 8");
    nlLevelsSpinner.addChangeListener(e -> {
        h.setText("bits: " + (int) Math.ceil(Math.log((int) nlLevelsSpinner.getValue()) / Math.log(2)));
    });
    p.add(nlLevelsSpinner);
    p.add(h);
    return p;
}
```

| Algorithm | Panel | Spinner | Range | Default |
|-----------|-------|---------|-------|---------|
| NLQ | `nlqPanel()` | `nlLevelsSpinner` | 2–256 | 256 |
| DPCM | `dpcmPanel()` | `dpcmLevelsSpinner` | 2–256 | 16 |
| ADM | `admPanel()` | `admStepSpinner` | 0.001–0.5 | 0.01 |
| DM | `dmPanel()` | `dmStepSpinner` | 0.001–0.5 | 0.01 |
| PDC | `pdcPanel()` | `pdcLevelsSpinner` | 2–256 | 16 |

**Live bit count:** As the user adjusts the levels spinner, a label next to it updates:
```
Levels: [256 ▒] bits: 8
Levels: [16  ▒] bits: 4
```
Formula: `bits = ceil(log2(levels))`

---

## 6.3 Sample Rate Downsampling

**File:** `src/ui/CompressionPanel.java`

The rate combo box is populated when audio is loaded:

```java
// Line 390
private void updateRateCombo(int origRate) {
    rateCombo.removeAllItems();
    rateCombo.addItem("Original (" + origRate + " Hz)");
    int[] rates = {8000, 11025, 16000, 22050, 44100};
    for (int r : rates) {
        if (r < origRate) rateCombo.addItem(r + " Hz");
    }
    rateCombo.setSelectedIndex(0);
}
```

Only rates **lower than the original** are offered (downsampling only).

Getting the target rate:

```java
// Line 400
private int getTargetSampleRate() {
    String sel = (String) rateCombo.getSelectedItem();
    if (sel == null || sel.startsWith("Original")) return originalSampleRate;
    String num = sel.replaceAll("[^0-9]", "");
    return num.isEmpty() ? originalSampleRate : Integer.parseInt(num);
}
```

---

## 6.4 Resampling (Sample Rate Conversion)

When a lower rate is selected, the audio is resampled:

```java
// Line 590
private float[] resample(float[] samples, int fromRate, int toRate) {
    if (fromRate == toRate) return samples;

    // Anti-aliasing: low-pass filter before downsampling
    float[] signal = samples;
    if (toRate < fromRate) {
        signal = lowPassFilter(samples, fromRate, toRate);
    }

    // Linear interpolation
    double ratio = (double) toRate / fromRate;
    int newLen = Math.max(1, (int) (signal.length * ratio));
    float[] result = new float[newLen];
    for (int i = 0; i < newLen; i++) {
        double srcPos = i / ratio;
        int srcIdx = (int) srcPos;
        double frac = srcPos - srcIdx;
        if (srcIdx + 1 < signal.length) {
            result[i] = (float) (signal[srcIdx] * (1.0 - frac) + signal[srcIdx + 1] * frac);
        } else {
            result[i] = signal[Math.min(srcIdx, signal.length - 1)];
        }
    }
    return result;
}
```

**The low-pass filter** (line 614) prevents **aliasing** — a distortion caused by frequencies above half the new sample rate:

```java
private float[] lowPassFilter(float[] samples, int fromRate, int toRate) {
    double cutoff = (toRate / 2.0) / fromRate;  // Nyquist frequency
    if (cutoff >= 0.5) return samples;

    // 51-tap FIR filter with Hamming window
    int tapCount = 51;
    float[] taps = new float[tapCount];
    double sum = 0;
    int mid = tapCount / 2;
    for (int i = 0; i < tapCount; i++) {
        int n = i - mid;
        if (n == 0) {
            taps[i] = (float) (2 * Math.PI * cutoff);
        } else {
            taps[i] = (float) (Math.sin(2 * Math.PI * cutoff * n) / n);
        }
        taps[i] *= (float) (0.54 - 0.46 * Math.cos(2 * Math.PI * i / (tapCount - 1)));
        sum += taps[i];
    }
    for (int i = 0; i < tapCount; i++) taps[i] /= sum;

    // Apply filter: convolution
    float[] result = new float[samples.length];
    for (int i = 0; i < samples.length; i++) {
        double val = 0;
        for (int j = 0; j < tapCount; j++) {
            int idx = i + j - mid;
            if (idx >= 0 && idx < samples.length) {
                val += samples[idx] * taps[j];
            }
        }
        result[i] = (float) val;
    }
    return result;
}
```

The filter is a **51-tap FIR low-pass** with:
- **Sinc function** as the ideal filter kernel
- **Hamming window** (`0.54 - 0.46 × cos(2πi/N)`) to reduce ringing artifacts
- **Cutoff frequency** at Nyquist of the target rate (half the target sample rate)
