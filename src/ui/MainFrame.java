package mmproject.ui;

import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.dnd.*;
import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import mmproject.algorithm.*;
import mmproject.audio.AudioPlayer;

public class MainFrame extends JFrame {
    private File currentFile;
    private AudioPlayer audioPlayer;
    private AudioFormat audioFormat;
    private float[] audioSamples;
    private double currentDurationSec;

    private JLabel fileSizeVal, durationVal, sampleRateVal, channelsVal, bitRateVal, encodingVal;
    private JLabel dropIcon, dropText, dropHint, fileNameLabel;
    private JButton loadBtn, playBtn, stopBtn;
    private JPanel dropPanel, propertiesPanel, contentPanel, centerWrapper;
    private WaveformPanel waveformPanel;
    private CardLayout centerCards;
    private CompressionPanel compressionPanel;

    private static final Color ACCENT = new Color(64, 128, 255);
    private static final Color BG_CARD = new Color(255, 255, 255);
    private static final Color BG_MAIN = new Color(245, 247, 250);
    private static final Color TEXT_PRIMARY = new Color(30, 32, 38);
    private static final Color TEXT_SECONDARY = new Color(120, 124, 135);
    private static final Color DROP_BG = new Color(240, 244, 255);
    private static final Color DROP_BORDER = new Color(180, 200, 240);

    private static final String[] AUDIO_EXTENSIONS = {"wav", "au", "aiff", "aif", "mp3", "ogg", "flac", "m4a", "wma"};
    private static final String FORMAT_DESC = "Audio Files (*.wav, *.mp3, *.ogg, *.flac, *.au, *.aiff, *.m4a)";

    public MainFrame() {
        super("Audio Compressor");
        audioPlayer = new AudioPlayer();
        initUI();
        setSize(820, 780);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
    }

    private void initUI() {
        setBackground(BG_MAIN);
        contentPanel = new JPanel(new BorderLayout(0, 16));
        contentPanel.setBackground(BG_MAIN);
        contentPanel.setBorder(new EmptyBorder(20, 24, 20, 24));

        contentPanel.add(createHeader(), BorderLayout.NORTH);
        contentPanel.add(createCenterArea(), BorderLayout.CENTER);

        JPanel bottomPanel = new JPanel(new BorderLayout(0, 12));
        bottomPanel.setBackground(BG_MAIN);
        bottomPanel.add(createPropertiesPanel(), BorderLayout.NORTH);
        compressionPanel = new CompressionPanel();
        compressionPanel.setOnShowDecompressed(this::showDecompressedAudio);
        bottomPanel.add(compressionPanel, BorderLayout.CENTER);

        contentPanel.add(bottomPanel, BorderLayout.SOUTH);

        add(contentPanel);
        updatePropertyValues(null);
    }

    private JPanel createHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(BG_MAIN);
        header.setBorder(new EmptyBorder(0, 0, 4, 0));

        JLabel title = new JLabel("Audio Compressor");
        title.setFont(new Font("SansSerif", Font.BOLD, 24));
        title.setForeground(TEXT_PRIMARY);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        controls.setBackground(BG_MAIN);

        loadBtn = createStyledButton("Open File", ACCENT, true);
        playBtn = createStyledButton("Play", new Color(40, 180, 90), false);
        stopBtn = createStyledButton("Stop", new Color(220, 70, 60), false);

        loadBtn.addActionListener(e -> loadAudioFile());
        playBtn.addActionListener(e -> {
            if (currentFile != null) {
                try {
                    audioPlayer.close();
                    audioPlayer.load(currentFile);
                    audioPlayer.play();
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, "Cannot play audio: " + ex.getMessage());
                }
            }
        });
        stopBtn.addActionListener(e -> audioPlayer.stop());

        controls.add(loadBtn);
        controls.add(playBtn);
        controls.add(stopBtn);

        header.add(title, BorderLayout.WEST);
        header.add(controls, BorderLayout.EAST);

        return header;
    }

    private JButton createStyledButton(String text, Color bg, boolean enabled) {
        JButton btn = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (!isEnabled()) {
                    g2.setColor(new Color(200, 204, 210));
                } else if (getModel().isPressed()) {
                    g2.setColor(bg.darker());
                } else if (getModel().isRollover()) {
                    g2.setColor(bg.brighter());
                } else {
                    g2.setColor(bg);
                }
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        btn.setFont(new Font("SansSerif", Font.BOLD, 13));
        btn.setForeground(Color.WHITE);
        btn.setOpaque(false);
        btn.setContentAreaFilled(false);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(new EmptyBorder(10, 20, 10, 20));
        btn.setEnabled(enabled);
        return btn;
    }

    private JPanel createCenterArea() {
        centerCards = new CardLayout();
        centerWrapper = new JPanel(centerCards);
        centerWrapper.setBackground(BG_MAIN);

        dropPanel = createDropPanel();
        waveformPanel = new WaveformPanel();

        centerWrapper.add(dropPanel, "drop");
        centerWrapper.add(waveformPanel, "waveform");
        centerCards.show(centerWrapper, "drop");

        return centerWrapper;
    }

    private JPanel createDropPanel() {
        JPanel panel = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DROP_BG);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g2.setColor(DROP_BORDER);
                float[] dash = {12f, 8f};
                g2.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, dash, 0f));
                g2.drawRoundRect(3, 3, getWidth() - 7, getHeight() - 7, 16, 16);
                g2.dispose();
            }
        };
        panel.setBackground(DROP_BG);
        panel.setPreferredSize(new Dimension(600, 200));
        panel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0; gbc.gridy = 0; gbc.anchor = GridBagConstraints.CENTER;

        JPanel centerContent = new JPanel(new GridBagLayout());
        centerContent.setBackground(DROP_BG);

        dropIcon = new JLabel("\uD83C\uDFB5");
        dropIcon.setFont(new Font("SansSerif", Font.PLAIN, 48));
        dropText = new JLabel("Drop your audio file here");
        dropText.setFont(new Font("SansSerif", Font.BOLD, 17));
        dropText.setForeground(TEXT_PRIMARY);
        dropHint = new JLabel("or click the \"Open File\" button to browse");
        dropHint.setFont(new Font("SansSerif", Font.PLAIN, 13));
        dropHint.setForeground(TEXT_SECONDARY);
        fileNameLabel = new JLabel(" ");
        fileNameLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        fileNameLabel.setForeground(ACCENT);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.gridy = 0; c.anchor = GridBagConstraints.CENTER; c.insets = new Insets(0, 0, 8, 0);
        centerContent.add(dropIcon, c);
        c.gridy = 1; c.insets = new Insets(0, 0, 4, 0);
        centerContent.add(dropText, c);
        c.gridy = 2; c.insets = new Insets(0, 0, 0, 0);
        centerContent.add(dropHint, c);
        c.gridy = 3; c.insets = new Insets(8, 0, 0, 0);
        centerContent.add(fileNameLabel, c);

        panel.add(centerContent, gbc);
        panel.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { loadAudioFile(); }
        });

        setupDragDrop(panel);
        return panel;
    }

    private JPanel createPropertiesPanel() {
        propertiesPanel = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(BG_CARD);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
            }
        };
        propertiesPanel.setOpaque(false);
        propertiesPanel.setBorder(new EmptyBorder(16, 20, 16, 20));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(4, 8, 4, 8);

        Font labelFont = new Font("SansSerif", Font.BOLD, 13);
        Font valueFont = new Font("SansSerif", Font.PLAIN, 13);

        String[][] props = {
                {"File Size:", "-"}, {"Duration:", "-"},
                {"Sample Rate:", "-"}, {"Channels:", "-"},
                {"Bit Rate:", "-"}, {"Encoding:", "-"}
        };

        JLabel[] valLabels = new JLabel[6];

        for (int i = 0; i < props.length; i++) {
            int col = i < 3 ? 0 : 2;
            int row = i < 3 ? i : i - 3;

            gbc.gridx = col;
            gbc.gridy = row;
            gbc.anchor = GridBagConstraints.EAST;
            gbc.weightx = 0;
            JLabel lbl = new JLabel(props[i][0]);
            lbl.setFont(labelFont);
            lbl.setForeground(TEXT_SECONDARY);
            propertiesPanel.add(lbl, gbc);

            gbc.gridx = col + 1;
            gbc.anchor = GridBagConstraints.WEST;
            gbc.weightx = 0.5;
            JLabel v = new JLabel(props[i][1]);
            v.setFont(valueFont);
            v.setForeground(TEXT_PRIMARY);
            propertiesPanel.add(v, gbc);

            valLabels[i] = v;
        }

        fileSizeVal = valLabels[0];
        durationVal = valLabels[1];
        sampleRateVal = valLabels[2];
        channelsVal = valLabels[3];
        bitRateVal = valLabels[4];
        encodingVal = valLabels[5];

        return propertiesPanel;
    }

    private void setupDragDrop(JPanel panel) {
        new DropTarget(panel, new DropTargetAdapter() {
            public void drop(DropTargetDropEvent dtde) {
                dtde.acceptDrop(DnDConstants.ACTION_COPY);
                Transferable transferable = dtde.getTransferable();
                if (transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    try {
                        List<File> files = (List<File>) transferable.getTransferData(DataFlavor.javaFileListFlavor);
                        if (!files.isEmpty()) loadAudioFile(files.get(0));
                    } catch (Exception e) {
                        JOptionPane.showMessageDialog(panel, "Error loading file: " + e.getMessage());
                    }
                }
                dtde.dropComplete(true);
            }

            public void dragEnter(DropTargetDragEvent dtde) {
                panel.setBackground(new Color(220, 230, 255));
                panel.repaint();
            }

            public void dragExit(DropTargetEvent dte) {
                panel.setBackground(DROP_BG);
                panel.repaint();
            }
        });
    }

    private void loadAudioFile() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select Audio File");
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(FORMAT_DESC, AUDIO_EXTENSIONS));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            loadAudioFile(chooser.getSelectedFile());
        }
    }

    private void loadAudioFile(File file) {
        if (file == null || !file.exists()) return;
        currentFile = file;
        audioSamples = null;
        waveformPanel.clear();

        fileNameLabel.setText(file.getName());
        playBtn.setEnabled(true);
        stopBtn.setEnabled(true);

        centerCards.show(centerWrapper, "drop");
        dropIcon.setText("\u23F3");
        dropText.setText("Loading...");
        dropHint.setText("Reading audio file");
        dropPanel.repaint();

        SwingWorker<Void, Void> worker = new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() {
                try {
                    audioSamples = AudioPlayer.extractSamples(file);
                    extractAndDisplayProperties(file);
                } catch (Exception e) {
                    SwingUtilities.invokeLater(() -> {
                        JOptionPane.showMessageDialog(MainFrame.this, "Error loading audio: " + e.getMessage());
                        resetToDropState();
                    });
                }
                return null;
            }

            @Override
            protected void done() {
                if (audioSamples != null && audioSamples.length > 0) {
                    waveformPanel.setSamples(audioSamples, currentDurationSec);
                    compressionPanel.loadOriginal(audioSamples, (int) audioFormat.getSampleRate(), file);
                    centerCards.show(centerWrapper, "waveform");
                    waveformPanel.repaint();

                    dropIcon.setText("\u2705");
                    dropText.setText("File loaded successfully");
                    dropHint.setText("Click Play to preview, or drop another file");
                    fileNameLabel.setText(file.getName());

                    audioPlayer.close();
                    try {
                        audioPlayer.load(file);
                    } catch (Exception e) {
                        JOptionPane.showMessageDialog(MainFrame.this, "Cannot load audio for playback: " + e.getMessage());
                    }
                }
            }
        };
        worker.execute();
    }

    private void extractAndDisplayProperties(File file) {
        try {
            AudioFileFormat aff = AudioSystem.getAudioFileFormat(file);
            Map<String, Object> props = aff.properties();
            audioFormat = aff.getFormat();
            AudioFormat fmt = audioFormat;

            float sampleRate = fmt.getSampleRate();
            int sampleSize = fmt.getSampleSizeInBits();
            int channels = fmt.getChannels();

            double durationSec = 0;
            long totalFrames = aff.getFrameLength();
            float frameRate = fmt.getFrameRate();
            if (totalFrames > 0 && frameRate > 0) {
                durationSec = totalFrames / frameRate;
            }
            Object durProp = props.get("duration");
            if (durationSec <= 0 && durProp instanceof Long) {
                durationSec = ((Long) durProp) / 1000000.0;
            }
            if (durationSec <= 0) {
                AudioInputStream ais = AudioSystem.getAudioInputStream(file);
                byte[] all = ais.readAllBytes();
                long totalBytes = all.length;
                ais.close();
                int frameSize = fmt.getFrameSize();
                if (frameSize > 0 && frameRate > 0) {
                    totalFrames = totalBytes / frameSize;
                    durationSec = totalFrames / frameRate;
                }
            }

            int bitRate = 0;
            Object brProp = props.get("bitrate");
            if (brProp instanceof Integer) {
                bitRate = (Integer) brProp;
            } else if (brProp instanceof Long) {
                bitRate = ((Long) brProp).intValue();
            }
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
            if ("MPEG1L3".equals(encodingName) || "MPEG2L3".equals(encodingName)) {
                encodingName = "MPEG Layer 3";
            } else if ("MPEG1L1".equals(encodingName)) {
                encodingName = "MPEG Layer 1";
            } else if ("MPEG1L2".equals(encodingName)) {
                encodingName = "MPEG Layer 2";
            } else if ("MPEG2L1".equals(encodingName)) {
                encodingName = "MPEG Layer 1";
            } else if ("MPEG2L2".equals(encodingName)) {
                encodingName = "MPEG Layer 2";
            } else if ("MPEG2L3".equals(encodingName)) {
                encodingName = "MPEG Layer 3";
            } else if ("PCM_SIGNED".equals(encodingName)) {
                encodingName = "PCM";
            } else if ("PCM_UNSIGNED".equals(encodingName)) {
                encodingName = "PCM";
            } else if ("PCM_FLOAT".equals(encodingName)) {
                encodingName = "PCM Float";
            } else if ("VORBIS".equalsIgnoreCase(encodingName)) {
                encodingName = "Vorbis";
            } else if ("ALAW".equals(encodingName)) {
                encodingName = "A-Law";
            } else if ("ULAW".equals(encodingName)) {
                encodingName = "\u00B5-Law";
            }

            currentDurationSec = durationSec;

            String[] values = {
                formatFileSize(file.length()),
                formatDuration(durationSec),
                sampleRate > 0 ? String.format("%.1f Hz", sampleRate) : "\u2014",
                channels == 1 ? "Mono" : channels == 2 ? "Stereo" : channels + " ch",
                bitRate > 0 ? bitRate + " bps (" + (bitRate / 1000) + " kbps)" : "\u2014",
                encodingName
            };

            SwingUtilities.invokeLater(() -> updatePropertyValues(values));
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> {
                updatePropertyValues(null);
            });
        }
    }

    private void showDecompressedAudio(float[] samples) {
        if (samples == null || samples.length == 0) return;
        float sr = audioFormat != null ? audioFormat.getSampleRate() : 44100;
        double dur = samples.length / (double) sr;

        waveformPanel.setSamples(samples, dur);
        centerCards.show(centerWrapper, "waveform");
        waveformPanel.repaint();

        int bitRate = (int) (sr * 16);
        String[] props = {
            formatFileSize(samples.length * 2L),
            formatDuration(dur),
            String.format("%.1f Hz", sr),
            "Mono",
            bitRate + " bps (" + (bitRate / 1000) + " kbps)",
            "PCM (decompressed)"
        };
        updatePropertyValues(props);
    }

    private void resetToDropState() {
        dropIcon.setText("\uD83C\uDFB5");
        dropText.setText("Drop your audio file here");
        dropHint.setText("or click the \"Open File\" button to browse");
        fileNameLabel.setText(" ");
        playBtn.setEnabled(false);
        stopBtn.setEnabled(false);
        centerCards.show(centerWrapper, "drop");
        updatePropertyValues(null);
        compressionPanel.resetAll();
    }

    private void updatePropertyValues(String[] values) {
        JLabel[] labels = {fileSizeVal, durationVal, sampleRateVal, channelsVal, bitRateVal, encodingVal};
        if (values == null) {
            for (JLabel l : labels) l.setText("\u2014");
        } else {
            for (int i = 0; i < Math.min(values.length, labels.length); i++) {
                labels[i].setText(values[i]);
            }
        }
    }

    private String formatFileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    private String formatDuration(double seconds) {
        if (seconds <= 0) return "\u2014";
        int mins = (int) (seconds / 60);
        int secs = (int) (seconds % 60);
        return String.format("%d:%02d", mins, secs);
    }
}
