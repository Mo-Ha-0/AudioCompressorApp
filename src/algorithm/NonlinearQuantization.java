package mmproject.algorithm;

public class NonlinearQuantization extends CompressionAlgorithm {
    private final int levels;
    private final int bitsPerSample;
    private final int samplesPerByte;
    private final int mask;
    private static final double MU = 255.0;
    private static final double LN_1P_MU = Math.log(1 + MU);

    public NonlinearQuantization(int levels) {
        super("Nonlinear Quantization");
        this.levels = Math.max(2, Math.min(256, levels));
        this.bitsPerSample = (int) Math.ceil(Math.log(this.levels) / Math.log(2));
        this.samplesPerByte = 8 / bitsPerSample;
        this.mask = (1 << bitsPerSample) - 1;
    }

    @Override
    public byte[] compress(float[] samples, int sampleRate) {
        int n = samples.length;
        int packedLen = (n + samplesPerByte - 1) / samplesPerByte;
        byte[] data = new byte[12 + packedLen];
        System.arraycopy(intToBytes(1), 0, data, 0, 4);
        System.arraycopy(intToBytes(n), 0, data, 4, 4);
        System.arraycopy(intToBytes(levels), 0, data, 8, 4);

        for (int i = 0; i < n; i++) {
            double s = Math.max(-1.0, Math.min(1.0, samples[i]));
            double muVal = Math.log(1 + MU * Math.abs(s)) / LN_1P_MU;
            muVal = Math.copySign(muVal, s);

            int quant = (int) Math.round((muVal + 1.0) / 2.0 * (levels - 1));
            if (quant < 0) quant = 0;
            if (quant >= levels) quant = levels - 1;

            int byteIdx = 12 + i / samplesPerByte;
            int shift = (samplesPerByte - 1 - (i % samplesPerByte)) * bitsPerSample;
            data[byteIdx] |= (byte) ((quant & mask) << shift);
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

        float[] samples = new float[n];

        for (int i = 0; i < n; i++) {
            int byteIdx = 12 + i / spb;
            if (byteIdx >= compressedData.length) break;
            int shift = (spb - 1 - (i % spb)) * bps;
            int raw = (compressedData[byteIdx] >> shift) & msk;
            if (raw >= lev) raw = lev - 1;

            double muVal = 2.0 * raw / (lev - 1) - 1.0;
            if (muVal > 1.0) muVal = 1.0;
            if (muVal < -1.0) muVal = -1.0;

            double abs = (Math.exp(Math.abs(muVal) * LN_1P_MU) - 1) / MU;
            if (abs > 1.0) abs = 1.0;

            samples[i] = (float) (muVal >= 0 ? abs : -abs);
        }

        return samples;
    }

    @Override
    public String getParametersSummary() {
        return "Levels: " + levels + " (" + bitsPerSample + " bits/sample, \u00B5 = 255)";
    }

    public int getLevels() { return levels; }
}
