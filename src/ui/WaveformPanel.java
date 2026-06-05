package mmproject.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.*;
import java.text.DecimalFormat;

public class WaveformPanel extends JPanel {
    private float[] samples;
    private double durationSec;

    private static final Color BAR_COLOR = new Color(40, 100, 230);
    private static final Color BG_COLOR = new Color(248, 249, 252);
    private static final Color GRID_COLOR = new Color(228, 232, 240);
    private static final Color CENTER_COLOR = new Color(180, 188, 200);
    private static final Color TEXT_COLOR = new Color(140, 146, 160);

    private static final int PAD_TOP = 20;
    private static final int PAD_BOTTOM = 30;
    private static final int PAD_LEFT = 12;
    private static final int PAD_RIGHT = 12;

    public WaveformPanel() {
        setBackground(BG_COLOR);
        setPreferredSize(new Dimension(600, 200));
    }

    public void setSamples(float[] samples, double durationSec) {
        this.samples = samples;
        this.durationSec = durationSec;
        repaint();
    }

    public void clear() {
        samples = null;
        durationSec = 0;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();
        int drawW = w - PAD_LEFT - PAD_RIGHT;
        int drawH = h - PAD_TOP - PAD_BOTTOM;
        int midY = PAD_TOP + drawH / 2;

        g2.setColor(getBackground());
        g2.fillRect(0, 0, w, h);

        if (samples == null || samples.length == 0) {
            drawEmptyState(g2, w, midY);
            g2.dispose();
            return;
        }

        drawGrid(g2, drawW, drawH, PAD_TOP, PAD_LEFT);
        drawCenterLine(g2, drawW, midY, PAD_LEFT);
        drawBars(g2, drawW, drawH, midY, PAD_LEFT);
        drawTimeScale(g2, w, h);

        g2.dispose();
    }

    private void drawEmptyState(Graphics2D g2, int w, int midY) {
        g2.setColor(new Color(180, 184, 195));
        g2.setFont(new Font("SansSerif", Font.PLAIN, 14));
        String msg = "Load an audio file to see the waveform";
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(msg, (w - fm.stringWidth(msg)) / 2, midY + 5);
    }

    private void drawGrid(Graphics2D g2, int drawW, int drawH, int padTop, int padLeft) {
        g2.setColor(GRID_COLOR);
        g2.setStroke(new BasicStroke(0.5f));
        for (int i = 1; i <= 3; i++) {
            int y = padTop + (drawH * i) / 4;
            g2.drawLine(padLeft, y, padLeft + drawW, y);
        }
    }

    private void drawCenterLine(Graphics2D g2, int drawW, int midY, int padLeft) {
        g2.setStroke(new BasicStroke(1.2f));
        g2.setColor(CENTER_COLOR);
        g2.drawLine(padLeft, midY, padLeft + drawW, midY);
        g2.setStroke(new BasicStroke(1f));
    }

    private void drawBars(Graphics2D g2, int drawW, int drawH, int midY, int padLeft) {
        int totalPixels = drawW;
        if (totalPixels <= 0) return;

        int samplesPerPixel = Math.max(1, samples.length / totalPixels);
        double scale = (drawH / 2.0) * 0.92;

        int barWidth = Math.max(2, drawW / 400);
        if (barWidth > 6) barWidth = 6;
        g2.setStroke(new BasicStroke(barWidth, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));

        for (int x = 0; x < totalPixels; x++) {
            int start = x * samplesPerPixel;
            int end = Math.min(start + samplesPerPixel, samples.length);
            if (start >= samples.length) break;

            float max = 0;
            for (int i = start; i < end; i++) {
                float abs = Math.abs(samples[i]);
                if (abs > max) max = abs;
            }

            int barHeight = Math.max(1, (int) (max * scale));
            int px = padLeft + x;
            g2.setColor(BAR_COLOR);
            g2.drawLine(px, midY - barHeight, px, midY + barHeight);
        }
    }

    private void drawTimeScale(Graphics2D g2, int w, int h) {
        if (durationSec <= 0) return;

        g2.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g2.setColor(TEXT_COLOR);
        FontMetrics fm = g2.getFontMetrics();

        int numLabels = Math.max(4, (w - PAD_LEFT - PAD_RIGHT) / 80);
        for (int i = 0; i <= numLabels; i++) {
            double t = (durationSec * i) / numLabels;
            int x = PAD_LEFT + (int) ((w - PAD_LEFT - PAD_RIGHT) * i / (double) numLabels);
            String label = formatTime(t);
            g2.drawString(label, x - fm.stringWidth(label) / 2, h - 8);
        }
    }

    private String formatTime(double seconds) {
        int mins = (int) (seconds / 60);
        int secs = (int) (seconds % 60);
        int tenths = (int) ((seconds - (int) seconds) * 10);
        return String.format("%d:%02d.%d", mins, secs, tenths);
    }
}
