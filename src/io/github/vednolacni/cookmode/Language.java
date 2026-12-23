// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

/**
 * The languages the plugin speaks, and what differs between them apart from the words: how a number is written, how
 * its noun is counted and which letters the search keypad starts from. Each is its own, so that a language that writes
 * a decimal comma does not also borrow another's plurals or layout.
 */
enum Language {
    ENGLISH(false),
    SLOVENIAN(true),
    FRENCH(true),
    GERMAN(true);

    /** Whether amounts are written 2,5 rather than 2.5. */
    final boolean decimalComma;

    Language(boolean decimalComma) {
        this.decimalComma = decimalComma;
    }

    /** The language a Language setting asks for. Auto, and anything unknown, follows the device's language. */
    static Language of(String setting, String deviceLanguage) {
        if ("English".equals(setting)) return ENGLISH;
        if ("Slovenščina".equals(setting)) return SLOVENIAN;
        if ("Français".equals(setting)) return FRENCH;
        if ("Deutsch".equals(setting)) return GERMAN;
        if ("sl".equals(deviceLanguage)) return SLOVENIAN;
        if ("fr".equals(deviceLanguage)) return FRENCH;
        if ("de".equals(deviceLanguage)) return GERMAN;
        return ENGLISH;
    }

    /** The search keypad's rows of letters. */
    String[][] keyboard() {
        switch (this) {
            case SLOVENIAN: return Keyboards.QWERTZ_SL;
            case FRENCH: return Keyboards.AZERTY;
            case GERMAN: return Keyboards.QWERTZ_DE;
            default: return Keyboards.QWERTY;
        }
    }

    /** The word for servings after a number: 1 serving, 1 porcija, 1 portion. */
    String servingsWord(double count) {
        boolean whole = count == Math.rint(count);
        long n = Math.round(count);
        // French counts 0, 1 and everything below 2 as one: 1,5 portion.
        if (this == FRENCH) return count < 2 && !Amounts.format(count).equals("2") ? "portion" : "portions";
        if (this == SLOVENIAN) {
            long hundred = Math.abs(n) % 100;
            if (!whole) return "porcije";
            if (hundred == 1) return "porcija";
            if (hundred == 2) return "porciji";
            if (hundred == 3 || hundred == 4) return "porcije";
            return "porcij";
        }
        // German counts a part of one as one: ½ Portion, but 1½ Portionen and 0 Portionen.
        if (this == GERMAN) return count > 0 && count < 1 || Amounts.format(count).equals("1") ? "Portion" : "Portionen";
        return whole && n == 1 ? "serving" : "servings";
    }

    /** Which of a unit's names follows an amount, written as shown: the index into its row of names for this language. */
    int unitForm(double amount, String shown) {
        if (this == SLOVENIAN) return Units.slovenianForm(shown);
        if (this == FRENCH) return amount < 2 && !shown.equals("2") ? 0 : 1;
        // English and German: ½ cup and ½ Tasse, 1½ cups and 1½ Tassen.
        return amount < 1 || shown.equals("1") ? 0 : 1;
    }

    /** The rows of letters, kept apart so that an enum constant does not hold a reference to a later one. */
    private static final class Keyboards {
        static final String[][] QWERTZ_SL = {
            {"Q", "W", "E", "R", "T", "Z", "U", "I", "O", "P", "Š"},
            {"A", "S", "D", "F", "G", "H", "J", "K", "L", "Č", "Ž"},
            {"Y", "X", "C", "V", "B", "N", "M"},
        };
        static final String[][] QWERTZ_DE = {
            {"Q", "W", "E", "R", "T", "Z", "U", "I", "O", "P", "Ü"},
            {"A", "S", "D", "F", "G", "H", "J", "K", "L", "Ö", "Ä"},
            {"Y", "X", "C", "V", "B", "N", "M", "ß"},
        };
        // The accented letters French writes, so a search for "crème" or "façon" needs no other keyboard. The eleven keys of
        // the first two rows are the width the third row and the erase key fill.
        static final String[][] AZERTY = {
            {"A", "Z", "E", "R", "T", "Y", "U", "I", "O", "P", "É"},
            {"Q", "S", "D", "F", "G", "H", "J", "K", "L", "M", "È"},
            {"W", "X", "C", "V", "B", "N", "Ç", "À", "Ê"},
        };
        static final String[][] QWERTY = {
            {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "Š"},
            {"A", "S", "D", "F", "G", "H", "J", "K", "L", "Č", "Ž"},
            {"Z", "X", "C", "V", "B", "N", "M"},
        };
    }
}
