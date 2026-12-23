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
    /** The id, English for one and for more, then Slovenian for one, two, three or four, five and more, and after a fraction, then French for one and for more, then German for one and for more. */
    private static final String[][] MEASURES = {
        {"gram", "g", "g", "g", "g", "g", "g", "g", "g", "g", "g", "g"},
        {"kilogram", "kg", "kg", "kg", "kg", "kg", "kg", "kg", "kg", "kg", "kg", "kg"},
        {"milliliter", "ml", "ml", "ml", "ml", "ml", "ml", "ml", "ml", "ml", "ml", "ml"},
        {"centiliter", "cl", "cl", "cl", "cl", "cl", "cl", "cl", "cl", "cl", "cl", "cl"},
        {"deciliter", "dl", "dl", "dl", "dl", "dl", "dl", "dl", "dl", "dl", "dl", "dl"},
        {"liter", "l", "l", "l", "l", "l", "l", "l", "l", "l", "l", "l"},
        {"centimeter", "cm", "cm", "cm", "cm", "cm", "cm", "cm", "cm", "cm", "cm", "cm"},
        {"pound", "lb", "lb", "lb", "lb", "lb", "lb", "lb", "lb", "lb", "lb", "lb"},
        {"ounce", "oz", "oz", "oz", "oz", "oz", "oz", "oz", "oz", "oz", "oz", "oz"},
        {"teaspoon", "tsp", "tsp", "žlička", "žlički", "žličke", "žličk", "žličke", "cuillère à café", "cuillères à café", "TL", "TL"},
        {"tablespoon", "tbsp", "tbsp", "žlica", "žlici", "žlice", "žlic", "žlice", "cuillère à soupe", "cuillères à soupe", "EL", "EL"},
        {"heaping_teaspoon", "heaping tsp", "heaping tsp", "zvrhana žlička", "zvrhani žlički", "zvrhane žličke", "zvrhanih žličk", "zvrhane žličke", "cuillère à café bombée", "cuillères à café bombées", "gehäufter TL", "gehäufte TL"},
        {"scant_teaspoon", "scant tsp", "scant tsp", "nepolna žlička", "nepolni žlički", "nepolne žličke", "nepolnih žličk", "nepolne žličke", "cuillère à café à peine pleine", "cuillères à café à peine pleines", "knapper TL", "knappe TL"},
        {"heaping_tablespoon", "heaping tbsp", "heaping tbsp", "zvrhana žlica", "zvrhani žlici", "zvrhane žlice", "zvrhanih žlic", "zvrhane žlice", "cuillère à soupe bombée", "cuillères à soupe bombées", "gehäufter EL", "gehäufte EL"},
        {"scant_tablespoon", "scant tbsp", "scant tbsp", "nepolna žlica", "nepolni žlici", "nepolne žlice", "nepolnih žlic", "nepolne žlice", "cuillère à soupe à peine pleine", "cuillères à soupe à peine pleines", "knapper EL", "knappe EL"},
        {"cup", "cup", "cups", "skodelica", "skodelici", "skodelice", "skodelic", "skodelice", "tasse", "tasses", "Tasse", "Tassen"},
        {"glass", "glass", "glasses", "kozarec", "kozarca", "kozarci", "kozarcev", "kozarca", "verre", "verres", "Glas", "Gläser"},
        {"bowl", "bowl", "bowls", "skleda", "skledi", "sklede", "skled", "sklede", "bol", "bols", "Schüssel", "Schüsseln"},
        {"pot", "pot", "pots", "lonec", "lonca", "lonci", "loncev", "lonca", "pot", "pots", "Topf", "Töpfe"},
        {"knife_tip", "knife tip", "knife tips", "konica noža", "konici noža", "konice noža", "konic noža", "konice noža", "pointe de couteau", "pointes de couteau", "Messerspitze", "Messerspitzen"},
        {"pinch", "pinch", "pinches", "ščepec", "ščepca", "ščepci", "ščepcev", "ščepca", "pincée", "pincées", "Prise", "Prisen"},
        {"generous_pinch", "generous pinch", "generous pinches", "dober ščepec", "dobra ščepca", "dobri ščepci", "dobrih ščepcev", "dobrega ščepca", "grosse pincée", "grosses pincées", "große Prise", "große Prisen"},
        {"dash", "dash", "dashes", "kanček", "kančka", "kančki", "kančkov", "kančka", "trait", "traits", "Spritzer", "Spritzer"},
        {"drop", "drop", "drops", "kapljica", "kapljici", "kapljice", "kapljic", "kapljice", "goutte", "gouttes", "Tropfen", "Tropfen"},
        {"splash", "splash", "splashes", "curek", "curka", "curki", "curkov", "curka", "giclée", "giclées", "Schuss", "Schüsse"},
        {"small_splash", "small splash", "small splashes", "manjši curek", "manjša curka", "manjši curki", "manjših curkov", "manjšega curka", "petite giclée", "petites giclées", "kleiner Schuss", "kleine Schüsse"},
        {"large_splash", "large splash", "large splashes", "večji curek", "večja curka", "večji curki", "večjih curkov", "večjega curka", "grosse giclée", "grosses giclées", "großer Schuss", "große Schüsse"},
        {"drizzle", "drizzle", "drizzles", "curek", "curka", "curki", "curkov", "curka", "filet", "filets", "Schuss", "Schüsse"},
        {"handful", "handful", "handfuls", "pest", "pesti", "pesti", "pesti", "pesti", "poignée", "poignées", "Handvoll", "Handvoll"},
        {"scoop", "scoop", "scoops", "kepica", "kepici", "kepice", "kepic", "kepice", "boule", "boules", "Kugel", "Kugeln"},
        {"capful", "capful", "capfuls", "pokrovček", "pokrovčka", "pokrovčki", "pokrovčkov", "pokrovčka", "bouchon", "bouchons", "Verschlusskappe", "Verschlusskappen"},
        {"piece", "piece", "pieces", "kos", "kosa", "kosi", "kosov", "kosa", "morceau", "morceaux", "Stück", "Stück"},
        {"chunk", "chunk", "chunks", "kos", "kosa", "kosi", "kosov", "kosa", "gros morceau", "gros morceaux", "Stück", "Stück"},
        {"slice", "slice", "slices", "rezina", "rezini", "rezine", "rezin", "rezine", "tranche", "tranches", "Scheibe", "Scheiben"},
        {"round_slice", "round slice", "round slices", "kolut", "koluta", "koluti", "kolutov", "koluta", "rondelle", "rondelles", "Scheibe", "Scheiben"},
        {"ring", "ring", "rings", "kolobar", "kolobarja", "kolobarji", "kolobarjev", "kolobarja", "anneau", "anneaux", "Ring", "Ringe"},
        {"strip", "strip", "strips", "trak", "trakova", "trakovi", "trakov", "traku", "lanière", "lanières", "Streifen", "Streifen"},
        {"wedge", "wedge", "wedges", "krhelj", "krhlja", "krhlji", "krhljev", "krhlja", "quartier", "quartiers", "Spalte", "Spalten"},
        {"cube", "cube", "cubes", "kocka", "kocki", "kocke", "kock", "kocke", "cube", "cubes", "Würfel", "Würfel"},
        {"ball", "ball", "balls", "kroglica", "kroglici", "kroglice", "kroglic", "kroglice", "boule", "boules", "Kugel", "Kugeln"},
        {"fillet", "fillet", "fillets", "file", "fileja", "fileji", "filejev", "fileja", "filet", "filets", "Filet", "Filets"},
        {"stick", "stick", "sticks", "palčka", "palčki", "palčke", "palčk", "palčke", "bâton", "bâtons", "Stange", "Stangen"},
        {"bar", "bar", "bars", "tablica", "tablici", "tablice", "tablic", "tablice", "tablette", "tablettes", "Tafel", "Tafeln"},
        {"sheet", "sheet", "sheets", "list", "lista", "listi", "listov", "lista", "feuille", "feuilles", "Blatt", "Blätter"},
        {"roll", "roll", "rolls", "zvitek", "zvitka", "zvitki", "zvitkov", "zvitka", "rouleau", "rouleaux", "Rolle", "Rollen"},
        {"clove", "clove", "cloves", "strok", "stroka", "stroki", "strokov", "stroka", "gousse", "gousses", "Zehe", "Zehen"},
        {"bulb", "bulb", "bulbs", "glavica", "glavici", "glavice", "glavic", "glavice", "bulbe", "bulbes", "Knolle", "Knollen"},
        {"head", "head", "heads", "glava", "glavi", "glave", "glav", "glave", "tête", "têtes", "Kopf", "Köpfe"},
        {"leaf", "leaf", "leaves", "list", "lista", "listi", "listov", "lista", "feuille", "feuilles", "Blatt", "Blätter"},
        {"sprig", "sprig", "sprigs", "vejica", "vejici", "vejice", "vejic", "vejice", "brin", "brins", "Zweig", "Zweige"},
        {"bunch", "bunch", "bunches", "šopek", "šopka", "šopki", "šopkov", "šopka", "bouquet", "bouquets", "Bund", "Bund"},
        {"stalk", "stalk", "stalks", "steblo", "stebli", "stebla", "stebel", "stebla", "branche", "branches", "Stängel", "Stängel"},
        {"ear", "ear", "ears", "storž", "storža", "storži", "storžev", "storža", "épi", "épis", "Kolben", "Kolben"},
        {"serving", "serving", "servings", "porcija", "porciji", "porcije", "porcij", "porcije", "portion", "portions", "Portion", "Portionen"},
        {"dozen", "dozen", "dozen", "ducat", "ducata", "ducati", "ducatov", "ducata", "douzaine", "douzaines", "Dutzend", "Dutzend"},
        {"pack", "pack", "packs", "zavitek", "zavitka", "zavitki", "zavitkov", "zavitka", "paquet", "paquets", "Packung", "Packungen"},
        {"sleeve", "sleeve", "sleeves", "zavitek", "zavitka", "zavitki", "zavitkov", "zavitka", "étui", "étuis", "Rolle", "Rollen"},
        {"bag", "bag", "bags", "vrečka", "vrečki", "vrečke", "vrečk", "vrečke", "sachet", "sachets", "Beutel", "Beutel"},
        {"pouch", "pouch", "pouches", "vrečka", "vrečki", "vrečke", "vrečk", "vrečke", "pochette", "pochettes", "Tüte", "Tüten"},
        {"box", "box", "boxes", "škatla", "škatli", "škatle", "škatel", "škatle", "boîte", "boîtes", "Schachtel", "Schachteln"},
        {"can", "can", "cans", "pločevinka", "pločevinki", "pločevinke", "pločevink", "pločevinke", "boîte de conserve", "boîtes de conserve", "Dose", "Dosen"},
        {"jar", "jar", "jars", "kozarec", "kozarca", "kozarci", "kozarcev", "kozarca", "bocal", "bocaux", "Glas", "Gläser"},
        {"bottle", "bottle", "bottles", "steklenica", "steklenici", "steklenice", "steklenic", "steklenice", "bouteille", "bouteilles", "Flasche", "Flaschen"},
        {"tub", "tub", "tubs", "lonček", "lončka", "lončki", "lončkov", "lončka", "pot", "pots", "Becher", "Becher"},
    };

    /** Units that are words about the line, which need no amount: the id, English, Slovenian, French and German. */
    private static final String[][] WORDS = {
        {"to_taste", "to taste", "po okusu", "au goût", "nach Geschmack"},
        {"to_serve", "to serve", "za serviranje", "pour servir", "zum Servieren"},
        {"for_garnish", "for garnish", "za okras", "pour décorer", "zum Garnieren"},
        {"optional", "optional", "po želji", "facultatif", "optional"},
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
        return row == null ? "" : row[language == Language.GERMAN ? 4 : language == Language.FRENCH ? 3 : language == Language.SLOVENIAN ? 2 : 1];
    }

    /** The unit's name after the amount, which is written as shown, such as 2 žlici or ½ cup. */
    static String name(String key, double amount, String shown, Language language) {
        String[] row = MEASURE.get(key);
        if (row == null) return words(key, language);
        if (language == Language.SLOVENIAN) return row[3 + language.unitForm(amount, shown)];
        if (language == Language.FRENCH) return row[8 + language.unitForm(amount, shown)];
        if (language == Language.GERMAN) return row[10 + language.unitForm(amount, shown)];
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
