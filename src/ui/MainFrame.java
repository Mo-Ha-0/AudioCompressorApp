package mmproject.ui;

import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.io.File;
import java.util.Map;
import mmproject.audio.AudioPlayer;

public class MainFrame extends JFrame {
    private LeftPanel leftPanel;
    private CompressionPanel compressionPanel;
    private DecompressionPanel decompressionPanel;
    private AudioPlayer audioPlayer;

    private float[] originalSamples;
    private int originalSampleRate;
    private File currentFile;

    private static final Color BG_MAIN = new Color(245, 247, 250);

    private static final String[] AUDIO_EXTENSIONS = {"wav", "au", "aiff", "aif", "mp3", "ogg", "flac"};
    private static final String FORMAT_DESC = "Audio Files (*.wav, *.mp3, *.ogg, *.flac, *.au, *.aiff)";

    public MainFrame() {
        super("Audio Compressor");
        audioPlayer = new AudioPlayer();
        initUI();
        setSize(900, 720);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
    }

    private void initUI() {
        setBackground(BG_MAIN);
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG_MAIN);
        root.setBorder(new EmptyBorder(12, 16, 12, 16));

        leftPanel = new LeftPanel(this::loadAudioFile);

        compressionPanel = new CompressionPanel(result -> {
            decompressionPanel.setCompressedResult(
                result.compressedData, result.algo,
                result.algoName, result.algoParams, result.timeMs,
                result.decompressedSamples, result.sampleRate);
        });

        decompressionPanel = new DecompressionPanel();

        JSplitPane hSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, createRightPanel());
        hSplit.setResizeWeight(0.28);
        hSplit.setDividerSize(6);
        hSplit.setBorder(null);
        hSplit.setBackground(BG_MAIN);

        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(BG_MAIN);
        topBar.setBorder(new EmptyBorder(0, 0, 6, 0));

        JButton resetBtn = createResetButton();
        JPanel resetPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        resetPanel.setBackground(BG_MAIN);
        resetPanel.add(resetBtn);
        topBar.add(resetPanel, BorderLayout.EAST);

        root.add(topBar, BorderLayout.NORTH);
        root.add(hSplit, BorderLayout.CENTER);
        add(root);
    }

    private JButton createResetButton() {
        JButton btn = new JButton("Reset All") {
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color bg = new Color(200, 80, 60);
                if (!isEnabled()) g2.setColor(new Color(200, 204, 210));
                else if (getModel().isPressed()) g2.setColor(bg.darker());
                else if (getModel().isRollover()) g2.setColor(bg.brighter());
                else g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setFont(new Font("SansSerif", Font.BOLD, 11));
        btn.setForeground(Color.WHITE);
        btn.setOpaque(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(new EmptyBorder(6, 14, 6, 14));
        btn.addActionListener(e -> resetAll());
        return btn;
    }

    private void resetAll() {
        audioPlayer.close();
        originalSamples = null;
        originalSampleRate = 0;
        currentFile = null;
        leftPanel.clearAll();
        compressionPanel.resetAll();
        decompressionPanel.clearAll();
    }

    private JPanel createRightPanel() {
        JPanel right = new JPanel(new BorderLayout(0, 6));
        right.setBackground(BG_MAIN);

        JSplitPane vSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, compressionPanel, decompressionPanel);
        vSplit.setResizeWeight(0.55);
        vSplit.setDividerSize(6);
        vSplit.setBorder(null);
        vSplit.setBackground(BG_MAIN);

        right.add(vSplit, BorderLayout.CENTER);
        return right;
    }

    private void loadAudioFile(File file) {
        if (file == null || !file.exists()) return;

        currentFile = file;
        originalSamples = null;
        leftPanel.setAudioInfo(null);
        leftPanel.showLoading();
        leftPanel.clearAll();
        compressionPanel.cleanUp();
        decompressionPanel.clearAll();

        SwingWorker<Void, Void> worker = new SwingWorker<Void, Void>() {
            protected Void doInBackground() {
                try {
                    originalSamples = AudioPlayer.extractSamples(file);
                    return null;
                } catch (Exception e) {
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(MainFrame.this, "Error loading audio: " + e.getMessage());
                    });
                    return null;
                }
            }

            protected void done() {
                if (originalSamples == null || originalSamples.length == 0) return;

                try {
                    AudioFileFormat aff = AudioSystem.getAudioFileFormat(file);
                    AudioFormat fmt = aff.getFormat();
                    originalSampleRate = (int) fmt.getSampleRate();
                    if (originalSampleRate <= 0) originalSampleRate = 44100;

                    leftPanel.setAudio(originalSamples, originalSampleRate, file);
                    compressionPanel.setOriginal(originalSamples, originalSampleRate, file);
                    decompressionPanel.setOriginal(originalSamples, originalSampleRate, file);

                    String[] info = extractProperties(file, aff);
                    leftPanel.setAudioInfo(info);

                    audioPlayer.close();
                    try { audioPlayer.load(file); } catch (Exception e) {}
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(MainFrame.this, "Error reading audio: " + e.getMessage());
                }
            }
        };
        worker.execute();
    }

    private String[] extractProperties(File file, AudioFileFormat aff) {
        AudioFormat fmt = aff.getFormat();
        Map<String, Object> props = aff.properties();

        float sampleRate = fmt.getSampleRate();
        int sampleSize = fmt.getSampleSizeInBits();
        int channels = fmt.getChannels();
        long totalFrames = aff.getFrameLength();
        float frameRate = fmt.getFrameRate();

        double durationSec = 0;
        if (totalFrames > 0 && frameRate > 0) {
            durationSec = totalFrames / frameRate;
        }
        Object durProp = props.get("duration");
        if (durationSec <= 0 && durProp instanceof Long) {
            durationSec = ((Long) durProp) / 1000000.0;
        }
        if (durationSec <= 0) {
            try {
                AudioInputStream ais = AudioSystem.getAudioInputStream(file);
                byte[] all = ais.readAllBytes();
                ais.close();
                int frameSize = fmt.getFrameSize();
                if (frameSize > 0 && frameRate > 0) {
                    totalFrames = all.length / frameSize;
                    durationSec = totalFrames / frameRate;
                }
            } catch (Exception e) {}
        }

        int bitRate = 0;
        Object brProp = props.get("bitrate");
        if (brProp instanceof Integer) bitRate = (Integer) brProp;
        else if (brProp instanceof Long) bitRate = ((Long) brProp).intValue();
        if (bitRate <= 0) {
            brProp = props.get("mp3.frame.bitrate");
            if (brProp instanceof Integer) bitRate = (Integer) brProp;
        }
        if (bitRate <= 0 && sampleSize > 0) {
            bitRate = (int) (sampleRate * sampleSize * channels);
        }
        if (bitRate <= 0 && durationSec > 0) {
            bitRate = (int) (file.length() * 8 / durationSec);
        }

        String encodingName = fmt.getEncoding().toString();
        if (encodingName.contains("MPEG")) encodingName = "MPEG Layer 3";
        else if (encodingName.contains("PCM")) encodingName = "PCM";
        else if ("VORBIS".equalsIgnoreCase(encodingName)) encodingName = "Vorbis";

        return new String[]{
            formatFileSize(file.length()),
            formatDuration(durationSec),
            sampleRate > 0 ? String.format("%.0f Hz", sampleRate) : "\u2014",
            channels == 1 ? "Mono" : channels == 2 ? "Stereo" : channels + " ch",
            bitRate > 0 ? bitRate + " bps (" + (bitRate / 1000) + " kbps)" : "\u2014",
            encodingName
        };
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private String formatDuration(double seconds) {
        if (seconds <= 0) return "\u2014";
        return String.format("%d:%02d", (int)(seconds/60), (int)(seconds%60));
    }
}
