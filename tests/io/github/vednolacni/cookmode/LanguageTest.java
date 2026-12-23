// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * What each language says for plurals, unit names and the search keypad. The English and Slovenian expectations were
 * written down before the languages were told apart, so they show that nothing changed for them.
 */
public final class LanguageTest {
    public static void main(String[] args) throws Exception {
        servings();
        units();
        keypad();
        french();
        frenchUnits();
        german();
        germanUnits();
        words();
        System.out.println("LanguageTest passed");
    }

    static void servings() {
        // English: one only for exactly 1, so ½ is "servings". Slovenian: four forms and a fifth after a fraction.
        String[] amounts = {"0", "½", "1", "1½", "2", "3", "4", "5", "11", "21", "101", "102", "103", "111"};
        double[] counts = {0, 0.5, 1, 1.5, 2, 3, 4, 5, 11, 21, 101, 102, 103, 111};
        String[] english = {"0 servings", "½ servings", "1 serving", "1½ servings", "2 servings", "3 servings", "4 servings", "5 servings", "11 servings", "21 servings", "101 servings", "102 servings", "103 servings", "111 servings"};
        String[] slovenian = {"0 porcij", "½ porcije", "1 porcija", "1½ porcije", "2 porciji", "3 porcije", "4 porcije", "5 porcij", "11 porcij", "21 porcij", "101 porcija", "102 porciji", "103 porcije", "111 porcij"};
        for (int i = 0; i < counts.length; i++) {
            assert english[i].equals(Strings.ENGLISH.servings(counts[i], "")) : amounts[i] + " " + Strings.ENGLISH.servings(counts[i], "");
            assert slovenian[i].equals(Strings.SLOVENIAN.servings(counts[i], "")) : amounts[i] + " " + Strings.SLOVENIAN.servings(counts[i], "");
            assert english[i].equals(Strings.ENGLISH.servingsFor(counts[i], ""));
        }
        assert "1 porcijo".equals(Strings.SLOVENIAN.servingsFor(1, "")) && "101 porcijo".equals(Strings.SLOVENIAN.servingsFor(101, "")) && "2 porciji".equals(Strings.SLOVENIAN.servingsFor(2, ""));
        // A recipe's own word replaces ours, and the decimal comma stays Slovenian's.
        assert "4 kosi".equals(Strings.SLOVENIAN.servings(4, "kosi")) && "4 pieces".equals(Strings.ENGLISH.servings(4, "pieces"));
        // The recipe's own word is declined after "for" whatever the plugin speaks: a Slovenian recipe on an English or French kiosk.
        assert "1 porcijo".equals(Strings.ENGLISH.servingsFor(1, "porcija")) && "1 porcijo".equals(Strings.FRENCH.servingsFor(1, "porcija")) && "1 porcijo".equals(Strings.SLOVENIAN.servingsFor(1, "porcija"));
        assert "2 porciji".equals(Strings.ENGLISH.servingsFor(2, "porciji")) && "1 porcija".equals(Strings.ENGLISH.servings(1, "porcija"));
        assert "12,5 porcije".equals(Strings.SLOVENIAN.servings(12.5, "")) && "12.5 servings".equals(Strings.ENGLISH.servings(12.5, ""));
    }

    @SuppressWarnings("unchecked")
    static void units() throws Exception {
        assert "žlici".equals(Units.name("tablespoon", 2, "2", Language.SLOVENIAN)) && "tbsp".equals(Units.name("tablespoon", 2, "2", Language.ENGLISH));
        assert "cups".equals(Units.name("cup", 1.5, "1½", Language.ENGLISH)) && "cup".equals(Units.name("cup", 0.5, "½", Language.ENGLISH)) && "cup".equals(Units.name("cup", 1, "1", Language.ENGLISH));
        assert "skodelice".equals(Units.name("cup", 1.5, "1½", Language.SLOVENIAN)) && "skodelic".equals(Units.name("cup", 5, "5", Language.SLOVENIAN)) && "skodelica".equals(Units.name("cup", 101, "101", Language.SLOVENIAN));
        assert "po okusu".equals(Units.words("to_taste", Language.SLOVENIAN)) && "to taste".equals(Units.words("to_taste", Language.ENGLISH)) && "".equals(Units.words("cup", Language.SLOVENIAN));
        // Every unit, in every plural class of both languages, in one digest, so a changed word anywhere shows.
        Field table = Units.class.getDeclaredField("MEASURES");
        table.setAccessible(true);
        List<String> ids = new ArrayList<>();
        for (String[] row : (String[][]) table.get(null)) ids.add(row[0]);
        Collections.sort(ids);
        assert ids.size() == 64 : ids.size();
        double[] counts = {0.25, 0.5, 1, 1.5, 2, 3, 4, 5, 11, 12, 21, 22, 101, 102, 103, 111, 2.5, 12.5};
        StringBuilder all = new StringBuilder();
        for (String id : ids) {
            for (double count : counts) {
                for (Language language : new Language[] {Language.ENGLISH, Language.SLOVENIAN}) all.append(Units.name(id, count, Amounts.format(count), language)).append('|');
            }
        }
        for (String id : new String[] {"to_taste", "to_serve", "for_garnish", "optional"}) all.append(Units.words(id, Language.ENGLISH)).append('|').append(Units.words(id, Language.SLOVENIAN)).append('|');
        assert "f73001651f422f35c5dbbcdef884f65ce3f5bb81a180d80f645faf3f959abf41".equals(sha256(all.toString())) : sha256(all.toString());
    }

    static void keypad() {
        assert "QWERTZUIOPŠ|ASDFGHJKLČŽ|YXCVBNM".equals(rows(Language.SLOVENIAN)) : rows(Language.SLOVENIAN);
        assert "QWERTYUIOPŠ|ASDFGHJKLČŽ|ZXCVBNM".equals(rows(Language.ENGLISH)) : rows(Language.ENGLISH);
    }

    private static String rows(Language language) {
        StringBuilder rows = new StringBuilder();
        for (String[] row : language.keyboard()) {
            if (rows.length() > 0) rows.append('|');
            for (String letter : row) rows.append(letter);
        }
        return rows.toString();
    }

    /** French is its own language: a decimal comma and nothing else borrowed from Slovenian. */
    static void french() {
        Strings french = Strings.FRENCH;
        assert french.language == Language.FRENCH && french.decimalComma && Strings.SLOVENIAN.decimalComma && !Strings.ENGLISH.decimalComma;
        // Below two is singular, and from two on plural, as the shown amount rounds: 1,99 is 1,99 but 1.995 reads 2.
        String[] expected = {"0 portion", "½ portion", "1 portion", "1½ portion", "1¾ portion", "2 portions", "3 portions", "12 portions", "12,5 portions", "101 portions"};
        double[] counts = {0, 0.5, 1, 1.5, 1.75, 2, 3, 12, 12.5, 101};
        for (int i = 0; i < counts.length; i++) assert expected[i].equals(french.servings(counts[i], "")) : french.servings(counts[i], "");
        assert "2 portions".equals(french.servings(1.995, "")) && "4 parts".equals(french.servings(4, "parts"));
        assert "1 portion".equals(french.servingsFor(1, "")) && "2 portions".equals(french.servingsFor(2, ""));
        assert "AZERTYUIOPÉ|QSDFGHJKLMÈ|WXCVBNÇÀÊ".equals(rows(Language.FRENCH)) : rows(Language.FRENCH);
        // The erase key and the last letters fill a row as wide as the first two: 4 beside seven letters, 2 beside nine.
        for (Language language : Language.values()) {
            String[][] rows = language.keyboard();
            assert rows[0].length == 11 && rows[1].length == 11 && rows[2].length < 11 : language;
        }
        assert Language.of("Auto", "fr") == Language.FRENCH && Language.of("Auto", "sl") == Language.SLOVENIAN && Language.of("Auto", "de") == Language.GERMAN;
        assert Language.of("English", "fr") == Language.ENGLISH && Language.of("Slovenščina", "fr") == Language.SLOVENIAN && Language.of("Français", "sl") == Language.FRENCH;
        assert Language.of(null, "fr") == Language.FRENCH && Language.of("Deutsch", "en") == Language.GERMAN;
        Locale device = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("fr", "FR"));
            assert Strings.of("Auto", Settings.App.TANDOOR) == Strings.FRENCH && Strings.of("English", Settings.App.TANDOOR) == Strings.ENGLISH;
            Locale.setDefault(Locale.GERMANY);
            assert Strings.of("Auto", Settings.App.TANDOOR) == Strings.GERMAN && Strings.of("Français", Settings.App.TANDOOR) == Strings.FRENCH;
        } finally {
            Locale.setDefault(device);
        }
    }

    /** French names the units Norish keeps as ids, one below two and more from two on, and never with Slovenian's. */
    @SuppressWarnings("unchecked")
    static void frenchUnits() throws Exception {
        Field table = Units.class.getDeclaredField("MEASURES");
        table.setAccessible(true);
        for (String[] row : (String[][]) table.get(null)) {
            assert row.length == 12 : row[0];
            for (String name : row) assert !name.isEmpty() && name.equals(name.trim()) : row[0];
        }
        Language french = Language.FRENCH;
        assert "cuillère à soupe".equals(Units.name("tablespoon", 1, "1", french)) && "cuillères à soupe".equals(Units.name("tablespoon", 2, "2", french));
        assert "tasse".equals(Units.name("cup", 0.5, "½", french)) && "tasse".equals(Units.name("cup", 1.5, "1½", french)) && "tasses".equals(Units.name("cup", 2.5, "2½", french));
        assert "tasse".equals(Units.name("cup", 0, "", french)) && "tasses".equals(Units.name("cup", 1.995, "2", french)) && "tasses".equals(Units.name("cup", 22, "22", french)) && "tasse".equals(Units.name("cup", 1.98, "1,98", french));
        assert "g".equals(Units.name("gram", 1, "1", french)) && "g".equals(Units.name("gram", 250, "250", french));
        assert "gousse".equals(Units.name("clove", 1, "1", french)) && "gousses".equals(Units.name("clove", 3, "3", french));
        assert "au goût".equals(Units.words("to_taste", french)) && "pour servir".equals(Units.words("to_serve", french)) && "".equals(Units.words("cup", french));
        assert Units.count() == 68;
        // As Ingredient writes them, with the amount in French.
        Recipe.Ingredient oil = new Recipe.Ingredient(false, 2, "", "", "huile", "", "", "huile", "tablespoon");
        assert "2 cuillères à soupe".equals(oil.measure(1, french)) && "1 cuillère à soupe".equals(oil.measure(0.5, french)) && "1½ cuillère à soupe".equals(oil.measure(0.75, french)) && "12,5 cuillères à soupe".equals(new Recipe.Ingredient(false, 12.5, "", "", "huile", "", "", "huile", "tablespoon").measure(1, french));
        assert "1 cuillère à soupe huile".equals(oil.line(0.5, french)) && "2 tbsp huile".equals(oil.line(1, Language.ENGLISH)) && "2 žlici huile".equals(oil.line(1, Language.SLOVENIAN));
        Recipe.Ingredient salt = new Recipe.Ingredient(false, Double.NaN, "", "", "sel", "", "", "sel", "to_taste");
        assert "sel, au goût".equals(salt.line(1, french)) && "sel, po okusu".equals(salt.line(1, Language.SLOVENIAN));
        Recipe.Ingredient pinch = new Recipe.Ingredient(false, Double.NaN, "", "", "poivre", "", "", "poivre", "pinch");
        assert "poivre, pincée".equals(pinch.line(1, french)) : pinch.line(1, french);
    }

    /** German: a part of one is one, as in ½ Portion, and everything above one is more. */
    static void german() {
        Strings german = Strings.GERMAN;
        assert german.language == Language.GERMAN && german.decimalComma;
        String[] expected = {"0 Portionen", "½ Portion", "¾ Portion", "1 Portion", "1½ Portionen", "2 Portionen", "5 Portionen", "12 Portionen", "12,5 Portionen", "101 Portionen"};
        double[] counts = {0, 0.5, 0.75, 1, 1.5, 2, 5, 12, 12.5, 101};
        for (int i = 0; i < counts.length; i++) assert expected[i].equals(german.servings(counts[i], "")) : german.servings(counts[i], "");
        // As the shown amount rounds: both of these read 1.
        assert "1 Portion".equals(german.servings(0.999, "")) && "1 Portion".equals(german.servings(1.002, ""));
        assert "1 Stück".equals(german.servings(1, "Stück")) && "2 Stück".equals(german.servingsFor(2, "Stück")) && "1 Portion".equals(german.servingsFor(1, ""));
        assert "QWERTZUIOPÜ|ASDFGHJKLÖÄ|YXCVBNMß".equals(rows(Language.GERMAN)) : rows(Language.GERMAN);
        assert Language.of("Deutsch", "en") == Language.GERMAN && Language.of("Auto", "de") == Language.GERMAN && Language.of(null, "de") == Language.GERMAN;
        assert Language.of("English", "de") == Language.ENGLISH && Language.of("Slovenščina", "de") == Language.SLOVENIAN && Language.of("Français", "de") == Language.FRENCH;
        Locale device = Locale.getDefault();
        try {
            // A tablet from Austria or Switzerland speaks German too.
            for (String country : new String[] {"DE", "AT", "CH"}) {
                Locale.setDefault(new Locale("de", country));
                assert Strings.of("Auto", Settings.App.TANDOOR) == Strings.GERMAN && Strings.of("English", Settings.App.TANDOOR) == Strings.ENGLISH : country;
            }
        } finally {
            Locale.setDefault(device);
        }
        java.time.LocalDate today = java.time.LocalDate.of(2026, 10, 28);
        assert "Heute".equals(german.day(today, today)) && "Morgen".equals(german.day(today.plusDays(1), today));
        assert "Mittwoch, 28. Oktober".equals(german.date(today)) : german.date(today);
        assert Locale.GERMAN.equals(german.voiceLocale());
    }

    /** German names the units Norish keeps as ids, one up to one and more above it, and many the same in both. */
    @SuppressWarnings("unchecked")
    static void germanUnits() throws Exception {
        Language german = Language.GERMAN;
        assert "EL".equals(Units.name("tablespoon", 1, "1", german)) && "EL".equals(Units.name("tablespoon", 3, "3", german)) && "TL".equals(Units.name("teaspoon", 0.5, "½", german));
        assert "Tasse".equals(Units.name("cup", 0.5, "½", german)) && "Tasse".equals(Units.name("cup", 1, "1", german)) && "Tassen".equals(Units.name("cup", 1.5, "1½", german)) && "Tassen".equals(Units.name("cup", 2, "2", german));
        assert "Tasse".equals(Units.name("cup", 1.002, "1", german)) && "Tassen".equals(Units.name("cup", 101, "101", german));
        assert "Glas".equals(Units.name("glass", 1, "1", german)) && "Gläser".equals(Units.name("glass", 2, "2", german));
        assert "Zehe".equals(Units.name("clove", 1, "1", german)) && "Zehen".equals(Units.name("clove", 3, "3", german));
        // After a number these have no plural: 2 Bund Petersilie, 3 Handvoll Spinat, 2 Stück, 2 Dutzend.
        for (String id : new String[] {"bunch", "handful", "piece", "dozen", "gram"}) assert Units.name(id, 1, "1", german).equals(Units.name(id, 2, "2", german)) : id;
        assert "Bund".equals(Units.name("bunch", 2, "2", german)) && "Handvoll".equals(Units.name("handful", 3, "3", german)) && "Stück".equals(Units.name("piece", 2, "2", german));
        assert "gehäufter EL".equals(Units.name("heaping_tablespoon", 1, "1", german)) && "gehäufte EL".equals(Units.name("heaping_tablespoon", 2, "2", german));
        assert "nach Geschmack".equals(Units.words("to_taste", german)) && "zum Servieren".equals(Units.words("to_serve", german)) && "zum Garnieren".equals(Units.words("for_garnish", german)) && "".equals(Units.words("cup", german));
        // Every unit in one digest, so a changed word anywhere shows.
        Field table = Units.class.getDeclaredField("MEASURES");
        table.setAccessible(true);
        List<String> ids = new ArrayList<>();
        for (String[] row : (String[][]) table.get(null)) ids.add(row[0]);
        Collections.sort(ids);
        double[] counts = {0.25, 0.5, 1, 1.5, 2, 3, 4, 5, 11, 12, 21, 22, 101, 102, 103, 111, 2.5, 12.5};
        StringBuilder all = new StringBuilder();
        for (String id : ids) {
            for (double count : counts) all.append(Units.name(id, count, Amounts.format(count, true), german)).append('|');
        }
        for (String id : new String[] {"to_taste", "to_serve", "for_garnish", "optional"}) all.append(Units.words(id, german)).append('|');
        assert "4212006dc1c7a09427f4088084b4409806f9dc8b9fe9ee4a9762ca4895363836".equals(sha256(all.toString())) : sha256(all.toString());
        // As Ingredient writes them, with the amount in German.
        Recipe.Ingredient oil = new Recipe.Ingredient(false, 2, "", "", "Öl", "", "", "Öl", "tablespoon");
        assert "2 EL".equals(oil.measure(1, german)) && "1 EL Öl".equals(oil.line(0.5, german)) && "½ EL Öl".equals(oil.line(0.25, german)) && "2 tbsp Öl".equals(oil.line(1, Language.ENGLISH));
        Recipe.Ingredient flour = new Recipe.Ingredient(false, 1, "", "", "Mehl", "", "", "Mehl", "cup");
        assert "½ Tasse Mehl".equals(flour.line(0.5, german)) && "1½ Tassen Mehl".equals(flour.line(1.5, german)) && "12,5 Tassen Mehl".equals(flour.line(12.5, german)) : flour.line(12.5, german);
        Recipe.Ingredient salt = new Recipe.Ingredient(false, Double.NaN, "", "", "Salz", "", "", "Salz", "to_taste");
        assert "Salz, nach Geschmack".equals(salt.line(1, german)) : salt.line(1, german);
        Recipe.Ingredient pepper = new Recipe.Ingredient(false, Double.NaN, "", "", "Pfeffer", "", "", "Pfeffer", "pinch");
        assert "Pfeffer, Prise".equals(pepper.line(1, german)) : pepper.line(1, german);
    }

    /** Every app's words in every language are complete, say the same things to fill in, and leave no braces behind. */
    static void words() throws Exception {
        for (Settings.App app : Settings.App.values()) {
            Strings english = Strings.of("English", app);
            for (String language : new String[] {"English", "Slovenščina", "Français", "Deutsch"}) {
                Strings other = Strings.of(language, app);
                for (java.lang.reflect.Field field : Strings.class.getDeclaredFields()) {
                    if (field.getType() != String.class || java.lang.reflect.Modifier.isStatic(field.getModifiers()) || java.lang.reflect.Modifier.isPrivate(field.getModifiers())) continue;
                    String one = (String) field.get(english);
                    String two = (String) field.get(other);
                    assert two != null && !two.isEmpty() && !two.contains("{") && !two.contains("}") : app + " " + language + " " + field.getName();
                    assert specifiers(one).equals(specifiers(two)) : app + " " + language + " " + field.getName() + ": " + two;
                }
            }
        }
        // The key is a jeton for Tandoor and Mealie and a clé for Norish, with the words around it to agree.
        assert "Tandoor a refusé le jeton d’API. Créez-en un nouveau sous Paramètres > API.".equals(Strings.FRENCH.problemAuth) : Strings.FRENCH.problemAuth;
        assert "Norish a refusé la clé d’API. Créez-en une nouvelle sous Settings > User > API keys.".equals(Strings.of("Français", Settings.App.NORISH).problemAuth);
        assert "Mealie a refusé le jeton d’API. Créez-en un nouveau sous votre profil > API Tokens.".equals(Strings.of("Français", Settings.App.MEALIE).problemAuth);
        assert "Ouvrir dans Mealie".equals(Strings.of("Français", Settings.App.MEALIE).openInApp);
        // AnyList has an email and a password where the others have an address and a key.
        assert "Set the AnyList email and password in the plugin settings.".equals(Strings.of("English", Settings.App.ANYLIST).notConfigured);
        assert "V nastavitvah vtičnika vpiši e-naslov in geslo za AnyList.".equals(Strings.of("Slovenščina", Settings.App.ANYLIST).notConfigured);
        assert "Saisissez l’adresse e-mail et le mot de passe d’AnyList dans les réglages du plugin.".equals(Strings.of("Français", Settings.App.ANYLIST).notConfigured);
        assert "Lege die AnyList-E-Mail-Adresse und das Passwort in den Plugin-Einstellungen fest.".equals(Strings.of("Deutsch", Settings.App.ANYLIST).notConfigured);
        assert "AnyList hat die E-Mail-Adresse oder das Passwort abgelehnt. Überprüfe beides unter Recipe server in den Plugin-Einstellungen.".equals(Strings.of("Deutsch", Settings.App.ANYLIST).problemAuth);
        // In German the key is a Token for Tandoor and Mealie and a Schlüssel for Norish.
        assert "Tandoor hat den API-Token abgelehnt. Erstelle unter Einstellungen > API einen neuen.".equals(Strings.GERMAN.problemAuth) : Strings.GERMAN.problemAuth;
        assert "Lege die Serveradresse und den API-Schlüssel in den Plugin-Einstellungen fest.".equals(Strings.of("Deutsch", Settings.App.NORISH).notConfigured);
        assert "Dieses Rezept ist privat und wurde nicht mit dem Benutzer des Tokens geteilt.".equals(Strings.GERMAN.problemPrivate) && "Dieses Rezept ist privat und wurde nicht mit dem Benutzer des API-Schlüssels geteilt.".equals(Strings.of("Deutsch", Settings.App.NORISH).problemPrivate);
        assert "In Tandoor als gekocht markieren".equals(Strings.GERMAN.logCooked) && "In Tandoor als gekocht markiert.".equals(Strings.GERMAN.logged) && "Zuletzt geöffnet".equals(Strings.GERMAN.recent);
        assert "AnyList je zavrnil e-naslov ali geslo. Preveri oba v nastavitvah vtičnika, pod Recipe server.".equals(Strings.of("Slovenščina", Settings.App.ANYLIST).problemAuth);
        assert "AnyList a refusé l’adresse e-mail ou le mot de passe. Vérifiez-les dans les réglages du plugin, sous Recipe server.".equals(Strings.of("Français", Settings.App.ANYLIST).problemAuth);
        assert "Les plus récentes".equals(Strings.of("Français", Settings.App.ANYLIST).recent);
        assert "Dîner".equals(Strings.of("Français", Settings.App.NORISH).slot("Dinner")) && "Dîner".equals(Strings.of("Français", Settings.App.MEALIE).slot("dinner")) && "Dinner".equals(Strings.FRENCH.slot("Dinner"));
        assert "Mercredi 28 octobre".equals(Strings.FRENCH.date(java.time.LocalDate.of(2026, 10, 28)));
        assert "Aujourd’hui".equals(Strings.FRENCH.day(java.time.LocalDate.of(2026, 10, 28), java.time.LocalDate.of(2026, 10, 28)));
        assert Locale.FRENCH.equals(Strings.FRENCH.voiceLocale());
        assert "Abendessen".equals(Strings.of("Deutsch", Settings.App.NORISH).slot("Dinner")) && "Abendessen".equals(Strings.of("Deutsch", Settings.App.MEALIE).slot("dinner")) && "Dinner".equals(Strings.GERMAN.slot("Dinner"));
    }

    /** The % places a text fills in, in order: %s, %d. */
    private static String specifiers(String text) {
        StringBuilder found = new StringBuilder();
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("%[sd]").matcher(text);
        while (matcher.find()) found.append(matcher.group());
        return found.toString();
    }

    static String sha256(String text) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))) hex.append(String.format("%02x", b));
        return hex.toString();
    }
}
