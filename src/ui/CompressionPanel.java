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
    private JButton compressBtn, loadBtn, saveBtn, playBtn, stopBtn, showOrigBtn, showDecompBtn, exportBtn;
    private JButton playDecompressedBtn;
    private JButton decompressBtn, cancelBtn, resetBtn, reportBtn;
    private JProgressBar progressBar;
    private JLabel statusLabel;
    private JLabel currSizeVal, currDurVal, currSrVal, currChVal, currBrVal, currEncVal;
    private JLabel diffSizeVal, diffRatioVal;

    private WaveformPanel waveformPanel;
    private MonitorPanel monitorPanel;

    private float[] originalSamples;
    private float[] decompressedSamples;
    private int originalSampleRate;
    private int selectedSampleRate;
    private File currentFile;
    private byte[] compressedData;
    private CompressionAlgorithm currentAlgo;
    private long compressTimeMs;
    private String lastAlgoName;
    private String lastAlgoParams;

    private SwingWorker<byte[], MonitorData> compressionWorker;

    private enum State { ORIGINAL, DECOMPRESSED }
    private State currentState = State.ORIGINAL;
    private Consumer<float[]> onShowDecompressed;
    private SourceDataLine playLine;
    private Thread playThread;
    private volatile boolean playing = false;

    private static final int MAGIC = 0x4D505243;
    private static final int MAGIC_OLD = 0x4D505242;
    private static final int HEADER_SIZE = 24;
    private static final int HEADER_SIZE_OLD = 20;

    private static final Color ACCENT = new Color(64, 128, 255);
    private static final Color BG_CARD = new Color(255, 255, 255);
    private static final Color BG_MAIN = new Color(245, 247, 250);
    private static final Color TEXT_PRIMARY = new Color(30, 32, 38);
    private static final Color TEXT_SECONDARY = new Color(120, 124, 135);
    private static final Color SUCCESS = new Color(40, 180, 90);
    private static final Color CANCEL_BG = new Color(200, 80, 60);

    private static class MonitorData {
        int blockIndex, totalBlocks;
        double ratio;
        double speedKbps;
        long elapsedMs;
        MonitorData(int blockIndex, int totalBlocks, double ratio, double speedKbps, long elapsedMs) {
            this.blockIndex = blockIndex; this.totalBlocks = totalBlocks;
            this.ratio = ratio; this.speedKbps = speedKbps; this.elapsedMs = elapsedMs;
        }
    }

    public CompressionPanel() {
        initUI();
    }

    public void setOnShowDecompressed(Consumer<float[]> cb) { this.onShowDecompressed = cb; }

    private void initUI() {
        setLayout(new BorderLayout(0, 8));
        setBackground(BG_CARD);

        JPanel center = new JPanel(new BorderLayout(0, 6));
        center.setBackground(BG_CARD);
        center.add(createWaveformArea(), BorderLayout.CENTER);
        monitorPanel = new MonitorPanel();
        center.add(monitorPanel, BorderLayout.SOUTH);

        add(center, BorderLayout.CENTER);
        add(createBottomPanel(), BorderLayout.SOUTH);

        setInitialState();
    }

    private JPanel createWaveformArea() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(BG_CARD);
        panel.setBorder(new EmptyBorder(0, 0, 0, 0));

        waveformPanel = new WaveformPanel();
        waveformPanel.setPreferredSize(new Dimension(600, 140));

        JPanel infoRow = new JPanel(new GridBagLayout());
        infoRow.setBackground(BG_CARD);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(2, 6, 2, 6);

        Font lblF = new Font("SansSerif", Font.BOLD, 11);
        Font valF = new Font("SansSerif", Font.PLAIN, 11);

        String[][] fields = {
            {"Size:", "currSizeVal"}, {"Duration:", "currDurVal"},
            {"Sample Rate:", "currSrVal"}, {"Channels:", "currChVal"},
            {"Bit Rate:", "currBrVal"}, {"Encoding:", "currEncVal"}
        };
        JLabel[] valLabels = new JLabel[6];
        for (int i = 0; i < fields.length; i++) {
            int col = i < 3 ? 0 : 3;
            int row = i < 3 ? i : i - 3;
            c.gridx = col; c.gridy = row; c.weightx = 0; c.anchor = GridBagConstraints.EAST;
            JLabel l = new JLabel(fields[i][0]);
            l.setFont(lblF); l.setForeground(TEXT_SECONDARY);
            infoRow.add(l, c);
            c.gridx = col + 1; c.weightx = 0.3; c.anchor = GridBagConstraints.WEST;
            valLabels[i] = new JLabel("\u2014");
            valLabels[i].setFont(valF); valLabels[i].setForeground(TEXT_PRIMARY);
            infoRow.add(valLabels[i], c);
        }
        currSizeVal = valLabels[0]; currDurVal = valLabels[1]; currSrVal = valLabels[2];
        currChVal = valLabels[3]; currBrVal = valLabels[4]; currEncVal = valLabels[5];

        c.gridx = 0; c.gridy = 3; c.weightx = 0;
        JLabel diffLbl = new JLabel("Diff:");
        diffLbl.setFont(lblF); diffLbl.setForeground(TEXT_SECONDARY);
        infoRow.add(diffLbl, c);
        c.gridx = 1; c.weightx = 0.3;
        diffSizeVal = new JLabel("\u2014");
        diffSizeVal.setFont(valF); diffSizeVal.setForeground(ACCENT);
        infoRow.add(diffSizeVal, c);
        c.gridx = 2; c.weightx = 0;
        diffRatioVal = new JLabel("");
        diffRatioVal.setFont(valF); diffRatioVal.setForeground(TEXT_SECONDARY);
        infoRow.add(diffRatioVal, c);

        panel.add(waveformPanel, BorderLayout.CENTER);
        panel.add(infoRow, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel createBottomPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(BG_CARD);
        panel.setBorder(new EmptyBorder(4, 0, 0, 0));

        JPanel middle = new JPanel(new GridBagLayout());
        middle.setBackground(BG_CARD);
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(2, 0, 2, 0);

        c.gridx = 0; c.gridy = 0; c.weightx = 1;

        JPanel algoRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        algoRow.setBackground(BG_CARD);
        JLabel al = new JLabel("Algorithm:");
        al.setFont(new Font("SansSerif", Font.BOLD, 12));
        al.setForeground(TEXT_SECONDARY);
        algoCombo = new JComboBox<>(new String[]{
            "Nonlinear Quantization", "Differential Pulse Code Modulation", "Adaptive Delta Modulation", "Delta Modulation", "Predictive Differential Coding"
        });
        algoCombo.setFont(new Font("SansSerif", Font.PLAIN, 12));
        algoCombo.addActionListener(e -> updateParams());
        algoRow.add(al); algoRow.add(algoCombo);

        algoRow.add(new JLabel("  Sample Rate:"));
        rateCombo = new JComboBox<>();
        rateCombo.setFont(new Font("SansSerif", Font.PLAIN, 12));
        rateCombo.addItem("Original");
        algoRow.add(rateCombo);

        panel.add(algoRow, BorderLayout.NORTH);

        paramsLayout = new CardLayout();
        paramsCard = new JPanel(paramsLayout);
        paramsCard.setBackground(BG_CARD);
        paramsCard.add(nlqPanel(), "0");
        paramsCard.add(dpcmPanel(), "1");
        paramsCard.add(admPanel(), "2");
        paramsCard.add(dmPanel(), "3");
        paramsCard.add(pdcPanel(), "4");
        middle.add(paramsCard, c);

        c.gridy = 1; c.insets = new Insets(6, 0, 4, 0);
        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        btnRow.setBackground(BG_CARD);
        compressBtn = btn("Compress", ACCENT);
        loadBtn = btn("Load .compressed", new Color(140, 100, 180));
        saveBtn = btn("Save .compressed", new Color(180, 130, 50));
        exportBtn = btn("Export WAV", new Color(100, 140, 200));
        playBtn = btn("Play", new Color(40, 180, 90));
        stopBtn = btn("Stop", new Color(220, 70, 60));
        showOrigBtn = btn("Show Original", new Color(80, 120, 180));
        showDecompBtn = btn("Show Decompressed", new Color(50, 150, 200));
        playDecompressedBtn = btn("Play Decompressed", new Color(30, 170, 120));
        playDecompressedBtn.setEnabled(false);
        decompressBtn = btn("Decompress", new Color(30, 160, 110));
        decompressBtn.setVisible(false);
        cancelBtn = btn("Cancel", CANCEL_BG);
        cancelBtn.setVisible(false);
        resetBtn = btn("Reset", new Color(160, 120, 100));
        reportBtn = btn("Report", new Color(100, 160, 140));
        reportBtn.setVisible(false);

        compressBtn.addActionListener(e -> startCompression());
        loadBtn.addActionListener(e -> loadCompressed());
        saveBtn.addActionListener(e -> saveCompressedFile());
        exportBtn.addActionListener(e -> exportWav());
        playBtn.addActionListener(e -> playCurrent());
        stopBtn.addActionListener(e -> stopPlayback());
        showOrigBtn.addActionListener(e -> showOriginal());
        showDecompBtn.addActionListener(e -> showDecompressed());
        playDecompressedBtn.addActionListener(e -> playDecompressed());
        decompressBtn.addActionListener(e -> performDecompress());
        cancelBtn.addActionListener(e -> cancelCompression());
        resetBtn.addActionListener(e -> resetToOriginal());
        reportBtn.addActionListener(e -> showReport());

        btnRow.add(compressBtn); btnRow.add(loadBtn); btnRow.add(saveBtn); btnRow.add(exportBtn);
        btnRow.add(playBtn); btnRow.add(playDecompressedBtn); btnRow.add(stopBtn);
        btnRow.add(showOrigBtn); btnRow.add(showDecompBtn);
        btnRow.add(decompressBtn); btnRow.add(cancelBtn); btnRow.add(resetBtn); btnRow.add(reportBtn);
        middle.add(btnRow, c);

        c.gridy = 2; c.insets = new Insets(4, 0, 0, 0);
        progressBar = new JProgressBar(0, 100);
        progressBar.setStringPainted(true);
        progressBar.setFont(new Font("SansSerif", Font.PLAIN, 11));
        progressBar.setVisible(false);
        middle.add(progressBar, c);

        c.gridy = 3; c.insets = new Insets(2, 0, 0, 0);
        statusLabel = new JLabel(" ");
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));
        statusLabel.setForeground(TEXT_SECONDARY);
        middle.add(statusLabel, c);

        panel.add(middle, BorderLayout.CENTER);
        return panel;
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
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        b.setFont(new Font("SansSerif", Font.BOLD, 11));
        b.setForeground(Color.WHITE);
        b.setOpaque(false); b.setContentAreaFilled(false); b.setBorderPainted(false);
        b.setFocusPainted(false); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setBorder(new EmptyBorder(7, 10, 7, 10));
        return b;
    }

    private JPanel nlqPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Levels:"));
        nlLevelsSpinner = new JSpinner(new SpinnerNumberModel(256, 2, 256, 1));
        nlLevelsSpinner.setPreferredSize(new Dimension(70, 24));
        p.add(nlLevelsSpinner);
        JLabel h = new JLabel("bits: 8");
        h.setFont(new Font("SansSerif", Font.PLAIN, 11)); h.setForeground(TEXT_SECONDARY);
        nlLevelsSpinner.addChangeListener(e -> {
            int v = (int) nlLevelsSpinner.getValue();
            h.setText("bits: " + (int) Math.ceil(Math.log(v) / Math.log(2)));
        });
        p.add(h);
        return p;
    }

    private JPanel dpcmPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Levels:"));
        dpcmLevelsSpinner = new JSpinner(new SpinnerNumberModel(16, 2, 256, 1));
        dpcmLevelsSpinner.setPreferredSize(new Dimension(70, 24));
        p.add(dpcmLevelsSpinner);
        JLabel h = new JLabel("bits: 4");
        h.setFont(new Font("SansSerif", Font.PLAIN, 11)); h.setForeground(TEXT_SECONDARY);
        dpcmLevelsSpinner.addChangeListener(e -> {
            int v = (int) dpcmLevelsSpinner.getValue();
            h.setText("bits: " + (int) Math.ceil(Math.log(v) / Math.log(2)));
        });
        p.add(h);
        return p;
    }

    private JPanel admPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Step:"));
        admStepSpinner = new JSpinner(new SpinnerNumberModel(0.01, 0.001, 0.5, 0.001));
        admStepSpinner.setPreferredSize(new Dimension(80, 24));
        p.add(admStepSpinner);
        JLabel h = new JLabel("(1 bit/sample, adaptive)");
        h.setFont(new Font("SansSerif", Font.PLAIN, 11)); h.setForeground(TEXT_SECONDARY);
        p.add(h);
        return p;
    }

    private JPanel dmPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Step:"));
        dmStepSpinner = new JSpinner(new SpinnerNumberModel(0.01, 0.001, 0.5, 0.001));
        dmStepSpinner.setPreferredSize(new Dimension(80, 24));
        p.add(dmStepSpinner);
        JLabel h = new JLabel("(1 bit/sample, fixed)");
        h.setFont(new Font("SansSerif", Font.PLAIN, 11)); h.setForeground(TEXT_SECONDARY);
        p.add(h);
        return p;
    }

    private JPanel pdcPanel() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        p.setBackground(BG_CARD);
        p.add(new JLabel("Levels:"));
        pdcLevelsSpinner = new JSpinner(new SpinnerNumberModel(16, 2, 256, 1));
        pdcLevelsSpinner.setPreferredSize(new Dimension(70, 24));
        p.add(pdcLevelsSpinner);
        JLabel h = new JLabel("bits: 4");
        h.setFont(new Font("SansSerif", Font.PLAIN, 11)); h.setForeground(TEXT_SECONDARY);
        pdcLevelsSpinner.addChangeListener(e -> {
            int v = (int) pdcLevelsSpinner.getValue();
            h.setText("bits: " + (int) Math.ceil(Math.log(v) / Math.log(2)));
        });
        p.add(h);
        return p;
    }

    private void updateParams() {
        paramsLayout.show(paramsCard, String.valueOf(algoCombo.getSelectedIndex()));
    }

    public void loadOriginal(float[] samples, int rate, File file) {
        originalSamples = samples;
        originalSampleRate = rate;
        selectedSampleRate = rate;
        currentFile = file;
        compressedData = null;
        decompressedSamples = null;
        currentAlgo = null;
        currentState = State.ORIGINAL;
        monitorPanel.clearData();
        reportBtn.setVisible(false);
        decompressBtn.setVisible(false);
        lastAlgoName = null;
        lastAlgoParams = null;

        updateRateCombo(rate);

        updateUIForCurrentState();
        enableAll(false);
        compressBtn.setEnabled(true);
        playBtn.setEnabled(true);
        stopBtn.setEnabled(true);
        statusLabel.setText("Ready. Loaded: " + file.getName());
        statusLabel.setForeground(TEXT_SECONDARY);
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

    public void resetAll() {
        stopPlayback();
        originalSamples = null; decompressedSamples = null; compressedData = null;
        currentAlgo = null; currentFile = null;
        originalSampleRate = 0; selectedSampleRate = 0;
        monitorPanel.clearData();
        reportBtn.setVisible(false);
        decompressBtn.setVisible(false);
        enableAll(false);
        waveformPanel.clear();
        clearInfo();
        statusLabel.setText(" ");
    }

    // ─── Actions ──────────────────────────────────────────────────

    private void startCompression() {
        if (originalSamples == null) return;

        int targetRate = getTargetSampleRate();
        float[] toCompress = originalSamples;
        int compressRate = originalSampleRate;

        if (targetRate != originalSampleRate) {
            toCompress = resample(originalSamples, originalSampleRate, targetRate);
            compressRate = targetRate;
            statusLabel.setText("Resampling to " + targetRate + " Hz...");
        }

        enableAll(false);
        cancelBtn.setVisible(true);
        monitorPanel.clearData();
        progressBar.setVisible(true); progressBar.setValue(0);
        statusLabel.setText("Compressing...");
        statusLabel.setForeground(TEXT_SECONDARY);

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
            @Override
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
                    double ratio = (double) compressedBlock.length / inputBytes;
                    long elapsed = System.currentTimeMillis() - startTime;
                    double elapsedSec = Math.max(0.001, elapsed / 1000.0);
                    double speedKbps = (inputBytes / 1024.0) / elapsedSec;
                    publish(new MonitorData(b, numBlocks, ratio, speedKbps, elapsed));
                }

                byte[] combined = combineBlocks(blockResults, blockCounts, inputRate);
                compressTimeMs = System.currentTimeMillis() - startTime;
                return combined;
            }

            @Override
            protected void process(List<MonitorData> chunks) {
                MonitorData last = chunks.get(chunks.size() - 1);
                int pct = (last.blockIndex + 1) * 100 / last.totalBlocks;
                progressBar.setValue(pct);
                progressBar.setString(pct + "%");
                monitorPanel.addDataPoint(last.ratio, last.speedKbps, last.elapsedMs);
            }

            @Override
            protected void done() {
                cancelBtn.setVisible(false);
                if (isCancelled()) {
                    statusLabel.setText("Compression cancelled");
                    statusLabel.setForeground(new Color(200, 100, 50));
                    enableAfterCompression(false);
                    progressBar.setVisible(false);
                    return;
                }
                try {
                    compressedData = get();
                    if (compressedData == null) throw new Exception("No data produced");

                    decompressedSamples = decompressCombined(compressedData);

                    currentState = CompressionPanel.State.DECOMPRESSED;
                    selectedSampleRate = inputRate;
                    updateUIForCurrentState();
                    enableAfterCompression(true);
                    reportBtn.setVisible(true);
                    progressBar.setValue(100); progressBar.setString("100%");
                    statusLabel.setText("Done in " + compressTimeMs + "ms | " + lastAlgoName + " " + lastAlgoParams);
                    statusLabel.setForeground(SUCCESS);
                    new Thread(() -> {
                        try { Thread.sleep(1200); } catch (Exception e) {}
                        SwingUtilities.invokeLater(() -> progressBar.setVisible(false));
                    }).start();
                } catch (Exception e) {
                    statusLabel.setText("Error: " + e.getMessage());
                    statusLabel.setForeground(Color.RED);
                    enableAfterCompression(false);
                    progressBar.setVisible(false);
                }
            }
        };
        compressionWorker.execute();
    }

    private void cancelCompression() {
        if (compressionWorker != null && !compressionWorker.isDone()) {
            compressionWorker.cancel(true);
            cancelBtn.setVisible(false);
            statusLabel.setText("Cancelling...");
            statusLabel.setForeground(new Color(200, 100, 50));
        }
    }

    private void resetToOriginal() {
        if (originalSamples == null) return;
        stopPlayback();
        compressedData = null;
        decompressedSamples = null;
        currentAlgo = null;
        currentState = State.ORIGINAL;
        selectedSampleRate = originalSampleRate;
        rateCombo.setSelectedIndex(0);
        monitorPanel.clearData();
        reportBtn.setVisible(false);
        decompressBtn.setVisible(false);
        updateUIForCurrentState();
        compressBtn.setEnabled(true);
        saveBtn.setEnabled(false);
        exportBtn.setEnabled(false);
        showDecompBtn.setEnabled(false);
        playDecompressedBtn.setEnabled(false);
        playBtn.setEnabled(true);
        stopBtn.setEnabled(true);
        statusLabel.setText("Reset to original");
        statusLabel.setForeground(TEXT_SECONDARY);
    }

    private void performDecompress() {
        if (compressedData == null || currentAlgo == null) return;
        try {
            statusLabel.setText("Decompressing...");
            statusLabel.setForeground(TEXT_SECONDARY);
            decompressedSamples = decompressCombined(compressedData);
            if (decompressedSamples == null) throw new Exception("Decompression returned null");

            if (originalSamples == null) {
                originalSamples = decompressedSamples;
                originalSampleRate = selectedSampleRate > 0 ? selectedSampleRate : 44100;
            }

            currentState = CompressionPanel.State.DECOMPRESSED;
            decompressBtn.setVisible(false);
            reportBtn.setVisible(true);
            updateUIForCurrentState();
            saveBtn.setEnabled(true);
            exportBtn.setEnabled(true);
            playBtn.setEnabled(true);
            stopBtn.setEnabled(true);
            showOrigBtn.setEnabled(originalSamples != null);
            showDecompBtn.setEnabled(true);
            playDecompressedBtn.setEnabled(true);
            statusLabel.setText("Decompressed: " + formatBytes(decompressedSamples.length * 2L) + " | "
                + lastAlgoName + " " + lastAlgoParams);
            statusLabel.setForeground(SUCCESS);
        } catch (Exception e) {
            statusLabel.setText("Decompress error: " + e.getMessage());
            statusLabel.setForeground(Color.RED);
        }
    }

    private float[] resample(float[] samples, int fromRate, int toRate) {
        if (fromRate == toRate) return samples;
        double ratio = (double) toRate / fromRate;
        int newLen = Math.max(1, (int) (samples.length * ratio));
        float[] result = new float[newLen];
        for (int i = 0; i < newLen; i++) {
            double srcPos = i / ratio;
            int srcIdx = (int) srcPos;
            double frac = srcPos - srcIdx;
            if (srcIdx + 1 < samples.length) {
                result[i] = (float) (samples[srcIdx] * (1.0 - frac) + samples[srcIdx + 1] * frac);
            } else {
                result[i] = samples[Math.min(srcIdx, samples.length - 1)];
            }
        }
        return result;
    }

    private byte[] combineBlocks(List<byte[]> blockResults, List<Integer> blockCounts, int rate) {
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

    private float[] decompressCombined(byte[] data) {
        int magic = bytesToInt(data, 0);
        if (magic != MAGIC && magic != MAGIC_OLD) {
            if (currentAlgo != null) return currentAlgo.decompress(data);
            throw new RuntimeException("Unknown format");
        }

        boolean oldFmt = magic == MAGIC_OLD;
        int hdrSize = oldFmt ? HEADER_SIZE_OLD : HEADER_SIZE;
        int numBlocks = bytesToInt(data, oldFmt ? 16 : 20);
        int sampleRate = oldFmt ? 44100 : bytesToInt(data, 16);
        selectedSampleRate = sampleRate;

        List<float[]> allBlocks = new ArrayList<>(numBlocks);
        int offset = hdrSize;

        for (int b = 0; b < numBlocks; b++) {
            int blockLen = bytesToInt(data, offset);
            offset += 4;

            byte[] blockData = new byte[blockLen];
            System.arraycopy(data, offset, blockData, 0, blockLen);
            offset += blockLen;

            float[] decomp = currentAlgo.decompress(blockData);
            allBlocks.add(decomp);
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

    private void loadCompressed() {
        JFileChooser fc = new JFileChooser(currentFile != null ? currentFile.getParent() : ".");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Compressed Audio (*.compressed)", "compressed"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            byte[] data = java.nio.file.Files.readAllBytes(fc.getSelectedFile().toPath());
            if (data.length < 12) throw new Exception("File too small");

            int magic = bytesToInt(data, 0);

            if (magic == MAGIC || magic == MAGIC_OLD) {
                int algoId = bytesToInt(data, 4);
                int nSamples = bytesToInt(data, 8);
                int param = bytesToInt(data, 12);
                switch (algoId) {
                    case 1: currentAlgo = new NonlinearQuantization(param); lastAlgoName = "Nonlinear Quantization"; break;
                    case 2: currentAlgo = new DPCM(param); lastAlgoName = "DPCM"; break;
                    case 3: { double st = param / 100000.0; currentAlgo = new AdaptiveDeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Adaptive Delta Modulation"; break; }
                    case 4: { double st = param / 100000.0; currentAlgo = new DeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Delta Modulation"; break; }
                    case 5: currentAlgo = new PredictiveDifferentialCoding(param); lastAlgoName = "Predictive Differential Coding"; break;
                    default: throw new Exception("Unknown algorithm ID: " + algoId);
                }
                lastAlgoParams = currentAlgo.getParametersSummary();
                compressedData = data;
                decompressedSamples = null;
            } else {
                if (data.length < 12) throw new Exception("File too small");
                int algoId = bytesToInt(data, 0);
                int nSamples = bytesToInt(data, 4);
                switch (algoId) {
                    case 1: currentAlgo = new NonlinearQuantization(bytesToInt(data, 8)); lastAlgoName = "Nonlinear Quantization"; break;
                    case 2: currentAlgo = new DPCM(bytesToInt(data, 8)); lastAlgoName = "DPCM"; break;
                    case 3: { double st = bytesToInt(data, 8) / 100000.0; currentAlgo = new AdaptiveDeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Adaptive Delta Modulation"; break; }
                    case 4: { double st = bytesToInt(data, 8) / 100000.0; currentAlgo = new DeltaModulation(st <= 0 ? 0.01 : st); lastAlgoName = "Delta Modulation"; break; }
                    case 5: currentAlgo = new PredictiveDifferentialCoding(bytesToInt(data, 8)); lastAlgoName = "Predictive Differential Coding"; break;
                    default: throw new Exception("Unknown algorithm ID: " + algoId);
                }
                lastAlgoParams = currentAlgo.getParametersSummary();
                compressedData = data;
                decompressedSamples = null;
            }

            currentFile = fc.getSelectedFile();
            currentState = State.ORIGINAL;
            monitorPanel.clearData();
            decompressBtn.setVisible(true);
            reportBtn.setVisible(false);
            waveformPanel.clear();
            compressBtn.setEnabled(originalSamples != null);
            saveBtn.setEnabled(true); exportBtn.setEnabled(false);
            playBtn.setEnabled(false); stopBtn.setEnabled(false);
            showOrigBtn.setEnabled(originalSamples != null);
            showDecompBtn.setEnabled(false);
            playDecompressedBtn.setEnabled(false);
            statusLabel.setText("Loaded: " + fc.getSelectedFile().getName() + " \u2014 Click \"Decompress\" to view");
            statusLabel.setForeground(new Color(200, 140, 40));
        } catch (Exception e) {
            statusLabel.setText("Error: " + e.getMessage());
            statusLabel.setForeground(Color.RED);
        }
    }

    private void saveCompressedFile() {
        if (compressedData == null || currentFile == null) return;
        JFileChooser fc = new JFileChooser(currentFile.getParent());
        String n = currentFile.getName(); int d = n.lastIndexOf('.');
        fc.setSelectedFile(new File((d > 0 ? n.substring(0, d) : n) + ".compressed"));
        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                java.nio.file.Files.write(fc.getSelectedFile().toPath(), compressedData);
                statusLabel.setText("Saved: " + fc.getSelectedFile().getName());
                statusLabel.setForeground(SUCCESS);
            } catch (Exception e) {
                statusLabel.setText("Save error: " + e.getMessage());
                statusLabel.setForeground(Color.RED);
            }
        }
    }

    private void exportWav() {
        if (decompressedSamples == null || currentFile == null) return;
        JFileChooser fc = new JFileChooser(currentFile.getParent());
        String n = currentFile.getName(); int d = n.lastIndexOf('.');
        fc.setSelectedFile(new File((d > 0 ? n.substring(0, d) : n) + "_decompressed.wav"));
        if (fc.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try {
                AudioFormat fmt = new AudioFormat(selectedSampleRate, 16, 1, true, false);
                byte[] pcm = new byte[decompressedSamples.length * 2];
                for (int i = 0; i < decompressedSamples.length; i++) {
                    short v = (short) (Math.max(-1f, Math.min(1f, decompressedSamples[i])) * 32767);
                    pcm[i*2] = (byte) v; pcm[i*2+1] = (byte) (v >> 8);
                }
                AudioSystem.write(new AudioInputStream(new java.io.ByteArrayInputStream(pcm), fmt, decompressedSamples.length),
                    AudioFileFormat.Type.WAVE, fc.getSelectedFile());
                statusLabel.setText("Exported WAV");
                statusLabel.setForeground(SUCCESS);
            } catch (Exception e) {
                statusLabel.setText("Export error: " + e.getMessage());
                statusLabel.setForeground(Color.RED);
            }
        }
    }

    private int getAlgoBitRate() {
        if (currentAlgo instanceof NonlinearQuantization) {
            int lev = ((NonlinearQuantization) currentAlgo).getLevels();
            return (int) Math.ceil(Math.log(lev) / Math.log(2));
        }
        if (currentAlgo instanceof DPCM) {
            int lev = ((DPCM) currentAlgo).getLevels();
            return (int) Math.ceil(Math.log(lev) / Math.log(2));
        }
        if (currentAlgo instanceof AdaptiveDeltaModulation) return 1;
        if (currentAlgo instanceof DeltaModulation) return 1;
        if (currentAlgo instanceof PredictiveDifferentialCoding) {
            int lev = ((PredictiveDifferentialCoding) currentAlgo).getLevels();
            return (int) Math.ceil(Math.log(lev) / Math.log(2));
        }
        return 16;
    }

    private void showReport() {
        if (compressedData == null || originalSamples == null) return;

        long origBytes = originalSampleRate > 0 ? (long) (originalSamples.length * 2L) : 0;
        long compBytes = compressedData.length;
        double spaceSaving = origBytes > 0 ? (1.0 - (double) compBytes / origBytes) * 100 : 0;
        double origDurationSec = originalSampleRate > 0 ? originalSamples.length / (double) originalSampleRate : 0;
        double compDurationSec = decompressedSamples != null && selectedSampleRate > 0 ? decompressedSamples.length / (double) selectedSampleRate : 0;
        int algoBitRate = getAlgoBitRate();

        String algo = lastAlgoName != null ? lastAlgoName : (currentAlgo != null ? currentAlgo.getName() : "Unknown");
        String params = lastAlgoParams != null ? lastAlgoParams : (currentAlgo != null ? currentAlgo.getParametersSummary() : "");

        String report = ""
            + "=== Compression Report ===\n\n"
            + "Algorithm: " + algo + "\n"
            + "Algorithm Settings: " + params + "\n"
            + "Sampling Rate: " + selectedSampleRate + " Hz\n"
            + "Sample Bit Rate: " + algoBitRate + " bits/sample\n\n"
            + "Before Compression:\n"
            + "  Size: " + formatBytes(origBytes) + "\n"
            + "  Duration: " + formatDuration(origDurationSec) + "\n\n"
            + "After Compression:\n"
            + "  Size: " + formatBytes(compBytes) + "\n"
            + "  Duration: " + formatDuration(compDurationSec) + "\n\n"
            + "Space Saving: " + String.format("%.2f%%", spaceSaving) + "\n"
            + "Relative Size: " + String.format("%.1f%%", (double) compBytes / origBytes * 100) + "\n"
            + "Time Taken: " + compressTimeMs + " ms (" + String.format("%.2f", compressTimeMs / 1000.0) + " s)\n";

        JTextArea ta = new JTextArea(report);
        ta.setFont(new Font("Monospaced", Font.PLAIN, 12));
        ta.setEditable(false);
        ta.setBackground(new Color(245, 247, 250));
        ta.setBorder(new EmptyBorder(12, 12, 12, 12));

        JScrollPane sp = new JScrollPane(ta);
        sp.setPreferredSize(new Dimension(460, 340));

        JOptionPane.showMessageDialog(this, sp, "Compression Report", JOptionPane.PLAIN_MESSAGE);
    }

    private void playCurrent() {
        stopPlayback();
        float[] src = currentState == State.ORIGINAL ? originalSamples : decompressedSamples;
        if (src == null) return;
        int playRate = currentState == State.ORIGINAL ? originalSampleRate : selectedSampleRate;
        playing = true;
        playThread = new Thread(() -> {
            try {
                AudioFormat fmt = new AudioFormat(playRate, 16, 1, true, false);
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

    private void playDecompressed() {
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

    private void showOriginal() {
        if (originalSamples == null) return;
        currentState = State.ORIGINAL;
        updateUIForCurrentState();
        statusLabel.setText("Showing original audio");
    }

    private void showDecompressed() {
        if (decompressedSamples == null) return;
        currentState = State.DECOMPRESSED;
        updateUIForCurrentState();
        statusLabel.setText("Showing decompressed audio");
    }

    // ─── UI Updates ──────────────────────────────────────────────

    private void updateUIForCurrentState() {
        float[] src = currentState == State.ORIGINAL ? originalSamples : decompressedSamples;
        if (src == null) return;
        int rate = currentState == State.ORIGINAL ? originalSampleRate : selectedSampleRate;
        if (rate <= 0) rate = 44100;
        double dur = src.length / (double) rate;
        waveformPanel.setSamples(src, dur);

        String stateTag = currentState == State.ORIGINAL ? "Original" : "Decompressed";
        long bytes = src.length * 2L;
        int br = rate * 16;
        currSizeVal.setText(formatBytes(bytes) + " (" + stateTag + ")");
        currDurVal.setText(formatDuration(dur));
        currSrVal.setText(String.format("%.0f Hz", (float) rate));
        currChVal.setText("Mono");
        currBrVal.setText(br + " bps (" + (br / 1000) + " kbps)");
        currEncVal.setText("PCM " + stateTag);

        if (originalSamples != null && decompressedSamples != null && currentState == State.DECOMPRESSED) {
            long origB = originalSamples.length * 2L;
            long decompB = decompressedSamples.length * 2L;
            long diffB = decompB - origB;
            String sign = diffB >= 0 ? "+" : "";
            diffSizeVal.setText(sign + formatBytes(diffB) + " vs original");
            diffSizeVal.setForeground(diffB > 0 ? new Color(200, 80, 60) : SUCCESS);
            double ratio = origB > 0 ? (double) decompB / origB * 100 : 0;
            diffRatioVal.setText(String.format("(%.1f%% of original)", ratio));
        } else {
            diffSizeVal.setText("\u2014");
            diffSizeVal.setForeground(TEXT_SECONDARY);
            diffRatioVal.setText("");
        }

        if (compressedData != null && originalSamples != null) {
            long origB = originalSamples.length * 2L;
            long compB = compressedData.length;
            double cr = origB > 0 ? (double) compB / origB * 100 : 0;
            String algo = lastAlgoName != null ? lastAlgoName : (currentAlgo != null ? currentAlgo.getName() : "");
            String pars = lastAlgoParams != null ? " " + lastAlgoParams : "";
            statusLabel.setText("Compression: " + formatBytes(compB) + " / " + formatBytes(origB)
                + " = " + String.format("%.1f%%", cr) + " | " + algo + pars);
        }
    }

    private void clearInfo() {
        JLabel[] ls = {currSizeVal, currDurVal, currSrVal, currChVal, currBrVal, currEncVal};
        for (JLabel l : ls) l.setText("\u2014");
        diffSizeVal.setText("\u2014"); diffRatioVal.setText("");
    }

    private void enableAll(boolean v) {
        compressBtn.setEnabled(v); playBtn.setEnabled(v); stopBtn.setEnabled(v);
        showOrigBtn.setEnabled(v); showDecompBtn.setEnabled(v);
        playDecompressedBtn.setEnabled(v && decompressedSamples != null);
        saveBtn.setEnabled(false); exportBtn.setEnabled(false);
        resetBtn.setEnabled(v);
    }

    private void enableAfterCompression(boolean success) {
        compressBtn.setEnabled(true);
        saveBtn.setEnabled(success);
        exportBtn.setEnabled(success);
        playBtn.setEnabled(true);
        stopBtn.setEnabled(true);
        showOrigBtn.setEnabled(originalSamples != null);
        showDecompBtn.setEnabled(success && decompressedSamples != null);
        playDecompressedBtn.setEnabled(success && decompressedSamples != null);
        resetBtn.setEnabled(originalSamples != null);
    }

    private void setInitialState() {
        enableAll(false);
        clearInfo();
        waveformPanel.clear();
        monitorPanel.clearData();
        reportBtn.setVisible(false);
        decompressBtn.setVisible(false);
        statusLabel.setText(" ");
    }

    private int bytesToInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off+1] & 0xFF) << 16) | ((b[off+2] & 0xFF) << 8) | (b[off+3] & 0xFF);
    }

    private byte[] intToBytes(int v) {
        return new byte[]{(byte)(v >> 24), (byte)(v >> 16), (byte)(v >> 8), (byte)v};
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private String formatDuration(double seconds) {
        if (seconds <= 0) return "\u2014";
        return String.format("%d:%02d", (int)(seconds/60), (int)(seconds%60));
    }
}
