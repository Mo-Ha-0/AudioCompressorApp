package mmproject.algorithm;

public class DeltaModulation extends CompressionAlgorithm {
    private final double stepSize;

    public DeltaModulation(double stepSize) {
        super("Delta Modulation");
        this.stepSize = Math.max(0.001, Math.min(0.5, stepSize));
    }

    @Override
    public byte[] compress(float[] samples, int sampleRate) {
        int n = samples.length;
        int packedLen = (n + 7) / 8;
        byte[] data = new byte[12 + packedLen];
        System.arraycopy(intToBytes(4), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        int stepInt = (int) (stepSize * 100000);
        System.arraycopy(intToBytes(stepInt), 0, data, 8, 4);

        double reconstructed = 0;

        for (int i = 0; i < n; i++) {
            int bit = samples[i] > reconstructed ? 1 : 0;
            reconstructed += bit == 1 ? stepSize : -stepSize;
            if (reconstructed > 1.0) reconstructed = 1.0;
            if (reconstructed < -1.0) reconstructed = -1.0;
            if (bit == 1) {
                data[12 + i / 8] |= (byte) (1 << (7 - (i % 8)));
            }
        }

        return data;
    }

    @Override
    public float[] decompress(byte[] compressedData) {
        int n = bytesToInt(compressedData, 4);
        int stepInt = bytesToInt(compressedData, 8);
        double step = stepInt / 100000.0;
        if (step <= 0) step = stepSize;

        float[] samples = new float[n];
        double reconstructed = 0;

        for (int i = 0; i < n; i++) {
            int byteIdx = 12 + i / 8;
            if (byteIdx >= compressedData.length) break;
            int bit = (compressedData[byteIdx] >> (7 - (i % 8))) & 1;
            reconstructed += bit == 1 ? step : -step;
            if (reconstructed > 1.0) reconstructed = 1.0;
            if (reconstructed < -1.0) reconstructed = -1.0;
            samples[i] = (float) reconstructed;
        }

        return samples;
    }

    @Override
    public String getParametersSummary() {
        return "Step: " + String.format("%.4f", stepSize) + " (1 bit/sample)";
    }

    public double getStepSize() { return stepSize; }
}
