# Requirement 7: Real-Time Performance Monitoring

**Original Text:**
> مراقبة الأداء أثناء التنفيذ (في الزمن الحقيقي): عرض شريط تقدم يوضح نسبة الإنجاز. عرض رسوم بيانية توضح: نسبة الضغط أثناء التنفيذ، سرعة المعالجة

**Translation:** Real-time performance monitoring during execution: display a progress bar showing completion percentage, display graphs showing: compression ratio during execution, processing speed.

---

## Code Overview

Two components work together:
1. **`JProgressBar`** in `CompressionPanel` — shows completion percentage
2. **`MonitorPanel`** — draws bar charts for compression ratio and processing speed

Both are updated from a `SwingWorker` that processes audio block-by-block.

---

## 7.1 The SwingWorker with Progress Publishing

**File:** `src/ui/CompressionPanel.java`, line 477

```java
compressionWorker = new SwingWorker<byte[], MonitorData>() {

    protected byte[] doInBackground() throws Exception {
        int blockSize = inputSamples.length / numBlocks;

        for (int b = 0; b < numBlocks; b++) {
            if (isCancelled()) return null;

            // Compress one block
            byte[] compressedBlock = currentAlgo.compress(block, inputRate);
            blockResults.add(compressedBlock);
            blockCounts.add(n);

            // Calculate monitor data
            long inputBytes = n * 2L;
            int dataBytes = Math.max(1, compressedBlock.length - currentAlgo.getHeaderSize());
            double ratio = (double) dataBytes / inputBytes;
            long elapsed = System.currentTimeMillis() - startTime;
            double speedKbps = (inputBytes / 1024.0) / Math.max(0.001, elapsed / 1000.0);

            // Publish to UI thread
            publish(new MonitorData(b, numBlocks, ratio, speedKbps, elapsed));
        }

        byte[] combined = combineBlocks(blockResults, blockCounts, inputRate);
        return combined;
    }
};
```

**Explanation:**
- `SwingWorker<byte[], MonitorData>` has two type parameters:
  - `byte[]` = the final result (compressed data)
  - `MonitorData` = intermediate progress data published to the UI
- After each block, `publish(monitorData)` is called
- Java automatically batches `publish()` calls and delivers them to `process()` on the EDT

---

## 7.2 MonitorData — The Progress Payload

**File:** `src/ui/CompressionPanel.java`, line 77

```java
private static class MonitorData {
    int blockIndex;       // which block (0-based)
    int totalBlocks;      // total number of blocks
    double ratio;         // compression ratio for this block
    double speedKbps;     // processing speed in KB/s
    long elapsedMs;       // elapsed time since start
}
```

---

## 7.3 Processing Updates on the UI Thread

**File:** `src/ui/CompressionPanel.java`, line 510

```java
protected void process(List<MonitorData> chunks) {
    MonitorData last = chunks.get(chunks.size() - 1);
    int pct = (last.blockIndex + 1) * 100 / last.totalBlocks;

    // Update progress bar
    progressBar.setValue(pct);
    progressBar.setString(pct + "%");

    // Add data point to monitor panel (bar charts)
    monitorPanel.addDataPoint(last.ratio, last.speedKbps, last.elapsedMs);
}
```

**Explanation:**
- `process()` runs on the **Event Dispatch Thread** (automatically by SwingWorker)
- It takes the **last** chunk (most recent data point) to avoid lag if multiple chunks were batched
- Progress bar: `(blockIndex + 1) / totalBlocks × 100`
- The monitor panel gets a new data point and repaints

---

## 7.4 Progress Bar Setup

**File:** `src/ui/CompressionPanel.java`, line 260

```java
progressBar = new JProgressBar(0, 100);
progressBar.setStringPainted(true);  // shows percentage text
progressBar.setFont(new Font("SansSerif", Font.PLAIN, 10));
progressBar.setPreferredSize(new Dimension(120, 18));
progressBar.setVisible(false);  // hidden until compression starts
```

During compression:
```java
progressBar.setVisible(true);
progressBar.setValue(pct);       // e.g., 73
progressBar.setString("73%");
```

After compression completes, it auto-hides after 1.2 seconds:
```java
new Thread(() -> {
    try { Thread.sleep(1200); } catch (Exception e) {}
    SwingUtilities.invokeLater(() -> progressBar.setVisible(false));
}).start();
```

---

## 7.5 MonitorPanel — Bar Chart Drawing

**File:** `src/ui/MonitorPanel.java`

### Data Storage

```java
public class MonitorPanel extends JPanel {
    private List<double[]> data;  // each entry: [index, ratio, speedKbps, elapsedMs]
    private double maxRatio;
    private double maxSpeed;

    public void addDataPoint(double ratio, double speedKbps, long elapsedMs) {
        data.add(new double[]{data.size(), ratio, speedKbps, elapsedMs});
        if (ratio > maxRatio) maxRatio = ratio;
        if (speedKbps > maxSpeed) maxSpeed = speedKbps;
        repaint();  // trigger redraw
    }
}
```

### Drawing Logic (paintComponent, line 51)

```java
protected void paintComponent(Graphics g) {
    // ... background, grid, section labels ...

    for (int i = 0; i < numBars; i++) {
        double[] d = data.get(i);
        double ratio = d[1];
        double speed = d[2];

        // --- Compression Ratio Bar ---
        int barH = (int) (ratio * maxBarH);
        boolean ok = ratio <= 1.05;            // green if ≤ 105%
        g2.setColor(ok ? RATIO_BAR_OK : RATIO_BAR);  // green or blue
        g2.fillRoundRect(x, yRatio + ratioH - barH, barWidth, barH, 3, 3);

        // Percentage label below bar
        g2.setColor(TEXT_COLOR);
        String pct = String.format("%.0f%%", ratio * 100);
        g2.drawString(pct, x + (barWidth - tw) / 2, yRatio + ratioH - 4);

        // --- Processing Speed Bar ---
        double displaySpeed = maxSpeed > 0 ? speed / maxSpeed : 0;
        int speedBarH = (int) (displaySpeed * maxSpeedBarH);
        g2.setColor(SPEED_BAR);  // orange
        g2.fillRoundRect(x, ySpeed + speedH - speedBarH, barWidth, speedBarH, 3, 3);

        // Speed label
        String spd = String.format("%.0f", speed);
        g2.drawString(spd, x + (barWidth - tw) / 2, ySpeed + speedH - 4);
    }

    // 100% reference line (red dashed)
    g2.setColor(LINE_100);
    float[] dash = {4f, 4f};
    g2.setStroke(new BasicStroke(1f, ...));
    g2.drawLine(padLeft + 2, yRatio, padLeft + drawW - 2, yRatio);
}
```

**What the user sees:**

```
┌─ Compression Ratio ─────┐  ┌─ Processing Speed (KB/s) ─┐
│ 100% ─ ─ ─ ─ ─ ─ ─ ─   │  │                            │
│     ┌──┐                 │  │     ┌──┐                  │
│     │██│  ┌──┐           │  │     │██│  ┌──┐            │
│     │██│  │██│  ┌──┐     │  │     │██│  │██│  ┌──┐      │
│  73%│  │80%│  │95%│      │  │ 120│  │100│  │90│       │
└──────────────────────────┘  └──────────────────────────┘
```

- **Green bars** = good compression (ratio ≤ 105%)
- **Blue bars** = expansion (compressed is larger than original)
- **Red dashed line** = 100% reference (no compression)
- **Orange bars** in bottom chart = processing speed, auto-scaled to max
