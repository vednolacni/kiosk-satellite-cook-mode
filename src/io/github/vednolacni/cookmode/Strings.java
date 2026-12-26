// SPDX-License-Identifier: Apache-2.0
package io.github.vednolacni.cookmode;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Everything the views say, in English, Slovenian, French or German, with Slovenian's four plural forms, for Tandoor, Norish, Mealie or AnyList. */
final class Strings {
    final Locale locale;
    final Language language;
    /** Whether amounts are written 2,5, which is how numbers read, not what a language's plurals or keyboard are. */
    final boolean decimalComma;
    final String today;
    final String tomorrow;
    final String plan;
    final String nothingToday;
    final String recipes;
    final String searchHint;
    final String recent;
    final String all;
    final String loadMore;
    final String noRecipes;
    final String retry;
    final String notConfigured;
    final String ingredients;
    final String prep;
    final String waiting;
    final String startCooking;
    /** Takes the step number. */
    final String continueAt;
    final String openInApp;
    final String noSteps;
    final String back;
    final String close;
    /** Takes the time. */
    final String readyAround;
    final String nextStep;
    final String finish;
    final String read;
    final String forThisStep;
    final String enjoy;
    final String logCooked;
    final String logged;
    final String backToPlan;
    final String endCooking;
    final String timers;
    final String newTimer;
    final String timer;
    final String stop;
    final String pause;
    final String resume;
    final String paused;
    final String cancel;
    final String tooManyTimers;
    final String timeIsUp;
    final String cooking;
    final String problemAuth;
    final String problemHost;
    final String problemNetwork;
    final String problemOther;
    final String recipeMissing;
    final String stepWord;
    final String loading;
    final String overnight;
    /** Takes the recipe's own servings. */
    final String fixedNumbers;
    /** Takes the recipe's name and the step it is at. */
    final String replaceRecipe;
    final String replace;
    /** Takes the recipe's name and the step it is at. */
    final String endAsk;
    final String problemReadOnly;
    final String problemNotApi;
    final String problemLocalName;
    final String problemTls;
    final String space;
    final String search;
    final String problemPrivate;
    final String problemLimit;
    /** Where the app's meal plan ends before the days asked for. */
    final String planCut;
    final String problemAuthPassing;
    /** The keypad key that erases the last letter, named apart from Back for TalkBack. */
    final String erase;
    final String fewerServings;
    final String moreServings;
    /** Takes a timer's duration. TalkBack offers it for each timer in the step's text. */
    final String startTimer;
    /** The way back from the last page where the first page shows no meal plan. */
    final String backToRecipes;
    /** What the cards on a native dashboard say when there is nothing to show. */
    final String nothingCooking;
    final String noTimers;
    /** Where a search in one cookbook finds nothing, the way to look in all of them. */
    final String searchAll;
    /** What the button by the ingredients says: before a tap, once some are ticked or on the list, on the way, when they are there, and when there is nothing to buy. */
    final String shop;
    final String shopRest;
    final String shopping;
    final String shopped;
    final String shopOnHand;
    /** Takes the recipe's name. */
    final String shopWhich;
    final String shopAgainAsk;
    final String shopAgain;
    /** The name of a new list, and of one that has none. */
    final String shoppingList;
    /** Takes the recipe's name. */
    final String shopFailed;
    private final DateTimeFormatter longDate;
    private final DateTimeFormatter shortDate;
    /** The meal slots of Norish and Mealie in this language, by the name the app sends. Empty where they stay as they come. */
    private final Map<String, String> slots;
    /** The slots Norish and Mealie know, in the order of the last words, which name them: Norish's four, then Mealie's other three. */
    private static final String[] SLOTS = {"Breakfast", "Lunch", "Dinner", "Snack", "Side", "Drink", "Dessert"};

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** Words in braces name the app, its key and its recent list. They are filled in for each app. */
    private static final String[] ENGLISH_WORDS = {
        "Today", "Tomorrow", "Meal plan", "Nothing planned for today.", "Recipes", "Search recipes", "{recent}", "All",
        "Load more", "No recipes found.", "Try again", "{setup}",
        "Ingredients", "{prep}", "Waiting", "Start cooking", "Continue at step %d", "Open {in app}",
        "This recipe has no steps.", "Back", "Close", "Ready around %s", "Next step", "Finish", "Read", "For this step",
        "Enjoy your meal!", "Record {in app} as cooked", "Recorded {in app}.", "Back to the meal plan", "End cooking",
        "Timers", "New timer", "Timer", "Stop", "Pause", "Resume", "Paused", "Cancel", "At most 6 timers can run.", "Time is up", "Cooking",
        "{refused}",
        "{app} refused this address. Use the address you open it with in a browser.",
        "The recipe server cannot be reached.", "The recipe server had a problem.", "This recipe is no longer available.", "Step", "Loading…",
        "Overnight", "Amounts in the text are for %s.", "%s is at step %d. Switch recipes?", "Switch", "%s is at step %d. End cooking?",
        "{read only}",
        "This address does not lead to {app's} API. A login page may be in front of it.",
        "This tablet cannot find the server by that name. Android before version 12 cannot resolve .local names, so use the IP address.",
        "The secure connection failed. The tablet may not trust the certificate or know its TLS version.",
        "Space", "Search",
        "This recipe is private and not shared with the {key's} user.",
        "{app} is not answering this API {key} for a while, because it made too many requests. Give each tablet its own {key}.",
        "{app} shares only this week and this month of the meal plan.",
        "{app} refused the API {key}. If it has worked before, wait up to an hour: Norish 0.25 refuses a good {key} after 500 requests with no hour's pause. Otherwise create a new one under Settings > User > API keys.",
        "Delete", "Fewer servings", "More servings", "Start timer %s", "Back to the recipes", "Nothing is cooking.", "No timers.",
        "Search all recipes",
        "Add to shopping list", "Add the rest to shopping list", "Adding…", "On the shopping list", "All of it is on hand", "Which shopping list for %s?",
        "The ingredients are already on the shopping list. Add them again?", "Add again", "Shopping list", "The ingredients of %s could not all be put on the shopping list.",
        "Breakfast", "Lunch", "Dinner", "Snack", "Side", "Drink", "Dessert",
    };

    private static final String[] SLOVENIAN_WORDS = {
        "Danes", "Jutri", "Jedilnik", "Za danes ni načrtovanih obrokov.", "Recepti", "Išči recepte", "{recent}", "Vsi",
        "Naloži več", "Ni receptov.", "Poskusi znova", "{setup}",
        "Sestavine", "{prep}", "Čakanje", "Začni kuhati", "Nadaljuj pri koraku %d", "Odpri {in app}",
        "Ta recept nima korakov.", "Nazaj", "Zapri", "Pripravljeno okoli %s", "Naslednji korak", "Končaj", "Preberi", "Za ta korak",
        "Dober tek!", "Zabeleži {in app} kot skuhano", "Zabeleženo {in app}.", "Nazaj na jedilnik", "Končaj kuhanje",
        "Časovniki", "Nov časovnik", "Časovnik", "Ustavi", "Premor", "Nadaljuj", "V premoru", "Prekliči", "Teče lahko največ 6 časovnikov.", "Čas je potekel", "Kuhanje",
        "{refused}",
        "{app} je zavrnil ta naslov. Uporabi naslov, s katerim ga odpreš v brskalniku.",
        "Strežnik z recepti ni dosegljiv.", "Strežnik z recepti ima težavo.", "Ta recept ni več na voljo.", "Korak", "Nalagam …",
        "Čez noč", "Količine v besedilu veljajo za %s.", "Recept »%s« je pri koraku %d. Zamenjam recept?", "Zamenjaj", "Recept »%s« je pri koraku %d. Končam kuhanje?",
        "{read only}",
        "Ta naslov ne vodi do {app's} API-ja. Morda je pred njim prijavna stran.",
        "Tablica ne najde strežnika s tem imenom. Android pred različico 12 ne razume imen .local, zato uporabi naslov IP.",
        "Varna povezava ni uspela. Tablica morda ne zaupa certifikatu ali ne podpira različice TLS na strežniku.",
        "Presledek", "Išči",
        "Ta recept je zaseben in ni deljen z uporabnikom tega {key's}.",
        "{app} temu {key}u API nekaj časa ne odgovarja, ker je poslal preveč zahtev. Vsaka tablica naj ima svoj {key}.",
        "{app} deli le jedilnik tega tedna in tega meseca.",
        "{app} je zavrnil {key} API. Če je prej deloval, počakaj do eno uro: Norish 0.25 zavrne tudi veljaven {key}, ki je poslal 500 zahtev brez urnega premora. Sicer ustvari novega v Norishu pod Settings > User > API keys.",
        "Izbriši", "Manj porcij", "Več porcij", "Zaženi časovnik %s", "Nazaj na recepte", "Nič se ne kuha.", "Ni časovnikov.",
        "Išči med vsemi recepti",
        "Na nakupovalni seznam", "Ostale na nakupovalni seznam", "Dodajam …", "Na nakupovalnem seznamu", "Vse je že pri roki", "Na kateri nakupovalni seznam dodam sestavine recepta »%s«?",
        "Sestavine so že na nakupovalnem seznamu. Jih dodam še enkrat?", "Dodaj še enkrat", "Nakupovalni seznam", "Vseh sestavin recepta »%s« ni bilo mogoče dodati na nakupovalni seznam.",
        "Zajtrk", "Kosilo", "Večerja", "Prigrizek", "Priloga", "Pijača", "Sladica",
    };

    /**
     * French, where the API key is a "jeton" for Tandoor and Mealie and a "clé" for Norish, so the words around it are
     * filled in for each app with their article. "{the key}" and "{The key}" are the key with its article, "{of the key}"
     * with de, and "{this key}" and "{own key}" with this and its own. A no-break space stands before : ; ? and !.
     */
    private static final String[] FRENCH_WORDS = {
        "Aujourd’hui", "Demain", "Planning des repas", "Rien de prévu aujourd’hui.", "Recettes", "Chercher une recette", "{recent}", "Toutes",
        "Afficher plus", "Aucune recette trouvée.", "Réessayer", "{setup}",
        "Ingrédients", "{prep}", "Attente", "Commencer à cuisiner", "Reprendre à l’étape %d", "Ouvrir {in app}",
        "Cette recette n’a pas d’étapes.", "Retour", "Fermer", "Prêt vers %s", "Étape suivante", "Terminer", "Lire", "Pour cette étape",
        "Bon appétit !", "Noter comme cuisinée {in app}", "Enregistré {in app}.", "Retour au planning", "Terminer la recette",
        "Minuteurs", "Nouveau minuteur", "Minuteur", "Arrêter", "Pause", "Reprendre", "En pause", "Annuler", "Six minuteurs au plus peuvent tourner en même temps.", "Le temps est écoulé", "En cuisine",
        "{refused}",
        "{app} a refusé cette adresse. Utilisez celle avec laquelle vous l’ouvrez dans un navigateur.",
        "Le serveur de recettes est injoignable.", "Le serveur de recettes a rencontré un problème.", "Cette recette n’est plus disponible.", "Étape", "Chargement…",
        "Pendant la nuit", "Les quantités indiquées dans le texte valent pour %s.", "« %s » en est à l’étape %d. Changer de recette ?", "Changer", "« %s » en est à l’étape %d. Terminer la recette ?",
        "{read only}",
        "Cette adresse ne mène pas à l’API de {app}. Une page de connexion se trouve peut-être devant.",
        "La tablette ne trouve pas le serveur sous ce nom. Android avant la version 12 ne résout pas les noms en .local : utilisez l’adresse IP.",
        "La connexion sécurisée a échoué. La tablette ne fait peut-être pas confiance au certificat, ou ne connaît pas sa version de TLS.",
        "Espace", "Chercher",
        "Cette recette est privée et n’est pas partagée avec l’utilisateur {of the key}.",
        "{app} ne répond plus à {this key} pour un moment, car il a reçu trop de requêtes. Donnez à chaque tablette {own key}.",
        "{app} ne partage que la semaine et le mois en cours du planning des repas.",
        "{app} a refusé {the key}. Si elle a déjà fonctionné, attendez jusqu’à une heure : Norish 0.25 refuse même une bonne clé après 500 requêtes sans pause d’une heure. Sinon, créez-en une nouvelle sous Settings > User > API keys.",
        "Effacer", "Moins de portions", "Plus de portions", "Lancer le minuteur %s", "Retour aux recettes", "Aucune recette en cours.", "Aucun minuteur.",
        "Chercher dans toutes les recettes",
        "Ajouter aux courses", "Ajouter le reste aux courses", "Ajout…", "Ajouté aux courses", "Vous avez déjà tout", "Quelle liste de courses pour « %s » ?",
        "Les ingrédients sont déjà sur la liste de courses. Les ajouter encore une fois ?", "Ajouter encore", "Liste de courses", "Les ingrédients de « %s » n’ont pas tous pu être ajoutés à la liste de courses.",
        "Petit-déjeuner", "Déjeuner", "Dîner", "Collation", "Accompagnement", "Boisson", "Dessert",
    };

    /** German. A Token and a Schlüssel are both masculine, so only the genitive, "{key's}", is filled in with its article. */
    private static final String[] GERMAN_WORDS = {
        "Heute", "Morgen", "Essensplan", "Für heute ist nichts geplant.", "Rezepte", "Rezepte suchen", "{recent}", "Alle",
        "Mehr laden", "Keine Rezepte gefunden.", "Erneut versuchen", "{setup}",
        "Zutaten", "{prep}", "Wartezeit", "Kochen starten", "Mit Schritt %d fortfahren", "In {app} öffnen",
        "Dieses Rezept hat keine Schritte.", "Zurück", "Schließen", "Fertig gegen %s", "Nächster Schritt", "Fertigstellen", "Vorlesen", "Für diesen Schritt",
        "Guten Appetit!", "In {app} als gekocht markieren", "In {app} als gekocht markiert.", "Zurück zum Essensplan", "Kochen beenden",
        "Timer", "Neuer Timer", "Timer", "Stoppen", "Pausieren", "Fortsetzen", "Pausiert", "Abbrechen", "Es können maximal 6 Timer gleichzeitig laufen.", "Zeit abgelaufen", "Kochen",
        "{refused}",
        "{app} hat diese Adresse abgelehnt. Verwende die Adresse, unter der du die App im Browser öffnest.",
        "Der Rezeptserver ist nicht erreichbar.", "Beim Rezeptserver ist ein Problem aufgetreten.", "Dieses Rezept ist nicht mehr verfügbar.", "Schritt", "Wird geladen…",
        "Über Nacht", "Mengenangaben im Text beziehen sich auf %s.", "%s befindet sich bei Schritt %d. Rezept wechseln?", "Wechseln", "%s befindet sich bei Schritt %d. Kochen beenden?",
        "{read only}",
        "Diese Adresse führt nicht zur API von {app}. Möglicherweise ist eine Anmeldeseite vorgeschaltet.",
        "Dieses Tablet kann den Server unter diesem Namen nicht finden. Android-Versionen vor 12 können .local-Namen nicht auflösen. Verwende daher die IP-Adresse.",
        "Sichere Verbindung fehlgeschlagen. Möglicherweise vertraut das Tablet dem Zertifikat nicht oder unterstützt die verwendete TLS-Version nicht.",
        "Leerzeichen", "Suchen",
        "Dieses Rezept ist privat und wurde nicht mit dem Benutzer {key's} geteilt.",
        "{app} beantwortet Anfragen mit diesem API-{key} vorübergehend nicht, da zu viele Anfragen gestellt wurden. Verwende für jedes Tablet einen eigenen {key}.",
        "{app} stellt nur die aktuelle Woche und den aktuellen Monat des Essensplans bereit.",
        "{app} hat den API-{key} abgelehnt. Falls er zuvor funktioniert hat, warte bis zu einer Stunde: Norish 0.25 lehnt einen gültigen {key} nach 500 Anfragen ab, wenn keine einstündige Pause eingelegt wurde. Erstelle andernfalls unter Einstellungen > Benutzer > API-Schlüssel einen neuen.",
        "Löschen", "Weniger Portionen", "Mehr Portionen", "Timer %s starten", "Zurück zu den Rezepten", "Es wird gerade nichts gekocht.", "Keine Timer vorhanden.",
        "Alle Rezepte durchsuchen",
        "Auf die Einkaufsliste", "Rest auf die Einkaufsliste", "Wird hinzugefügt…", "Auf der Einkaufsliste", "Alles ist vorrätig", "Auf welche Einkaufsliste sollen die Zutaten von %s?",
        "Die Zutaten stehen bereits auf der Einkaufsliste. Noch einmal hinzufügen?", "Noch einmal hinzufügen", "Einkaufsliste", "Die Zutaten von %s konnten nicht alle auf die Einkaufsliste gesetzt werden.",
        "Frühstück", "Mittagessen", "Abendessen", "Snack", "Beilage", "Getränk", "Dessert",
    };

    static final Strings ENGLISH = english(Settings.App.TANDOOR);
    static final Strings SLOVENIAN = slovenian(Settings.App.TANDOOR);
    static final Strings FRENCH = french(Settings.App.TANDOOR);
    static final Strings GERMAN = german(Settings.App.TANDOOR);
    private static final Strings ENGLISH_NORISH = english(Settings.App.NORISH);
    private static final Strings SLOVENIAN_NORISH = slovenian(Settings.App.NORISH);
    private static final Strings FRENCH_NORISH = french(Settings.App.NORISH);
    private static final Strings GERMAN_NORISH = german(Settings.App.NORISH);
    private static final Strings ENGLISH_MEALIE = english(Settings.App.MEALIE);
    private static final Strings SLOVENIAN_MEALIE = slovenian(Settings.App.MEALIE);
    private static final Strings FRENCH_MEALIE = french(Settings.App.MEALIE);
    private static final Strings GERMAN_MEALIE = german(Settings.App.MEALIE);
    private static final Strings ENGLISH_ANYLIST = english(Settings.App.ANYLIST);
    private static final Strings SLOVENIAN_ANYLIST = slovenian(Settings.App.ANYLIST);
    private static final Strings FRENCH_ANYLIST = french(Settings.App.ANYLIST);
    private static final Strings GERMAN_ANYLIST = german(Settings.App.ANYLIST);

    private static Strings english(Settings.App app) {
        boolean norish = app == Settings.App.NORISH;
        boolean mealie = app == Settings.App.MEALIE;
        boolean anylist = app == Settings.App.ANYLIST;
        Map<String, String> words = new LinkedHashMap<>();
        // First, since they hold words filled in after them. AnyList has no address and no token, but an email and a password.
        words.put("{setup}", anylist ? "Set the AnyList email and password in the plugin settings." : "Set the server address and the API {key} in the plugin settings.");
        words.put("{refused}", anylist ? "{app} refused the email or password. Check both under Recipe server in the plugin settings." : "{app} refused the API {key}. {new key}");
        // Mealie's tokens have no scopes, so its refusal is about what the token's user may change.
        words.put("{read only}", mealie ? "Mealie does not let the token's user change this recipe, so it cannot record the meal."
            : "The API {key} can only read, so {app} cannot record this.");
        words.put("{app}", app.title);
        words.put("{in app}", "in " + app.title);
        words.put("{app's}", app.title + "'s");
        // AnyList has a password, but the texts these words fill in are not shown with it.
        words.put("{key}", norish ? "key" : "token");
        words.put("{key's}", norish ? "key's" : "token's");
        words.put("{new key}", norish ? "Create a new one under Settings > User > API keys." : mealie ? "Create a new one under your profile > API Tokens."
            : "Create a new one under Settings > API.");
        // Mealie's recent is what was cooked last, which it records for each household.
        words.put("{recent}", norish || anylist ? "Newest" : mealie ? "Recently made" : "Recently opened");
        // Norish and Mealie keep prep and cook apart, and both are the work.
        words.put("{prep}", norish || mealie || anylist ? "Prep and cook" : "Prep");
        String[] filled = filled(ENGLISH_WORDS, words);
        return new Strings(Locale.ENGLISH, Language.ENGLISH, "EEEE, MMMM d", "EEEE, MMM d", filled, slots(app, filled));
    }

    private static Strings slovenian(Settings.App app) {
        boolean norish = app == Settings.App.NORISH;
        boolean mealie = app == Settings.App.MEALIE;
        boolean anylist = app == Settings.App.ANYLIST;
        Map<String, String> words = new LinkedHashMap<>();
        words.put("{setup}", anylist ? "V nastavitvah vtičnika vpiši e-naslov in geslo za AnyList." : "V nastavitvah vtičnika vpiši naslov strežnika in {key} API.");
        words.put("{refused}", anylist ? "{app} je zavrnil e-naslov ali geslo. Preveri oba v nastavitvah vtičnika, pod Recipe server." : "{app} je zavrnil {key} API. {new key}");
        words.put("{read only}", mealie ? "Mealie uporabniku tega žetona ne dovoli spreminjati recepta, zato obroka ne more zabeležiti."
            : (norish ? "Ključ" : "Žeton") + " API je samo za branje, zato {app} tega ne more zabeležiti.");
        words.put("{app}", app.title);
        words.put("{in app}", norish ? "v Norishu" : mealie ? "v Mealieju" : anylist ? "v AnyListu" : "v Tandoorju");
        words.put("{app's}", norish ? "Norishevega" : mealie ? "Mealiejevega" : anylist ? "AnyListovega" : "Tandoorjevega");
        words.put("{key}", norish ? "ključ" : "žeton");
        words.put("{key's}", norish ? "ključa" : "žetona");
        // Norish does not speak Slovenian, so its menu keeps its English names, and so does Mealie's here, since its
        // Slovenian may name them otherwise from one version to the next.
        words.put("{new key}", norish ? "Ustvari novega v Norishu pod Settings > User > API keys." : mealie ? "Ustvari novega v Mealieju pod svojim profilom > API Tokens."
            : "Ustvari novega v Nastavitvah > API.");
        words.put("{recent}", norish || anylist ? "Najnovejši" : mealie ? "Nedavno skuhani" : "Nazadnje odprti");
        words.put("{prep}", norish || mealie || anylist ? "Priprava in kuhanje" : "Priprava");
        String[] filled = filled(SLOVENIAN_WORDS, words);
        return new Strings(new Locale("sl"), Language.SLOVENIAN, "EEEE, d. MMMM", "EEEE, d. M.", filled, slots(app, filled));
    }

    private static Strings french(Settings.App app) {
        boolean norish = app == Settings.App.NORISH;
        boolean mealie = app == Settings.App.MEALIE;
        boolean anylist = app == Settings.App.ANYLIST;
        Map<String, String> words = new LinkedHashMap<>();
        words.put("{setup}", anylist ? "Saisissez l’adresse e-mail et le mot de passe d’AnyList dans les réglages du plugin." : "Saisissez l’adresse du serveur et {the key} dans les réglages du plugin.");
        words.put("{refused}", anylist ? "{app} a refusé l’adresse e-mail ou le mot de passe. Vérifiez-les dans les réglages du plugin, sous Recipe server." : "{app} a refusé {the key}. {new key}");
        words.put("{read only}", mealie ? "Mealie ne permet pas à l’utilisateur de ce jeton de modifier cette recette, Mealie ne peut donc pas enregistrer le repas."
            : norish ? "La clé d’API est en lecture seule, Norish ne peut donc pas enregistrer cela." : "Le jeton d’API est en lecture seule, Tandoor ne peut donc pas enregistrer cela.");
        words.put("{app}", app.title);
        words.put("{in app}", "dans " + app.title);
        words.put("{The key}", norish ? "La clé d’API" : "Le jeton d’API");
        words.put("{the key}", norish ? "la clé d’API" : "le jeton d’API");
        words.put("{of the key}", norish ? "de la clé d’API" : "du jeton d’API");
        words.put("{this key}", norish ? "cette clé d’API" : "ce jeton d’API");
        words.put("{own key}", norish ? "sa propre clé" : "son propre jeton");
        // Norish and Mealie do not all speak French, so their menus keep the English names, as in Slovenian.
        words.put("{new key}", norish ? "Créez-en une nouvelle sous Settings > User > API keys." : mealie ? "Créez-en un nouveau sous votre profil > API Tokens."
            : "Créez-en un nouveau sous Paramètres > API.");
        // Mealie's recent is what was cooked last, which it records for each household.
        words.put("{recent}", norish || anylist ? "Les plus récentes" : mealie ? "Cuisinées récemment" : "Ouvertes récemment");
        words.put("{prep}", norish || mealie || anylist ? "Préparation et cuisson" : "Préparation");
        String[] filled = filled(FRENCH_WORDS, words);
        return new Strings(Locale.FRENCH, Language.FRENCH, "EEEE d MMMM", "EEEE d MMM", filled, slots(app, filled));
    }

    private static Strings german(Settings.App app) {
        boolean norish = app == Settings.App.NORISH;
        boolean mealie = app == Settings.App.MEALIE;
        boolean anylist = app == Settings.App.ANYLIST;
        Map<String, String> words = new LinkedHashMap<>();
        words.put("{setup}", anylist ? "Lege die AnyList-E-Mail-Adresse und das Passwort in den Plugin-Einstellungen fest." : "Lege die Serveradresse und den API-{key} in den Plugin-Einstellungen fest.");
        words.put("{refused}", anylist ? "{app} hat die E-Mail-Adresse oder das Passwort abgelehnt. Überprüfe beides unter Recipe server in den Plugin-Einstellungen." : "{app} hat den API-{key} abgelehnt. {new key}");
        words.put("{read only}", mealie ? "Mealie erlaubt es dem Benutzer dieses Tokens nicht, das Rezept zu ändern. Daher kann die Mahlzeit nicht als gekocht markiert werden."
            : "Der API-{key} verfügt nur über Leserechte. Daher kann {app} diesen Vorgang nicht aufzeichnen.");
        words.put("{app}", app.title);
        words.put("{key}", norish ? "Schlüssel" : "Token");
        words.put("{key's}", norish ? "des API-Schlüssels" : "des Tokens");
        words.put("{new key}", norish ? "Erstelle unter Einstellungen > Benutzer > API-Schlüssel einen neuen."
            : mealie ? "Erstelle unter deinem Profil > API-Tokens einen neuen."
            : "Erstelle unter Einstellungen > API einen neuen.");
        // Mealie's recent is what was cooked last, which it records for each household.
        words.put("{recent}", norish || anylist ? "Neueste" : mealie ? "Zuletzt gekocht" : "Zuletzt geöffnet");
        // Norish and Mealie keep prep and cook apart, and both are the work.
        words.put("{prep}", norish || mealie || anylist ? "Vorbereitung und Kochen" : "Vorbereitung");
        String[] filled = filled(GERMAN_WORDS, words);
        return new Strings(Locale.GERMAN, Language.GERMAN, "EEEE, d. MMMM", "EEE, d. MMM", filled, slots(app, filled));
    }

    /**
     * The names of an app's meal slots, from the last words: Norish's four by the English names it sends, and Mealie's
     * seven by its lower-case types. Tandoor's are the household's own, so they stay as they come.
     */
    private static Map<String, String> slots(Settings.App app, String[] words) {
        Map<String, String> slots = new HashMap<>();
        int first = words.length - SLOTS.length;
        for (int i = 0; i < SLOTS.length; i++) {
            if (app == Settings.App.NORISH && i < 4) slots.put(SLOTS[i], words[first + i]);
            if (app == Settings.App.MEALIE) slots.put(SLOTS[i].toLowerCase(Locale.ROOT), words[first + i]);
        }
        return slots;
    }

    private static String[] filled(String[] templates, Map<String, String> words) {
        String[] out = new String[templates.length];
        for (int i = 0; i < templates.length; i++) {
            String text = templates[i];
            for (Map.Entry<String, String> word : words.entrySet()) text = text.replace(word.getKey(), word.getValue());
            out[i] = text;
        }
        return out;
    }

    private Strings(Locale locale, Language language, String longDate, String shortDate, String[] words, Map<String, String> slots) {
        this.locale = locale;
        this.language = language;
        this.decimalComma = language.decimalComma;
        this.longDate = DateTimeFormatter.ofPattern(longDate, locale);
        this.shortDate = DateTimeFormatter.ofPattern(shortDate, locale);
        this.slots = slots;
        int i = 0;
        today = words[i++];
        tomorrow = words[i++];
        plan = words[i++];
        nothingToday = words[i++];
        recipes = words[i++];
        searchHint = words[i++];
        recent = words[i++];
        all = words[i++];
        loadMore = words[i++];
        noRecipes = words[i++];
        retry = words[i++];
        notConfigured = words[i++];
        ingredients = words[i++];
        prep = words[i++];
        waiting = words[i++];
        startCooking = words[i++];
        continueAt = words[i++];
        openInApp = words[i++];
        noSteps = words[i++];
        back = words[i++];
        close = words[i++];
        readyAround = words[i++];
        nextStep = words[i++];
        finish = words[i++];
        read = words[i++];
        forThisStep = words[i++];
        enjoy = words[i++];
        logCooked = words[i++];
        logged = words[i++];
        backToPlan = words[i++];
        endCooking = words[i++];
        timers = words[i++];
        newTimer = words[i++];
        timer = words[i++];
        stop = words[i++];
        pause = words[i++];
        resume = words[i++];
        paused = words[i++];
        cancel = words[i++];
        tooManyTimers = words[i++];
        timeIsUp = words[i++];
        cooking = words[i++];
        problemAuth = words[i++];
        problemHost = words[i++];
        problemNetwork = words[i++];
        problemOther = words[i++];
        recipeMissing = words[i++];
        stepWord = words[i++];
        loading = words[i++];
        overnight = words[i++];
        fixedNumbers = words[i++];
        replaceRecipe = words[i++];
        replace = words[i++];
        endAsk = words[i++];
        problemReadOnly = words[i++];
        problemNotApi = words[i++];
        problemLocalName = words[i++];
        problemTls = words[i++];
        space = words[i++];
        search = words[i++];
        problemPrivate = words[i++];
        problemLimit = words[i++];
        planCut = words[i++];
        problemAuthPassing = words[i++];
        erase = words[i++];
        fewerServings = words[i++];
        moreServings = words[i++];
        startTimer = words[i++];
        backToRecipes = words[i++];
        nothingCooking = words[i++];
        noTimers = words[i++];
        searchAll = words[i++];
        shop = words[i++];
        shopRest = words[i++];
        shopping = words[i++];
        shopped = words[i++];
        shopOnHand = words[i++];
        shopWhich = words[i++];
        shopAgainAsk = words[i++];
        shopAgain = words[i++];
        shoppingList = words[i++];
        shopFailed = words[i++];
    }

    private static Strings pick(Settings.App app, Strings tandoor, Strings norish, Strings mealie, Strings anylist) {
        switch (app) {
            case NORISH: return norish;
            case MEALIE: return mealie;
            case ANYLIST: return anylist;
            default: return tandoor;
        }
    }

    /** The Language setting's choice, for the recipe app. Auto follows the device. */
    static Strings of(String language, Settings.App app) {
        switch (Language.of(language, Locale.getDefault().getLanguage())) {
            case SLOVENIAN: return pick(app, SLOVENIAN, SLOVENIAN_NORISH, SLOVENIAN_MEALIE, SLOVENIAN_ANYLIST);
            case FRENCH: return pick(app, FRENCH, FRENCH_NORISH, FRENCH_MEALIE, FRENCH_ANYLIST);
            case GERMAN: return pick(app, GERMAN, GERMAN_NORISH, GERMAN_MEALIE, GERMAN_ANYLIST);
            default: return pick(app, ENGLISH, ENGLISH_NORISH, ENGLISH_MEALIE, ENGLISH_ANYLIST);
        }
    }

    /** A meal's slot as this language says it. Norish's four and Mealie's seven are named, and anything else stays as it is. */
    String slot(String name) {
        String own = slots.get(name);
        return own == null ? name : own;
    }

    /** The language tag read-aloud speaks. */
    Locale voiceLocale() {
        return locale;
    }

    /** Today, Tomorrow or the weekday with its date. */
    String day(LocalDate date, LocalDate now) {
        if (date.equals(now)) return today;
        if (date.equals(now.plusDays(1))) return tomorrow;
        return capitalized(shortDate.format(date));
    }

    /** The header's date, such as Wednesday, October 28. */
    String date(LocalDate date) {
        return capitalized(longDate.format(date));
    }

    String time(LocalTime time) {
        return TIME.format(time);
    }

    /** 45 min, 2 h or 1 h 30 min. */
    String duration(int minutes) {
        if (minutes < 60) return minutes + " min";
        int rest = minutes % 60;
        return minutes / 60 + " h" + (rest == 0 ? "" : " " + rest + " min");
    }

    /** "4 servings" or, in Slovenian, 1 porcija, 2 porciji, 3 porcije, 5 porcij, and in French 1,5 portion. A recipe's own word replaces it. */
    String servings(double count, String own) {
        String number = Amounts.format(count, decimalComma);
        if (number.isEmpty()) number = "0";
        if (own != null && !own.isEmpty()) return number + " " + own;
        return number + " " + language.servingsWord(count);
    }

    /** The same after "for": in Slovenian, 1 porcijo. The word may be the recipe's own, so it is declined whatever language the plugin speaks. */
    String servingsFor(double count, String own) {
        String text = servings(count, own);
        return text.endsWith(" porcija") ? text.substring(0, text.length() - 1) + "o" : text;
    }

    private String capitalized(String text) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(locale) + text.substring(1);
    }
}
