package mmproject.ui;

import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import mmproject.algorithm.*;

public class CompressionPanel extends JPanel {
    private JComboBox<String> algoCombo;
    private JComboBox<String> rateCombo;
    private JSpinner nlLevelsSpinner, dpcmLevelsSpinner, admStepSpinner, dmStepSpinner, pdcLevelsSpinner;
    private JPanel paramsCard;
    private CardLayout paramsLayout;
    private JButton compressBtn, cancelBtn, loadBtn, resetBtn, saveBtn, reportBtn, playBtn, stopBtn;
    private JProgressBar progressBar;
    private JLabel statusLabel;
    private JLabel compSizeVal, compRatioVal, compTimeVal, compBitRateVal;
    private JLabel valMSE, valSNR, valPSNR, valRatio, valSaving, valOrigBR, valCompBR;
    private JPanel metricsPanel;
    private WaveformPanel waveformPanel;
    private MonitorPanel monitorPanel;

    private QualityMetrics lastMetrics;

    private float[] originalSamples;
    private int originalSampleRate;
    private byte[] compressedData;
    private CompressionAlgorithm currentAlgo;
    private float[] decompressedSamples;
    private int selectedSampleRate;
    private String lastAlgoName, lastAlgoParams;
    private long compressTimeMs;
    private File currentFile;

    private SwingWorker<byte[], MonitorData> compressionWorker;
    private SourceDataLine playLine;
    private Thread playThread;
    private volatile boolean playing = false;

    private Consumer<CompressionResult> onCompressed;

    public static class CompressionResult {
        public final byte[] compressedData;
        public final CompressionAlgorithm algo;
        public final String algoName, algoParams;
        public final long timeMs;
        public final float[] decompressedSamples;
        public final int sampleRate;
        public CompressionResult(byte[] compressedData, CompressionAlgorithm algo,
                String algoName, String algoParams, long timeMs,
                float[] decompressedSamples, int sampleRate) {
            this.compressedData = compressedData;
            this.algo = algo; this.algoName = algoName; this.algoParams = algoParams;
            this.timeMs = timeMs; this.decompressedSamples = decompressedSamples;
            this.sampleRate = sampleRate;
        }
    }

    static final int MAGIC = 0x4D505243;
    static final int MAGIC_OLD = 0x4D505242;
    static final int HEADER_SIZE = 24;
    static final int HEADER_SIZE_OLD = 20;

    private static final Color ACCENT = new Color(64, 128, 255);
    private static final Color BG_CARD = new Color(255, 255, 255);
    private static final Color BG_MAIN = new Color(245, 247, 250);
    private static final Color TEXT_PRIMARY = new Color(30, 32, 38);
    private static final Color TEXT_SECONDARY = new Color(120, 124, 135);
    private static final Color SUCCESS = new Color(40, 180, 90);
    private static final Color CANCEL_BG = new Color(200, 80, 60);

    private static class MonitorData {
        int blockIndex, totalBlocks;
        double ratio, speedKbps;
        long elapsedMs;
        MonitorData(int bi, int tb, double r, double s, long e) {
            blockIndex = bi; totalBlocks = tb; ratio = r; speedKbps = s; elapsedMs = e;
        }
    }

    public CompressionPanel(Consumer<CompressionResult> onCompressed) {
        this.onCompressed = onCompressed;
        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout(0, 4));
        setBackground(BG_CARD);
        setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(new Color(220, 224, 230), 1),
            new EmptyBorder(8, 8, 8, 8)));

        JPanel northGroup = new JPanel(new BorderLayout(0, 4));
        northGroup.setBackground(BG_CARD);
        northGroup.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(new Color(210, 215, 225), 1),
            "Compression Settings", TitledBorder.LEFT, TitledBorder.TOP,
            new Font("SansSerif", Font.BOLD, 11), new Color(64, 128, 255)));
        northGroup.add(createParamsRow(), BorderLayout.NORTH);
        northGroup.add(createButtonBar(), BorderLayout.CENTER);

        waveformPanel = new WaveformPanel();
        waveformPanel.setMinimumSize(new Dimension(200, 100));
        waveformPanel.setBorder(BorderFactory.createTitledBorder(
            BorderFactory.createLineBorder(new Color(210, 215, 225), 1),
            "Audio Waveform", TitledBorder.LEFT, TitledBorder.TOP,
            new Font("SansSerif", Font.BOLD, 11), TEXT_SECONDARY));

        JPanel bottomGroup = new JPanel(new BorderLayout(0, 2));
        bottomGroup.setBackground(BG_CARD);
        bottomGroup.add(createInfoRow(), BorderLayout.NORTH);
        bottomGroup.add(createMetricsGroup(), BorderLayout.CENTER);
        bottomGroup.add(monitorPanel = new MonitorPanel(), BorderLayout.SOUTH);

        add(northGroup, BorderLayout.NORTH);
        add(waveformPanel, BorderLayout.CENTER);
        add(bottomGroup, BorderLayout.SOUTH);
        setInitialState();
    }

    private JPanel createParamsRow() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        p.setBackground(BG_CARD);

        JLabel al = new JLabel("Algorithm:");
        al.setFont(new Font("SansSerif", Font.BOLD, 11)); al.setForeground(TEXT_SECONDARY);
        algoCombo = new JComboBox<>(new String[]{
            "Nonlinear Quantization", "Differential Pulse Code Modulation",
            "Adaptive Delta Modulation", "Delta Modulation", "Predictive Differential Coding"
        });
        algoCombo.setFont(new Font("SansSerif", Font.PLAIN, 11));
        algoCombo.addActionListener(e -> paramsLayout.show(paramsCard, String.valueOf(algoCombo.getSelectedIndex())));
        p.add(al); p.add(algoCombo);

        p.add(new JLabel("  Rate:"));
        rateCombo = new JComboBox<>();
        rateCombo.setFont(new Font("SansSerif", Font.PLAIN, 11));
        rateCombo.addItem("Original");
        p.add(rateCombo);

        paramsLayout = new CardLayout();
        paramsCard = new JPanel(paramsLayout);
        paramsCard.setBackground(BG_CARD);
        paramsCard.add(nlqPanel(), "0");
        paramsCard.add(dpcmPanel(), "1");
        paramsCard.add(admPanel(), "2");
        paramsCard.add(dmPanel(), "3");
        paramsCard.add(pdcPanel(), "4");
        p.add(paramsCard);

        return p;
    }

    private JPanel nlqPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Levels:"));
        nlLevelsSpinner = new JSpinner(new SpinnerNumberModel(256, 2, 256, 1));
        nlLevelsSpinner.setPreferredSize(new Dimension(60, 22));
        p.add(nlLevelsSpinner);
        JLabel h = new JLabel("bits: 8");
        h.setFont(new Font("SansSerif", Font.PLAIN, 10)); h.setForeground(TEXT_SECONDARY);
        nlLevelsSpinner.addChangeListener(e -> {
            h.setText("bits: " + (int) Math.ceil(Math.log((int) nlLevelsSpinner.getValue()) / Math.log(2)));
        });
        p.add(h);
        return p;
    }

    private JPanel dpcmPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Levels:"));
        dpcmLevelsSpinner = new JSpinner(new SpinnerNumberModel(16, 2, 256, 1));
        dpcmLevelsSpinner.setPreferredSize(new Dimension(60, 22));
        p.add(dpcmLevelsSpinner);
        JLabel h = new JLabel("bits: 4");
        h.setFont(new Font("SansSerif", Font.PLAIN, 10)); h.setForeground(TEXT_SECONDARY);
        dpcmLevelsSpinner.addChangeListener(e -> {
            h.setText("bits: " + (int) Math.ceil(Math.log((int) dpcmLevelsSpinner.getValue()) / Math.log(2)));
        });
        p.add(h);
        return p;
    }

    private JPanel admPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Step:"));
        admStepSpinner = new JSpinner(new SpinnerNumberModel(0.01, 0.001, 0.5, 0.001));
        admStepSpinner.setPreferredSize(new Dimension(70, 22));
        p.add(admStepSpinner);
        JLabel h = new JLabel("(1 bit, adaptive)");
        h.setFont(new Font("SansSerif", Font.PLAIN, 10)); h.setForeground(TEXT_SECONDARY);
        p.add(h);
        return p;
    }

    private JPanel dmPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Step:"));
        dmStepSpinner = new JSpinner(new SpinnerNumberModel(0.01, 0.001, 0.5, 0.001));
        dmStepSpinner.setPreferredSize(new Dimension(70, 22));
        p.add(dmStepSpinner);
        JLabel h = new JLabel("(1 bit, fixed)");
        h.setFont(new Font("SansSerif", Font.PLAIN, 10)); h.setForeground(TEXT_SECONDARY);
        p.add(h);
        return p;
    }

    private JPanel pdcPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Levels:"));
        pdcLevelsSpinner = new JSpinner(new SpinnerNumberModel(16, 2, 256, 1));
        pdcLevelsSpinner.setPreferredSize(new Dimension(60, 22));
        p.add(pdcLevelsSpinner);
        JLabel h = new JLabel("bits: 4");
        h.setFont(new Font("SansSerif", Font.PLAIN, 10)); h.setForeground(TEXT_SECONDARY);
        pdcLevelsSpinner.addChangeListener(e -> {
            h.setText("bits: " + (int) Math.ceil(Math.log((int) pdcLevelsSpinner.getValue()) / Math.log(2)));
        });
        p.add(h);
        return p;
    }

    private JPanel createButtonBar() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        p.setBackground(BG_CARD);

        loadBtn = btn("Load .compressed", new Color(140, 100, 180));
        resetBtn = btn("Reset", new Color(160, 120, 100));
        compressBtn = btn("Compress", ACCENT);
        cancelBtn = btn("Cancel", CANCEL_BG);
        cancelBtn.setVisible(false);
        saveBtn = btn("Save As", new Color(180, 130, 50));
        saveBtn.setEnabled(false);
        reportBtn = btn("Report", new Color(100, 160, 140));
        reportBtn.setEnabled(false);
        playBtn = btn("Play", new Color(40, 180, 90));
        playBtn.setEnabled(false);
        stopBtn = btn("Stop", new Color(220, 70, 60));
        stopBtn.setEnabled(false);

        loadBtn.addActionListener(e -> loadCompressedFile());
        resetBtn.addActionListener(e -> resetAll());
        compressBtn.addActionListener(e -> startCompression());
        cancelBtn.addActionListener(e -> cancelCompression());
        saveBtn.addActionListener(e -> saveAs());
        reportBtn.addActionListener(e -> showReport());
        playBtn.addActionListener(e -> playCompressed());
        stopBtn.addActionListener(e -> stopPlayback());

        p.add(loadBtn); p.add(resetBtn);
        p.add(compressBtn); p.add(cancelBtn);
        p.add(playBtn); p.add(stopBtn);
        p.add(saveBtn); p.add(reportBtn);

        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressBar.setFont(new Font("SansSerif", Font.PLAIN, 10));
        progressBar.setPreferredSize(new Dimension(120, 18));
        progressBar.setVisible(false);
        p.add(progressBar);

        statusLabel = new JLabel(" ");
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 10));
        statusLabel.setForeground(TEXT_SECONDARY);
        p.add(statusLabel);

        return p;
    }

    private JButton btn(String text, Color bg) {
        JButton b = new JButton(text) {
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (!isEnabled()) g2.setColor(new Color(200, 204, 210));
                else if (getModel().isPressed()) g2.setColor(bg.darker());
                else if (getModel().isRollover()) g2.setColor(bg.brighter());
                else g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setFont(new Font("SansSerif", Font.BOLD, 10));
        b.setForeground(Color.WHITE);
        b.setOpaque(false); b.setContentAreaFilled(false); b.setBorderPainted(false);
        b.setFocusPainted(false); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(new EmptyBorder(5, 8, 5, 8));
        return b;
    }

    private JPanel createInfoRow() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        p.setBackground(BG_CARD);
        Font f = new Font("SansSerif", Font.PLAIN, 10);

        p.add(new JLabel("Size:"));
        compSizeVal = new JLabel("\u2014"); compSizeVal.setFont(f); compSizeVal.setForeground(TEXT_PRIMARY);
        p.add(compSizeVal);

        p.add(new JLabel("Ratio:"));
        compRatioVal = new JLabel("\u2014"); compRatioVal.setFont(f); compRatioVal.setForeground(ACCENT);
        p.add(compRatioVal);

        p.add(new JLabel("Bits/sample:"));
        compBitRateVal = new JLabel("\u2014"); compBitRateVal.setFont(f); compBitRateVal.setForeground(TEXT_PRIMARY);
        p.add(compBitRateVal);

        p.add(new JLabel("Time:"));
        compTimeVal = new JLabel("\u2014"); compTimeVal.setFont(f); compTimeVal.setForeground(TEXT_SECONDARY);
        p.add(compTimeVal);

        return p;
    }

    private JPanel createMetricsGroup() {
        metricsPanel = new JPanel(new GridBagLayout());
        metricsPanel.setBackground(BG_CARD);
        metricsPanel.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(new Color(230, 234, 240), 1),
            new EmptyBorder(6, 8, 6, 8)
        ));
        metricsPanel.setVisible(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 8, 2, 8);
        c.fill = GridBagConstraints.HORIZONTAL;

        Font keyF = new Font("SansSerif", Font.PLAIN, 10);
        Font valF = new Font("SansSerif", Font.BOLD, 11);

        JLabel[] keys = new JLabel[7];
        JLabel[] vals = new JLabel[7];
        String[] keyTexts = {"MSE:", "SNR:", "PSNR:", "Orig BR:", "Comp BR:", "Ratio:", "Saving:"};
        Color green = new Color(40, 180, 90);
        Color red = new Color(220, 100, 100);
        Color yellow = new Color(200, 180, 60);
        Color[] valColors = {red, green, green, TEXT_PRIMARY, TEXT_PRIMARY, yellow, yellow};

        for (int i = 0; i < 7; i++) {
            int col = i % 3;
            int row = i / 3;
            c.gridx = col * 2;
            c.gridy = row;
            c.weightx = 0;
            keys[i] = new JLabel(keyTexts[i]);
            keys[i].setFont(keyF);
            keys[i].setForeground(TEXT_SECONDARY);
            metricsPanel.add(keys[i], c);

            c.gridx = col * 2 + 1;
            c.weightx = 0.3;
            vals[i] = new JLabel("\u2014");
            vals[i].setFont(valF);
            vals[i].setForeground(valColors[i]);
            metricsPanel.add(vals[i], c);
        }

        valMSE = vals[0]; valSNR = vals[1]; valPSNR = vals[2];
        valOrigBR = vals[3]; valCompBR = vals[4]; valRatio = vals[5]; valSaving = vals[6];

        return metricsPanel;
    }

    public void setOriginal(float[] samples, int sampleRate, File file) {
        originalSamples = samples;
        originalSampleRate = sampleRate;
        selectedSampleRate = sampleRate;
        currentFile = file;
        compressedData = null;
        decompressedSamples = null;
        currentAlgo = null;
        monitorPanel.clearData();
        updateRateCombo(sampleRate);
        enableAll(false);
        compressBtn.setEnabled(true);
        statusLabel.setText("Ready: " + file.getName());
        clearCompInfo();
    }

    private void updateRateCombo(int origRate) {
        rateCombo.removeAllItems();
        rateCombo.addItem("Original (" + origRate + " Hz)");
        int[] rates = {8000, 11025, 16000, 22050, 44100};
        for (int r : rates) {
            if (r < origRate) rateCombo.addItem(r + " Hz");
        }
        rateCombo.setSelectedIndex(0);
    }

    private int getTargetSampleRate() {
        String sel = (String) rateCombo.getSelectedItem();
        if (sel == null || sel.startsWith("Original")) return originalSampleRate;
        String num = sel.replaceAll("[^0-9]", "");
        return num.isEmpty() ? originalSampleRate : Integer.parseInt(num);
    }

    private void clearCompInfo() {
        compSizeVal.setText("\u2014"); compRatioVal.setText("\u2014");
        compBitRateVal.setText("\u2014"); compTimeVal.setText("\u2014");
        waveformPanel.clear();
        clearMetrics();
    }

    private void displayMetrics() {
        if (lastMetrics == null) return;
        metricsPanel.setVisible(true);
        valMSE.setText(lastMetrics.getMseDisplay());
        valSNR.setText(lastMetrics.getSnrDisplay());
        valPSNR.setText(lastMetrics.getPsnrDisplay());
        valRatio.setText(lastMetrics.getCompressionRatioDisplay());
        valSaving.setText(lastMetrics.getSpaceSavingDisplay());
        valOrigBR.setText(lastMetrics.getOriginalBitRateDisplay());
        valCompBR.setText(lastMetrics.getCompressedBitRateDisplay());
    }

    private void clearMetrics() {
        lastMetrics = null;
        if (metricsPanel != null) metricsPanel.setVisible(false);
        for (JLabel l : new JLabel[]{valMSE, valSNR, valPSNR, valRatio, valSaving, valOrigBR, valCompBR}) {
            if (l != null) l.setText("\u2014");
        }
    }

    private void enableAll(boolean v) {
        compressBtn.setEnabled(v); saveBtn.setEnabled(false); reportBtn.setEnabled(false);
        playBtn.setEnabled(false); stopBtn.setEnabled(false);
    }

    // ─── Compression Logic ────────────────────────────────────────

    private void startCompression() {
        if (originalSamples == null) return;

        int targetRate = getTargetSampleRate();
        float[] toCompress = originalSamples;
        int compressRate = originalSampleRate;

        if (targetRate != originalSampleRate) {
            toCompress = resample(originalSamples, originalSampleRate, targetRate);
            compressRate = targetRate;
        }

        enableAll(false);
        cancelBtn.setVisible(true);
        monitorPanel.clearData();
        progressBar.setVisible(true); progressBar.setValue(0);
        statusLabel.setText("Compressing...");

        int idx = algoCombo.getSelectedIndex();
        switch (idx) {
            case 0: currentAlgo = new NonlinearQuantization((int) nlLevelsSpinner.getValue()); break;
            case 1: currentAlgo = new DPCM((int) dpcmLevelsSpinner.getValue()); break;
            case 2: currentAlgo = new AdaptiveDeltaModulation((double) admStepSpinner.getValue()); break;
            case 3: currentAlgo = new DeltaModulation((double) dmStepSpinner.getValue()); break;
            case 4: currentAlgo = new PredictiveDifferentialCoding((int) pdcLevelsSpinner.getValue()); break;
        }

        lastAlgoName = currentAlgo.getName();
        lastAlgoParams = currentAlgo.getParametersSummary();

        long startTime = System.currentTimeMillis();
        int numBlocks = Math.min(10, Math.max(2, toCompress.length / 5000));

        final float[] inputSamples = toCompress;
        final int inputRate = compressRate;

        compressionWorker = new SwingWorker<byte[], MonitorData>() {
            protected byte[] doInBackground() throws Exception {
                int blockSize = inputSamples.length / numBlocks;
                List<byte[]> blockResults = new ArrayList<>(numBlocks);
                List<Integer> blockCounts = new ArrayList<>(numBlocks);

                for (int b = 0; b < numBlocks; b++) {
                    if (isCancelled()) return null;
                    int start = b * blockSize;
                    int end = (b == numBlocks - 1) ? inputSamples.length : (b + 1) * blockSize;
                    int n = end - start;
                    float[] block = new float[n];
                    System.arraycopy(inputSamples, start, block, 0, n);

                    byte[] compressedBlock = currentAlgo.compress(block, inputRate);
                    blockResults.add(compressedBlock);
                    blockCounts.add(n);

                    long inputBytes = n * 2L;
                    int hdr = currentAlgo.getHeaderSize();
                    int dataBytes = Math.max(1, compressedBlock.length - hdr);
                    double ratio = (double) dataBytes / inputBytes;
                    long elapsed = System.currentTimeMillis() - startTime;
                    double elapsedSec = Math.max(0.001, elapsed / 1000.0);
                    double speedKbps = (inputBytes / 1024.0) / elapsedSec;
                    publish(new MonitorData(b, numBlocks, ratio, speedKbps, elapsed));
                }

                byte[] combined = combineBlocks(blockResults, blockCounts, inputRate);
                compressTimeMs = System.currentTimeMillis() - startTime;
                return combined;
            }

            protected void process(List<MonitorData> chunks) {
                MonitorData last = chunks.get(chunks.size() - 1);
                int pct = (last.blockIndex + 1) * 100 / last.totalBlocks;
                progressBar.setValue(pct);
                progressBar.setString(pct + "%");
                monitorPanel.addDataPoint(last.ratio, last.speedKbps, last.elapsedMs);
            }

            protected void done() {
                cancelBtn.setVisible(false);
                try {
                    if (isCancelled()) {
                        statusLabel.setText("Cancelled");
                        progressBar.setVisible(false);
                        return;
                    }
                    compressedData = get();
                    if (compressedData == null) throw new Exception("No data");

                    decompressedSamples = decompressCombined(compressedData);
                    selectedSampleRate = inputRate;

                    waveformPanel.setSamples(decompressedSamples,
                        decompressedSamples.length / (double) inputRate);

                    long origBytes = currentFile != null ? currentFile.length() : (originalSamples.length * 2L);
                    long compBytes = compressedData.length;
                    double ratio = origBytes > 0 ? (double) compBytes / origBytes * 100 : 0;
                    int algoBits = getAlgoBitRate();

                    compSizeVal.setText(formatBytes(compBytes) + " / " + formatBytes(origBytes));
                    compRatioVal.setText(String.format("%.1f%% (%.1f%% saved)", ratio, 100 - ratio));
                    compBitRateVal.setText(algoBits + " b/sample");
                    compTimeVal.setText(compressTimeMs + " ms");

                    int origBR = originalSampleRate * 16;
                    int compBR = inputRate * algoBits;
                    long origSampBytes = originalSamples.length * 2L;
                    long decompSampBytes = decompressedSamples.length * 2L;
                    lastMetrics = new QualityMetrics(originalSamples, decompressedSamples,
                        origBR, compBR, origSampBytes, decompSampBytes);
                    displayMetrics();

                    saveBtn.setEnabled(true);
                    reportBtn.setEnabled(true);
                    playBtn.setEnabled(true);
                    stopBtn.setEnabled(true);

                    progressBar.setValue(100); progressBar.setString("100%");
                    statusLabel.setText("Done: " + formatBytes(compBytes) + " (" + String.format("%.1f%%", ratio) + ")");

                    if (onCompressed != null) {
                        onCompressed.accept(new CompressionResult(compressedData, currentAlgo,
                            lastAlgoName, lastAlgoParams, compressTimeMs,
                            null, inputRate));
                    }

                    new Thread(() -> {
                        try { Thread.sleep(1200); } catch (Exception e) {}
                        SwingUtilities.invokeLater(() -> progressBar.setVisible(false));
                    }).start();
                } catch (Exception e) {
                    statusLabel.setText("Error: " + e.getMessage());
                    progressBar.setVisible(false);
                    enableAll(true);
                } finally {
                    compressBtn.setEnabled(true);
                }
            }
        };
        compressionWorker.execute();
    }

    private void cancelCompression() {
        if (compressionWorker != null && !compressionWorker.isDone()) {
            compressionWorker.cancel(true);
            cancelBtn.setVisible(false);
        }
    }

    private float[] resample(float[] samples, int fromRate, int toRate) {
        if (fromRate == toRate) return samples;

        float[] signal = samples;
        if (toRate < fromRate) {
            signal = lowPassFilter(samples, fromRate, toRate);
        }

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

    private float[] lowPassFilter(float[] samples, int fromRate, int toRate) {
        double cutoff = (toRate / 2.0) / fromRate;
        if (cutoff >= 0.5) return samples;
        int tapCount = 51;
        if (tapCount % 2 == 0) tapCount++;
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

    byte[] combineBlocks(List<byte[]> blockResults, List<Integer> blockCounts, int rate) {
        int numBlocks = blockResults.size();
        int totalSamples = 0;
        int totalSize = HEADER_SIZE;
        for (int i = 0; i < numBlocks; i++) {
            totalSize += 4 + blockResults.get(i).length;
            totalSamples += blockCounts.get(i);
        }

        int param;
        if (currentAlgo instanceof NonlinearQuantization) param = ((NonlinearQuantization) currentAlgo).getLevels();
        else if (currentAlgo instanceof DPCM) param = ((DPCM) currentAlgo).getLevels();
        else if (currentAlgo instanceof AdaptiveDeltaModulation) param = (int) (((AdaptiveDeltaModulation) currentAlgo).getInitialStep() * 100000);
        else if (currentAlgo instanceof PredictiveDifferentialCoding) param = ((PredictiveDifferentialCoding) currentAlgo).getLevels();
        else param = (int) (((DeltaModulation) currentAlgo).getStepSize() * 100000);

        byte[] combined = new byte[totalSize];
        System.arraycopy(intToBytes(MAGIC), 0, combined, 0, 4);
        System.arraycopy(intToBytes(algoCombo.getSelectedIndex() + 1), 0, combined, 4, 4);
        System.arraycopy(intToBytes(totalSamples), 0, combined, 8, 4);
        System.arraycopy(intToBytes(param), 0, combined, 12, 4);
        System.arraycopy(intToBytes(rate), 0, combined, 16, 4);
        System.arraycopy(intToBytes(numBlocks), 0, combined, 20, 4);

        int offset = HEADER_SIZE;
        for (int i = 0; i < numBlocks; i++) {
            byte[] blk = blockResults.get(i);
            System.arraycopy(intToBytes(blk.length), 0, combined, offset, 4);
            offset += 4;
            System.arraycopy(blk, 0, combined, offset, blk.length);
            offset += blk.length;
        }
        return combined;
    }

    float[] decompressCombined(byte[] data) {
        int magic = bytesToInt(data, 0);
        if (magic != MAGIC && magic != MAGIC_OLD) {
            if (currentAlgo != null) return currentAlgo.decompress(data);
            throw new RuntimeException("Unknown format");
        }
        boolean oldFmt = magic == MAGIC_OLD;
        int hdrSize = oldFmt ? HEADER_SIZE_OLD : HEADER_SIZE;
        int numBlocks = bytesToInt(data, oldFmt ? 16 : 20);
        selectedSampleRate = oldFmt ? 44100 : bytesToInt(data, 16);

        List<float[]> allBlocks = new ArrayList<>(numBlocks);
        int offset = hdrSize;
        for (int b = 0; b < numBlocks; b++) {
            int blockLen = bytesToInt(data, offset);
            offset += 4;
            byte[] blockData = new byte[blockLen];
            System.arraycopy(data, offset, blockData, 0, blockLen);
            offset += blockLen;
            allBlocks.add(currentAlgo.decompress(blockData));
        }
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

    static int bytesToInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off+1] & 0xFF) << 16) | ((b[off+2] & 0xFF) << 8) | (b[off+3] & 0xFF);
    }

    static byte[] intToBytes(int v) {
        return new byte[]{(byte)(v >> 24), (byte)(v >> 16), (byte)(v >> 8), (byte)v};
    }

    private int getAlgoBitRate() {
        if (currentAlgo instanceof NonlinearQuantization)
            return (int) Math.ceil(Math.log(((NonlinearQuantization) currentAlgo).getLevels()) / Math.log(2));
        if (currentAlgo instanceof DPCM)
            return (int) Math.ceil(Math.log(((DPCM) currentAlgo).getLevels()) / Math.log(2));
        if (currentAlgo instanceof PredictiveDifferentialCoding)
            return (int) Math.ceil(Math.log(((PredictiveDifferentialCoding) currentAlgo).getLevels()) / Math.log(2));
        if (currentAlgo instanceof AdaptiveDeltaModulation) return 1;
        if (currentAlgo instanceof DeltaModulation) return 1;
        return 16;
    }

    // ─── Load Compressed ─────────────────────────────────────────

    private void loadCompressedFile() {
        JFileChooser fc = new JFileChooser(currentFile != null ? currentFile.getParent() : ".");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Compressed Audio (*.compressed)", "compressed"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

        try {
            byte[] data = java.nio.file.Files.readAllBytes(fc.getSelectedFile().toPath());
            if (data.length < 12) throw new Exception("File too small");

            resetAll();

            int magic = bytesToInt(data, 0);

            if (magic == MAGIC || magic == MAGIC_OLD) {
                int algoId = bytesToInt(data, 4);
                int nSamples = bytesToInt(data, 8);
                int param = bytesToInt(data, 12);
                boolean oldFmt = magic == MAGIC_OLD;
                int rate = oldFmt ? 44100 : bytesToInt(data, 16);
                selectedSampleRate = rate;

                switch (algoId) {
                    case 1: currentAlgo = new NonlinearQuantization(param); lastAlgoName = "Nonlinear Quantization"; break;
                    case 2: currentAlgo = new DPCM(param); lastAlgoName = "Differential Pulse Code Modulation"; break;
                    case 3: { double st = param / 100000.0; currentAlgo = new AdaptiveDeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Adaptive Delta Modulation"; break; }
                    case 4: { double st = param / 100000.0; currentAlgo = new DeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Delta Modulation"; break; }
                    case 5: currentAlgo = new PredictiveDifferentialCoding(param); lastAlgoName = "Predictive Differential Coding"; break;
                    default: throw new Exception("Unknown algorithm ID: " + algoId);
                }
                lastAlgoParams = currentAlgo.getParametersSummary();
                compressedData = data;
            } else {
                int algoId = bytesToInt(data, 0);
                int nSamples = bytesToInt(data, 4);
                int param = bytesToInt(data, 8);
                selectedSampleRate = 44100;
                switch (algoId) {
                    case 1: currentAlgo = new NonlinearQuantization(param); lastAlgoName = "Nonlinear Quantization"; break;
                    case 2: currentAlgo = new DPCM(param); lastAlgoName = "Differential Pulse Code Modulation"; break;
                    case 3: { double st = param / 100000.0; currentAlgo = new AdaptiveDeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Adaptive Delta Modulation"; break; }
                    case 4: { double st = param / 100000.0; currentAlgo = new DeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Delta Modulation"; break; }
                    case 5: currentAlgo = new PredictiveDifferentialCoding(param); lastAlgoName = "Predictive Differential Coding"; break;
                    default: throw new Exception("Unknown algorithm ID: " + algoId);
                }
                lastAlgoParams = currentAlgo.getParametersSummary();
                compressedData = data;
            }

            decompressedSamples = decompressCombined(compressedData);
            currentFile = fc.getSelectedFile();

            waveformPanel.setSamples(decompressedSamples,
                decompressedSamples.length / (double) selectedSampleRate);

            long origBytes = originalSamples != null ? originalSamples.length * 2L : compressedData.length * 10L;
            long compBytes = compressedData.length;
            double ratio = origBytes > 0 ? (double) compBytes / origBytes * 100 : 0;

            compSizeVal.setText(formatBytes(compBytes) + " / " + formatBytes(origBytes));
            compRatioVal.setText(String.format("%.1f%% (%.1f%% saved)", ratio, 100 - ratio));
            compBitRateVal.setText(currentAlgo.getParametersSummary() + " (" + getAlgoBitRate() + " b/sample)");
            compTimeVal.setText("\u2014");

            saveBtn.setEnabled(true);
            reportBtn.setEnabled(false);
            playBtn.setEnabled(true);
            stopBtn.setEnabled(true);
            statusLabel.setText("Loaded: " + currentFile.getName());

            if (originalSamples != null) {
                int origBR = originalSampleRate * 16;
                int compBR = selectedSampleRate * getAlgoBitRate();
                long origSampBytes = originalSamples.length * 2L;
                long decompSampBytes = decompressedSamples.length * 2L;
                lastMetrics = new QualityMetrics(originalSamples, decompressedSamples,
                    origBR, compBR, origSampBytes, decompSampBytes);
                displayMetrics();
            }
        } catch (Exception e) {
            statusLabel.setText("Error: " + e.getMessage());
            statusLabel.setForeground(Color.RED);
        }
    }

    // ─── Playback ────────────────────────────────────────────────

    private void playCompressed() {
        if (decompressedSamples == null) return;
        stopPlayback();
        playing = true;
        int rate = selectedSampleRate > 0 ? selectedSampleRate : 44100;
        float[] src = decompressedSamples;
        playThread = new Thread(() -> {
            try {
                AudioFormat fmt = new AudioFormat(rate, 16, 1, true, false);
                byte[] pcm = new byte[src.length * 2];
                for (int i = 0; i < src.length; i++) {
                    short v = (short) (Math.max(-1f, Math.min(1f, src[i])) * 32767);
                    pcm[i*2] = (byte) v; pcm[i*2+1] = (byte) (v >> 8);
                }
                DataLine.Info inf = new DataLine.Info(SourceDataLine.class, fmt);
                playLine = (SourceDataLine) AudioSystem.getLine(inf);
                playLine.open(fmt); playLine.start();
                int off = 0;
                while (playing && off < pcm.length) {
                    int chk = Math.min(4096, pcm.length - off);
                    playLine.write(pcm, off, chk);
                    off += chk;
                }
                if (playing) playLine.drain();
            } catch (Exception e) { e.printStackTrace(); }
            finally { if (playLine != null) { playLine.close(); playLine = null; } playing = false; }
        });
        playThread.start();
    }

    private void stopPlayback() {
        playing = false;
        if (playLine != null) { playLine.stop(); playLine.close(); playLine = null; }
        if (playThread != null) { try { playThread.join(500); } catch (Exception e) {} playThread = null; }
    }

    // ─── Save / Report ──────────────────────────────────────────

    private void saveAs() {
        if (compressedData == null || currentFile == null) return;
        JFileChooser fc = new JFileChooser(currentFile.getParent());
        String n = currentFile.getName(); int d = n.lastIndexOf('.');
        String baseName = d > 0 ? n.substring(0, d) : n;
        fc.setDialogTitle("Save As");

        javax.swing.filechooser.FileNameExtensionFilter compFilter =
            new javax.swing.filechooser.FileNameExtensionFilter("Compressed Audio (*.compressed)", "compressed");
        javax.swing.filechooser.FileNameExtensionFilter wavFilter =
            new javax.swing.filechooser.FileNameExtensionFilter("WAV Audio (*.wav)", "wav");
        javax.swing.filechooser.FileNameExtensionFilter aiffFilter =
            new javax.swing.filechooser.FileNameExtensionFilter("AIFF Audio (*.aiff)", "aiff");
        javax.swing.filechooser.FileNameExtensionFilter auFilter =
            new javax.swing.filechooser.FileNameExtensionFilter("AU Audio (*.au)", "au");

        fc.addChoosableFileFilter(compFilter);
        fc.addChoosableFileFilter(wavFilter);
        fc.addChoosableFileFilter(aiffFilter);
        fc.addChoosableFileFilter(auFilter);
        fc.setFileFilter(wavFilter);
        fc.setSelectedFile(new File(baseName + ".wav"));

        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File out = fc.getSelectedFile();
            javax.swing.filechooser.FileFilter sel = fc.getFileFilter();
            try {
                if (sel == compFilter) {
                    File f = out.getName().toLowerCase().endsWith(".compressed") ? out : new File(out.getPath() + ".compressed");
                    java.nio.file.Files.write(f.toPath(), compressedData);
                    statusLabel.setText("Saved: " + f.getName());
                } else if (sel == aiffFilter) {
                    File f = out.getName().toLowerCase().endsWith(".aiff") ? out : new File(out.getPath() + ".aiff");
                    writeAudioFile(f, AudioFileFormat.Type.AIFF);
                    statusLabel.setText("Saved: " + f.getName());
                } else if (sel == auFilter) {
                    File f = out.getName().toLowerCase().endsWith(".au") ? out : new File(out.getPath() + ".au");
                    writeAudioFile(f, AudioFileFormat.Type.AU);
                    statusLabel.setText("Saved: " + f.getName());
                } else {
                    File f = out.getName().toLowerCase().endsWith(".wav") ? out : new File(out.getPath() + ".wav");
                    writeAudioFile(f, AudioFileFormat.Type.WAVE);
                    statusLabel.setText("Saved: " + f.getName());
                }
            } catch (Exception e) {
                statusLabel.setText("Save error: " + e.getMessage());
            }
        }
    }

    private void writeAudioFile(File out, AudioFileFormat.Type type) throws Exception {
        if (decompressedSamples == null) throw new Exception("No decompressed audio available");
        int rate = selectedSampleRate > 0 ? selectedSampleRate : 44100;
        AudioFormat fmt = new AudioFormat(rate, 16, 1, true, false);
        byte[] pcm = new byte[decompressedSamples.length * 2];
        for (int i = 0; i < decompressedSamples.length; i++) {
            short v = (short) (Math.max(-1f, Math.min(1f, decompressedSamples[i])) * 32767);
            pcm[i*2] = (byte) v; pcm[i*2+1] = (byte) (v >> 8);
        }
        java.io.ByteArrayInputStream bais = new java.io.ByteArrayInputStream(pcm);
        AudioSystem.write(new AudioInputStream(bais, fmt, decompressedSamples.length), type, out);
    }

    private void showReport() {
        if (compressedData == null || originalSamples == null) return;
        long origBytes = currentFile != null ? currentFile.length() : (originalSamples.length * 2L);
        long compBytes = compressedData.length;
        double spaceSaving = origBytes > 0 ? (1.0 - (double) compBytes / origBytes) * 100 : 0;
        double origDurationSec = originalSampleRate > 0 ? originalSamples.length / (double) originalSampleRate : 0;
        double compDurationSec = decompressedSamples != null && selectedSampleRate > 0
            ? decompressedSamples.length / (double) selectedSampleRate : 0;
        int algoBitRate = getAlgoBitRate();

        String sep = "=".repeat(45);
        String sep2 = "-".repeat(45);

        StringBuilder report = new StringBuilder();
        report.append(sep).append("\n");
        report.append("  AUDIO COMPRESSOR \u2013 COMPRESSION REPORT\n");
        report.append("  ").append(java.time.LocalDateTime.now().toString().replace("T", "  ")).append("\n");
        report.append(sep).append("\n\n");

        report.append("  SOURCE FILE\n").append(sep2).append("\n");
        if (currentFile != null) {
            report.append("  File Name     : ").append(currentFile.getName()).append("\n");
        }
        report.append("  Size (before) : ").append(formatBytes(origBytes)).append("\n");
        report.append("  Duration      : ").append(formatDuration(origDurationSec)).append("\n");
        report.append("  Sample Rate   : ").append(originalSampleRate).append(" Hz\n\n");

        report.append("  ALGORITHM & SETTINGS\n").append(sep2).append("\n");
        report.append("  Algorithm     : ").append(lastAlgoName != null ? lastAlgoName : "N/A").append("\n");
        report.append("  Settings      : ").append(lastAlgoParams != null ? lastAlgoParams : "").append("\n");
        report.append("  Sample Rate   : ").append(selectedSampleRate > 0 ? selectedSampleRate + " Hz" : "N/A").append("\n");
        report.append("  Bit Rate      : ").append(algoBitRate).append(" bits/sample\n\n");

        report.append("  COMPRESSION RESULTS\n").append(sep2).append("\n");
        report.append("  Size (after)  : ").append(formatBytes(compBytes)).append("\n");
        report.append("  Space Saving  : ").append(String.format("%.1f %%", spaceSaving)).append("\n");
        report.append("  Comp Ratio    : ").append(String.format("%.2f : 1", (double) origBytes / (compBytes > 0 ? compBytes : 1))).append("\n");
        report.append("  Time Taken    : ").append(compressTimeMs).append(" ms\n\n");

        if (lastMetrics != null) {
            report.append("  QUALITY METRICS\n").append(sep2).append("\n");
            report.append("  MSE           : ").append(lastMetrics.getMseDisplay()).append("\n");
            report.append("  SNR           : ").append(lastMetrics.getSnrDisplay()).append("\n");
            report.append("  PSNR          : ").append(lastMetrics.getPsnrDisplay()).append("\n");
            report.append("  Orig Bitrate  : ").append(lastMetrics.getOriginalBitRateDisplay()).append("\n");
            report.append("  Comp Bitrate  : ").append(lastMetrics.getCompressedBitRateDisplay()).append("\n\n");
        }

        report.append(sep).append("\n");

        JTextArea ta = new JTextArea(report.toString());
        ta.setFont(new Font("Monospaced", Font.PLAIN, 11));
        ta.setEditable(false);
        ta.setBackground(new Color(245, 247, 250));
        ta.setBorder(new EmptyBorder(10, 10, 10, 10));
        JScrollPane sp = new JScrollPane(ta);
        sp.setPreferredSize(new Dimension(480, 380));
        JOptionPane.showMessageDialog(this, sp, "Compression Report", JOptionPane.PLAIN_MESSAGE);
    }

    // ─── Helpers ──────────────────────────────────────────────────

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private String formatDuration(double seconds) {
        if (seconds <= 0) return "\u2014";
        return String.format("%d:%02d", (int)(seconds/60), (int)(seconds%60));
    }

    private void setInitialState() {
        enableAll(false);
        clearCompInfo();
        monitorPanel.clearData();
        statusLabel.setText(" ");
    }

    public void cleanUp() {
        stopPlayback();
    }

    public void resetAll() {
        stopPlayback();
        cancelCompression();
        compressedData = null;
        decompressedSamples = null;
        currentAlgo = null;
        lastMetrics = null;
        lastAlgoName = null;
        lastAlgoParams = null;
        compressTimeMs = 0;
        algoCombo.setSelectedIndex(0);
        nlLevelsSpinner.setValue(256);
        dpcmLevelsSpinner.setValue(16);
        admStepSpinner.setValue(0.01);
        dmStepSpinner.setValue(0.01);
        pdcLevelsSpinner.setValue(16);
        rateCombo.removeAllItems();
        rateCombo.addItem("Original");
        waveformPanel.clear();
        clearCompInfo();
        clearMetrics();
        monitorPanel.clearData();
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
}
