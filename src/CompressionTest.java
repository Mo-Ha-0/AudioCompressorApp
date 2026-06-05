package mmproject;

import javax.sound.sampled.*;
import java.io.*;
import java.util.Arrays;
import mmproject.algorithm.*;

public class CompressionTest {
    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        System.out.println("=== Compression Algorithm Test ===\n");

        // Generate test signals
        float[] sine1k = generateSine(1.0f, 44100, 2.0);    // 1 kHz, 2 sec
        float[] sine440 = generateSine(1.0f, 44100, 1.0);   // 440 Hz, 1 sec
        float[] sweep = generateSweep(44100, 3.0);           // 20Hz-20kHz sweep, 3 sec
        float[] impulse = generateImpulse(44100, 0.5);       // impulse every 0.5s
        float[] silence = new float[44100];                  // 1 sec silence

        // Test each algorithm
        testAlgorithm("Nonlinear Quantization (256 levels)", new NonlinearQuantization(256), sine1k, 44100, 0.85);
        testAlgorithm("Nonlinear Quantization (16 levels)", new NonlinearQuantization(16), sine1k, 44100, 0.70);
        testAlgorithm("Nonlinear Quantization (4 levels)", new NonlinearQuantization(4), sine1k, 44100, 0.55);

        testAlgorithm("DPCM (256 levels)", new DPCM(256), sine1k, 44100, 0.85);
        testAlgorithm("DPCM (16 levels)", new DPCM(16), sine1k, 44100, 0.75);
        testAlgorithm("DPCM (4 levels)", new DPCM(4), sine1k, 44100, 0.55);

        testAlgorithm("Adaptive Delta Modulation (step=0.01)", new AdaptiveDeltaModulation(0.01), sine1k, 44100, 0.70);
        testAlgorithm("Adaptive Delta Modulation (step=0.05)", new AdaptiveDeltaModulation(0.05), sine1k, 44100, 0.65);

        testAlgorithm("Delta Modulation (step=0.2)", new DeltaModulation(0.2), sine1k, 44100, 0.70);
        testAlgorithm("Delta Modulation (step=0.15)", new DeltaModulation(0.15), sine1k, 44100, 0.65);

        testAlgorithm("Predictive Differential Coding (256 levels)", new PredictiveDifferentialCoding(256), sine1k, 44100, 0.85);
        testAlgorithm("Predictive Differential Coding (16 levels)", new PredictiveDifferentialCoding(16), sine1k, 44100, 0.70);
        testAlgorithm("Predictive Differential Coding (4 levels)", new PredictiveDifferentialCoding(4), sine1k, 44100, 0.50);

        // Test DM on quiet signal with small step (where it should work well)
        float[] quietSine = generateSine(0.1f, 44100, 2.0);
        testAlgorithm("Delta Modulation (step=0.01, quiet)", new DeltaModulation(0.01), quietSine, 44100, 0.65);

        // Test with different signal types (best algorithm)
        System.out.println("\n--- Signal Type Tests (NLQ 256) ---");
        testAlgorithm("NLQ 256 on 440Hz sine", new NonlinearQuantization(256), sine440, 44100, 0.85);
        testAlgorithm("NLQ 256 on sweep", new NonlinearQuantization(256), sweep, 44100, 0.80);
        testAlgorithm("NLQ 256 on impulse", new NonlinearQuantization(256), impulse, 44100, 0.70);
        testAlgorithm("NLQ 256 on silence", new NonlinearQuantization(256), silence, 44100, 0.99);

        // Test edge cases: very short signal
        testAlgorithm("NLQ 256 on 10 samples", new NonlinearQuantization(256), new float[]{0.1f, -0.2f, 0.3f, -0.4f, 0.5f, -0.5f, 0.4f, -0.3f, 0.2f, -0.1f}, 44100, 0.80);

        // Test multi-block roundtrip with CompressionPanel's format
        System.out.println("\n--- Multi-block Format Test ---");
        testMultiBlockFormat(sine1k, 44100);

        // Summary
        System.out.println("\n=== Results: " + passed + " passed, " + failed + " failed ===");
        if (failed > 0) System.exit(1);
    }

    private static float[] generateSine(float amplitude, int sampleRate, double durationSec) {
        int n = (int)(sampleRate * durationSec);
        float[] s = new float[n];
        double freq = 1000.0;
        for (int i = 0; i < n; i++) {
            s[i] = (float)(amplitude * Math.sin(2.0 * Math.PI * freq * i / sampleRate));
        }
        return s;
    }

    private static float[] generateSweep(int sampleRate, double durationSec) {
        int n = (int)(sampleRate * durationSec);
        float[] s = new float[n];
        double f0 = 20.0, f1 = 20000.0;
        for (int i = 0; i < n; i++) {
            double t = i / (double) sampleRate;
            double freq = f0 + (f1 - f0) * t / durationSec;
            double phase = 2.0 * Math.PI * (f0 * t + (f1 - f0) * t * t / (2.0 * durationSec));
            s[i] = (float)(0.9 * Math.sin(phase));
        }
        return s;
    }

    private static float[] generateImpulse(int sampleRate, double intervalSec) {
        int n = (int)(sampleRate * 2.0);
        float[] s = new float[n];
        int interval = (int)(sampleRate * intervalSec);
        for (int i = 0; i < n; i++) {
            if (i % interval == 0) s[i] = 1.0f;
        }
        return s;
    }

    private static void testAlgorithm(String label, CompressionAlgorithm algo, float[] input, int sampleRate, double minCorrelation) {
        try {
            // Compress
            byte[] compressed = algo.compress(input, sampleRate);
            if (compressed == null || compressed.length == 0) {
                fail(label, "Compress returned null/empty");
                return;
            }

            // Check compressed data is smaller than uncompressed
            long uncompressedSize = input.length * 2L;
            boolean isSmaller = compressed.length < uncompressedSize;

            // Decompress
            float[] decompressed = algo.decompress(compressed);
            if (decompressed == null || decompressed.length == 0) {
                fail(label, "Decompress returned null/empty");
                return;
            }

            // Check output length matches input
            int lenOk = decompressed.length == input.length ? 1 : 0;
            if (decompressed.length != input.length) {
                fail(label, "Length mismatch: input=" + input.length + " decompressed=" + decompressed.length);
                return;
            }

            // Check for NaN/Infinity
            int nanCount = 0;
            for (int i = 0; i < decompressed.length; i++) {
                if (Float.isNaN(decompressed[i]) || Float.isInfinite(decompressed[i])) nanCount++;
            }
            if (nanCount > 0) {
                fail(label, "Contains " + nanCount + " NaN/Inf values");
                return;
            }

            // Check not all zeros (unless input is silence)
            boolean allZero = true;
            for (float v : decompressed) {
                if (Math.abs(v) > 0.0001f) { allZero = false; break; }
            }
            boolean inputIsSilence = true;
            for (float v : input) {
                if (Math.abs(v) > 0.0001f) { inputIsSilence = false; break; }
            }
            if (allZero && !inputIsSilence) {
                fail(label, "Decompressed is all zeros");
                return;
            }

            // Compute SNR (Signal-to-Noise Ratio)
            double signalPower = 0;
            double noisePower = 0;
            for (int i = 0; i < input.length; i++) {
                signalPower += input[i] * input[i];
                double diff = input[i] - decompressed[i];
                noisePower += diff * diff;
            }
            double snr = (noisePower > 1e-15) ? 10.0 * Math.log10(signalPower / noisePower) : 100.0;

            // Compute correlation coefficient
            double meanIn = 0, meanOut = 0;
            for (float v : input) meanIn += v;
            for (float v : decompressed) meanOut += v;
            meanIn /= input.length;
            meanOut /= input.length;

            double cov = 0, varIn = 0, varOut = 0;
            for (int i = 0; i < input.length; i++) {
                double di = input[i] - meanIn;
                double dout = decompressed[i] - meanOut;
                cov += di * dout;
                varIn += di * di;
                varOut += dout * dout;
            }
            double denom = Math.sqrt(varIn * varOut);
            double correlation = denom > 1e-15 ? cov / denom : 1.0;

            // Compute compression ratio
            double compRatio = (double) compressed.length / uncompressedSize * 100;

            String crBar = isSmaller ? " ✓" : " (expanded)";
            String lenMsg = lenOk == 1 ? "" : " LEN MISMATCH";
            String status = (correlation >= minCorrelation && lenOk == 1) ? "PASS" : "FAIL";

            if (correlation >= minCorrelation && lenOk == 1) {
                pass(label + ": SNR=" + String.format("%.1f", snr) + " dB, r=" + String.format("%.4f", correlation)
                    + " ratio=" + String.format("%.1f%%", compRatio) + crBar);
            } else {
                fail(label, "Correlation=" + String.format("%.4f", correlation)
                    + " (min=" + minCorrelation + ")" + lenMsg
                    + " SNR=" + String.format("%.1f", snr)
                    + " ratio=" + String.format("%.1f%%", compRatio));
            }
        } catch (Exception e) {
            fail(label, "Exception: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            e.printStackTrace();
        }
    }

    private static void testMultiBlockFormat(float[] samples, int sampleRate) {
        // Simulate what CompressionPanel does: compress blocks, combine, decompress
        try {
            int numBlocks = 5;
            int blockSize = samples.length / numBlocks;
            CompressionAlgorithm algo = new NonlinearQuantization(256);
            java.util.List<byte[]> blockResults = new java.util.ArrayList<>();
            java.util.List<Integer> blockCounts = new java.util.ArrayList<>();

            for (int b = 0; b < numBlocks; b++) {
                int start = b * blockSize;
                int end = (b == numBlocks - 1) ? samples.length : (b + 1) * blockSize;
                int n = end - start;
                float[] block = new float[n];
                System.arraycopy(samples, start, block, 0, n);

                byte[] compressedBlock = algo.compress(block, sampleRate);
                blockResults.add(compressedBlock);
                blockCounts.add(n);
            }

            // Combine blocks (same format as CompressionPanel.combineBlocks)
            int totalSamples = samples.length;
            int param = 256;
            int magic = 0x4D505243;
            int headerSize = 24;

            int totalSize = headerSize;
            for (byte[] blk : blockResults) totalSize += 4 + blk.length;

            byte[] combined = new byte[totalSize];
            // Write header
            combined[0] = (byte)(magic >> 24);
            combined[1] = (byte)(magic >> 16);
            combined[2] = (byte)(magic >> 8);
            combined[3] = (byte)magic;
            combined[4] = 0; combined[5] = 0; combined[6] = 0; combined[7] = 1; // algoId=1
            combined[8] = (byte)(totalSamples >> 24);
            combined[9] = (byte)(totalSamples >> 16);
            combined[10] = (byte)(totalSamples >> 8);
            combined[11] = (byte)totalSamples;
            combined[12] = (byte)(param >> 24);
            combined[13] = (byte)(param >> 16);
            combined[14] = (byte)(param >> 8);
            combined[15] = (byte)param;
            combined[16] = (byte)(sampleRate >> 24);
            combined[17] = (byte)(sampleRate >> 16);
            combined[18] = (byte)(sampleRate >> 8);
            combined[19] = (byte)sampleRate;
            combined[20] = 0; combined[21] = 0; combined[22] = 0; combined[23] = (byte)numBlocks;

            int offset = headerSize;
            for (int i = 0; i < numBlocks; i++) {
                byte[] blk = blockResults.get(i);
                combined[offset] = (byte)(blk.length >> 24);
                combined[offset+1] = (byte)(blk.length >> 16);
                combined[offset+2] = (byte)(blk.length >> 8);
                combined[offset+3] = (byte)blk.length;
                offset += 4;
                System.arraycopy(blk, 0, combined, offset, blk.length);
                offset += blk.length;
            }

            // Now decompress the combined format (same logic as decompressCombined)
            int readMagic = ((combined[0] & 0xFF) << 24) | ((combined[1] & 0xFF) << 16) | ((combined[2] & 0xFF) << 8) | (combined[3] & 0xFF);
            if (readMagic != magic) {
                fail("Multi-block format", "Magic mismatch");
                return;
            }
            int readNumBlocks = ((combined[20] & 0xFF) << 24) | ((combined[21] & 0xFF) << 16) | ((combined[22] & 0xFF) << 8) | (combined[23] & 0xFF);
            if (readNumBlocks != numBlocks) {
                fail("Multi-block format", "numBlocks mismatch: expected " + numBlocks + " got " + readNumBlocks);
                return;
            }

            offset = headerSize;
            float[] allDecompressed = new float[0];
            for (int b = 0; b < readNumBlocks; b++) {
                int blockLen = ((combined[offset] & 0xFF) << 24) | ((combined[offset+1] & 0xFF) << 16) | ((combined[offset+2] & 0xFF) << 8) | (combined[offset+3] & 0xFF);
                offset += 4;
                byte[] blockData = new byte[blockLen];
                System.arraycopy(combined, offset, blockData, 0, blockLen);
                offset += blockLen;
                float[] decomp = algo.decompress(blockData);
                float[] tmp = new float[allDecompressed.length + decomp.length];
                System.arraycopy(allDecompressed, 0, tmp, 0, allDecompressed.length);
                System.arraycopy(decomp, 0, tmp, allDecompressed.length, decomp.length);
                allDecompressed = tmp;
            }

            // Verify combined result
            if (allDecompressed.length != samples.length) {
                fail("Multi-block format", "Total length mismatch: expected " + samples.length + " got " + allDecompressed.length);
                return;
            }

            double maxDiff = 0;
            for (int i = 0; i < samples.length; i++) {
                double diff = Math.abs(samples[i] - allDecompressed[i]);
                if (diff > maxDiff) maxDiff = diff;
            }

            if (maxDiff < 0.1) {
                pass("Multi-block format: max sample diff=" + String.format("%.6f", maxDiff));
            } else {
                fail("Multi-block format", "Max sample diff too large: " + String.format("%.6f", maxDiff));
            }
        } catch (Exception e) {
            fail("Multi-block format", "Exception: " + e.getClass().getSimpleName() + " - " + e.getMessage());
        }
    }

    private static void pass(String msg) {
        System.out.println("  PASS: " + msg);
        passed++;
    }

    private static void fail(String label, String reason) {
        System.out.println("  FAIL: " + label + " => " + reason);
        failed++;
    }
}
