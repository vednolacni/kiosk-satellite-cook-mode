# Contributing to Cook Mode

Thank you for wanting to help. Cook Mode is tried in a handful of kitchens, and every new one finds something: a recipe written another way, a tablet of another size, a language it does not speak yet. This page says how to report a problem, how to send a change and how to add a language.

Issues, pull requests, code, comments and commit messages are in English, so that everyone can follow.

- [Ways to help](#ways-to-help)
- [Reporting a problem](#reporting-a-problem)
- [Sending a change](#sending-a-change)
- [What may go in](#what-may-go-in)
- [Adding a language](#adding-a-language)
- [Adding a recipe app](#adding-a-recipe-app)

## Ways to help

- **Report a problem**, with the versions and the words on the screen. See [Reporting a problem](#reporting-a-problem).
- **Say how it went in your kitchen.** Which tablet, which recipe app and version, what was awkward with wet hands. That is worth an issue even when nothing is broken.
- **Add a language or mend a translation.** See [Adding a language](#adding-a-language).
- **Teach it the times of your language**, so that "25 Minuten backen" becomes a timer. See [Reading times in your language](#reading-times-in-your-language).
- **Fix or build something.** Issues labelled [`good first issue`](https://github.com/vednolacni/kiosk-satellite-cook-mode/labels/good%20first%20issue) and [`help wanted`](https://github.com/vednolacni/kiosk-satellite-cook-mode/labels/help%20wanted) are a place to start, and [docs/DESIGN.md](docs/DESIGN.md) ends with what comes next.

## Reporting a problem

[Open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose) and say:

- the version of Cook Mode and of Kiosk Satellite,
- the tablet and its Android version,
- the recipe app and its version: Tandoor, Norish, Mealie or AnyList,
- what you did, what you expected and what came instead, with a banner's words as they are and a screenshot or a photo for anything about how a page looks,
- for a step, an amount or a timer that reads wrong, the step's text as the recipe has it. Tests are written from such texts.

**Leave out your API token or key, and with AnyList the email and password.** If a token or key got into an issue, a screenshot or a log, delete it in the recipe app and create a new one. If it was the password, change it at AnyList. Your server's address is yours to keep too: `https://recipes.example` says as much.

## Sending a change

### Before you write code

A small fix needs no asking: send it.

For anything larger, such as a new setting, a new page, a new recipe app or a change to what the cook sees, open an issue first or say in the existing one that you are taking it. It saves writing what would not fit. [docs/DESIGN.md](docs/DESIGN.md) says how the plugin fits together and why.

Keep to one topic for each pull request. French came as two: the language itself, then reading French times.

### Step by step

1. Fork the repository and make a branch from `main`.
2. Make the change, with tests for it.
3. Run the tests, or let GitHub run them: see [Building and testing](#building-and-testing).
4. Open a pull request against `main` and fill in its template. A draft is welcome while you are still working.
5. Two workflows run on it. **Build** compiles against Android 8.0, runs the tests and builds the plugin. **Views** draws every page under Robolectric and keeps the screenshots in its `view-screenshots` artifact. On your first pull request they wait until the maintainer lets them run, which is GitHub's rule for first contributions.
6. Answer a review with more commits. When `main` has moved on, rebase your branch onto it instead of merging `main` into the branch. A force push after a rebase is fine.
7. Your commits usually go onto `main` as they are, under your name. Write their first lines so that they read well there, the way `git log` does now: what changes, in a few plain words.

### What a pull request needs

- **Tests for what it changes.** See [Where the tests go](#where-the-tests-go).
- **The README**, when a setting changes or the plugin does something new. If the change sends anything anywhere new, or keeps something new on the tablet, the README's *Where data goes* has to say so. Its pictures of the panel are the `readme-*` screenshots of the **Views** workflow, and `docs/images/source/` draws the name and the two tablets at its top.
- **The manifest**, `kiosk-satellite-plugin.json`, when a setting, a command or a trigger changes. `ManifestTest` fails when the manifest and the code disagree, in either direction.
- **Not the version and not the changelog.** Releases are the maintainer's. Say in the pull request, in one line, what the changelog should say.
- **Nothing else.** No reformatting of lines the change does not touch.

### Building and testing

With Python 3, JDK 18 or newer and an Android SDK that has `platforms;android-35` and `build-tools;35.0.0`:

```sh
python3 tools/test.py
python3 tools/build.py --android-platform 35
```

The first runs every test that needs no device. The second leaves the plugin's ZIP in `dist/`, to install on a kiosk with **Plugin Manager > Developer Tools > Install from ZIP**.

The views have tests of their own in `tests-views/`, run with `gradle -p tests-views test`. They need the icons and the font that [`.github/workflows/views.yml`](.github/workflows/views.yml) fetches first, so most changes leave them to the **Views** workflow.

**Without an Android SDK**, let GitHub do both. Turn on Actions in your fork, under its **Actions** tab. Every push then runs **Views**, and **Build** runs when you start it by hand: **Actions > Build > Run workflow**, on your branch. That run keeps the ZIP as its `cook-mode` artifact. A pull request's own Build keeps no ZIP.

### Where the tests go

The tests in `tests/` are plain Java with `assert` and no framework. Each suite is a class with a `main`.

| What changed | Where its test goes |
| --- | --- |
| Amounts, durations, plain text, hints | `TextTest` |
| A language: plurals, units, the keypad, the words | `LanguageTest` |
| Requests: headers, limits and redirects | `HttpTest` |
| Timers | `TimersTest` |
| The kiosk's timers | `KioskTimersTest`, against a stand-in kiosk and Home Assistant that can be slow, away, or start anew |
| The shopping list | `ShoppingTest`, against a stand-in kiosk, Home Assistant and recipe app |
| What a recipe app sends and how it is read | `TandoorTest`, `NorishTest`, `MealieTest`, `AnyListTest`, each against a stand-in server on `127.0.0.1` |
| What the plugin does: pages, commands, the saved session | `CookTest` |
| Settings, commands and triggers | `ManifestTest` |
| How a page looks and answers a finger | `ViewsTest` in `tests-views/` |

A new suite also goes into the list in `tools/test.py`.

### Rules of the code

- **Java 8 and Android 8.0.** The code compiles with `--release 8`, and **Build** compiles it against API 26, the oldest Android the manifest allows. Anything newer needs a check of the version and something to do without it.
- **Nothing but the SDK.** No libraries. The plugin is one small file that Kiosk Satellite loads, on a tablet that holds the kitchen's token.
- **`Cook` knows no Android.** The controller, the sources and the text helpers are plain Java, which is why they can be tested without a device. Android stays in `AndroidUi`, `CookView` and the `*Screen` classes.
- **One server.** Requests go through `Http` and a `RecipeSource`, on the plugin's own network thread, to the server in the settings. The token goes to that server and nowhere else: not to another host a picture lives on, not into a log, a message or an entity.
- **Old tablets.** Some kiosks have 2 GB of memory and Android 8.1. Decode a picture no larger than it is shown, and keep nothing large.
- **A kitchen.** Touch targets of at least 48 dp, text that reads from the stove, nothing that needs two taps with a wet finger, a label for TalkBack on every icon.
- **The Kiosk Satellite it needs.** Raising `minAppVersion` leaves kiosks behind. Ask at run time whether a newer feature is there, and keep a way without it. Only what the manifest itself declares cannot be asked for, which is how the cards for native dashboards raised it.
- **Comments say why**, in plain sentences, like the ones around them.
- **`sdk/` and `tools/` are the template's.** They stay as they are, except for the test list in `tools/test.py`.

## What may go in

Cook Mode is under [Apache-2.0](LICENSE), and so is what is sent to it: by opening a pull request you offer your change under that licence, as its section 5 says. A new source file starts with `// SPDX-License-Identifier: Apache-2.0`.

Send only what is yours to give.

- **No code from the recipe apps.** Tandoor, Norish and Mealie are under AGPL-based licences, which Apache-2.0 code cannot take from. How their APIs answer may be learned from their docs, from a running server and, where both are silent, from reading their source. Nothing is copied from it: no code, no texts and no translations. AnyList is closed and publishes no API, so the same holds for it and for the community clients that have written its protocol down: what they say about the wire may be learned, and nothing of theirs is copied. A test never holds a real account's data.
- **Pictures** are your own, or under CC0 or in the public domain, with their source named as in [SOURCES.md](tests-views/src/test/resources/food/SOURCES.md). No photos from recipe sites or from anyone's recipe collection.
- **Nothing secret and nothing private.** No real token, key, server address or household recipe in code, tests, screenshots or issues. Tests use invented recipes.

## Adding a language

The panel speaks English, Slovenian, French and German. French is the worked example: [pull request #3](https://github.com/vednolacni/kiosk-satellite-cook-mode/pull/3) added it, and its commits show every place a language touches.

A language covers everything the panel says: the pages, the timers, the messages when the server refuses, the names of Norish's units and the meal slots of Norish and Mealie. Two things stay as they are. The settings page is English, because its words are in the manifest, which has one language. And a recipe reads the way it was written.

Translate as you would say it at the stove, and have someone fluent read it before it is sent. A machine's translation that nobody has read is worse than English.

1. **Say so first.** Open an issue named after the language, so that two people do not translate the same words.
2. **`Language.java`**: what differs between languages apart from the words.
   - A constant, with whether amounts are written `2,5`: `GERMAN(true)`.
   - `of()`: the setting's value is the language's own name, such as `Deutsch`, and **Auto** goes by the device's two-letter code, such as `de`.
   - `keyboard()`: the search keypad's three rows of capital letters. The first two rows have 11 keys each and the third has fewer, since the erase key fills what is left. Put in the accented letters a search needs: French has É, È, Ç, À and Ê.
   - `servingsWord()`: the word after a number of servings, for every number, halves included. French says *1½ portion* and *2 portions*. Slovenian has four forms.
   - `unitForm()`: which of a unit's names follows an amount, as an index into your columns in `Units`.
3. **`Strings.java`**: the words.
   - A list such as `GERMAN_WORDS`, with the same 78 texts in exactly the order of `ENGLISH_WORDS`. The order is what ties a text to its place on the screen. The last seven are the meal slots: Breakfast, Lunch, Dinner, Snack, Side, Drink, Dessert.
   - Keep each `%s` and `%d`, and keep them in the order English has them.
   - Words in braces, such as `{app}`, `{key}` and `{recent}`, are filled in for each recipe app by the language's own method, like `french(app)`. Add braces of your own where grammar asks for them: French has `{the key}`, `{of the key}` and `{this key}`, since *le jeton* and *la clé* take different words around them. `{setup}` and `{refused}` are whole sentences, since AnyList has an email and a password where the others have an address and a key.
   - That method also gives the `Locale` and two date patterns, the long one for the header and the short one for the days of the meal plan.
   - A recipe app's menus are named as that app shows them in your language. Where it does not speak the language, the English names stay, as in *Settings > User > API keys*.
   - Four constants, one for each recipe app, and a case in `Strings.of()`.
4. **`Units.java`**: Norish keeps units as ids, such as `tablespoon`, and the plugin names them. Add your columns to the end of every row of `MEASURES`, one for each form `unitForm()` can ask for, and one column to `WORDS`. Then point `name()` and `words()` at them.
5. **`kiosk-satellite-plugin.json`**: the language's own name among the options of the `language` setting.
6. **`LanguageTest`**:
   - Add the setting's name to the list in `words()`. It checks that every text is there for every recipe app, fills in the same things as English and has no braces left.
   - Write a method like `french()` and one like `frenchUnits()`. Pin the servings for 0, ½, 1, 1½, 2, 5, 12,5 and 101, the keypad's rows, the setting and the device's code, a date, and a whole sentence or two for each recipe app.
   - The length of a row that `frenchUnits()` checks grows with your columns.
7. **The README**: the lines that name the languages, under Features, and the Language row of the settings, under Guides.
8. **Look at it.** Words are longer in some languages than a button is wide. Add a test like `cookingInGermanOnASmallTablet` to `ViewsTest`, with your language. It walks through every page on the smallest tablet, fails where one of the panel's own words is cut short, and leaves its pictures among the **Views** screenshots. To see it on a real tablet, install the ZIP of a **Build** run on your fork.

To mend a translation, send the changed words and say what was wrong with the old ones.

### Reading times in your language

`Durations` finds the times in a step's words, such as "bake for 25 minutes", and turns each into a timer to tap. `Hints` finds the oven's temperature and an overnight rest. Both read every language they know, whatever the Language setting says, because a French kitchen also cooks from English recipes.

New words for them are a pull request of their own, and one that needs more care than a translation: a wrong length burns food. A timer may ring early and never late, so a range or a choice of two times runs the shorter one, and a limit such as "up to 10 minutes" gets no timer. Each word comes with tests in `TextTest` for what must become a timer and for what must not, such as a time of day, an amount or a temperature. What is unclear stays plain text.

Numbers in words, such as "five minutes", are read in English, Slovenian and German. The French ones are still open.

## Adding a recipe app

A new app is one class that implements `RecipeSource`, one more choice in the settings, its names in `Strings`, and tests against a stand-in server that answers the way the app does. [docs/DESIGN.md](docs/DESIGN.md#other-recipe-apps) says how KitchenOwl and Grocy would map.

Open an issue first. It takes someone who runs that app at home and can try every page against it.
