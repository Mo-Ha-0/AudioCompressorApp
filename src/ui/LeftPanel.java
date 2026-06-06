package mmproject.ui;

import javax.sound.sampled.*;
import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.datatransfer.*;
import java.awt.dnd.*;
import java.awt.event.*;
import java.io.File;
import java.util.List;
import java.util.function.Consumer;

public class LeftPanel extends JPanel {
    private JButton loadBtn, playBtn, stopBtn;
    private JLabel fileSizeVal, durationVal, sampleRateVal, channelsVal, bitRateVal, encodingVal;
    private JLabel fileNameLabel;
    private WaveformPanel waveformPanel;
    private JPanel dropPanel;
    private CardLayout centerCards;
    private JPanel centerWrapper;

    private float[] originalSamples;
    private int originalSampleRate;
    private File currentFile;

    private SourceDataLine playLine;
    private Thread playThread;
    private volatile boolean playing = false;

    private Consumer<File> onFileSelected;

    private static final Color ACCENT = new Color(64, 128, 255);
    private static final Color BG_CARD = new Color(255, 255, 255);
    private static final Color BG_MAIN = new Color(245, 247, 250);
    private static final Color TEXT_PRIMARY = new Color(30, 32, 38);
    private static final Color TEXT_SECONDARY = new Color(120, 124, 135);
    private static final Color DROP_BG = new Color(240, 244, 255);
    private static final Color DROP_BORDER = new Color(180, 200, 240);
    private static final Color SUCCESS = new Color(40, 180, 90);

    public LeftPanel(Consumer<File> onFileSelected) {
        this.onFileSelected = onFileSelected;
        initUI();
    }

    private void initUI() {
        setLayout(new BorderLayout(0, 8));
        setBackground(BG_MAIN);
        setBorder(new EmptyBorder(0, 0, 0, 8));

        JLabel title = new JLabel("Audio Compressor");
        title.setFont(new Font("SansSerif", Font.BOLD, 20));
        title.setForeground(TEXT_PRIMARY);
        title.setBorder(new EmptyBorder(4, 4, 4, 4));
        add(title, BorderLayout.NORTH);

        JPanel btnRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        btnRow.setBackground(BG_MAIN);
        loadBtn = createStyledButton("Open File", ACCENT);
        playBtn = createStyledButton("Play", new Color(40, 180, 90));
        playBtn.setEnabled(false);
        stopBtn = createStyledButton("Stop", new Color(220, 70, 60));
        stopBtn.setEnabled(false);

        loadBtn.addActionListener(e -> selectFile());
        playBtn.addActionListener(e -> playOriginal());
        stopBtn.addActionListener(e -> stopPlayback());

        btnRow.add(loadBtn); btnRow.add(playBtn); btnRow.add(stopBtn);
        add(btnRow, BorderLayout.NORTH);

        centerCards = new CardLayout();
        centerWrapper = new JPanel(centerCards);
        centerWrapper.setBackground(BG_MAIN);

        dropPanel = createDropPanel();
        waveformPanel = new WaveformPanel();
        waveformPanel.setPreferredSize(new Dimension(200, 120));

        centerWrapper.add(dropPanel, "drop");
        centerWrapper.add(waveformPanel, "waveform");
        centerCards.show(centerWrapper, "drop");

        add(centerWrapper, BorderLayout.CENTER);
        add(createInfoPanel(), BorderLayout.SOUTH);
    }

    private JPanel createDropPanel() {
        JPanel panel = new JPanel(new GridBagLayout()) {
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(DROP_BG);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.setColor(DROP_BORDER);
                float[] dash = {10f, 6f};
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, dash, 0f));
                g2.drawRoundRect(3, 3, getWidth() - 7, getHeight() - 7, 12, 12);
                g2.dispose();
            }
        };
        panel.setBackground(DROP_BG);
        panel.setPreferredSize(new Dimension(200, 140));
        panel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        JLabel icon = new JLabel("\uD83C\uDFB5");
        icon.setFont(new Font("SansSerif", Font.PLAIN, 32));
        JLabel text = new JLabel("Drop audio here");
        text.setFont(new Font("SansSerif", Font.BOLD, 13));
        text.setForeground(TEXT_PRIMARY);
        JLabel hint = new JLabel("or click Open File");
        hint.setFont(new Font("SansSerif", Font.PLAIN, 11));
        hint.setForeground(TEXT_SECONDARY);
        fileNameLabel = new JLabel(" ");
        fileNameLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        fileNameLabel.setForeground(ACCENT);

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0; c.gridy = 0; c.anchor = GridBagConstraints.CENTER; c.insets = new Insets(0, 0, 4, 0);
        panel.add(icon, c);
        c.gridy = 1; c.insets = new Insets(0, 0, 2, 0);
        panel.add(text, c);
        c.gridy = 2; c.insets = new Insets(0, 0, 0, 0);
        panel.add(hint, c);
        c.gridy = 3; c.insets = new Insets(6, 0, 0, 0);
        panel.add(fileNameLabel, c);

        panel.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { selectFile(); }
        });

        new DropTarget(panel, new DropTargetAdapter() {
            public void drop(DropTargetDropEvent dtde) {
                dtde.acceptDrop(DnDConstants.ACTION_COPY);
                Transferable t = dtde.getTransferable();
                if (t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                    try {
                        List<File> files = (List<File>) t.getTransferData(DataFlavor.javaFileListFlavor);
                        if (!files.isEmpty() && onFileSelected != null) onFileSelected.accept(files.get(0));
                    } catch (Exception e) { e.printStackTrace(); }
                }
                dtde.dropComplete(true);
            }
            public void dragEnter(DropTargetDragEvent dtde) {
                panel.setBackground(new Color(220, 230, 255)); panel.repaint();
            }
            public void dragExit(DropTargetEvent dte) {
                panel.setBackground(DROP_BG); panel.repaint();
            }
        });

        return panel;
    }

    private JPanel createInfoPanel() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(BG_CARD);
        p.setBorder(BorderFactory.createCompoundBorder(
            new LineBorder(new Color(230, 234, 240), 1),
            new EmptyBorder(8, 10, 8, 10)
        ));

        Font lblF = new Font("SansSerif", Font.BOLD, 11);
        Font valF = new Font("SansSerif", Font.PLAIN, 11);

        String[][] fields = {
            {"Size:", "-"}, {"Duration:", "-"},
            {"Sample Rate:", "-"}, {"Channels:", "-"},
            {"Bit Rate:", "-"}, {"Encoding:", "-"}
        };
        JLabel[] vals = new JLabel[6];
        GridBagConstraints c = new GridBagConstraints();
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(1, 4, 1, 4);

        for (int i = 0; i < fields.length; i++) {
            int col = i < 3 ? 0 : 2;
            int row = i < 3 ? i : i - 3;
            c.gridx = col; c.gridy = row; c.weightx = 0; c.anchor = GridBagConstraints.EAST;
            JLabel l = new JLabel(fields[i][0]);
            l.setFont(lblF); l.setForeground(TEXT_SECONDARY);
            p.add(l, c);
            c.gridx = col + 1; c.weightx = 1; c.anchor = GridBagConstraints.WEST;
            vals[i] = new JLabel(fields[i][1]);
            vals[i].setFont(valF); vals[i].setForeground(TEXT_PRIMARY);
            p.add(vals[i], c);
        }

        fileSizeVal = vals[0]; durationVal = vals[1]; sampleRateVal = vals[2];
        channelsVal = vals[3]; bitRateVal = vals[4]; encodingVal = vals[5];

        return p;
    }

    private JButton createStyledButton(String text, Color bg) {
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
        b.setBorder(new EmptyBorder(6, 10, 6, 10));
        return b;
    }

    private void selectFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Select Audio File");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
            "Audio Files (*.wav, *.mp3, *.ogg, *.flac, *.au, *.aiff)",
            "wav", "mp3", "ogg", "flac", "au", "aiff", "aif"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            if (onFileSelected != null) onFileSelected.accept(fc.getSelectedFile());
        }
    }

    public void setAudio(float[] samples, int sampleRate, File file) {
        this.originalSamples = samples;
        this.originalSampleRate = sampleRate;
        this.currentFile = file;
        fileNameLabel.setText(file.getName());
        waveformPanel.setSamples(samples, samples.length / (double) sampleRate);
        centerCards.show(centerWrapper, "waveform");
        playBtn.setEnabled(true);
        stopBtn.setEnabled(true);
    }

    public void setAudioInfo(String[] values) {
        JLabel[] labels = {fileSizeVal, durationVal, sampleRateVal, channelsVal, bitRateVal, encodingVal};
        if (values == null) {
            for (JLabel l : labels) l.setText("\u2014");
        } else {
            for (int i = 0; i < Math.min(values.length, labels.length); i++) labels[i].setText(values[i]);
        }
    }

    public void showLoading() {
        fileNameLabel.setText("Loading...");
    }

    private void playOriginal() {
        if (originalSamples == null) return;
        stopPlayback();
        playing = true;
        int rate = originalSampleRate;
        float[] src = originalSamples;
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

    public void clearAll() {
        stopPlayback();
        originalSamples = null;
        originalSampleRate = 0;
        currentFile = null;
        waveformPanel.clear();
        centerCards.show(centerWrapper, "drop");
        fileNameLabel.setText(" ");
        playBtn.setEnabled(false);
        stopBtn.setEnabled(false);
        setAudioInfo(null);
    }

    public float[] getOriginalSamples() { return originalSamples; }
    public int getOriginalSampleRate() { return originalSampleRate; }
    public File getCurrentFile() { return currentFile; }
}
