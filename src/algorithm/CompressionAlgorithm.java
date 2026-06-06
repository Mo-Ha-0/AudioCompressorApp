package mmproject.algorithm;

public abstract class CompressionAlgorithm {
    protected String name;

    public CompressionAlgorithm(String name) {
        this.name = name;
    }

    public String getName() { return name; }

    public abstract byte[] compress(float[] samples, int sampleRate);

    public abstract float[] decompress(byte[] compressedData);

    public abstract String getParametersSummary();

    public int getHeaderSize() { return 12; }

    protected byte[] intToBytes(int v) {
        return new byte[]{(byte)(v >> 24), (byte)(v >> 16), (byte)(v >> 8), (byte)v};
    }

    protected int bytesToInt(byte[] b, int off) {
        return ((b[off] & 0xFF) << 24) | ((b[off+1] & 0xFF) << 16)
             | ((b[off+2] & 0xFF) << 8) | (b[off+3] & 0xFF);
    }
}
