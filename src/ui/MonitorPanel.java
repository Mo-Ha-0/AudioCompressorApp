package mmproject.ui;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class MonitorPanel extends JPanel {
    private List<double[]> data;
    private String statusText;
    private double maxRatio;
    private double maxSpeed;

    private static final Color BG = new Color(255, 255, 255);
    private static final Color RATIO_BAR = new Color(64, 128, 255);
    private static final Color RATIO_BAR_OK = new Color(40, 180, 90);
    private static final Color SPEED_BAR = new Color(200, 120, 50);
    private static final Color TEXT_COLOR = new Color(120, 124, 135);
    private static final Color BORDER = new Color(220, 224, 230);
    private static final Color LINE_100 = new Color(200, 80, 60);
    private static final Color SECTION_LABEL = new Color(100, 104, 115);

    public MonitorPanel() {
        setBackground(BG);
        setPreferredSize(new Dimension(600, 140));
        data = new ArrayList<>();
        statusText = "";
    }

    public void addDataPoint(double ratio, double speedKbps, long elapsedMs) {
        data.add(new double[]{data.size(), ratio, speedKbps, elapsedMs});
        if (ratio > maxRatio) maxRatio = ratio;
        if (speedKbps > maxSpeed) maxSpeed = speedKbps;
        repaint();
    }

    public void setStatus(String text) {
        this.statusText = text;
        repaint();
    }

    public void clearData() {
        data.clear();
        maxRatio = 0;
        maxSpeed = 0;
        statusText = "";
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int w = getWidth();
        int h = getHeight();

        g2.setColor(BG);
        g2.fillRect(0, 0, w, h);

        if (data.isEmpty()) {
            g2.setColor(TEXT_COLOR);
            g2.setFont(new Font("SansSerif", Font.PLAIN, 12));
            String msg = statusText.isEmpty() ? "Compression ratio & processing speed" : statusText;
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(msg, (w - fm.stringWidth(msg)) / 2, (h + fm.getAscent()) / 2 - 4);
            g2.dispose();
            return;
        }

        int padLeft = 46;
        int padRight = 14;
        int padTop = 8;
        int gapBetween = 10;
        int labelH = 14;

        int halfH = (h - padTop - 8 - gapBetween - labelH * 2) / 2;
        int ratioH = halfH;
        int speedH = halfH;

        int yRatio = padTop + labelH;
        int ySpeed = yRatio + ratioH + gapBetween + labelH;

        g2.setFont(new Font("SansSerif", Font.PLAIN, 10));
        FontMetrics fm = g2.getFontMetrics();

        drawSection(g2, "Compression Ratio", 0, yRatio - labelH, w, yRatio, ratioH, true);
        drawSection(g2, "Processing Speed (KB/s)", 0, ySpeed - labelH, w, ySpeed, speedH, false);

        int drawW = w - padLeft - padRight;

        int numBars = data.size();
        int barWidth = Math.max(8, Math.min(20, drawW / numBars - 3));
        int gap = Math.max(2, (drawW - barWidth * numBars) / (numBars + 1));

        for (int i = 0; i < numBars; i++) {
            double[] d = data.get(i);
            double ratio = d[1];
            double speed = d[2];

            int x = padLeft + gap + i * (barWidth + gap);

            // Ratio bar
            int maxBarH = ratioH - 4 - fm.getHeight() - 2;
            int barH = (int) (ratio * maxBarH);
            if (barH > maxBarH) barH = maxBarH;
            if (barH < 1 && maxBarH > 0) barH = 1;
            boolean ok = ratio <= 1.05;
            g2.setColor(ok ? RATIO_BAR_OK : RATIO_BAR);
            g2.fillRoundRect(x, yRatio + ratioH - 4 - fm.getHeight() - 2 - barH, barWidth, barH, 3, 3);

            g2.setColor(TEXT_COLOR);
            String pct = String.format("%.0f%%", ratio * 100);
            int tw = fm.stringWidth(pct);
            g2.drawString(pct, x + (barWidth - tw) / 2, yRatio + ratioH - 4);

            // Speed bar
            int maxSpeedBarH = speedH - 4 - fm.getHeight() - 2;
            double displaySpeed = maxSpeed > 0 ? speed / maxSpeed : 0;
            int speedBarH = (int) (displaySpeed * maxSpeedBarH);
            if (speedBarH > maxSpeedBarH) speedBarH = maxSpeedBarH;
            if (speedBarH < 1 && maxSpeedBarH > 0) speedBarH = 1;
            g2.setColor(SPEED_BAR);
            g2.fillRoundRect(x, ySpeed + speedH - 4 - fm.getHeight() - 2 - speedBarH, barWidth, speedBarH, 3, 3);

            g2.setColor(TEXT_COLOR);
            String spd = String.format("%.0f", speed);
            tw = fm.stringWidth(spd);
            g2.drawString(spd, x + (barWidth - tw) / 2, ySpeed + speedH - 4);
        }

        // Border around each chart
        g2.setColor(BORDER);
        g2.drawRect(padLeft, yRatio, drawW, ratioH);
        g2.drawRect(padLeft, ySpeed, drawW, speedH);

        // Y-axis labels
        g2.setColor(TEXT_COLOR);
        g2.drawString("100%", padLeft - 38, yRatio + 10);
        g2.drawString("0%", padLeft - 32, yRatio + ratioH - fm.getHeight() - 2);

        if (maxSpeed > 0) {
            String maxLbl = String.format("%.0f", maxSpeed);
            g2.drawString(maxLbl, padLeft - fm.stringWidth(maxLbl) - 4, ySpeed + 10);
            g2.drawString("0", padLeft - 16, ySpeed + speedH - fm.getHeight() - 2);
        }

        // 100% reference line for ratio chart
        g2.setColor(LINE_100);
        g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{3, 3}, 0));
        int refY = yRatio + (int)(ratioH * 0.0); // 0% from top = 0 ratio... wait
        // Actually 100% ratio means ratio=1.0, so ref line should be at the top of the chart
        int refLineY = yRatio + 2; // near top = high ratio
        // Actually: ratio=1.0 means the bar would be at the top edge of the chart area
        // The bars go from bottom up, height = ratio * maxBarH (where maxBarH ~= ratioH)
        refLineY = yRatio + ratioH - 4 - fm.getHeight() - 2 - (int)(1.0 * (ratioH - 4 - fm.getHeight() - 2));
        // Actually let me think about this more carefully:
        // maxBarH = ratioH - 4 - fm.getHeight() - 2
        // barH = ratio * maxBarH when ratio <= 1.0
        // bar starts at: yRatio + ratioH - 4 - fm.getHeight() - 2 - barH
        // So for ratio=1.0: bar starts at yRatio + ratioH - 4 - fm.getHeight() - 2 - maxBarH = yRatio
        // So the 100% line should be at yRatio
        
        // Let me just draw the 100% line at the top edge of the ratio chart area
        g2.setStroke(new BasicStroke(1f));
        refLineY = yRatio + 2;
        // Actually I realize the bars grow UPWARD from the bottom of the chart.
        // 100% = full height = bar touches the top edge of the chart area
        // Let me just draw the reference line along the top edge
        g2.drawLine(padLeft + 2, yRatio + 2, padLeft + drawW - 2, yRatio + 2);

        g2.dispose();
    }

    private void drawSection(Graphics2D g2, String title, int x, int y, int w, int chartY, int chartH, boolean isRatio) {
        g2.setColor(SECTION_LABEL);
        g2.setFont(new Font("SansSerif", Font.BOLD, 10));
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(title, 8, y + fm.getAscent() - 2);
    }
}
