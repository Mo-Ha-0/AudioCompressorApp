package mmproject.algorithm;

public class QualityMetrics {
    private final double mse;
    private final double snrDb;
    private final double psnrDb;
    private final double compressionRatio;
    private final double spaceSavingPercent;
    private final int originalBitRate;
    private final int compressedBitRate;
    private final long originalSize;
    private final long compressedSize;

    public QualityMetrics(float[] original, float[] reconstructed, int origBitRate, int compBitRate,
                          long originalSize, long compressedSize) {
        this.originalBitRate = origBitRate;
        this.compressedBitRate = compBitRate;
        this.originalSize = originalSize;
        this.compressedSize = compressedSize;

        int len = Math.min(original.length, reconstructed.length);
        double sumSq = 0;
        double signalPower = 0;
        for (int i = 0; i < len; i++) {
            double diff = original[i] - reconstructed[i];
            sumSq += diff * diff;
            signalPower += original[i] * original[i];
        }
        this.mse = len > 0 ? sumSq / len : 0;
        double noisePower = sumSq;
        this.snrDb = (noisePower > 1e-15 && signalPower > 0)
            ? 10.0 * Math.log10(signalPower / noisePower) : Double.POSITIVE_INFINITY;
        this.psnrDb = (mse > 1e-15) ? 10.0 * Math.log10(1.0 / mse) : Double.POSITIVE_INFINITY;
        this.compressionRatio = (compressedSize > 0) ? (double) originalSize / compressedSize : 0;
        this.spaceSavingPercent = originalSize > 0
            ? (1.0 - (double) compressedSize / originalSize) * 100.0 : 0;
    }

    public double getMse() { return mse; }
    public double getSnrDb() { return snrDb; }
    public double getPsnrDb() { return psnrDb; }
    public double getCompressionRatio() { return compressionRatio; }
    public double getSpaceSavingPercent() { return spaceSavingPercent; }
    public int getOriginalBitRate() { return originalBitRate; }
    public int getCompressedBitRate() { return compressedBitRate; }
    public long getOriginalSize() { return originalSize; }
    public long getCompressedSize() { return compressedSize; }

    public String getMseDisplay() { return String.format("%.6f", mse); }
    public String getSnrDisplay() {
        return Double.isInfinite(snrDb) ? "\u221e (lossless)" : String.format("%.2f dB", snrDb);
    }
    public String getPsnrDisplay() {
        return Double.isInfinite(psnrDb) ? "\u221e (lossless)" : String.format("%.2f dB", psnrDb);
    }
    public String getCompressionRatioDisplay() { return String.format("%.2f : 1", compressionRatio); }
    public String getSpaceSavingDisplay() { return String.format("%.1f %%", spaceSavingPercent); }
    public String getOriginalBitRateDisplay() {
        return originalBitRate >= 1000 ? (originalBitRate / 1000) + " kbps" : originalBitRate + " bps";
    }
    public String getCompressedBitRateDisplay() {
        return compressedBitRate >= 1000 ? (compressedBitRate / 1000) + " kbps" : compressedBitRate + " bps";
    }
}
