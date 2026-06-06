package mmproject.algorithm;

public class DPCM extends CompressionAlgorithm {
    private final int levels;
    private final int bitsPerSample;
    private final int samplesPerByte;
    private final int mask;

    public DPCM(int levels) {
        super("Differential Pulse Code Modulation");
        this.levels = Math.max(2, Math.min(256, levels));
        this.bitsPerSample = (int) Math.ceil(Math.log(this.levels) / Math.log(2));
        this.samplesPerByte = 8 / bitsPerSample;
        this.mask = (1 << bitsPerSample) - 1;
    }

    @Override
    public byte[] compress(float[] samples, int sampleRate) {
        int n = samples.length;
        int packedLen = (n - 1 + samplesPerByte - 1) / samplesPerByte;
        byte[] data = new byte[16 + packedLen];
        System.arraycopy(intToBytes(2), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        System.arraycopy(intToBytes(levels), 0, data, 8, 4);

        int firstBits = Float.floatToIntBits(samples[0]);
        data[12] = (byte) (firstBits >> 24);
        data[13] = (byte) (firstBits >> 16);
        data[14] = (byte) (firstBits >> 8);
        data[15] = (byte) firstBits;

        float reconstructed = samples[0];
        float halfLevel = levels / 2.0f;

        for (int i = 1, bitPos = 0; i < n; i++, bitPos++) {
            float predicted = reconstructed;
            float error = samples[i] - predicted;
            error = Math.max(-1.0f, Math.min(1.0f, error));

            int qIdx = (int) Math.round((error + 1.0f) * halfLevel);
            if (qIdx < 0) qIdx = 0;
            if (qIdx >= levels) qIdx = levels - 1;

            float dequant = (qIdx / halfLevel) - 1.0f;
            reconstructed = predicted + dequant;
            if (reconstructed > 1.0f) reconstructed = 1.0f;
            if (reconstructed < -1.0f) reconstructed = -1.0f;

            int byteIdx = 16 + bitPos / samplesPerByte;
            int shift = (samplesPerByte - 1 - (bitPos % samplesPerByte)) * bitsPerSample;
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
        float firstSample = Float.intBitsToFloat(firstBits);

        float[] samples = new float[n];
        samples[0] = firstSample;
        float reconstructed = firstSample;
        float halfLevel = lev / 2.0f;

        for (int i = 1; i < n; i++) {
            int byteIdx = 16 + (i - 1) / spb;
            int shift = (spb - 1 - ((i - 1) % spb)) * bps;
            int qIdx = (compressedData[byteIdx] >> shift) & msk;
            if (qIdx >= lev) qIdx = lev - 1;

            float predicted = reconstructed;
            float dequant = (qIdx / halfLevel) - 1.0f;
            reconstructed = predicted + dequant;
            if (reconstructed > 1.0f) reconstructed = 1.0f;
            if (reconstructed < -1.0f) reconstructed = -1.0f;
            samples[i] = reconstructed;
        }

        return samples;
    }

    @Override
    public String getParametersSummary() {
        return "Levels: " + levels + " (" + bitsPerSample + " bits/sample)";
    }

    public int getLevels() { return levels; }

    public int getHeaderSize() { return 16; }
}
