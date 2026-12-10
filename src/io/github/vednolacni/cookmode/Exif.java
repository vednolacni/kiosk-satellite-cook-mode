// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

/**
 * Which way up a JPEG is. A phone keeps a photo as its sensor saw it and says in the Exif data how to turn it, which a
 * browser does and Android's decoder does not. A recipe app that keeps a photo as it was uploaded, as Mealie does with
 * the photos of a step, would otherwise show it lying on its side.
 */
final class Exif {
    /** As stored, with nothing to turn. */
    static final int UPRIGHT = 1;
    /** The Exif data is among the first segments of a file. Nothing is looked for past this many. */
    private static final int SEGMENTS_MOST = 32;
    private static final int ORIENTATION = 0x0112;

    private Exif() {}

    /**
     * The orientation a JPEG's Exif data names, 1 to 8 as Exif counts them, or 1 for a picture that names none, names
     * nonsense or is no JPEG. From 5 on the picture lies on its side, so its width and height change places.
     */
    static int orientation(byte[] picture) {
        if (picture == null || picture.length < 4 || (picture[0] & 0xFF) != 0xFF || (picture[1] & 0xFF) != 0xD8) return UPRIGHT;
        int at = 2;
        for (int segment = 0; segment < SEGMENTS_MOST; segment++) {
            // Any number of FF bytes may stand before a segment's own.
            while (at + 1 < picture.length && (picture[at] & 0xFF) == 0xFF && (picture[at + 1] & 0xFF) == 0xFF) at++;
            if (at + 4 > picture.length || (picture[at] & 0xFF) != 0xFF) return UPRIGHT;
            int marker = picture[at + 1] & 0xFF;
            // Where the picture itself starts, or the file ends. The Exif data comes before both.
            if (marker == 0xDA || marker == 0xD9) return UPRIGHT;
            int length = ((picture[at + 2] & 0xFF) << 8) | (picture[at + 3] & 0xFF);
            if (length < 2) return UPRIGHT;
            // APP1 holds the Exif data, or something else under the same marker, such as XMP.
            if (marker == 0xE1 && exif(picture, at + 4)) return tiff(picture, at + 10, Math.min(picture.length, at + 2 + length));
            at += 2 + length;
        }
        return UPRIGHT;
    }

    /** Whether the six bytes here say Exif. */
    private static boolean exif(byte[] picture, int at) {
        return at + 6 <= picture.length && picture[at] == 'E' && picture[at + 1] == 'x' && picture[at + 2] == 'i' && picture[at + 3] == 'f'
            && picture[at + 4] == 0 && picture[at + 5] == 0;
    }

    /** The orientation in the Exif data's first directory, which is laid out as a TIFF file from start to end. */
    private static int tiff(byte[] picture, int start, int end) {
        if (start + 8 > end) return UPRIGHT;
        boolean little;
        if (picture[start] == 'I' && picture[start + 1] == 'I') little = true;
        else if (picture[start] == 'M' && picture[start + 1] == 'M') little = false;
        else return UPRIGHT;
        if (number(picture, start + 2, 2, little) != 42) return UPRIGHT;
        long first = number(picture, start + 4, 4, little);
        if (first < 8 || first > end - start - 2) return UPRIGHT;
        int directory = start + (int) first;
        int entries = (int) number(picture, directory, 2, little);
        for (int i = 0; i < entries; i++) {
            int entry = directory + 2 + i * 12;
            if (entry + 12 > end) return UPRIGHT;
            if (number(picture, entry, 2, little) != ORIENTATION) continue;
            // One short number, which stands in the first two of the entry's four bytes for a value.
            if (number(picture, entry + 2, 2, little) != 3 || number(picture, entry + 4, 4, little) != 1) return UPRIGHT;
            long value = number(picture, entry + 8, 2, little);
            return value >= 1 && value <= 8 ? (int) value : UPRIGHT;
        }
        return UPRIGHT;
    }

    private static long number(byte[] picture, int at, int bytes, boolean little) {
        long value = 0;
        for (int i = 0; i < bytes; i++) value = (value << 8) | (picture[little ? at + bytes - 1 - i : at + i] & 0xFF);
        return value;
    }
}
