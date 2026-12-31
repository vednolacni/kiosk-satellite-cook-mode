# Changelog

## 0.10.1

Corrections to the shopping button and to Mealie's search and cookbooks, which came with 0.10.0. They were found by going through the code once more, and have been tried with stand-ins for the recipe apps, not yet on a tablet: if something is wrong on yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

- **Fixed** a search in Mealie failed with "This address does not lead to Mealie's API" when a firewall in front of Mealie took it for an attack. The search now goes on without the names first, as in 0.9.1.
- **Fixed** the cookbooks of other households in Mealie showed for a few minutes when Mealie once failed to say whose the token is.
- **Fixed** **Try again** did nothing for a recipe that had not loaded, or a meal that was not recorded, once the shopping for a recipe had failed too.
- **Fixed** ingredients could still go on the list chosen in the panel after the settings had sent them elsewhere.
- **Fixed** with Tandoor 1.5, a recipe saved with 0 servings left an empty entry on the shopping list at each try. Nothing is sent now, and the plugin's page says why.
- **Fixed** on a narrow screen with large text, the ingredients moved when the words on the shopping button changed.
- **Changed** the README says how to have no button when a list in Home Assistant is chosen, and that ingredients read aloud by Home Assistant's voice go there.

Everything else stays as it was.

## 0.10.0

A recipe's ingredients on your shopping list in one tap: on the one in Tandoor, Norish, Mealie or AnyList, or on any to-do list in Home Assistant. With Mealie also its cookbooks above the recipes, and a search that starts with the names. The ideas are from [Squeaks72](https://github.com/Squeaks72). So far the button has been tried on a tablet with Tandoor only: if something is wrong on yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

- **Added** **Add to shopping list** beside a recipe's ingredients. It puts them on your recipe app's own list, with nothing to set up, for the servings you chose. What you tick off stays off the list, and so does what Tandoor or Mealie says you have on hand. With several lists in Mealie or AnyList it asks which one. Once it is all there, a second tap asks before it adds anything again.
- **Added** the setting **Home Assistant to-do list**. Choose one, such as Bring! or Todoist, and the ingredients go there instead. A food that several lines name is one item.
- **Added** the setting **Use the recipe app's shopping list**. Turn it off, with no list chosen in Home Assistant, to have no button.
- **Added** a chip above the recipes for each of your household's cookbooks in Mealie. A search looks inside the one you choose.
- **Added** a guide in the README, **Shopping list**, on how each app takes a recipe.
- **Changed** a search in Mealie shows the recipes with every word in their name first, and then the others Mealie finds.
- **Changed** a few messages in Slovenian are clearer.
- **Fixed** when the last row of recipes was not full, **Loading…** under it was pushed off the bottom of the screen.
- **Fixed** when another search or order did not load, the recipes from before stayed on show as if they were its answer.

Tandoor's own list needs a token with the scope `read write`, as the cook log does. AnyList has no official way in, so its list may stop working when AnyList changes something. Everything else stays as it was.

## 0.9.1

The panel in German. [andreasbrett](https://github.com/andreasbrett) wrote it. It has yet to be seen on a tablet: if a word is cut off or reads wrong on yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

- **Added** German. Choose **Deutsch** under **Language**. With **Auto**, a tablet set to German now shows the panel in German. The measures in Norish's recipes are in German too, and the search keypad has Ä, Ö, Ü and ß.
- **Fixed** words that were cut short. In French, "Le temps est écoulé" lost its end over every timer that rang. A timer with a long name now has all of it there, and the longest messages about a failure show to their end, where they say what to do.

The settings page stays in English, as it does for every language.

## 0.9.0

One list with Kiosk Satellite's own timers, if you turn it on. [amiel-35](https://github.com/amiel-35) had the idea and wrote the first version of it. It has yet to be tried on a tablet: if a timer on yours rings twice, late or not at all, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

- **Added** **Use the kiosk's timers** under **Timers**, off by default. With it on, a timer started in a recipe is also one of Kiosk Satellite's own, so "add 2 minutes to my timer" finds it. A timer set by voice, and one that another kiosk shares, shows in Cook Mode with the others. The kiosk rings them all, with its own sound, and pause, plus, minus and **Stop** work from either side.
- **Added** Cook Mode still counts every timer by itself and rings when the kiosk does not, such as while Home Assistant is away or after it has restarted and forgotten its timers.
- **Added** a guide to it in the README, **Timers by voice**. It needs Voice Satellite on the kiosk. Set **Show timers as** there to **Audio only**, or the kiosk's full screen view covers the recipe.
- **Fixed** a timer that rang while the tablet's clock was set back came back after a restart as one still running. It rings again, as any other does.

With the setting off, nothing is asked of the kiosk's timers and the ones in Cook Mode are as before.

## 0.8.0

AnyList, the fourth recipe app. [jbergler](https://github.com/jbergler) wrote it, and tried it on a kiosk tablet with a real account before the password got a setting of its own. If something is wrong with yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

- **Added** [AnyList](https://www.anylist.com/), read only. Your recipes come with their photos, ingredients, steps, times and servings, and the meal plan with AnyList's labels and their colors. Choose **AnyList** as the recipe app, enter the account's email and password and press **Test**. There is no server to run. A finished meal is not recorded, since AnyList keeps no cook log, the recent list is what was saved last, and the search looks at the names of the recipes.

Two things to know before you sign in:

- AnyList publishes no API, so the plugin uses the one AnyList's own apps use. AnyList can change it without notice, and Cook Mode may then stop reading it until it is updated.
- The password can do anything the account can, so an account of its own for the kitchen is the safest. It goes only to AnyList, over https.

Nothing changes with Tandoor, Norish and Mealie.

## 0.7.1

Cook Mode in Compass, now from everywhere, and three fixes of the view. If you use the view, update: opening it on a recipe with a long name could turn Cook Mode off. The view has yet to be tried on a tablet: if something is wrong on yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose) with a screenshot.

- **Changed** with Cook Mode in the Compass layout, the actions, the cards and the timer card slide to it, where they opened the panel over the dashboard. This needs Kiosk Satellite 2026.12.30, the first that tells a plugin where its view is. On 2026.12.29, without a place in Compass, or for someone whose role may not open the view, they open the panel as before.
- **Changed** the README says how to keep the step up in Compass, which goes back to its center after 5 minutes without a touch: put Cook Mode in the center, or change **Return to center** under **Settings > Navigation > Compass options**.
- **Fixed** Kiosk Satellite turned Cook Mode off, timers and all, when the view opened on a recipe whose name is longer than 40 characters. With the view already open, its header stayed as it was. The header now shortens such a name, and the page still shows all of it.
- **Fixed** on a narrow screen, such as a smaller tablet standing up, the view's **Timers** button lay over **Next step** and **Start cooking**. There the view goes without it: the timers have their own button beside the steps.
- **Fixed** the view's header stayed empty when the view was opened again while it was on the screen.

## 0.7.0

Cook Mode in Compass. The view has yet to be tried on a tablet: if something is hard to read or to hit on yours, or a swipe goes the wrong way, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose) with a screenshot.

- **Added** Cook Mode as a view of Kiosk Satellite's own, beside Calendar and To-do. Put it in the Compass layout under **Settings > Navigation**, add it to Quick Controls, open it with a gesture, or with `ks://view/cook-mode/cook` and `ks://view/cook-mode/cook/cooking`. It shows the same recipe as the panel, at the same step. KS's header has back, close and **Timers**, and while a recipe is being cooked the tabs **Today** and **Cooking**. A swipe there belongs to Compass, so only **Next step** and the arrow change the step. Swiped away, the timer card comes back with what is cooking.
- **Added** with the Kiosk Satellite look the view stands on the ground of KS's own views. Warm kitchen keeps its colors.
- **Changed** the actions, the cards and the timer card act in the view while it is on the screen, and otherwise open the panel as before.
- **Changed** the README and the settings say Quick Controls where they said the drawer or the menu, which Kiosk Satellite 2026.12.28 replaced, and that a role under **Users & Roles** can leave out Cook Mode's actions in Quick Controls and on gestures. The view needs **Plugin views** for the role, which is off for Restricted and Guest.
- **Changed** needs Kiosk Satellite 2026.12.29 or newer, the first with views. An older one keeps the Cook Mode it has until it is updated.

## 0.6.0

Every step on one page. It has yet to be used by hand on a tablet: if something is hard to read or to hit on yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose) with a screenshot.

- **Added** **Show the steps** under **Cooking**, for those who cook with the whole recipe in view. **All on one page** lists every step beside the ingredients, with its timers and photos. A touch on a step folds it to its number, as done, and another opens it again. **Next step** folds the step at hand and brings the next one into view. On a screen too narrow for both, such as a smaller tablet standing up, the list button puts the ingredients in the steps' place, and each step says which of them it takes. One step at a time stays the default.
- **Changed** a touch just above or below a timer in a step's words starts it too, as one just beside it did.
- **Fixed** turning **Split long steps** on or off while cooking left the old words on the page when the step kept its number, and could take a running timer for one of another step.
- **Fixed** on a narrow screen standing up, such as a phone's, the last buttons under a step were cut off beside **Next step**. It now stands below them.

## 0.5.0

Cards for a native dashboard. They have yet to be tried by hand on a tablet: if one looks wrong on yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose) with a screenshot.

- **Added** three cards for Kiosk Satellite's native dashboards, under **Information** in **Add card**: **Meal plan**, **Cooking now** and **Cooking timers**. A tap on a meal opens its recipe in the panel at the servings planned, a tap on the recipe being cooked opens its step, and a tap anywhere else on a card opens the panel. A timer that rings has its own **Stop** and **+1 min** on the card. What a card says is in the panel's language.
- **Added** **Kitchen**, a dashboard to start from, under **Start from template**: the meal plan beside a clock, the recipe being cooked and the timers. With Compass navigation a native dashboard can be one of the views, which puts today's meals one swipe away.
- **Changed** needs Kiosk Satellite 2026.12.22 or newer. An older one keeps the Cook Mode it has until it is updated.

## 0.4.1

Times told in sentences, and a first page without the meal plan.

- **Added** a setting for a household that does not plan meals, **Show the meal plan**. Turned off, the first page gives its whole width to the recipes and the search, and a recipe being cooked keeps its card above them. The plan is still read, for the **Today's meals** sensor and **Cook today's meal**.
- **Added** numbers in words become timers in English, Slovenian and German: "five minutes", "twenty-five minutes", "pet minut", "po petih minutah", "fünfundzwanzig Minuten", "2 and a half hours".
- **Added** an hour or a minute in words goes on like a number: "an hour and a quarter", "eno uro in 20 minut", "eine Stunde und 20 Minuten". Slovenian's hour and minute need no number: "peci uro", "še minuto ali dve".
- **Changed** a choice of two times runs the shorter one, as a range does: "between 10 and 15 minutes", "10 or 15 minutes", "med 10 in 15 minut", "zwischen 10 und 15 Minuten". The longer one was timed. A timer may ring early and never late.
- **Changed** a range whose ends each name their unit offers one timer, for its lower end: "45 minutes to 1 hour", "30 min – 1 h". Both ends were offered.
- **Changed** a limit offers no timer in English, Slovenian and German, as in French: "up to 10 minutes", "no more than 10 minutes", "največ 10 minut", "höchstens 10 Minuten", "10 minutes at most". The hint for a long wait leaves such a time out too.
- **Changed** with Mealie a recipe's time kept as text counts a range as its lower end: "45 minutes to 1 hour" is 45 minutes, and was the sum of both.
- **Fixed** "Bake for an hour and 20 minutes" offered the hour and the 20 minutes as two timers. It is one of 1:20:00.
- **Fixed** "Peci uro in 20 minut" timed only the 20 minutes.

## 0.4.0

French, and the photos of a Mealie step.

- **Added** French, written by [amiel-35](https://github.com/amiel-35) and read by a French speaker. **Language** has Français, and Auto follows a French tablet. It brings the panel's words, the plural of servings, the names of Norish's units and an AZERTY search keypad with É, È, Ç, À and Ê.
- **Added** times in French recipes become timers, whatever language the panel speaks: "Cuire 1 h 30", "entre 10 et 15 minutes", "une demi-heure", "trois quarts d'heure". The planning chips know "toute la nuit" and "180 degrés". A time of day, such as "à 20 h", stays plain text.
- **Added** with Mealie a step shows the photos uploaded into it, each one whole: beside the step's words on a tablet lying down, under them on one standing up. Several photos share that room, up to six on a page, and a step that is only a photo gives it the whole page. Only photos kept on your Mealie server are loaded.
- **Changed** a time followed by "max" or "maximum" is a limit and offers no timer, in every language: "Simmer 10 minutes max." A timer set to a limit would ring after the food is done.
- **Fixed** a time with a no-break space between the number and the unit, as some editors write it, was not found.
- **Fixed** a photo taken with a phone held upright is turned the way it was taken. It showed lying on its side.

## 0.3.2

- **Fixed** a picture that came after the panel closed could load its other sizes into memory again.

## 0.3.1

- **Added** Mealie notes that no step names, shown after the last step, where Mealie shows its notes.
- **Fixed** messages about Tandoor or Norish named a user name and password typed in front of the address. Only the host and port are named now, as for Mealie, also for an address that is not valid.
- **Fixed** a Mealie note a step names twice shows once.

## 0.3.0

Mealie, and what the Community Plugins review asked for.

- **Added** Mealie from v2.3 on, as the third recipe app. Its meal plan comes with all seven meal types named in English and Slovenian, notes, meals planned at a multiple of their recipe and meals for a whole week. Recently made lists what the household cooked last. A recipe brings its ingredient list with sections, each step's own lines and timer, and its times. Test connection says when Mealie is too old, and when a path after its address was left out, since Mealie runs only at the root of one.
- **Added** recording a meal in Mealie as the recipe's last made day, only when that is later than the day it has. The setting is now called Record the meal in Tandoor or Mealie.
- **Changed** a picture Mealie replaces is fetched again, though its address stays the same. What follows a `#` in an address is never sent, also not to a proxy.
- **Fixed** a recipe looked at for one planned meal and then opened for another meal with other servings, which kept the first meal's servings.
- **Fixed** a message about a redirect to another server named any user name and password in its address.
- **Changed** the ESPHome node for reading aloud is only letters, digits and underscores. The plugin no longer tries the kiosk's bare name without `ks_`, which could announce on another ESPHome device of that name.
- **Changed** a long recipe is paged and searched for oven and waiting hints on the plugin's own thread, so a large one cannot hold up the screen.
- **Changed** the pictures held in memory are let go when the panel closes. Those kept on the tablet stay.
- **Fixed** an error of any kind in the plugin's work on the screen or its own threads is caught there, so it cannot end Kiosk Satellite.

## 0.2.0

A clearer kitchen screen, checked with three design reviews.

- **Added** a Look setting. Warm kitchen gives the panel a cream or deep brown ground and a herb green, after Norish's look. The timer card over the dashboard keeps the kiosk's colors.
- **Changed** the timer card over the dashboard: the time comes first and large, with +N for more timers, and the card turns red with Stop when a timer rings. It showed a fifth and sixth timer it meant to leave out.
- **Changed** the timer sheet: delete is a bin set apart from pause, and a paused timer says so.
- **Changed** contrast throughout: text buttons, ingredient rings, the selected filter, meal types and the step previews read at 4.5:1, or 3:1 for marks.
- **Changed** the recipe page: a larger rounded photo, the overnight, long-wait and oven warnings right under the name, and units in their own color. The step shows its number in a circle and a rounded progress bar.
- **Changed** short screens keep the search results, warnings and End cooking in view.
- **Changed** a timer left running in another recipe names that recipe.
- **Fixed** TalkBack: the plus and minus buttons work with it, keys and servings buttons have names, ticked ingredients say so, and a step's timers can be started from it.
- **Fixed** scaled spoon amounts round to eighths, so no more 0,63.

## 0.1.0

The first release.

- **Added** a cook mode for Tandoor Recipes and Norish. Today's meals come first, then every recipe, with a search. A recipe shows its ingredients and servings that rescale, then cooks one step at a time, with timers from its own words, reading aloud and hands-free actions.
- **Added** Norish from 0.25 on. Its pictures are kept on the tablet, so its key pays for each once, and the plugin waits whenever Norish says the key has made its 500 requests for the hour.
- **Added** Home Assistant entities for the view, cooking, the recipe and step, the timers and today's meals.
- English and Slovenian. Needs Kiosk Satellite 2026.10.42 or newer.
