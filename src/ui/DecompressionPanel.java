package mmproject.ui;

import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.io.File;
import java.util.function.Consumer;
import mmproject.algorithm.*;

public class DecompressionPanel extends JPanel {
    private JButton loadBtn, decompressBtn, playBtn, stopBtn, exportBtn, resetBtn;
    private JLabel statusLabel;
    private JLabel decompSizeVal, decompDurVal, decompSrVal, decompBrVal, decompDiffVal, decompRatioVal;
    private WaveformPanel waveformPanel;

    private float[] originalSamples;
    private int originalSampleRate;
    private File currentFile;
    private byte[] compressedData;
    private CompressionAlgorithm currentAlgo;
    private String lastAlgoName, lastAlgoParams;
    private int selectedSampleRate;
    private long compressTimeMs;
    private float[] decompressedSamples;

    private SourceDataLine playLine;
    private Thread playThread;
    private volatile boolean playing = false;

    private Consumer<File> onLoadCompressed;

    private static final Color ACCENT = new Color(64, 128, 255);
    private static final Color BG_CARD = new Color(255, 255, 255);
    private static final Color BG_MAIN = new Color(245, 247, 250);
    private static final Color TEXT_PRIMARY = new Color(30, 32, 38);
    private static final Color TEXT_SECONDARY = new Color(120, 124, 135);
    private static final Color SUCCESS = new Color(40, 180, 90);
    private static final Color WARN = new Color(200, 140, 40);

    public DecompressionPanel(Consumer<File> onLoadCompressed) {
        this.onLoadCompressed = onLoadCompressed;
        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout(0, 6));
        setBackground(BG_CARD);

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        btnRow.setBackground(BG_CARD);

        loadBtn = btn("Load .compressed", new Color(140, 100, 180));
        decompressBtn = btn("Decompress", new Color(30, 160, 110));
        decompressBtn.setEnabled(false);
        playBtn = btn("Play", new Color(40, 180, 90));
        playBtn.setEnabled(false);
        stopBtn = btn("Stop", new Color(220, 70, 60));
        stopBtn.setEnabled(false);
        exportBtn = btn("Export WAV", new Color(100, 140, 200));
        exportBtn.setEnabled(false);
        resetBtn = btn("Reset", new Color(160, 120, 100));

        loadBtn.addActionListener(e -> loadCompressedFile());
        decompressBtn.addActionListener(e -> performDecompress());
        playBtn.addActionListener(e -> playDecompressed());
        stopBtn.addActionListener(e -> stopPlayback());
        exportBtn.addActionListener(e -> exportWav());
        resetBtn.addActionListener(e -> resetAll());

        btnRow.add(loadBtn); btnRow.add(decompressBtn);
        btnRow.add(playBtn); btnRow.add(stopBtn);
        btnRow.add(exportBtn); btnRow.add(resetBtn);

        statusLabel = new JLabel(" ");
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 10));
        statusLabel.setForeground(TEXT_SECONDARY);
        btnRow.add(statusLabel);

        add(btnRow, BorderLayout.NORTH);

        waveformPanel = new WaveformPanel();
        waveformPanel.setPreferredSize(new Dimension(400, 120));
        add(waveformPanel, BorderLayout.CENTER);

        JPanel infoRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        infoRow.setBackground(BG_CARD);
        Font f = new Font("SansSerif", Font.PLAIN, 10);
        Font fBold = new Font("SansSerif", Font.BOLD, 10);

        infoRow.add(new JLabel("Size:")); infoRow.add(new JLabel(" "));
        decompSizeVal = new JLabel("\u2014"); decompSizeVal.setFont(f); decompSizeVal.setForeground(TEXT_PRIMARY);
        infoRow.add(decompSizeVal);

        infoRow.add(new JLabel("Dur:"));
        decompDurVal = new JLabel("\u2014"); decompDurVal.setFont(f); decompDurVal.setForeground(TEXT_PRIMARY);
        infoRow.add(decompDurVal);

        infoRow.add(new JLabel("Rate:"));
        decompSrVal = new JLabel("\u2014"); decompSrVal.setFont(f); decompSrVal.setForeground(TEXT_PRIMARY);
        infoRow.add(decompSrVal);

        infoRow.add(new JLabel("Bitrate:"));
        decompBrVal = new JLabel("\u2014"); decompBrVal.setFont(f); decompBrVal.setForeground(TEXT_PRIMARY);
        infoRow.add(decompBrVal);

        infoRow.add(new JLabel("Diff:"));
        decompDiffVal = new JLabel("\u2014"); decompDiffVal.setFont(f); decompDiffVal.setForeground(ACCENT);
        infoRow.add(decompDiffVal);

        infoRow.add(new JLabel("Ratio:"));
        decompRatioVal = new JLabel(""); decompRatioVal.setFont(f); decompRatioVal.setForeground(TEXT_SECONDARY);
        infoRow.add(decompRatioVal);

        add(infoRow, BorderLayout.SOUTH);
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

    public void setOriginal(float[] samples, int sampleRate, File file) {
        this.originalSamples = samples;
        this.originalSampleRate = sampleRate;
        this.currentFile = file;
    }

    public void setCompressedResult(byte[] compressedData, CompressionAlgorithm algo,
            String algoName, String algoParams, long timeMs,
            float[] decompressedSamples, int sampleRate) {
        this.compressedData = compressedData;
        this.currentAlgo = algo;
        this.lastAlgoName = algoName;
        this.lastAlgoParams = algoParams;
        this.compressTimeMs = timeMs;
        this.decompressedSamples = null;
        this.selectedSampleRate = sampleRate;

        decompressBtn.setEnabled(true);
        playBtn.setEnabled(false);
        stopBtn.setEnabled(false);
        exportBtn.setEnabled(false);
        waveformPanel.clear();
        clearDecompInfo();
        statusLabel.setText("Compressed. Click Decompress to view result.");
        statusLabel.setForeground(WARN);
    }

    private void loadCompressedFile() {
        JFileChooser fc = new JFileChooser(currentFile != null ? currentFile.getParent() : ".");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Compressed Audio (*.compressed)", "compressed"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;

        try {
            byte[] data = java.nio.file.Files.readAllBytes(fc.getSelectedFile().toPath());
            if (data.length < 12) throw new Exception("File too small");

            int magic = CompressionPanel.bytesToInt(data, 0);

            if (magic == CompressionPanel.MAGIC || magic == CompressionPanel.MAGIC_OLD) {
                int algoId = CompressionPanel.bytesToInt(data, 4);
                int nSamples = CompressionPanel.bytesToInt(data, 8);
                int param = CompressionPanel.bytesToInt(data, 12);
                boolean oldFmt = magic == CompressionPanel.MAGIC_OLD;
                int rate = oldFmt ? 44100 : CompressionPanel.bytesToInt(data, 16);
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
                decompressedSamples = null;
                currentFile = fc.getSelectedFile();
            } else {
                int algoId = CompressionPanel.bytesToInt(data, 0);
                int nSamples = CompressionPanel.bytesToInt(data, 4);
                int param = CompressionPanel.bytesToInt(data, 8);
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
                decompressedSamples = null;
                currentFile = fc.getSelectedFile();
            }

            decompressBtn.setEnabled(true);
            playBtn.setEnabled(false); stopBtn.setEnabled(false);
            exportBtn.setEnabled(false);
            waveformPanel.clear();
            clearDecompInfo();
            statusLabel.setText("Loaded: " + fc.getSelectedFile().getName() + " \u2014 Click Decompress");
            statusLabel.setForeground(WARN);
        } catch (Exception e) {
            statusLabel.setText("Error: " + e.getMessage());
            statusLabel.setForeground(Color.RED);
        }
    }

    private void performDecompress() {
        if (compressedData == null || currentAlgo == null) return;
        try {
            statusLabel.setText("Decompressing...");
            statusLabel.setForeground(TEXT_SECONDARY);

            int magic = CompressionPanel.bytesToInt(compressedData, 0);
            if (magic == CompressionPanel.MAGIC || magic == CompressionPanel.MAGIC_OLD) {
                int hdrSize = magic == CompressionPanel.MAGIC_OLD ? CompressionPanel.HEADER_SIZE_OLD : CompressionPanel.HEADER_SIZE;
                int numBlocks = CompressionPanel.bytesToInt(compressedData, magic == CompressionPanel.MAGIC_OLD ? 16 : 20);
                selectedSampleRate = magic == CompressionPanel.MAGIC_OLD ? 44100 : CompressionPanel.bytesToInt(compressedData, 16);

                java.util.List<float[]> allBlocks = new java.util.ArrayList<>(numBlocks);
                int offset = hdrSize;
                for (int b = 0; b < numBlocks; b++) {
                    int blockLen = CompressionPanel.bytesToInt(compressedData, offset);
                    offset += 4;
                    byte[] blockData = new byte[blockLen];
                    System.arraycopy(compressedData, offset, blockData, 0, blockLen);
                    offset += blockLen;
                    allBlocks.add(currentAlgo.decompress(blockData));
                }
                int total = 0;
                for (float[] blk : allBlocks) total += blk.length;
                decompressedSamples = new float[total];
                int pos = 0;
                for (float[] blk : allBlocks) {
                    System.arraycopy(blk, 0, decompressedSamples, pos, blk.length);
                    pos += blk.length;
                }
            } else {
                decompressedSamples = currentAlgo.decompress(compressedData);
            }

            if (decompressedSamples == null || decompressedSamples.length == 0) {
                throw new Exception("Decompression returned empty");
            }

            showDecompressedAudio();
            decompressBtn.setEnabled(false);
            playBtn.setEnabled(true); stopBtn.setEnabled(true);
            exportBtn.setEnabled(true);
            statusLabel.setText("Decompressed: " + formatBytes(decompressedSamples.length * 2L)
                + " | " + lastAlgoName + " " + lastAlgoParams);
            statusLabel.setForeground(SUCCESS);
        } catch (Exception e) {
            statusLabel.setText("Decompress error: " + e.getMessage());
            statusLabel.setForeground(Color.RED);
        }
    }

    private void showDecompressedAudio() {
        if (decompressedSamples == null) return;
        int rate = selectedSampleRate > 0 ? selectedSampleRate : 44100;
        double dur = decompressedSamples.length / (double) rate;
        waveformPanel.setSamples(decompressedSamples, dur);

        long bytes = decompressedSamples.length * 2L;
        decompSizeVal.setText(formatBytes(bytes));
        decompDurVal.setText(formatDuration(dur));
        decompSrVal.setText(rate + " Hz");
        int br = rate * 16;
        decompBrVal.setText(br + " bps");

        if (originalSamples != null) {
            long origB = originalSamples.length * 2L;
            long decompB = decompressedSamples.length * 2L;
            long diffB = decompB - origB;
            String sign = diffB >= 0 ? "+" : "";
            decompDiffVal.setText(sign + formatBytes(diffB) + " vs original");
            decompDiffVal.setForeground(diffB > 0 ? new Color(200, 80, 60) : SUCCESS);
            double ratio = origB > 0 ? (double) decompB / origB * 100 : 0;
            decompRatioVal.setText(String.format("(%.1f%% of original)", ratio));
        } else {
            decompDiffVal.setText("(no original)");
            decompDiffVal.setForeground(TEXT_SECONDARY);
            decompRatioVal.setText("");
        }
    }

    private void clearDecompInfo() {
        decompSizeVal.setText("\u2014");
        decompDurVal.setText("\u2014");
        decompSrVal.setText("\u2014");
        decompBrVal.setText("\u2014");
        decompDiffVal.setText("\u2014");
        decompRatioVal.setText("");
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

    private void resetAll() {
        stopPlayback();
        compressedData = null;
        decompressedSamples = null;
        currentAlgo = null;
        decompressBtn.setEnabled(false);
        playBtn.setEnabled(false); stopBtn.setEnabled(false);
        exportBtn.setEnabled(false);
        waveformPanel.clear();
        clearDecompInfo();
        statusLabel.setText(" ");
    }

    public void clearAll() {
        resetAll();
        originalSamples = null;
        originalSampleRate = 0;
        currentFile = null;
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
