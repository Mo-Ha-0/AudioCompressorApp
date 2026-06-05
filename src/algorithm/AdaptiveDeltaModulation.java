package mmproject.algorithm;

public class AdaptiveDeltaModulation extends CompressionAlgorithm {
    private final double initialStep;
    private static final double STEP_MULTIPLIER = 1.5;
    private static final double STEP_DIVIDER = 1.0 / 1.5;
    private static final int ADAPT_THRESHOLD = 3;

    public AdaptiveDeltaModulation(double initialStep) {
        super("Adaptive Delta Modulation");
        this.initialStep = Math.max(0.001, Math.min(0.5, initialStep));
    }

    @Override
    public byte[] compress(float[] samples, int sampleRate) {
        int n = samples.length;
        int packedLen = (n + 7) / 8;
        byte[] data = new byte[12 + packedLen];
        System.arraycopy(intToBytes(3), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        int stepInt = (int) (initialStep * 100000);
        System.arraycopy(intToBytes(stepInt), 0, data, 8, 4);

        double reconstructed = 0;
        double step = initialStep;
        int consecutive = 0;
        int lastBit = -1;

        for (int i = 0; i < n; i++) {
            int bit;
            if (samples[i] > reconstructed) {
                bit = 1;
                reconstructed += step;
            } else {
                bit = 0;
                reconstructed -= step;
            }
            if (reconstructed > 1.0) reconstructed = 1.0;
            if (reconstructed < -1.0) reconstructed = -1.0;

            if (bit == lastBit) {
                consecutive++;
            } else {
                consecutive = 1;
                lastBit = bit;
            }
            if (consecutive >= ADAPT_THRESHOLD) {
                step *= STEP_MULTIPLIER;
                if (step > 0.5) step = 0.5;
            } else if (consecutive == 1 && i > 0) {
                step *= STEP_DIVIDER;
                if (step < 0.0001) step = 0.0001;
            }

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
        if (step <= 0) step = initialStep;

        float[] samples = new float[n];
        double reconstructed = 0;
        int consecutive = 0;
        int lastBit = -1;

        for (int i = 0; i < n; i++) {
            int byteIdx = 12 + i / 8;
            if (byteIdx >= compressedData.length) break;
            int bit = (compressedData[byteIdx] >> (7 - (i % 8))) & 1;

            if (bit == 1) {
                reconstructed += step;
            } else {
                reconstructed -= step;
            }
            if (reconstructed > 1.0) reconstructed = 1.0;
            if (reconstructed < -1.0) reconstructed = -1.0;

            if (bit == lastBit) {
                consecutive++;
            } else {
                consecutive = 1;
                lastBit = bit;
            }
            if (consecutive >= ADAPT_THRESHOLD) {
                step *= STEP_MULTIPLIER;
                if (step > 0.5) step = 0.5;
            } else if (consecutive == 1 && i > 0) {
                step *= STEP_DIVIDER;
                if (step < 0.0001) step = 0.0001;
            }

            samples[i] = (float) reconstructed;
        }

        return samples;
    }

    @Override
    public String getParametersSummary() {
        return "Initial step: " + String.format("%.4f", initialStep) + " (1 bit/sample)";
    }

    public double getInitialStep() { return initialStep; }
}
