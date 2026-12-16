package javazoom.jl.decoder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


/**
 * A stream that changes between mono and stereo part way through: two test files of the same
 * sample rate, one mono and one stereo, joined.
 *
 * @see Bitstream#setChannelModeChangeAllowed(boolean)
 */
class ChannelModeChangeTest {

    static final String MONO = "/c-major-scale_test_web-convert_mono.mp3";
    static final String STEREO = "/c-major-scale_test_audacity.mp3";

    record Result(int frames, int channels, long samplesPerChannel, int frameChannelChanges) {}

    static byte[] bytes(String name) throws Exception {
        try (InputStream is = ChannelModeChangeTest.class.getResourceAsStream(name)) {
            assertNotNull(is, name);
            return is.readAllBytes();
        }
    }

    static byte[] join(String... names) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String name : names)
            out.write(bytes(name));
        return out.toByteArray();
    }

    /**
     * Joined files count up to one frame more per join than apart (the stereo file does, also
     * joined to itself with this option off): the end of a file reads as a frame once more data
     * follows it.
     */
    static void assertFrames(long expected, long actual, int joins, int per) {
        assertTrue(actual >= expected && actual <= expected + (long) joins * per,
                "expected " + expected + " (+" + joins + " joins) but was " + actual);
    }

    static Result decode(byte[] data, boolean allowed) throws Exception {
        try (Bitstream bs = new Bitstream(new ByteArrayInputStream(data))) {
            bs.setChannelModeChangeAllowed(allowed);
            Decoder decoder = new Decoder();
            int frames = 0, channels = 0, changes = 0, previous = 0;
            long samples = 0;
            Header h;
            while ((h = bs.readFrame()) != null) {
                int frameChannels = h.mode() == Header.SINGLE_CHANNEL ? 1 : 2;
                if (previous != 0 && frameChannels != previous)
                    changes++;
                previous = frameChannels;
                SampleBuffer b = (SampleBuffer) decoder.decodeFrame(h, bs);
                if (frames == 0)
                    channels = b.getChannelCount();
                assertEquals(channels, b.getChannelCount(), "the output keeps one channel count");
                assertEquals(channels, decoder.getOutputChannels());
                samples += b.getBufferLength() / channels;
                frames++;
                bs.closeFrame();
            }
            return new Result(frames, channels, samples, changes);
        }
    }

    @Test
    @DisplayName("off by default, as JLayer always was")
    void defaultIsOff() throws Exception {
        try (Bitstream bs = new Bitstream(new ByteArrayInputStream(new byte[0]))) {
            assertFalse(bs.isChannelModeChangeAllowed());
        }
    }

    @Test
    @DisplayName("mono then stereo: off skips the stereo frames, on mixes them down")
    void monoThenStereo() throws Exception {
        Result mono = decode(bytes(MONO), false);
        Result stereo = decode(bytes(STEREO), false);
        byte[] joined = join(MONO, STEREO, MONO);

        Result off = decode(joined, false);
        assertEquals(1, off.channels());
        assertEquals(0, off.frameChannelChanges());
        assertTrue(off.frames() <= 2 * mono.frames(), off + " vs " + mono);

        Result on = decode(joined, true);
        assertEquals(1, on.channels());
        assertEquals(2, on.frameChannelChanges());
        assertFrames(2L * mono.frames() + stereo.frames(), on.frames(), 2, 1);
        assertFrames(2 * mono.samplesPerChannel() + stereo.samplesPerChannel(), on.samplesPerChannel(), 2, 1152);
    }

    @Test
    @DisplayName("stereo then mono: off skips the mono frames, on writes them to both channels")
    void stereoThenMono() throws Exception {
        Result mono = decode(bytes(MONO), false);
        Result stereo = decode(bytes(STEREO), false);
        byte[] joined = join(STEREO, MONO, STEREO);

        Result off = decode(joined, false);
        assertEquals(2, off.channels());
        assertEquals(0, off.frameChannelChanges());
        assertTrue(off.frames() <= 2 * stereo.frames(), off + " vs " + stereo);

        Result on = decode(joined, true);
        assertEquals(2, on.channels());
        assertEquals(2, on.frameChannelChanges());
        assertFrames(2L * stereo.frames() + mono.frames(), on.frames(), 2, 1);
        assertFrames(2 * stereo.samplesPerChannel() + mono.samplesPerChannel(), on.samplesPerChannel(), 2, 1152);
    }
}
