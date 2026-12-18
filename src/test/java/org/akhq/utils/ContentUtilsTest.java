package org.akhq.utils;

import org.apache.commons.lang3.RandomStringUtils;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ContentUtilsTest {

    private static byte[] toBytes(Short value) {
        ByteBuffer buffer = ByteBuffer.allocate(Short.BYTES);
        buffer.putShort(value);
        return buffer.array();
    }

    private static byte[] toBytes(Integer value) {
        ByteBuffer buffer = ByteBuffer.allocate(Integer.BYTES);
        buffer.putInt(value);
        return buffer.array();
    }

    private static byte[] toBytes(Long value) {
        ByteBuffer buffer = ByteBuffer.allocate(Long.BYTES);
        buffer.putLong(value);
        return buffer.array();
    }

    private static byte[] toBytes(Float value) {
        ByteBuffer buffer = ByteBuffer.allocate(Float.BYTES);
        buffer.putFloat(value);
        return buffer.array();
    }

    private static byte[] toBytes(Double value) {
        ByteBuffer buffer = ByteBuffer.allocate(Double.BYTES);
        buffer.putDouble(value);
        return buffer.array();
    }

    @Test
    void testHeaderValueStringUTF8() {
        String testValue = "Test";

        assertEquals(testValue, ContentUtils.convertToObject(testValue.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void testHeaderValueInteger() {
        int testValue = 1;

        assertEquals(testValue, ContentUtils.convertToObject(toBytes(testValue)));
    }

    @Test
    void testHeaderValueLong() {
        long testValue = 111l;

        assertEquals(testValue, ContentUtils.convertToObject(toBytes(testValue)));
    }

    @Test
    void testHeaderValueShort() {
        short testValue = 10;

        assertEquals(testValue, ContentUtils.convertToObject(toBytes(testValue)));
    }

    @Test
    void testHeaderValueLongStringUTF8() {
        String testValue = RandomStringUtils.random(10000, true, false);

        assertEquals(testValue, ContentUtils.convertToObject(testValue.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void testHeaderValueMultiBytesUTF8() {
        String testValue = "日本語テキスト😀with emoji";

        assertEquals(testValue, ContentUtils.convertToObject(testValue.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void testInvalidUtf8BytesAreNotDecodedAsString() {
        // 0x80 is a continuation byte on its own, so this is not valid UTF-8: it must go down the
        // numeric path instead of being shown as a (mojibake) string.
        byte[] value = new byte[8];
        Arrays.fill(value, (byte) 0x80);

        assertEquals(Long.class, ContentUtils.convertToObject(value).getClass());
    }

    @Test
    void testInvalidUtf8BytesUpToTheRegexLimitAreNotDecodedAsString() {
        byte[] value = new byte[1000];
        Arrays.fill(value, (byte) 0x80);

        assertEquals(Long.class, ContentUtils.convertToObject(value).getClass());
    }

    @Test
    void testValueAboveTheRegexLimitIsAlwaysDecodedAsString() {
        // Above 1000 bytes the content is assumed to be a String, since matching the UTF-8 pattern
        // on a long value used to throw a StackOverflowError.
        byte[] value = new byte[1001];
        Arrays.fill(value, (byte) 0x80);

        assertEquals(new String(value), ContentUtils.convertToObject(value));
    }

    private static byte[] amqpStr8(String value) {
        byte[] content = value.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(2 + content.length).put((byte) 0xA1).put((byte) content.length).put(content).array();
    }

    private static byte[] amqpStr32(String value) {
        byte[] content = value.getBytes(StandardCharsets.UTF_8);
        return ByteBuffer.allocate(5 + content.length).put((byte) 0xB1).putInt(content.length).put(content).array();
    }

    @Test
    void testAmqpShortString() {
        assertEquals("Telemetry", ContentUtils.convertToObject(amqpStr8("Telemetry")));
        assertEquals("event", ContentUtils.convertToObject(amqpStr8("event")));
        assertEquals("", ContentUtils.convertToObject(amqpStr8("")));
        assertEquals("a\u0000b\u0001c\u007F", ContentUtils.convertToObject(amqpStr8("a\u0000b\u0001c\u007F")));
        assertEquals("日本語", ContentUtils.convertToObject(amqpStr8("日本語")));
        // a length above 127 is an unsigned byte
        assertEquals("a".repeat(255), ContentUtils.convertToObject(amqpStr8("a".repeat(255))));
    }

    @Test
    void testAmqpLongString() {
        assertEquals("a".repeat(256), ContentUtils.convertToObject(amqpStr32("a".repeat(256))));
        assertEquals("a".repeat(5000), ContentUtils.convertToObject(amqpStr32("a".repeat(5000))));
    }

    @Test
    void testInvalidUtf8AmqpLongStringIsNotDecodedAsString() {
        byte[] content = new byte[2000];
        Arrays.fill(content, (byte) 0x80);
        byte[] value = ByteBuffer.allocate(5 + content.length).put((byte) 0xB1).putInt(content.length).put(content).array();

        // not decoded as AMQP: falls through to the existing handling of values above 1000 bytes
        assertEquals(new String(value), ContentUtils.convertToObject(value));
    }

    @Test
    void testTruncatedAmqpValuesAreNotDecoded() {
        assertEquals(Short.class, ContentUtils.convertToObject(new byte[] {(byte) 0xB1, 0, 0}).getClass());
        assertEquals(Short.class, ContentUtils.convertToObject(new byte[] {(byte) 0x83, 0}).getClass());
        assertEquals(Long.class, ContentUtils.convertToObject(new byte[] {(byte) 0x83, 0, 0, 0, 0, 0, 0, 0, 0, 0}).getClass());
    }

    @Test
    void testValidUtf8IsNeverDecodedAsAmqp() {
        // AMQP markers are UTF-8 continuation bytes, so no valid UTF-8 string can be mistaken for an AMQP value
        Random random = new Random(42);
        for (int i = 0; i < 10_000; i++) {
            StringBuilder value = new StringBuilder();
            int length = random.nextInt(200);
            while (value.length() < length) {
                int codePoint = random.nextInt(random.nextBoolean() ? 0x80 : Character.MAX_CODE_POINT + 1);
                boolean control = codePoint < 0x20 && codePoint != '\t' && codePoint != '\n' && codePoint != '\r';
                // 2-byte characters (U+0080 to U+07FF) are skipped: isValidUTF8 rejects them, which is a separate issue
                boolean twoBytes = codePoint >= 0x80 && codePoint <= 0x7FF;
                if (!control && !twoBytes && codePoint != 0x7F && !(codePoint >= 0xD800 && codePoint <= 0xDFFF)) {
                    value.appendCodePoint(codePoint);
                }
            }

            String expected = value.toString();
            assertEquals(expected, ContentUtils.convertToObject(expected.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Test
    void testNumberThatIsAlsoAValidAmqpStringIsShownAsTheString() {
        // documented ambiguity: these bytes are both a number and a well-formed AMQP string
        assertEquals("", ContentUtils.convertToObject(toBytes((short) 0xA100)));
        assertEquals("AB", ContentUtils.convertToObject(toBytes(0xA1024142)));
    }

    @Test
    void testAmqpTimestamp() {
        Instant timestamp = Instant.parse("2026-01-02T03:04:05.678Z");
        byte[] value = ByteBuffer.allocate(9).put((byte) 0x83).putLong(timestamp.toEpochMilli()).array();

        assertEquals(timestamp, ContentUtils.convertToObject(value));
    }

    @Test
    void testNumberStartingWithAnAmqpMarkerIsStillANumber() {
        // the length does not match the one announced after the marker
        assertEquals(0xA1FF000000000000L, ContentUtils.convertToObject(toBytes(0xA1FF000000000000L)));
        assertEquals(0xB1FFFFFF00000000L, ContentUtils.convertToObject(toBytes(0xB1FFFFFF00000000L)));
        assertEquals(0x8300000000000000L, ContentUtils.convertToObject(toBytes(0x8300000000000000L)));
        // the length matches but the content is not valid UTF-8
        assertEquals(0xA106FFFFFFFFFFFFL, ContentUtils.convertToObject(toBytes(0xA106FFFFFFFFFFFFL)));
    }

}
