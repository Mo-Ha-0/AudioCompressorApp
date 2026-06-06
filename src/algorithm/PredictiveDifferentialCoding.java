package mmproject.algorithm;

public class PredictiveDifferentialCoding extends CompressionAlgorithm {
    private final int levels;
    private final int bitsPerSample;
    private final int samplesPerByte;
    private final int mask;

    public PredictiveDifferentialCoding(int levels) {
        super("Predictive Differential Coding");
        this.levels = Math.max(2, Math.min(256, levels));
        this.bitsPerSample = (int) Math.ceil(Math.log(this.levels) / Math.log(2));
        this.samplesPerByte = 8 / bitsPerSample;
        this.mask = (1 << bitsPerSample) - 1;
    }

    @Override
    public byte[] compress(float[] samples, int sampleRate) {
        int n = samples.length;
        int packedLen = (n - 2 + samplesPerByte - 1) / samplesPerByte;
        byte[] data = new byte[20 + packedLen];
        System.arraycopy(intToBytes(5), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        System.arraycopy(intToBytes(levels), 0, data, 8, 4);

        int firstBits = Float.floatToIntBits(samples[0]);
        data[12] = (byte) (firstBits >> 24);
        data[13] = (byte) (firstBits >> 16);
        data[14] = (byte) (firstBits >> 8);
        data[15] = (byte) firstBits;

        int secondBits = Float.floatToIntBits(samples[1]);
        data[16] = (byte) (secondBits >> 24);
        data[17] = (byte) (secondBits >> 16);
        data[18] = (byte) (secondBits >> 8);
        data[19] = (byte) secondBits;

        float[] reconstructed = new float[n];
        reconstructed[0] = samples[0];
        reconstructed[1] = samples[1];
        float halfLevel = levels / 2.0f;

        for (int i = 2; i < n; i++) {
            float predicted = 2 * reconstructed[i - 1] - reconstructed[i - 2];
            if (predicted > 1.0f) predicted = 1.0f;
            if (predicted < -1.0f) predicted = -1.0f;

            float error = samples[i] - predicted;
            error = Math.max(-1.0f, Math.min(1.0f, error));

            int qIdx = (int) Math.round((error + 1.0f) * halfLevel);
            if (qIdx < 0) qIdx = 0;
            if (qIdx >= levels) qIdx = levels - 1;

            float dequant = (qIdx / halfLevel) - 1.0f;
            reconstructed[i] = predicted + dequant;
            if (reconstructed[i] > 1.0f) reconstructed[i] = 1.0f;
            if (reconstructed[i] < -1.0f) reconstructed[i] = -1.0f;

            int ri = i - 2;
            int byteIdx = 20 + ri / samplesPerByte;
            int shift = (samplesPerByte - 1 - (ri % samplesPerByte)) * bitsPerSample;
            data[byteIdx] |= (byte) ((qIdx & mask) << shift);
        }

        return data;
    }

    @Override
    public float[] decompress(byte[] compressedData) {
        int n = bytesToInt(compressedData, 4);
        int lev = bytesToInt(compressedData, 8);
        if (lev <= 0) lev = levels;
        int bps = (int) Math.ceil(Math.log(lev) / Math.log(2));
        int spb = 8 / bps;
        int msk = (1 << bps) - 1;

        int firstBits = ((compressedData[12] & 0xFF) << 24)
                      | ((compressedData[13] & 0xFF) << 16)
                      | ((compressedData[14] & 0xFF) << 8)
                      | (compressedData[15] & 0xFF);
        int secondBits = ((compressedData[16] & 0xFF) << 24)
                       | ((compressedData[17] & 0xFF) << 16)
                       | ((compressedData[18] & 0xFF) << 8)
                       | (compressedData[19] & 0xFF);

        float[] samples = new float[n];
        samples[0] = Float.intBitsToFloat(firstBits);
        samples[1] = Float.intBitsToFloat(secondBits);
        float halfLevel = lev / 2.0f;

        for (int i = 2; i < n; i++) {
            int ri = i - 2;
            int byteIdx = 20 + ri / spb;
            int shift = (spb - 1 - (ri % spb)) * bps;
            int qIdx = (compressedData[byteIdx] >> shift) & msk;
            if (qIdx >= lev) qIdx = lev - 1;

            float predicted = 2 * samples[i - 1] - samples[i - 2];
            if (predicted > 1.0f) predicted = 1.0f;
            if (predicted < -1.0f) predicted = -1.0f;

            float dequant = (qIdx / halfLevel) - 1.0f;
            float reconstructed = predicted + dequant;
            if (reconstructed > 1.0f) reconstructed = 1.0f;
            if (reconstructed < -1.0f) reconstructed = -1.0f;
            samples[i] = reconstructed;
        }

        return samples;
    }

    @Override
    public String getParametersSummary() {
        return "Levels: " + levels + " (" + bitsPerSample + " bits/sample, 2nd-order predictor)";
    }

    public int getLevels() { return levels; }

    public int getHeaderSize() { return 20; }
}
