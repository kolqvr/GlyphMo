package com.experimental.glyphgiftoy.audio;

/**
 * Real audio-signal decoding for the music visualizer. Two data sources
 * come from Android's Visualizer:
 *
 *  - Waveform bytes (getWaveForm / onWaveFormDataCapture): consecutive
 *    8-bit UNSIGNED mono PCM samples, i.e. 128 = silence/center, 0 = most
 *    negative, 255 = most positive. This is the actual time-domain signal -
 *    plotting these samples directly IS an oscilloscope. No synthesis is
 *    needed or correct here; whatever waveform shape the source audio has
 *    (sine, square, complex mixes, voice, drums, anything) is already
 *    present in this data as-is.
 *
 *  - FFT bytes (getFft / onFftDataCapture): fft[0]=DC, fft[1]=Nyquist,
 *    then interleaved (real, imaginary) pairs per Android's documented
 *    layout. magnitude[k] = hypot(re, im). This is used for the spectrum
 *    bars and for beat detection (which needs frequency-domain energy).
 */
public class AudioAnalyzer {

    // ---- Waveform (oscilloscope) ----

    /**
     * Decodes raw unsigned-8-bit waveform bytes into signed samples in the
     * range [-1, 1]. Getting the unsigned conversion right matters: reading
     * the bytes as signed Java bytes (range -128..127) instead of unsigned
     * (0..255) silently corrupts every sample above 127, and is a documented
     * real-world mistake (see the Android FFT/waveform sign issues discussed
     * in various Visualizer implementations).
     */
    public static float[] decodeWaveform(byte[] waveform) {
        if (waveform == null || waveform.length == 0) return new float[0];
        float[] samples = new float[waveform.length];
        for (int i = 0; i < waveform.length; i++) {
            int unsigned = waveform[i] & 0xFF; // 0..255, 128 = center
            samples[i] = (unsigned - 128) / 128f; // -1..~1
        }
        return samples;
    }

    // ---- FFT magnitude (spectrum bars, beat energy, frequency-range detection) ----

    /**
     * magnitude[k] for k=0..numBins-1, where numBins = fft.length/2 + 1
     * (one bin per real+imaginary pair, plus DC and Nyquist each getting
     * their own dedicated slot), per Android's documented FFT byte layout
     * and the reference decode shown in the official Visualizer docs:
     *   n = fft.length (byte count)
     *   magnitudes[0] = |fft[0]|            (DC)
     *   magnitudes[n/2] = |fft[1]|          (Nyquist - its own slot, not
     *                                        shared with the last real bin)
     *   magnitudes[k] = hypot(fft[2k], fft[2k+1])  for k = 1..n/2-1
     *
     * An earlier version of this method sized the array as fft.length/2
     * (one too few) and stored Nyquist at the last index of a real
     * frequency bin, silently overwriting real high-frequency content -
     * fixed here to allocate the full n/2+1 bins the format actually has.
     */
    public static float[] decodeFftMagnitudes(byte[] fft) {
        if (fft == null || fft.length < 4) return new float[0];
        int n = fft.length; // byte count, matches the official formula's "n"
        int numBins = n / 2 + 1;
        float[] magnitudes = new float[numBins];
        magnitudes[0] = Math.abs(fft[0]);           // DC
        magnitudes[numBins - 1] = Math.abs(fft[1]); // Nyquist
        for (int k = 1; k < numBins - 1; k++) {
            magnitudes[k] = (float) Math.hypot(fft[2 * k], fft[2 * k + 1]);
        }
        return magnitudes;
    }

    /**
     * Converts an FFT bin index to the frequency (Hz) it represents.
     *
     * Per Android's official Visualizer#getFft(byte[]) documentation,
     * verbatim: "If Fs is the sampling frequency returned by
     * getSamplingRate() the kth frequency is: (k*Fs)/(n/2)" where n is the
     * capture size (Visualizer#getCaptureSize()/#setCaptureSize()) - i.e.
     * the number of raw samples, which numerically equals the FFT byte
     * array length (one byte-pair per bin, except DC/Nyquist which are
     * packed one real byte each into the first two bytes).
     *
     * An earlier version of this method divided by n instead of n/2 (a
     * straightforward mistake to make since fftByteLength IS n, making
     * "divide by n" look plausible at a glance) - that is a 2x systematic
     * error: every bin was assigned exactly half the frequency it actually
     * represents. E.g. the bin actually carrying content at 1000Hz was
     * being reported/targeted as if it were 500Hz, which is exactly the
     * kind of misbehavior that would make a wide swath of the real
     * spectrum (compressed into half its correct span) appear to overlap
     * and stay "always lit" while only the extreme low/high ends, less
     * affected by the compression, showed any distinct movement.
     *
     * @param samplingRateMilliHz value from Visualizer#getSamplingRate() -
     *        note this is documented to return milliHertz, NOT Hz, so
     *        callers must divide by 1000 before use (handled here).
     * @param fftByteLength length of the raw FFT byte array, i.e. n
     *        (Visualizer#getCaptureSize()) - NOT the decoded magnitude
     *        array length, which has n/2+1 elements (see
     *        decodeFftMagnitudes).
     */
    public static float binToFrequencyHz(int bin, int samplingRateMilliHz, int fftByteLength) {
        float samplingRateHz = samplingRateMilliHz / 1000f;
        float halfN = fftByteLength / 2f;
        if (halfN <= 0) return 0f;
        return bin * samplingRateHz / halfN;
    }

    /**
     * Converts a target frequency (Hz) to the nearest FFT bin index, the
     * inverse of binToFrequencyHz (same (k*Fs)/(n/2) relationship, solved
     * for k). See binToFrequencyHz's doc comment for the correction this
     * makes versus the previous (incorrect) /n version.
     */
    public static int frequencyHzToBin(float hz, int samplingRateMilliHz, int fftByteLength) {
        float samplingRateHz = samplingRateMilliHz / 1000f;
        if (samplingRateHz <= 0) return 0;
        float halfN = fftByteLength / 2f;
        return Math.round(hz * halfN / samplingRateHz);
    }

    // ---- Beat detection (Patin energy-history algorithm) ----

    /**
     * Sound-energy-history beat detector, following the well-known method
     * described by Frederic Patin ("Beat Detection Algorithms"): maintain a
     * short rolling history of instant energy values, compare the newest
     * instant energy to C times the historical average, and flag a beat
     * when it exceeds that threshold. A per-band (bass-focused) version is
     * used here since low-frequency energy correlates best with perceived
     * "beat" for most music.
     */
    public static class BeatDetector {
        private final float[] energyHistory;
        private int historyIndex = 0;
        private int historyFilled = 0;
        private static final float C = 1.3f; // Patin's suggested sensitivity constant

        public BeatDetector(int historySize) {
            this.energyHistory = new float[Math.max(4, historySize)];
        }

        /**
         * @param magnitudes current frame's FFT magnitudes
         * @param bandStart  inclusive bin index to start the energy window (bass focus: keep low)
         * @param bandEnd    exclusive bin index to end the energy window
         * @return true if this frame's energy in the given band exceeds the adaptive threshold
         */
        public boolean isBeat(float[] magnitudes, int bandStart, int bandEnd) {
            float instantEnergy = 0f;
            bandEnd = Math.min(bandEnd, magnitudes.length);
            for (int i = Math.max(0, bandStart); i < bandEnd; i++) {
                instantEnergy += magnitudes[i] * magnitudes[i];
            }

            float avgEnergy = 0f;
            int count = Math.min(historyFilled, energyHistory.length);
            for (int i = 0; i < count; i++) avgEnergy += energyHistory[i];
            avgEnergy = count > 0 ? avgEnergy / count : 0f;

            energyHistory[historyIndex] = instantEnergy;
            historyIndex = (historyIndex + 1) % energyHistory.length;
            if (historyFilled < energyHistory.length) historyFilled++;

            // Require a populated history and a nonzero average so silence
            // (avgEnergy == 0) doesn't trigger a false beat on every frame.
            return historyFilled >= energyHistory.length && avgEnergy > 0.01f && instantEnergy > C * avgEnergy;
        }

        /** Current instant-to-average energy ratio, useful for a continuous (non-boolean) pulse intensity. */
        public float lastEnergyRatio(float[] magnitudes, int bandStart, int bandEnd) {
            float instantEnergy = 0f;
            bandEnd = Math.min(bandEnd, magnitudes.length);
            for (int i = Math.max(0, bandStart); i < bandEnd; i++) {
                instantEnergy += magnitudes[i] * magnitudes[i];
            }
            float avgEnergy = 0f;
            int count = Math.min(historyFilled, energyHistory.length);
            for (int i = 0; i < count; i++) avgEnergy += energyHistory[i];
            avgEnergy = count > 0 ? avgEnergy / count : 0f;
            return avgEnergy > 0.01f ? instantEnergy / avgEnergy : 0f;
        }
    }
}
