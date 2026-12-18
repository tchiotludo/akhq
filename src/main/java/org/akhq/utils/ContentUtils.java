package org.akhq.utils;

import java.io.UnsupportedEncodingException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.regex.Pattern;

public class ContentUtils {
    private static final byte[] HEX_ARRAY = "0123456789ABCDEF".getBytes(StandardCharsets.US_ASCII);

    /**
     * Matches a complete valid UTF-8 byte sequence, used by {@link #isValidUTF8(byte[])}.
     * <p>
     * Compiled once here instead of on every call: the pattern is evaluated for every field of every
     * decoded record, so compiling it inline dominated CPU time and object allocation on the topic
     * data path. {@link Pattern} is immutable and thread safe, so a single shared instance is safe.
     */
    private static final Pattern UTF8_VALIDATION_PATTERN = Pattern.compile("\\A(\n" +
        "  [\\x09\\x0A\\x0D\\x20-\\x7E]             # ASCII\\n" +
        "| [\\xC2-\\xDF][\\x80-\\xBF]               # non-overlong 2-byte\n" +
        "|  \\xE0[\\xA0-\\xBF][\\x80-\\xBF]         # excluding overlongs\n" +
        "| [\\xE1-\\xEC\\xEE\\xEF][\\x80-\\xBF]{2}  # straight 3-byte\n" +
        "|  \\xED[\\x80-\\x9F][\\x80-\\xBF]         # excluding surrogates\n" +
        "|  \\xF0[\\x90-\\xBF][\\x80-\\xBF]{2}      # planes 1-3\n" +
        "| [\\xF1-\\xF3][\\x80-\\xBF]{3}            # planes 4-15\n" +
        "|  \\xF4[\\x80-\\x8F][\\x80-\\xBF]{2}      # plane 16\n" +
        ")*\\z", Pattern.COMMENTS);

    /**
     * Detects if bytes contain a UTF-8 string or something else
     * Source: https://stackoverflow.com/questions/1193200/how-can-i-check-whether-a-byte-array-contains-a-unicode-string-in-java
     * @param value the bytes to test for a UTF-8 encoded {@code java.lang.String} value
     * @return  true, if the byte[] contains a UTF-8 encode  {@code java.lang.String}, false if it hold something else (e.g. a {@code int)
     * @throws UnsupportedEncodingException
     */
    private static boolean isValidUTF8(byte[] value) throws UnsupportedEncodingException
    {
        //If the array is too long, it throws a StackOverflowError due to the regex, so we assume it is a String.
        if (value.length <= 1000) {
            String phonyString = new String(value, "ISO-8859-1");
            return UTF8_VALIDATION_PATTERN.matcher(phonyString).matches();
        }
        return true;
    }

    /**
     * Converts bytes to long.
     *
     * @param value the bytes to convert in to a long
     * @return the long build from the given bytes
     */
    private static Long asLong(byte[] value) {
        return value != null ? ByteBuffer.wrap(value).getLong() : null;
    }

    /**
     * Converts the given bytes to {@code int}.
     *
     * @param value the bytes to convert into a {@code int}
     * @return the {@code int} build from the given bytes
     */
    private static Integer asInt(byte[] value) {
        return value != null ? ByteBuffer.wrap(value).getInt() : null;
    }

    /**
     * Converts the given bytes to {@code short}.
     *
     * @param value the bytes to convert into a {@code short}
     * @return the {@code short} build from the given bytes
     */
    private static Short asShort(byte[] value) {
        return value != null ? ByteBuffer.wrap(value).getShort() : null;
    }

    /**
     * Decodes an AMQP 1.0 string or timestamp. Azure Event Hubs exposes the properties of messages sent
     * over AMQP (IoT Hub ones for example) as Kafka headers in this encoding: a type marker, then the content.
     * The markers are UTF-8 continuation bytes, so they never start a valid UTF-8 string.
     * &lt;p&gt;
     * The encoding is ambiguous with raw numbers: a number whose bytes form a valid AMQP string (e.g. the short
     * {@code 0xA100}, which is the empty AMQP string) is shown as that string.
     *
     * @param value the bytes to decode
     * @return the decoded {@code String} or {@code Instant}, or {@code null} if it is not such a value
     */
    private static Object asAmqp(byte[] value) {
        if (value.length < 2) {
            return null;
        }

        ByteBuffer buffer = ByteBuffer.wrap(value);
        return switch (buffer.get() & 0xFF) {
            case 0xA1 -> asAmqpString(buffer, buffer.get() & 0xFF);
            case 0xB1 -> value.length >= 5 ? asAmqpString(buffer, buffer.getInt()) : null;
            case 0x83 -> value.length == 9 ? Instant.ofEpochMilli(buffer.getLong()) : null;
            default -> null;
        };
    }

    private static String asAmqpString(ByteBuffer buffer, int length) {
        if (buffer.remaining() != length) {
            return null;
        }

        // strict decoding: an AMQP string may hold any Unicode character, control characters included
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(buffer).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /**
     * Converts the given bytes either into a {@code java.lang.string}, {@code int}, {@code long} or {@code short} depending on the content it contains.
     * AMQP 1.0 encoded strings and timestamps are decoded too.
     * @param value     the bytes to convert
     * @return  the value as an  {@code java.lang.string}, {@code java.time.Instant}, {@code int}, {@code long} or {@code short}
     */
    public static Object convertToObject(byte[] value) {
        Object valueAsObject = null;

        if (value != null) {
            try {
                Object amqpValue = ContentUtils.asAmqp(value);
                if (amqpValue != null) {
                    valueAsObject = amqpValue;
                } else if (ContentUtils.isValidUTF8(value)) {
                    valueAsObject = new String(value);
                } else {
                    try {
                        valueAsObject = ContentUtils.asLong(value);
                    } catch (Exception e) {
                        try {
                            valueAsObject = ContentUtils.asInt(value);
                        } catch (Exception ex) {
                            valueAsObject = ContentUtils.asShort(value);
                        }
                    }
                }
            } catch(Exception ex) {
                // Show the header as hexadecimal string
                valueAsObject = bytesToHex(value);
            }
        }
        return valueAsObject;
    }

    // https://stackoverflow.com/questions/9655181/java-convert-a-byte-array-to-a-hex-string
    public static String bytesToHex(byte[] bytes) {
        byte[] hexChars = new byte[bytes.length * 2];
        for (int j = 0; j < bytes.length; j++) {
            int v = bytes[j] & 0xFF;
            hexChars[j * 2] = HEX_ARRAY[v >>> 4];
            hexChars[j * 2 + 1] = HEX_ARRAY[v & 0x0F];
        }
        return new String(hexChars, StandardCharsets.UTF_8);
    }
}
