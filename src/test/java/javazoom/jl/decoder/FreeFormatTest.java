package javazoom.jl.decoder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


/**
 * Free format (bitrate index 0) is not supported, and says so instead of decoding nothing.
 *
 * @see BitstreamErrors#UNSUPPORTED_FREE_FORMAT
 */
class FreeFormatTest {

    static final String MONO = "/c-major-scale_test_web-convert_mono.mp3";

    static byte[] bytes() throws Exception {
        try (InputStream is = FreeFormatTest.class.getResourceAsStream(MONO)) {
            assertNotNull(is, MONO);
            return is.readAllBytes();
        }
    }

    /** offsets of every frame header, the Xing/Info frame's included */
    static List<Integer> frameStarts(byte[] data) throws Exception {
        List<Integer> starts = new ArrayList<>();
        try (Bitstream bs = new Bitstream(new ByteArrayInputStream(data))) {
            starts.add(bs.getID3v2TagSize()); // the first frame, which readFrame may consume as Xing
            Header h;
            while ((h = bs.readFrame()) != null) {
                int start = (int) (bs.position() - (h.framesize + 4));
                if (!starts.contains(start))
                    starts.add(start);
                bs.closeFrame();
            }
        }
        return starts;
    }

    static int countFrames(byte[] data) throws Exception {
        try (Bitstream bs = new Bitstream(new ByteArrayInputStream(data))) {
            Decoder decoder = new Decoder();
            int frames = 0;
            Header h;
            while ((h = bs.readFrame()) != null) {
                decoder.decodeFrame(h, bs);
                frames++;
                bs.closeFrame();
            }
            return frames;
        }
    }

    @Test
    @DisplayName("a free-format stream is reported, not read to its end as if empty")
    void freeFormatIsReported() throws Exception {
        byte[] data = bytes();
        // the same frames, with the bitrate index of every header set to 0: free format
        for (int start : frameStarts(data)) {
            assertEquals((byte) 0xff, data[start], "frame header at " + start);
            data[start + 2] &= 0x0f;
        }

        BitstreamException e = assertThrows(BitstreamException.class, () -> countFrames(data));
        assertEquals(BitstreamErrors.UNSUPPORTED_FREE_FORMAT, e.getErrorCode());
    }

    @Test
    @DisplayName("a free-format header or two in junk before the audio are skipped, as before")
    void strayFreeFormatHeadersAreSkipped() throws Exception {
        byte[] data = bytes();
        int expected = countFrames(data);
        int audio = frameStarts(data).get(0);

        // two lookalikes of the first frame's header, bitrate index 0, each followed by junk
        byte[] fake = {data[audio], data[audio + 1], (byte) (data[audio + 2] & 0x0f), data[audio + 3]};
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(data, 0, audio);
        for (int i = 0; i < 2; i++) {
            out.write(fake);
            out.write(new byte[100]);
        }
        out.write(data, audio, data.length - audio);

        assertEquals(expected, countFrames(out.toByteArray()));
    }
}
