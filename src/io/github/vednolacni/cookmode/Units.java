// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Names for the units Norish keeps as ids, such as tablespoon, in English, Slovenian and French, which Norish itself does
 * not all speak. Slovenian counts in four forms and takes a fifth after a fraction: 1 žlica, 2 žlici, 3 žlice, 5 žlic,
 * 1½ žlice. A few ids are no measure but words that go with the name, such as to_taste.
 */
final class Units {
    /** The id, English for one and for more, then Slovenian for one, two, three or four, five and more, and after a fraction, then French for one and for more. */
    private static final String[][] MEASURES = {
        {"gram", "g", "g", "g", "g", "g", "g", "g", "g", "g"},
        {"kilogram", "kg", "kg", "kg", "kg", "kg", "kg", "kg", "kg", "kg"},
        {"milliliter", "ml", "ml", "ml", "ml", "ml", "ml", "ml", "ml", "ml"},
        {"centiliter", "cl", "cl", "cl", "cl", "cl", "cl", "cl", "cl", "cl"},
        {"deciliter", "dl", "dl", "dl", "dl", "dl", "dl", "dl", "dl", "dl"},
        {"liter", "l", "l", "l", "l", "l", "l", "l", "l", "l"},
        {"centimeter", "cm", "cm", "cm", "cm", "cm", "cm", "cm", "cm", "cm"},
        {"pound", "lb", "lb", "lb", "lb", "lb", "lb", "lb", "lb", "lb"},
        {"ounce", "oz", "oz", "oz", "oz", "oz", "oz", "oz", "oz", "oz"},
        {"teaspoon", "tsp", "tsp", "žlička", "žlički", "žličke", "žličk", "žličke", "cuillère à café", "cuillères à café"},
        {"tablespoon", "tbsp", "tbsp", "žlica", "žlici", "žlice", "žlic", "žlice", "cuillère à soupe", "cuillères à soupe"},
        {"heaping_teaspoon", "heaping tsp", "heaping tsp", "zvrhana žlička", "zvrhani žlički", "zvrhane žličke", "zvrhanih žličk", "zvrhane žličke", "cuillère à café bombée", "cuillères à café bombées"},
        {"scant_teaspoon", "scant tsp", "scant tsp", "nepolna žlička", "nepolni žlički", "nepolne žličke", "nepolnih žličk", "nepolne žličke", "cuillère à café à peine pleine", "cuillères à café à peine pleines"},
        {"heaping_tablespoon", "heaping tbsp", "heaping tbsp", "zvrhana žlica", "zvrhani žlici", "zvrhane žlice", "zvrhanih žlic", "zvrhane žlice", "cuillère à soupe bombée", "cuillères à soupe bombées"},
        {"scant_tablespoon", "scant tbsp", "scant tbsp", "nepolna žlica", "nepolni žlici", "nepolne žlice", "nepolnih žlic", "nepolne žlice", "cuillère à soupe à peine pleine", "cuillères à soupe à peine pleines"},
        {"cup", "cup", "cups", "skodelica", "skodelici", "skodelice", "skodelic", "skodelice", "tasse", "tasses"},
        {"glass", "glass", "glasses", "kozarec", "kozarca", "kozarci", "kozarcev", "kozarca", "verre", "verres"},
        {"bowl", "bowl", "bowls", "skleda", "skledi", "sklede", "skled", "sklede", "bol", "bols"},
        {"pot", "pot", "pots", "lonec", "lonca", "lonci", "loncev", "lonca", "pot", "pots"},
        {"knife_tip", "knife tip", "knife tips", "konica noža", "konici noža", "konice noža", "konic noža", "konice noža", "pointe de couteau", "pointes de couteau"},
        {"pinch", "pinch", "pinches", "ščepec", "ščepca", "ščepci", "ščepcev", "ščepca", "pincée", "pincées"},
        {"generous_pinch", "generous pinch", "generous pinches", "dober ščepec", "dobra ščepca", "dobri ščepci", "dobrih ščepcev", "dobrega ščepca", "grosse pincée", "grosses pincées"},
        {"dash", "dash", "dashes", "kanček", "kančka", "kančki", "kančkov", "kančka", "trait", "traits"},
        {"drop", "drop", "drops", "kapljica", "kapljici", "kapljice", "kapljic", "kapljice", "goutte", "gouttes"},
        {"splash", "splash", "splashes", "curek", "curka", "curki", "curkov", "curka", "giclée", "giclées"},
        {"small_splash", "small splash", "small splashes", "manjši curek", "manjša curka", "manjši curki", "manjših curkov", "manjšega curka", "petite giclée", "petites giclées"},
        {"large_splash", "large splash", "large splashes", "večji curek", "večja curka", "večji curki", "večjih curkov", "večjega curka", "grosse giclée", "grosses giclées"},
        {"drizzle", "drizzle", "drizzles", "curek", "curka", "curki", "curkov", "curka", "filet", "filets"},
        {"handful", "handful", "handfuls", "pest", "pesti", "pesti", "pesti", "pesti", "poignée", "poignées"},
        {"scoop", "scoop", "scoops", "kepica", "kepici", "kepice", "kepic", "kepice", "boule", "boules"},
        {"capful", "capful", "capfuls", "pokrovček", "pokrovčka", "pokrovčki", "pokrovčkov", "pokrovčka", "bouchon", "bouchons"},
        {"piece", "piece", "pieces", "kos", "kosa", "kosi", "kosov", "kosa", "morceau", "morceaux"},
        {"chunk", "chunk", "chunks", "kos", "kosa", "kosi", "kosov", "kosa", "gros morceau", "gros morceaux"},
        {"slice", "slice", "slices", "rezina", "rezini", "rezine", "rezin", "rezine", "tranche", "tranches"},
        {"round_slice", "round slice", "round slices", "kolut", "koluta", "koluti", "kolutov", "koluta", "rondelle", "rondelles"},
        {"ring", "ring", "rings", "kolobar", "kolobarja", "kolobarji", "kolobarjev", "kolobarja", "anneau", "anneaux"},
        {"strip", "strip", "strips", "trak", "trakova", "trakovi", "trakov", "traku", "lanière", "lanières"},
        {"wedge", "wedge", "wedges", "krhelj", "krhlja", "krhlji", "krhljev", "krhlja", "quartier", "quartiers"},
        {"cube", "cube", "cubes", "kocka", "kocki", "kocke", "kock", "kocke", "cube", "cubes"},
        {"ball", "ball", "balls", "kroglica", "kroglici", "kroglice", "kroglic", "kroglice", "boule", "boules"},
        {"fillet", "fillet", "fillets", "file", "fileja", "fileji", "filejev", "fileja", "filet", "filets"},
        {"stick", "stick", "sticks", "palčka", "palčki", "palčke", "palčk", "palčke", "bâton", "bâtons"},
        {"bar", "bar", "bars", "tablica", "tablici", "tablice", "tablic", "tablice", "tablette", "tablettes"},
        {"sheet", "sheet", "sheets", "list", "lista", "listi", "listov", "lista", "feuille", "feuilles"},
        {"roll", "roll", "rolls", "zvitek", "zvitka", "zvitki", "zvitkov", "zvitka", "rouleau", "rouleaux"},
        {"clove", "clove", "cloves", "strok", "stroka", "stroki", "strokov", "stroka", "gousse", "gousses"},
        {"bulb", "bulb", "bulbs", "glavica", "glavici", "glavice", "glavic", "glavice", "bulbe", "bulbes"},
        {"head", "head", "heads", "glava", "glavi", "glave", "glav", "glave", "tête", "têtes"},
        {"leaf", "leaf", "leaves", "list", "lista", "listi", "listov", "lista", "feuille", "feuilles"},
        {"sprig", "sprig", "sprigs", "vejica", "vejici", "vejice", "vejic", "vejice", "brin", "brins"},
        {"bunch", "bunch", "bunches", "šopek", "šopka", "šopki", "šopkov", "šopka", "bouquet", "bouquets"},
        {"stalk", "stalk", "stalks", "steblo", "stebli", "stebla", "stebel", "stebla", "branche", "branches"},
        {"ear", "ear", "ears", "storž", "storža", "storži", "storžev", "storža", "épi", "épis"},
        {"serving", "serving", "servings", "porcija", "porciji", "porcije", "porcij", "porcije", "portion", "portions"},
        {"dozen", "dozen", "dozen", "ducat", "ducata", "ducati", "ducatov", "ducata", "douzaine", "douzaines"},
        {"pack", "pack", "packs", "zavitek", "zavitka", "zavitki", "zavitkov", "zavitka", "paquet", "paquets"},
        {"sleeve", "sleeve", "sleeves", "zavitek", "zavitka", "zavitki", "zavitkov", "zavitka", "étui", "étuis"},
        {"bag", "bag", "bags", "vrečka", "vrečki", "vrečke", "vrečk", "vrečke", "sachet", "sachets"},
        {"pouch", "pouch", "pouches", "vrečka", "vrečki", "vrečke", "vrečk", "vrečke", "pochette", "pochettes"},
        {"box", "box", "boxes", "škatla", "škatli", "škatle", "škatel", "škatle", "boîte", "boîtes"},
        {"can", "can", "cans", "pločevinka", "pločevinki", "pločevinke", "pločevink", "pločevinke", "boîte de conserve", "boîtes de conserve"},
        {"jar", "jar", "jars", "kozarec", "kozarca", "kozarci", "kozarcev", "kozarca", "bocal", "bocaux"},
        {"bottle", "bottle", "bottles", "steklenica", "steklenici", "steklenice", "steklenic", "steklenice", "bouteille", "bouteilles"},
        {"tub", "tub", "tubs", "lonček", "lončka", "lončki", "lončkov", "lončka", "pot", "pots"},
    };

    /** Units that are words about the line, which needs no amount: the id, English, Slovenian and French. */
    private static final String[][] WORDS = {
        {"to_taste", "to taste", "po okusu", "au goût"},
        {"to_serve", "to serve", "za serviranje", "pour servir"},
        {"for_garnish", "for garnish", "za okras", "pour décorer"},
        {"optional", "optional", "po želji", "facultatif"},
    };

    private static final Map<String, String[]> MEASURE = new HashMap<>();
    private static final Map<String, String[]> WORD = new HashMap<>();

    static {
        for (String[] row : MEASURES) MEASURE.put(row[0], row);
        for (String[] row : WORDS) WORD.put(row[0], row);
    }

    private Units() {}

    /** How many ids the plugin names. */
    static int count() {
        return MEASURE.size() + WORD.size();
    }

    /** The id as the plugin knows it, or an empty string for a unit Norish keeps as it was typed. */
    static String key(String unit) {
        String id = unit == null ? "" : unit.trim().toLowerCase(Locale.ROOT);
        return MEASURE.containsKey(id) || WORD.containsKey(id) ? id : "";
    }

    /** Words such as "to taste", or an empty string for a measure. */
    static String words(String key, Language language) {
        String[] row = WORD.get(key);
        return row == null ? "" : row[language == Language.FRENCH ? 3 : language == Language.SLOVENIAN ? 2 : 1];
    }

    /** The unit's name after the amount, which is written as shown, such as 2 žlici or ½ cup. */
    static String name(String key, double amount, String shown, Language language) {
        String[] row = MEASURE.get(key);
        if (row == null) return words(key, language);
        if (language == Language.SLOVENIAN) return row[3 + language.unitForm(amount, shown)];
        if (language == Language.FRENCH) return row[8 + language.unitForm(amount, shown)];
        return row[1 + language.unitForm(amount, shown)];
    }

    /** 0 for one, 1 for two, 2 for three and four, 3 for five and more, 4 after a fraction or a decimal, as Slovenian counts. */
    static int slovenianForm(String shown) {
        if (shown.isEmpty() || !shown.matches("[0-9]+")) return 4;
        int hundred = Integer.parseInt(shown.length() > 2 ? shown.substring(shown.length() - 2) : shown);
        if (hundred == 1) return 0;
        if (hundred == 2) return 1;
        if (hundred == 3 || hundred == 4) return 2;
        return 3;
    }
}
