// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * A reader for protocol buffer messages, just enough for the few messages AnyList's sync answer holds, and a small writer
 * for the one that goes to AnyList, an item for a shopping list. A field the reader was not asked for is skipped, as
 * protocol buffers ask of every reader, and a field that holds another kind of value than the one asked for reads as
 * empty, so a message that grew or changed a field never breaks the ones around it. Bytes that are no message at all
 * throw IllegalArgumentException.
 *
 * <p>Use is a loop: {@code while (message.next()) switch (message.field) { case 1: id = message.string(); break; }}.
 * A value never read is skipped by the next call to next(), so a case need not name fields it has no use for.
 */
final class Proto {
    private static final int VARINT = 0, FIXED64 = 1, LENGTH = 2, FIXED32 = 5;
    private static final Proto EMPTY = new Proto(new byte[0], 0, 0);

    private final byte[] bytes;
    private int at;
    private final int end;
    /** The number of the field next() stopped at. */
    int field;
    private int wire;
    private boolean pending;

    Proto(byte[] bytes) {
        this(bytes, 0, bytes.length);
    }

    private Proto(byte[] bytes, int start, int end) {
        this.bytes = bytes;
        this.at = start;
        this.end = end;
    }

    /** Move to the next field, skipping the value of the one before if nobody read it. False at the end of the message. */
    boolean next() {
        if (pending) skip();
        if (at >= end) return false;
        long tag = varint();
        field = (int) (tag >>> 3);
        wire = (int) (tag & 7);
        if (field <= 0 || tag >>> 3 > Integer.MAX_VALUE) throw new IllegalArgumentException("Bad field number");
        if (wire != VARINT && wire != FIXED64 && wire != LENGTH && wire != FIXED32) throw new IllegalArgumentException("Unsupported wire type " + wire);
        pending = true;
        return true;
    }

    /** A text field, or an empty string when the field holds something else. */
    String string() {
        if (wire != LENGTH) return skipped("");
        int length = length();
        String text = new String(bytes, at, length, StandardCharsets.UTF_8);
        at += length;
        pending = false;
        return text;
    }

    /** A nested message, or an empty one when the field holds something else. */
    Proto message() {
        if (wire != LENGTH) return skipped(EMPTY);
        int length = length();
        Proto inner = new Proto(bytes, at, at + length);
        at += length;
        pending = false;
        return inner;
    }

    /** A whole number field, or 0 when the field holds something else. */
    long integer() {
        if (wire != VARINT) return skipped(0L);
        pending = false;
        return varint();
    }

    /** A double field, or 0 when the field holds something else. */
    double number() {
        if (wire != FIXED64) return skipped(0.0);
        if (end - at < 8) throw new IllegalArgumentException("Truncated message");
        long bits = 0;
        for (int i = 7; i >= 0; i--) bits = bits << 8 | (bytes[at + i] & 0xFF);
        at += 8;
        pending = false;
        return Double.longBitsToDouble(bits);
    }

    /** Whether the field is a true flag. Anything but a varint is false. */
    boolean flag() {
        return integer() != 0;
    }

    private <T> T skipped(T value) {
        skip();
        return value;
    }

    private void skip() {
        pending = false;
        switch (wire) {
            case VARINT:
                varint();
                break;
            case FIXED64:
                advance(8);
                break;
            case FIXED32:
                advance(4);
                break;
            default:
                advance(length());
        }
    }

    private void advance(int count) {
        if (end - at < count) throw new IllegalArgumentException("Truncated message");
        at += count;
    }

    private int length() {
        long length = varint();
        if (length < 0 || length > end - at) throw new IllegalArgumentException("Truncated message");
        return (int) length;
    }

    private long varint() {
        long value = 0;
        for (int shift = 0; shift < 70; shift += 7) {
            if (at >= end) throw new IllegalArgumentException("Truncated message");
            int b = bytes[at++];
            value |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return value;
        }
        throw new IllegalArgumentException("Bad number");
    }

    /** Writes a message of text fields and of other messages, which is all that the plugin sends. */
    static final class Writer {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        /** A text field. An empty one is left out, and reads the same. */
        Writer string(int field, String text) {
            return text.isEmpty() ? this : field(field, text.getBytes(StandardCharsets.UTF_8));
        }

        Writer message(int field, Writer message) {
            return field(field, message.bytes());
        }

        byte[] bytes() {
            return out.toByteArray();
        }

        private Writer field(int field, byte[] value) {
            varint(field << 3 | LENGTH);
            varint(value.length);
            out.write(value, 0, value.length);
            return this;
        }

        private void varint(int value) {
            int rest = value;
            for (; (rest & ~0x7F) != 0; rest >>>= 7) out.write(rest & 0x7F | 0x80);
            out.write(rest);
        }
    }
}
