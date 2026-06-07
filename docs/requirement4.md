# Requirement 4: Compress Audio Using at Least 3 Algorithms

**Original Text:**
> إمكانية ضغط الملفات الصوتية باستخدام ثلاث خوارزميات على الأقل من الخوارزميات التالية: Nonlinear Quantization, DPCM, Predictive Differential Coding, Delta Modulation, Adaptive Delta Modulation

**Translation:** Ability to compress audio files using at least three of the following algorithms: Nonlinear Quantization, DPCM, Predictive Differential Coding, Delta Modulation, Adaptive Delta Modulation.

---

The app implements **all five** algorithms. Each extends the abstract base class `CompressionAlgorithm`.

---

## 4.1 Abstract Base Class

**File:** `src/algorithm/CompressionAlgorithm.java`

```java
public abstract class CompressionAlgorithm {
    protected String name;

    public CompressionAlgorithm(String name) {
        this.name = name;
    }
    public String getName() { return name; }

    public abstract byte[] compress(float[] samples, int sampleRate);
    public abstract float[] decompress(byte[] compressedData);
    public abstract String getParametersSummary();
    public int getHeaderSize() { return 12; }  // default block header size

    // Binary conversion utilities (big-endian)
    protected byte[] intToBytes(int v) {
        return new byte[]{(byte)(v >> 24), (byte)(v >> 16), (byte)(v >> 8), (byte)v};
    }
    protected int bytesToInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off+1] & 0xFF) << 16)
             | ((b[off+2] & 0xFF) << 8) | (b[off+3] & 0xFF);
    }
}
```

**Explanation:**
- `compress()` takes `float[]` samples (-1.0 to 1.0) and returns `byte[]` compressed data
- `decompress()` reverses the process
- `intToBytes()`/`bytesToInt()` handle big-endian 4-byte integer serialization, used by all algorithms for their block headers
- `getHeaderSize()` returns how many bytes the algorithm uses for its block header (12–20 bytes)

---

## 4.2 Algorithm 1: Nonlinear Quantization (Mu-Law)

**File:** `src/algorithm/NonlinearQuantization.java`

### The Math

Mu-law encoding is a **companding** (compress + expand) technique:

```
Compression:  F(x) = sign(x) × ln(1 + μ|x|) / ln(1 + μ)    where μ = 255
Expansion:    F⁻¹(y) = sign(y) × (e^(|y| × ln(1+μ)) - 1) / μ
```

This allocates **more quantization levels to quiet sounds** (where the ear is sensitive) and **fewer to loud sounds**.

### Code

```java
public class NonlinearQuantization extends CompressionAlgorithm {
    private final int levels;          // Number of quantization levels (2-256)
    private final int bitsPerSample;   // ceil(log2(levels))
    private final int samplesPerByte;  // 8 / bitsPerSample (packs multiple samples)
    private final int mask;            // (1 << bitsPerSample) - 1
    private static final double MU = 255.0;
    private static final double LN_1P_MU = Math.log(1 + MU);

    public byte[] compress(float[] samples, int sampleRate) {
        byte[] data = new byte[12 + packedLen];
        // Header: algoID=1, sampleCount, levels
        System.arraycopy(intToBytes(1), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        System.arraycopy(intToBytes(levels), 0, data, 8, 4);

        for (int i = 0; i < n; i++) {
            double s = Math.max(-1.0, Math.min(1.0, samples[i]));

            // Step 1: Apply mu-law companding
            double muVal = Math.log(1 + MU * Math.abs(s)) / LN_1P_MU;
            muVal = Math.copySign(muVal, s);  // preserve sign

            // Step 2: Quantize to N levels
            int quant = (int) Math.round((muVal + 1.0) / 2.0 * (levels - 1));
            if (quant < 0) quant = 0;
            if (quant >= levels) quant = levels - 1;

            // Step 3: Pack into bytes (e.g., 2 samples/byte for 4-bit)
            int byteIdx = 12 + i / samplesPerByte;
            int shift = (samplesPerByte - 1 - (i % samplesPerByte)) * bitsPerSample;
            data[byteIdx] |= (byte) ((quant & mask) << shift);
        }
        return data;
    }

    public float[] decompress(byte[] compressedData) {
        // Reverse of compress:
        // 1. Read quantized value from packed bits
        // 2. Dequantize to mu-law domain: muVal = 2*raw/(levels-1) - 1
        // 3. Apply mu-law expansion: abs = (e^(|muVal| * ln(1+μ)) - 1) / μ
        // 4. Restore sign
    }
}
```

**Parameter choices:**
- **Levels = 256** → 8 bits/sample → 1 sample/byte → **50% compression** (from 16-bit)
- **Levels = 16** → 4 bits/sample → 2 samples/byte → **75% compression**
- **Levels = 4** → 2 bits/sample → 4 samples/byte → **87.5% compression**

---

## 4.3 Algorithm 2: DPCM

**File:** `src/algorithm/DPCM.java`

### The Math

Instead of storing each sample, store the **difference** from the previous sample:

```
predicted = previous_reconstructed
error = actual - predicted    ← this is what gets quantized and stored
reconstructed = predicted + dequantized_error
```

The error is typically small (audio changes slowly), so it needs fewer bits.

### Code

```java
public class DPCM extends CompressionAlgorithm {
    private final int levels;
    private final int bitsPerSample;   // ceil(log2(levels))
    private final int samplesPerByte;  // 8 / bitsPerSample
    private final int mask;

    public byte[] compress(float[] samples, int sampleRate) {
        byte[] data = new byte[16 + packedLen];
        // Header: algoID=2, sampleCount, levels
        System.arraycopy(intToBytes(2), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        System.arraycopy(intToBytes(levels), 0, data, 8, 4);

        // Store first sample as raw 32-bit float
        int firstBits = Float.floatToIntBits(samples[0]);
        data[12] = (byte)(firstBits >> 24); data[13] = (byte)(firstBits >> 16);
        data[14] = (byte)(firstBits >> 8);  data[15] = (byte)firstBits;

        float reconstructed = samples[0];
        float halfLevel = levels / 2.0f;

        for (int i = 1; i < n; i++) {
            float predicted = reconstructed;
            float error = samples[i] - predicted;
            error = Math.max(-1.0f, Math.min(1.0f, error));

            // Quantize error: map [-1,1] to [0, levels-1]
            int qIdx = (int) Math.round((error + 1.0f) * halfLevel);
            if (qIdx < 0) qIdx = 0;
            if (qIdx >= levels) qIdx = levels - 1;

            // Dequantize and reconstruct (feeds back into next prediction)
            float dequant = (qIdx / halfLevel) - 1.0f;
            reconstructed = predicted + dequant;
            reconstructed = Math.max(-1.0f, Math.min(1.0f, reconstructed));

            // Pack into bits
            int byteIdx = 16 + (i-1) / samplesPerByte;
            int shift = (samplesPerByte - 1 - ((i-1) % samplesPerByte)) * bitsPerSample;
            data[byteIdx] |= (byte) ((qIdx & mask) << shift);
        }
        return data;
    }
}
```

**Key insight — the feedback loop:** Both compressor and decompressor maintain the **same reconstructed value**. Why? Because the compressor feeds back the **dequantized** error (not the original error). This means the decompressor will reconstruct exactly the same values, and errors **don't accumulate**.

**Parameter choices:**
- **Levels = 16** → 4 bits/sample → **75% compression** (good quality for speech)
- **Levels = 8** → 3 bits/sample → **81.25% compression**
- **Levels = 4** → 2 bits/sample → **87.5% compression** (audible for music)

---

## 4.4 Algorithm 3: Predictive Differential Coding

**File:** `src/algorithm/PredictiveDifferentialCoding.java`

### The Math

Uses a **second-order predictor** — looks at the last two samples:

```
predicted = 2 × samples[n-1] - samples[n-2]
```

This is a linear extrapolation. If the signal is a smooth curve, this predicts better than just "same as last."

### Code

```java
public class PredictiveDifferentialCoding extends CompressionAlgorithm {
    // Same structure as DPCM, but with different predictor

    public byte[] compress(float[] samples, int sampleRate) {
        byte[] data = new byte[20 + packedLen];
        // Header: algoID=5, sampleCount, levels
        System.arraycopy(intToBytes(5), 0, data, 0, 4);
        // ...

        // Store first TWO samples as raw 32-bit floats
        int firstBits = Float.floatToIntBits(samples[0]);
        data[12] = ...; data[13] = ...; data[14] = ...; data[15] = ...;
        int secondBits = Float.floatToIntBits(samples[1]);
        data[16] = ...; data[17] = ...; data[18] = ...; data[19] = ...;

        float[] reconstructed = new float[n];
        reconstructed[0] = samples[0];
        reconstructed[1] = samples[1];
        float halfLevel = levels / 2.0f;

        for (int i = 2; i < n; i++) {
            // Second-order prediction
            float predicted = 2 * reconstructed[i-1] - reconstructed[i-2];
            if (predicted > 1.0f) predicted = 1.0f;
            if (predicted < -1.0f) predicted = -1.0f;

            float error = samples[i] - predicted;
            // ... quantize error, reconstruct, pack bits (same as DPCM)
        }
        return data;
    }
}
```

**Difference from DPCM:**
- Stores **two** initial samples instead of one (20-byte header vs 16)
- Predictor: `2×prev - prev2` instead of just `prev`
- Works better for signals with inertia (music, smooth tones)

---

## 4.5 Algorithm 4: Delta Modulation (Fixed-Step)

**File:** `src/algorithm/DeltaModulation.java`

### The Math

The simplest possible PCM — **1 bit per sample**:

```
if sample > reconstructed: output 1, reconstructed += step
else:                      output 0, reconstructed -= step
```

### Code

```java
public class DeltaModulation extends CompressionAlgorithm {
    private final double stepSize;

    public byte[] compress(float[] samples, int sampleRate) {
        int n = samples.length;
        int packedLen = (n + 7) / 8;  // 8 samples per byte
        byte[] data = new byte[12 + packedLen];
        System.arraycopy(intToBytes(4), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        System.arraycopy(intToBytes((int)(stepSize * 100000)), 0, data, 8, 4);

        double reconstructed = 0;

        for (int i = 0; i < n; i++) {
            int bit = samples[i] > reconstructed ? 1 : 0;
            reconstructed += bit == 1 ? stepSize : -stepSize;
            if (reconstructed > 1.0) reconstructed = 1.0;
            if (reconstructed < -1.0) reconstructed = -1.0;

            if (bit == 1) {
                data[12 + i / 8] |= (byte) (1 << (7 - (i % 8)));  // set bit
            }
            // bit 0 = leave as 0
        }
        return data;
    }
}
```

**Compression:** 1 bit/sample → **93.75% compression** from 16-bit

**Limitation:** Fixed step size. Too small → can't follow fast changes ("slope overload"). Too large → noisy around quiet parts ("granular noise").

---

## 4.6 Algorithm 5: Adaptive Delta Modulation

**File:** `src/algorithm/AdaptiveDeltaModulation.java`

### The Math

Same 1-bit approach, but the **step size adapts**:

```
if 3+ consecutive same bits: step × 1.5   (catching up to fast signal)
if just changed direction:   step ÷ 1.5   (more precision at steady level)
```

### Code

```java
public class AdaptiveDeltaModulation extends CompressionAlgorithm {
    private final double initialStep;
    private static final double STEP_MULTIPLIER = 1.5;
    private static final double STEP_DIVIDER = 1.0 / 1.5;
    private static final int ADAPT_THRESHOLD = 3;

    public byte[] compress(float[] samples, int sampleRate) {
        // Same structure as DM, but step changes dynamically
        double step = initialStep;
        int consecutive = 0;
        int lastBit = -1;

        for (int i = 0; i < n; i++) {
            // Same 1-bit comparison as DM
            int bit = samples[i] > reconstructed ? 1 : 0;
            reconstructed += bit == 1 ? step : -step;

            // Adaptation logic
            if (bit == lastBit) {
                consecutive++;
            } else {
                consecutive = 1;
                lastBit = bit;
            }
            if (consecutive >= ADAPT_THRESHOLD) {
                step *= STEP_MULTIPLIER;   // grow step
                if (step > 0.5) step = 0.5;
            } else if (consecutive == 1 && i > 0) {
                step *= STEP_DIVIDER;      // shrink step
                if (step < 0.0001) step = 0.0001;
            }
            // Output bit
            if (bit == 1) {
                data[12 + i / 8] |= (byte) (1 << (7 - (i % 8)));
            }
        }
        return data;
    }
}
```

**Why adaptation helps:**
- When the signal changes rapidly (e.g., a drum hit), consecutive same bits mean "keep going the same direction" → step grows to keep up
- When the signal is steady (e.g., sustained note), bits alternate → step shrinks for finer precision
- Same 1 bit/sample compression, but **better audio quality** than fixed-step DM

---

## 4.7 Algorithm Selection in the UI

**File:** `src/ui/CompressionPanel.java`

```java
// Line 132: Algorithm combo box
algoCombo = new JComboBox<>(new String[]{
    "Nonlinear Quantization",           // index 0 → algoID=1
    "Differential Pulse Code Modulation", // index 1 → algoID=2
    "Adaptive Delta Modulation",         // index 2 → algoID=3
    "Delta Modulation",                  // index 3 → algoID=4
    "Predictive Differential Coding"     // index 4 → algoID=5
});

// Line 459-465: Instantiation in startCompression()
int idx = algoCombo.getSelectedIndex();
switch (idx) {
    case 0: currentAlgo = new NonlinearQuantization((int) nlLevelsSpinner.getValue()); break;
    case 1: currentAlgo = new DPCM((int) dpcmLevelsSpinner.getValue()); break;
    case 2: currentAlgo = new AdaptiveDeltaModulation((double) admStepSpinner.getValue()); break;
    case 3: currentAlgo = new DeltaModulation((double) dmStepSpinner.getValue()); break;
    case 4: currentAlgo = new PredictiveDifferentialCoding((int) pdcLevelsSpinner.getValue()); break;
}
```

The combo index determines which algorithm is instantiated. Each algorithm's **specific parameters** (levels or step size) come from the corresponding `JSpinner`.
