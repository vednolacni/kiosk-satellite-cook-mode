<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-wide-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="docs/images/logo-wide.png">
  <img src="docs/images/logo-wide-auto.png" alt="Cook Mode" width="420">
</picture>

### Cook from the kitchen tablet, one big step at a time.

<p>
<a href="https://github.com/jxlarrea/kiosk-satellite"><img src="https://img.shields.io/badge/Kiosk%20Satellite-2026.12.46%2B-41BDF5.svg" alt="Kiosk Satellite 2026.12.46 or newer"></a>
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode/releases/latest"><img src="https://img.shields.io/github/v/release/vednolacni/kiosk-satellite-cook-mode?label=Release&color=e2702f" alt="The latest release"></a>
<a href="https://kiosksatellite.com/plugins/cook-mode/"><img src="https://img.shields.io/badge/Community%20Plugins-listed-e2702f.svg" alt="Listed in Community Plugins"></a>
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/vednolacni/kiosk-satellite-cook-mode/ci.yml?branch=main&label=Build" alt="The state of the build"></a>
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode/blob/main/LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-green.svg" alt="Apache-2.0 license"></a>
</p>

A [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite) plugin for your own [Tandoor](https://tandoor.dev/), [Mealie](https://mealie.io/) or [Norish](https://norish.dev/) server, or your [AnyList](https://www.anylist.com/) account. No Home Assistant integration needed.

<p>
<a href="https://kiosksatellite.com/redirect/plugin/?repository=vednolacni/kiosk-satellite-cook-mode"><img src="https://kiosksatellite.com/img/badges/plugin-add.svg" alt="Install in Kiosk Satellite"></a>
</p>

<p>
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode#get-started">Get started</a> &middot;
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode#cook-mode-in-compass">In Compass</a> &middot;
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode#cards-on-a-native-dashboard">Dashboard cards</a> &middot;
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode#guides">Guides</a> &middot;
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode/blob/main/CHANGELOG.md">What is new</a> &middot;
<a href="https://github.com/vednolacni/kiosk-satellite-cook-mode/blob/main/CONTRIBUTING.md">Contributing</a>
</p>

<p>
<img src="docs/images/hero.webp" alt="Cook Mode on two tablets: the meal plan beside the recipes on one lying down, and a step of a goulash with its timer on one standing up" width="760">
</p>

</div>

## Features

| Today's meals and every recipe | The whole recipe before you start |
| :---: | :---: |
| ![The first page: today's meals beside every recipe, with a search](docs/images/home.png) | ![A recipe with its photo, servings and ingredients to tick off](docs/images/recipe.png) |
| The meal plan beside all your recipes, with pictures and a search | Tick off what you have. Change the servings and the amounts follow |

| One big step at a time | Timers from the recipe's own words |
| :---: | :---: |
| ![A step with a timer chip in its words and its own ingredients](docs/images/step.png) | ![The timer sheet with two running timers and new ones to start](docs/images/timers.png) |
| Words that fill the screen, and only the ingredients this step needs | Tap "10–15 minutes" in a step and it runs. Several at once, with pause |

| An alarm you will not miss | Cards for native dashboards |
| :---: | :---: |
| ![A timer that has ended, with Stop and one more minute](docs/images/alarm.png) | ![The meal plan, the recipe being cooked and the timers as three cards on a dashboard](docs/images/kitchen.png) |
| It rings with the panel closed too, and a touch anywhere stops it | The meal plan, the recipe being cooked and the timers on your dashboard |

Make it yours:

| Every step on one page | All the ingredients beside a step |
| :---: | :---: |
| ![Every step of a goulash in a list beside its ingredients, the first step folded to its name and the second one at hand](docs/images/all-steps.png) | ![A step with the whole ingredient list open beside it, two of the ingredients ticked off](docs/images/step-list.png) |
| The whole recipe in view. Touch a step once it is done, and it folds | The list button opens them, and they stay open from step to step |

| No meal plan? Turn it off | Warm kitchen |
| :---: | :---: |
| ![The first page without the meal plan: the search and the recipes over the whole page](docs/images/home-no-plan.png) | ![The first page on a cream ground with herb green, the meal plan beside the recipes](docs/images/home-warm.png) |
| The recipes and the search take the whole page | Cream while the kiosk is light, deep brown while it is dark |

| One list with timers set by voice | Photos in the steps |
| :---: | :---: |
| ![The timer sheet with three timers: the one of a step, one for rice that was set by voice, and one for the laundry from the kiosk in the utility room](docs/images/timers-by-voice.png) | ![A step of a pancake recipe: its words with a timer in them, and beside them a photo of the finished stack with berries](docs/images/step-photo.png) |
| The kiosk's timers join the recipe's, once you turn it on | With Mealie, a step shows the photos uploaded into it |

| On the shopping list in one tap | Cookbooks from Mealie |
| :---: | :---: |
| ![A recipe with two of its ingredients ticked off, and beside their title a button that adds the rest to the shopping list](docs/images/shopping.png) | ![The first page with a chip for each cookbook above the recipes, and the one for Sunday lunch chosen](docs/images/cookbooks.png) |
| On your recipe app's own list or one in Home Assistant, without what you ticked off | A chip for each above the recipes, and a search looks inside the one you choose |

Also built in:

- 🧭 **A view in Compass**, beside Calendar and To-do. Gestures, buttons and cards bring it up there.
- 👏 **Hands-free.** Claps, corner taps and raised fingers can turn the step, start its timer or stop the alarm.
- 🔊 **Read aloud**, by the tablet's voice or Home Assistant's.
- 🏠 **Home Assistant.** Buttons that open the panel, sensors for the recipe, the step and the timers, and its to-do lists for the shopping.
- 📖 **The cook log.** A finished meal can go to Tandoor's cook log, or make today the last made day in Mealie.
- 📺 **Timers over other apps.** A video while it simmers? The timer card stays on top of it, and a tap leads back.
- 💾 **It remembers** the step and the timers, over a closed panel and over a restart.
- 💡 **The screen stays on** while you cook, and rests once you have left.
- 🌍 **English, Slovenian, French and German.** [Add your language](CONTRIBUTING.md#adding-a-language).

<details>
<summary><b>Every feature in detail</b></summary>

All of it in more words:

- **Today's meal, one tap away.** The first page shows today's meals from the meal plan, then the next days. A tap lands on exactly that recipe. The **Cook today's meal** action goes there without any tap, from a gesture or from Home Assistant.
- **No meal plan needed.** Every recipe is on the same page, with a search and the recently opened ones: the newest with Norish and AnyList, the recently made with Mealie. The search has its own keys, so it works on a kiosk with no Android keyboard. They go by the panel's language: with Č, Š and Ž in English and Slovenian, AZERTY in French, and QWERTZ with Ä, Ö, Ü and ß in German. A household that never plans can turn **Show the meal plan** off, and the recipes take the whole page.
- **Mealie's cookbooks, and names first.** Each cookbook of your household has a chip above the recipes, in the order Mealie has them. A search looks inside the one you chose, and when it finds nothing there, one tap looks in every recipe. The recipes with every word of the search in their name come first, before the others Mealie finds.
- **Pictures.** Recipes and meals show their photos, loaded at the size they are shown so an old tablet copes. With Mealie a step shows the photos uploaded into it, each one whole: beside the step's words on a tablet lying down, under them on one standing up.
- **A recipe before you start.** Its photo, times, ingredients to tick off, and servings that rescale every amount, including the amounts inside the steps. Chips warn of what is worth planning around: an overnight rest, a long wait, the oven's temperature.
- **On the shopping list in one tap.** A button beside the ingredients puts them on your recipe app's own shopping list, or on any to-do list in Home Assistant, for the servings you chose. What you tick off stays off the list, and so does what Tandoor or Mealie says you have on hand. For a day the panel knows what went there, so a second tap asks before it buys anything twice. [Shopping list](https://github.com/vednolacni/kiosk-satellite-cook-mode#guides) under Guides says how each app takes it.
- **One big step at a time.** The text grows to fill the screen for a short step and shrinks for a long one, within the size you choose, with the steps around it fading away. Swipe in any direction or press Next. In Compass a swipe is Compass's, so there Next turns the step. Long imported steps split into paragraphs. Each step shows its own ingredients, with Mealie the ones linked to it in the recipe's editor, while AnyList links none. The list button opens all of them beside the step, to tick off as you go, and they stay open from step to step.
- **Or every step on one page.** With **Show the steps** set to **All on one page**, the steps stand in a list beside the ingredients. A touch folds a step to its number once it is done, and another opens it again. **Next step** folds the one at hand, which alone has a colored number, and brings the next into view. On a screen too narrow for both, such as a smaller tablet standing up, the list button puts the ingredients in the steps' place, and each step says which of them it takes.
- **Honest amounts.** The amounts the recipe app knows scale: Tandoor's, also inside the steps, Norish's ingredient list with each step's share of it, Mealie's with the lines each step names, and AnyList's, except a range or words. A number simply typed into a step stays as written, so with changed servings the step says for how many servings its words were written.
- **Timers from the recipe's own words.** "Simmer for 10–15 minutes" shows the duration as a chip in the sentence: tap it and the timer runs. English, Slovenian, German and French durations are read whatever language you choose, and in the first three also numbers in words, such as "an hour and 20 minutes" or "pet minut". A range or a choice of two times runs the shorter one, the first moment to check. Anything unclear, such as a time of day, stays plain text, and so does a limit such as "up to 10 minutes". Several run at once, with pause, plus and minus one minute and an alarm that a touch anywhere stops. They keep running when you leave the recipe or close the panel, when a small card shows them over the dashboard and the screensaver. A black screensaver turns the screen off, so there the card shows only once a timer rings. Over another app, such as a video, it shows once you allow it: [Timers over other apps](https://github.com/vednolacni/kiosk-satellite-cook-mode#guides) under Guides says how.
- **One list with the kiosk's timers, if you want it.** Kiosk Satellite has timers of its own, set by voice or shared by another kiosk. With **Use the kiosk's timers** on they show in Cook Mode, a timer started in a recipe is one of them, and the kiosk rings them all. [Timers by voice](https://github.com/vednolacni/kiosk-satellite-cook-mode#guides) under Guides says how to set it up.
- **Read aloud.** The tablet's own voice, or Home Assistant's through the kiosk's announcements, which is how a kiosk gets a Slovenian voice, with no card over the step. Each step can read itself.
- **A screen that stays on.** The screensaver holds back while a recipe is up, until nobody has touched the tablet for as long as you choose, so a forgotten recipe does not keep it on all night.
- **Hands-free.** Next step, Previous step, Read step, Start the step's timer, One more minute and Stop the alarm are plugin actions for claps, corner taps and Show fingers. A ringing timer takes the first such command and only goes quiet, so a false clap cannot wipe what ended. The next one clears it. One more minute is the exception: it starts the timer again for a minute.
- **Finish.** After the last step it can add the meal to Tandoor's cook log, or make today the recipe's last made day in Mealie. Norish and AnyList keep none.
- **Cards for a native dashboard.** The meal plan, the recipe being cooked and the timers are three cards for Kiosk Satellite's native dashboards, with a Kitchen dashboard to start from. A tap on a meal opens its recipe in the panel. In Compass that puts today's meals one swipe away.
- **A view in Compass.** Cook Mode is also one of Kiosk Satellite's own views, beside Calendar and To-do, with KS's header above it. Put it in the Compass layout, add it to Quick Controls or open it with a gesture or a link. It shows the same recipe as the panel, at the same step. With a place in the layout, whatever opens the panel brings the view instead.
- **It remembers.** Closing the panel keeps your place. Opening it again returns to the same step, until you end cooking. Closing the last page ends cooking, because the meal is ready. The step also survives a restart of the kiosk, unless it stays off for about 12 hours. The timers survive however long it stays off. A timer that ended less than half an hour ago rings when the kiosk comes back, and the plugin's page mentions an older one.
- **Four languages.** English, Slovenian, French and German, with Slovenian's four plural forms and a decimal comma in all but English. Norish's measures come in the panel's language too. A recipe stays as it was written, and the plugin's settings page is in English. [Adding a language](CONTRIBUTING.md#adding-a-language) says how another one comes in.
- **Its own screens.** The panel reads the recipes straight from the server and draws them itself. There is no web page in a frame, and the recipe app is only the place the recipes live.

</details>

## Get started

You need Kiosk Satellite **2026.12.46** or newer, and a Tandoor, Mealie (v2.3 or newer) or Norish server the tablet can reach, or an AnyList account.

1. **Install it** from [Community Plugins](https://kiosksatellite.com/plugins/cook-mode/), or [open it in your kiosk's remote admin](https://kiosksatellite.com/redirect/plugin/?repository=vednolacni/kiosk-satellite-cook-mode). Nothing installs until you choose **Trust and install**.
2. **Turn it on** in the Plugin Manager and open its page, on the kiosk or in the remote admin.
3. **Connect your recipes.** Pick the recipe app, enter the server's address and the API token or key (with AnyList the account's email and password, which have settings of their own), and press **Test** on the **Test connection** row. The [Guides](https://github.com/vednolacni/kiosk-satellite-cook-mode#guides) say how to make a token or key.
4. **Try the alarm.** Press **Ring** on the **Test the timer sound** row, so a silent one shows before dinner.
5. **Give the panel a way to open:** Cook Mode in Compass, as below, **Open Cook Mode** or **Toggle Cook Mode** on a gesture, in Quick Controls or as a Home Assistant button, or the cards further down.

## Cook Mode in Compass

Cook Mode is also a view of Kiosk Satellite's own, beside Calendar and To-do, under the header KS draws. It has the same pages as the panel and the same recipe, so a step taken in one is the step in the other.

1. Open **Settings > Navigation**, tap **Add** at the end of a side of the layout and pick **Cook Mode**.
2. Swipe to it. Swiped away, the small timer card comes back with what is cooking, and swiping back finds the same page.

With a place there, whatever opens Cook Mode slides to it:

- its item in Quick Controls, a gesture that opens a plugin view, and a link, such as the navigation path of a card's tap action,
- the actions, such as **Open Cook Mode**, the cards and the timer card.

**So that the step stays up while you cook:** Compass goes back to its center once nobody has touched the screen for 5 minutes, also in the middle of a recipe. The timer card is there then, and a tap on it brings the step back. Put Cook Mode in the center, where it stays, or set **Return to center** to a longer time, or to 0 for never, under **Settings > Navigation > Compass options**.

| Link | What it does |
| --- | --- |
| `ks://view/cook-mode/cook` | Opens the view where it was left. |
| `ks://view/cook-mode/cook/cooking` | Opens the view at the step being cooked. With nothing being cooked it only opens. |

How it differs from the panel:

- KS's header has the back and close buttons, and **Timers**, which opens the timers. On a narrow screen, such as a smaller tablet standing up, only the timer button beside the steps does. While a recipe is being cooked it also has two tabs: **Today**, or **Recipes** with the meal plan off, and **Cooking**.
- A swipe belongs to Compass, so it does not change the step. **Next step** and the arrow do.
- With the Kiosk Satellite look it stands on the ground of KS's own views. Warm kitchen keeps its colors.

Without a place in Compass, the view's item, gesture and links open it over whatever is on the screen, and its close button goes back there. The actions, the cards and the timer card then open the panel, as they also do for someone whose role may not open the view. The two never show at once: with the view on the screen, everything acts in it.

On a kiosk with users, a role sees the view only with **Plugin views** on under **Settings > Users & Roles**. It is on for Admin and Household, and off for Restricted and Guest. The panel does not need it.

The view is new in 0.7.0 and has yet to be tried on a tablet, so there is no picture of it here. If something is hard to read or to hit on yours, or a swipe goes the wrong way, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose) with a screenshot.

## Cards on a native dashboard

![Meal plan with three days of meals and their pictures, beside Cooking now at the first step of a goulash and Cooking timers with one timer that has ended and one that runs](docs/images/cards.png)

To have today's meals one swipe away, and a recipe one tap more:

1. Open **Settings > Native Dashboards**, on the kiosk or in the remote admin, choose **Start from template** and pick **Kitchen**, listed with Cook Mode's name. Give it a name, and change it as you like. On a dashboard you already have, the cards are under **Information** in **Add card**.
2. Open **Settings > Navigation**, tap **Add** at the end of a side of the layout and pick the dashboard you made.
3. Swipe to it and tap a meal. The panel opens over the dashboard and keeps the swipes until you close it. If Cook Mode has a place in Compass too, the kiosk slides to it instead.

The picture is drawn from the cards' templates outside a kiosk, and on yours they take the colors of the dashboard. If one looks wrong, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose) with a screenshot.

<details>
<summary><b>What each card shows, its settings, and links for other cards</b></summary>

| Card | What it shows | Its settings |
| --- | --- | --- |
| Meal plan | Today's meals with their pictures, meal types and times, or what is in the way of knowing them. A tap on a meal opens its recipe in the panel, at the servings planned. A note on the plan searches for its words, unless a recipe is open. | **Days**, 1 to 14: today and the days after it that have meals, as far as **Days of the meal plan** reads. **Pictures**. |
| Cooking now | The recipe being cooked, which step it is at, and the step's words. A tap opens the panel at that step. | **Lines of the step**, 1 to 12. |
| Cooking timers | Every timer, counting down. One that rings has its own **Stop**, which clears it, and **+1 min**. | |

A tap anywhere else on a card opens the panel. Each card is as tall as what it shows, with **Fit to content** under **Size**. The **Kitchen** dashboard has the meal plan beside a clock, the recipe being cooked and the timers, and is an ordinary dashboard once you have made it.

What the cards say is in the panel's language, whatever language Kiosk Satellite itself is in. Their names and their settings in the editor are in English, because a plugin gives Kiosk Satellite one name for each.

A card that shows its type, such as `plugin:cook-mode/meals`, means that Cook Mode is turned off, by hand or by Kiosk Satellite after an error. Right after a start a card can show only **Cook Mode** beside a plug that is out, until the plugin has something for it.

Norish's pictures need the API key, which a card does not have, so with Norish the Meal plan card shows a sign in their place.

Any other card of a dashboard can lead to Cook Mode too, with one of these as the navigation path of its tap action. Open an action on the plugin's page to copy its own link from **Dashboard link**.

| Link | What it does |
| --- | --- |
| `ks://plugin/cook-mode/openCookMode` | Opens the panel where it was left. |
| `ks://plugin/cook-mode/openCookMode/cooking` | Opens the panel at the step being cooked. With nothing being cooked it only opens. |
| `ks://plugin/cook-mode/stopAlarm/dismiss` | Clears every timer that rings, at once. `stopAlarm` alone silences first, as a clap does. |

</details>

## Guides

<details>
<summary><b>Token, key or account</b> for Tandoor, Norish, Mealie and AnyList</summary>

#### A token for Tandoor

1. Open **Settings > API** and create a token with the scope `read write`.
2. Copy it right after saving. Tandoor shows it only for a few seconds.
3. Paste it into **API token or key** and press **Test** on the **Test connection** row.

A token with the scope `read` is enough to cook, but Tandoor then refuses the cook log, the recently viewed list and the shopping list.

#### A key for Norish

1. Sign in as the user whose meal plan the kitchen follows. Norish shows each user the plan of their whole household, so a household member of its own for the tablets is the safest choice: a key can do anything its user can, also change recipes, and an admin's key reaches Norish's admin settings.
2. Open **Settings > User > API keys**, create a key, and copy all of it at once. Norish shows it only once. It has 64 letters.
3. Paste it into **API token or key** and press **Test** on the **Test connection** row.

Norish allows each key 500 requests an hour, and every picture counts, as does every ingredient that goes in the groceries. Give each tablet its own key, so one busy tablet cannot use up another's. A Fleet Management profile that includes **Plugin secrets** would put the leader's key on every tablet, so keep Cook Mode out of such a profile and type each tablet's own key on it. Over the limit Norish asks the tablet to wait, and the plugin sends nothing with that key until the wait is over, pictures included.

Norish 0.26 or newer works best, and from 0.26.1 the plan also shows Norish's notes. Norish 0.25 starts its hour again at each request it allows, and refuses a key that has made 500 requests with no hour's pause as if the key were wrong. With 0.25 the plugin therefore reads the plan only every 65 minutes while nobody uses it, and half-hourly while the first page is in use. If 0.25 refuses a key that has worked, the plugin says so and waits an hour. After a restart it cannot tell that from a wrong key, so the panel says it may be 0.25's hour.

Norish counts its today, its week and its month in its own time zone, which is UTC unless `TZ` is set for its container. Set `TZ` to your own, such as `Europe/Ljubljana`, so its days change at your midnight.

#### A token for Mealie

1. Sign in as the user whose meal plan the kitchen follows. Mealie shows each user the meal plan of their own household and the recipes of their whole group. A token can do anything its user can, also change recipes, so a household member of its own for the tablets is the safest choice.
2. Open your profile from the menu, choose **API Tokens**, give the token a name, generate it and copy it at once. Mealie shows it only once.
3. Paste it into **API token or key** and press **Test** on the **Test connection** row.

Mealie v2.3 or newer is needed, and Test connection says when the server is older. Mealie runs only at the root of an address, such as `http://192.168.1.20:9000`, so a path after it is left out, and Test connection says so.

Mealie keeps no list of opened recipes, so the recent list is what the household made last. Units and foods show as Mealie keeps them, since it does not translate them. A meal planned at a multiple of its recipe, from Mealie 3.29, opens at that many servings, and a recipe that says no servings counts as one, which is the multiple Mealie scales it by. A meal for a whole week, from 3.30, shows on each of its days. A step's own time, from 3.30, is that step's timer, and the notes a step names follow its words. The other notes come after the last step. A meal recorded as made on a later day than now, such as on another tablet since, stays as it is. A photo uploaded into a step, or a file of the recipe embedded in one, shows with that step, up to six on a page. Mealie keeps such a photo as it was uploaded, so one over 8 MB is not shown, and a photo taken with the phone held upright is turned the way it was taken.

#### An account for AnyList

AnyList has no token to make. Enter the email you sign in with under **AnyList account email** and the password in **AnyList account password**, and press **Test**. Both go only to AnyList, over https. The plugin reads your recipes, your meal plan and what your shopping lists are called. It changes nothing in the account, except that **Add to shopping list** adds items to the list you choose. But the password can do anything the account can, so an account of its own for the kitchen is the safest.

AnyList publishes no API for this, so the plugin uses the one its own apps use, as community projects have learned it. AnyList can change it without notice, and Cook Mode may then stop reading AnyList, or adding to its lists, until it is updated.

AnyList keeps no list of opened recipes, so the recent list is what was saved last, and it keeps no cook log, so a finished meal is not recorded. The search looks only at the recipes' names, and a step has no ingredients of its own, so the list button beside it has them all. The whole account comes as one answer, which the plugin keeps for a minute, so a recipe saved a moment ago may take that long to show. A quantity such as `1 1/2 cups` scales. One that is a range or only words, such as `2-3 cloves` or `to taste`, stays as written, and a unit stays as written for any servings. Meals keep AnyList's labels and their colors. Breakfast, Brunch, Lunch, Dinner, Dessert and Snack count as the hours they are usually eaten, so Cook today's meal finds the next one, and any other label comes after them.

</details>

<details>
<summary><b>Test connection fails</b>: the messages and what to do</summary>

| What Test connection says | What to do |
| --- | --- |
| Tandoor refused the API token | Create a new token. Tandoor 2.5.0 and 2.5.1 also need the scope `mealplan`, so use `read write mealplan` there, or update Tandoor. |
| Tandoor refused this address | From 2.6.1, Tandoor's `ALLOWED_HOSTS` is empty unless you set it. Add the host you use here, or the address you use in a browser. |
| Norish refused the API key | Create a new key and copy all of it. The message says when the one you pasted is shorter than Norish's keys. With Norish 0.25, a key that has worked may only be in its hour after 500 requests, so wait an hour before you replace it. |
| Norish is not ready | Norish cannot reach its database or its cache, and then it refuses every key. Its own logs say why. |
| Norish asks to wait | That key made its 500 requests within the hour. It works again after the time it names. |
| The plugin waits before it uses the key again | Norish 0.25 refused a key that had worked, which it does after 500 requests with no hour's pause. It works again within the hour. Norish 0.26 or newer does not do this. |
| Something in front of Norish answered HTTP 502 | Norish is stopped or still starting behind its proxy. The plugin tries again. |
| Mealie refused the API token | Create a new token under your profile > **API Tokens** and copy it at once. A token deleted in Mealie stops working. |
| Cook Mode needs Mealie v2.3 or newer | Update Mealie. |
| Mealie does not let the token's user change this recipe | Recording the meal needs a user who may change recipes. Give the token's user that right in Mealie, or set **Record the meal** to **Never**. |
| Mealie, or something in front of it, answered HTTP 502 | Mealie is stopped or still starting, or failed on that request, which its own logs show. The plugin tries again. |
| Mealie runs only at the root of an address | Not a failure: the path after the address was left out. Mealie cannot be served under a path, so give it a host or a port of its own. |
| AnyList refused the email or password | Sign in at [anylist.com](https://www.anylist.com/) with the same two, then correct them on the plugin's page. A refused password is not sent again for ten minutes, except by **Test**. |
| AnyList answered HTTP 429, or HTTP 500 and above | AnyList asks for a pause, or has trouble of its own. The plugin tries again. |
| AnyList sent an answer the plugin cannot read, or signed in but refused the request | AnyList may have changed how it answers. Update Cook Mode, and if there is no newer one, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose). |
| The address answered with a web page, or sent the request on | Check the address, with Norish's base path if it has one. A login page in front of the app needs an address that goes around it. The token or key is never sent on to another server. With AnyList, something on your network stands in between, such as a filter. |
| This tablet cannot find the server | Android before version 12 cannot resolve `.local` names, so use the IP address. |
| The secure connection failed | Install a private CA in Android, which Kiosk Satellite trusts, or use plain http on the home network. Android 8.1 cannot use a server that only offers TLS 1.3. |
| The recipe server cannot be reached | Check the address from the tablet's own network. |

Opening one recipe can also say it is private and not shared with the token's user. That is about the recipe, not the token. Norish says such a recipe is no longer available, since it answers the same for both.

</details>

<details>
<summary><b>Settings</b>: every one and what it does</summary>

| Group | Setting | What it does |
| --- | --- | --- |
| Recipe server | Recipe app | Tandoor, Norish, Mealie or AnyList. |
| | AnyList account email | With AnyList, the email you sign in with. AnyList has no server address, so that setting is hidden. |
| | Server address | The address you open the app with in a browser. A Norish under a base path keeps it, such as `https://home.example/norish`. Mealie runs only at the root of an address, so a path after it is left out, and Test connection says so. |
| | API token or key | Stored as a Kiosk Satellite secret. The guide above says how to make one. Not shown with AnyList. |
| | AnyList account password | Shown only with AnyList, and stored as a Kiosk Satellite secret. A secret of another app is never sent to AnyList, nor this one to another app. |
| | Test connection | Checks both, and says which app answered and how many recipes it has. |
| Meal plan | Show the meal plan | Turn off if you do not plan meals: the first page then gives its whole width to the recipes and the search, and a recipe being cooked keeps its card above them. The plan is still read, for the **Today's meals** sensor and **Cook today's meal**. |
| | Days of the meal plan | Today and the days after it, 1 to 14. Norish shares only this week and this month, so with it the plan ends at the later of the two, and the first page says so. |
| Cooking | Show the steps | One at a time fills the screen with one step. All on one page lists every step beside the ingredients, and touching a step folds it to its number once it is done. |
| | Size of a step's text | Normal, Large or Extra large. Short steps grow and long ones shrink within it. With every step on one page the words are three quarters of it. |
| | Split long steps | Shows each paragraph of a long step as a step of its own. |
| | Swipe to change steps | Turn off if a splashing hand keeps changing the step. Only for one step at a time, and only in the panel: in Compass a swipe is Compass's. |
| | Record the meal in Tandoor or Mealie | Ask, Always or Never. Tandoor adds the meal to its cook log, and Never also keeps opened recipes out of its recently viewed list. Mealie makes today the recipe's last made day. Not with Norish or AnyList, which keep none. |
| | Language | Auto, English, Slovenščina, Français or Deutsch. Auto follows the tablet's language. The settings page itself stays in English. |
| | Look | Kiosk Satellite, or Warm kitchen for a cream or deep brown ground and a herb green, after Norish's look. The timer card over the dashboard keeps the kiosk's colors. |
| Shopping list | Home Assistant to-do list | Where a button on a recipe's page puts the ingredients. Empty means the recipe app's own list. The guide to the shopping list below says more. |
| | Use the recipe app's shopping list | On by default. A Home Assistant list chosen above is used instead. Off, with none chosen above, there is no button. |
| Timers | Timer sound | Alarm tone, Beeps or Silent. A tablet with no alarm tone beeps. |
| | Sound stream | Which of the tablet's volumes it follows, Alarm or Media. |
| | Ring for at most | The sound stops after this long, 1 to 10 minutes. The timer stays on the screen. |
| | Test the timer sound | Rings for a few seconds and reports the volume, so a silent alarm shows before dinner. |
| | Corner of the timer card | Where the small card sits while the panel is closed, or another app is in front. |
| | Timer card over everything | Also over the screensaver, except a black one until a timer rings, and over Quick Controls and the kiosk's camera views. |
| | Timer card over other apps | On by default, and it shows once Kiosk Satellite may display over other apps. The guide to timers over other apps below says how. |
| | Use the kiosk's timers | Off by default. One list with Kiosk Satellite's own timers, which the kiosk rings. The guide to timers by voice below says how to set it up. |
| Read aloud | Voice | Off, Tablet voice or Home Assistant. |
| | ESPHome node of this kiosk | Only if reading fails. The guide to reading aloud below says what it is. |
| | Read each step by itself | Otherwise only when asked. |
| Screen | Keep the screen on while cooking | Holds the screensaver back while a recipe is up. |
| | Let the screen rest after | How long without a touch before a forgotten recipe lets go, 15 to 240 minutes. |
| | Close the list when the screensaver starts | Only the first page. A recipe being cooked stays. |
| Advanced | Show advanced settings | Shows the row below. |
| | Saved session | Written by the plugin, for a restart. Emptied, it is forgotten at the next restart, unless a change writes it again first, or the save every half hour while a recipe is being cooked, every 65 minutes with Norish 0.25. End cooking and stopping the timers forget it for good. |

</details>

<details>
<summary><b>Gestures and Home Assistant</b>: every action, trigger and sensor</summary>

| Action | What it does |
| --- | --- |
| Open Cook Mode, Close Cook Mode, Toggle Cook Mode | The panel, or the view where it has [a place in Compass](https://github.com/vednolacni/kiosk-satellite-cook-mode#cook-mode-in-compass). Opening wakes the screen and closes the screensaver. |
| Cook today's meal | Goes straight to the next meal planned today, reading the plan first when what it has is more than five minutes old, so a meal changed meanwhile counts. Only Tandoor's meals have a time, so the others count as breakfast at 8:00, lunch at 12:00, dinner at 18:00 and a snack at 21:00. Mealie's other types count as a side right after dinner, a dessert at 19:00 and a drink after the day's meals. An AnyList label counts by such a name in English, and any other comes after the day's meals. A Mealie meal for the whole week is today's meal only when nothing else is planned today. |
| Next step, Previous step | Move through the recipe. With every step on one page Next folds the step at hand, and Previous opens the one before it again. On the first page Next opens today's meal. With the panel closed or under a screensaver, the first one only brings it back. A ringing timer comes first, and the panel comes back after it is cleared. |
| Read step | Reads the current step aloud. |
| Start the step's timer | Starts the first of the step's timers that does not run yet. |
| One more minute | Starts a ringing timer again for a minute, or else adds a minute to the next one to ring. |
| Stop the alarm | Silences ringing timers. A second time clears them. |
| End cooking | Closes the panel and forgets the recipe. Timers keep running. |

Use them in **Gestures > Run a plugin action**, turn on **Show in Quick Controls** for them on the plugin's page, or turn them into Home Assistant buttons there. Gestures can also react to three plugin triggers: **A timer ended**, **Cooking started** and **Cooking finished**.

On a kiosk with users, a role under **Settings > Users & Roles** can leave Quick Controls items and gestures out for the people in it, and Cook Mode's actions go with them. If an action is missing for someone, look at their role first.

The plugin also listens for Kiosk Satellite's stop word, which should silence an alarm the same way. Kiosk Satellite describes it for its own alerts, so that is still to be tried.

With ESPHome entities on, the plugin adds:

| Entity | Shows |
| --- | --- |
| Select **Cook Mode view** | `Open` or `Closed`, and changing it opens or closes the panel. |
| Binary sensors **Cooking**, **Timer ringing** | Whether someone is cooking, and whether an alarm is on show. |
| Sensor **Timers** | How many timers exist. |
| Text sensors **Recipe**, **Step**, **Next timer**, **Next timer ends**, **Today's meals** | The recipe and step being cooked, the next timer with the time it ends, the same as a timestamp for a countdown, and today's meals. |

So an automation can dim the kitchen light when a timer rings, or show today's meals on a dashboard, with no recipe app integration in Home Assistant.

**Kiosk Mode's** exit gesture of several fast taps counts taps anywhere, also on the search keys, so fast typing can trigger it. Its variant that holds the last tap avoids this. The servings and timer buttons repeat while held, so they need no fast taps.

</details>

<details>
<summary><b>Shopping list</b>: a recipe's ingredients in your recipe app or in Home Assistant</summary>

A button beside a recipe's ingredients puts them on a shopping list, for the servings you chose. Tick off what you have, and only the rest goes there.

**On your recipe app's own list,** there is nothing to set up:

| App | How it goes there |
| --- | --- |
| Tandoor | The recipe, with what to buy for it. The token needs the scope `read write`, and its user must not be a guest. A line without a food stays off. |
| Norish | Each ingredient by itself, and from Norish 0.26 on top of the same one waiting there. Norish does not tell what is in your Pantry, so tick that off. |
| Mealie | On top of what waits on the list already. With several lists the button asks which one, and with none it makes one. |
| AnyList | Each food as a new item, even when the list has it already. With several lists the button asks which one. |

To have no button, turn off **Use the recipe app's shopping list** and leave **Home Assistant to-do list** empty.

**On a to-do list in Home Assistant instead,** with any of the recipe apps:

1. On the kiosk, enter Home Assistant's address and a token under **Settings > Home Assistant**, unless they are there already.
2. In Cook Mode's settings, choose the list under **Home Assistant to-do list**.
3. Open a recipe and tap **Add to shopping list**.

Every to-do list that takes new items will do, such as Home Assistant's own Shopping List and Local to-do, Bring! or Todoist. For your recipe app's own list leave the setting empty, even if an integration brings that list into Home Assistant: the direct way knows amounts and units.

A food that several lines name is one item, with its amounts added up. Where a list keeps a description beside each item, the item is the food, such as `flour`, and the description says how much, such as `200 g, sifted`. Elsewhere it is all in one, `200 g flour, sifted`.

**Good to know:**

- What Tandoor or Mealie has as on hand stays off any list, and so do the foods that Tandoor ignores when shopping.
- Once everything is there, the button says **On the shopping list**, for a day or until the kiosk restarts. Another tap asks before it adds it all again. Changing the servings afterwards changes nothing on the list.
- When something does not get there, the panel says so and the plugin's page says why. **Try again** goes on with what is missing. If the answer only came too late, one item may then be there twice, or in Tandoor and Mealie the recipe.

This is new in 0.10.0. So far it has been tried on a tablet with Tandoor, and with the other apps only against stand-ins. If something is wrong on yours, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

</details>

<details>
<summary><b>Timers by voice</b>: one list with the kiosk's own timers</summary>

Kiosk Satellite has timers of its own. They are set by voice or in its **Timers** view, and another kiosk can share its timers too. With **Use the kiosk's timers** on, those and Cook Mode's are one list:

- A timer started in a recipe is also started at the kiosk, under its step's name. So "add 2 minutes to my timer" finds it, and so does "cancel my 20 minute timer".
- A timer set by voice shows in Cook Mode with the others. So does one that another kiosk shares, with that kiosk's name.
- The kiosk rings them all. Pause, plus, minus and **Stop** work from either side.

**To set it up:**

1. On the kiosk, turn on Voice Satellite. Home Assistant holds the kiosk's timers, so without it Cook Mode goes on with its own.
2. Under **Settings > Timers** on the kiosk, set **Show timers as** to **Audio only**. Otherwise the kiosk's full screen view covers the recipe when a timer starts, nears its end and ends.
3. In Cook Mode's settings, turn on **Use the kiosk's timers**, under **Timers**.
4. Start a timer of a minute and let it ring. The sound is now the kiosk's, with **Timer sound** and **Timer sound volume** under **Settings > Timers > When a timer ends**. With **Mute timer alerts** on nothing is heard, and Cook Mode cannot tell.

**When the kiosk does not ring,** Cook Mode does, a few seconds later and with its own sound. It counts every timer by itself, so dinner does not depend on Home Assistant: not when that is away, when it restarts and forgets its timers, or when the kiosk's timers are turned off. In rare cases both ring.

**What else changes:**

- The first **Stop the alarm** from a clap or a gesture ends the kiosk's ring at once. The timer stays on show in Cook Mode until the second one.
- The trigger **A timer ended** and the timers' sensors count every timer the kiosk shows, not only the ones from a recipe.
- For ten minutes after the kiosk was without Home Assistant, however briefly, cancel an older timer in Cook Mode and not by voice. Cook Mode cannot tell then whether someone cancelled it or Home Assistant forgot it, so it keeps the timer and rings.
- Reloading the kiosk's ESPHome device in Home Assistant cancels its timers, and with them the ones in Cook Mode.
- Turned off again, the setting leaves in Cook Mode what was started there, and the rest at the kiosk.

This is new in 0.9.0 and has yet to be tried on a tablet. If a timer on yours rings twice, late or not at all, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

</details>

<details>
<summary><b>Timers over other apps</b>: the timer card on top of a video or any other app</summary>

Once a timer runs you can leave Kiosk Satellite for another app, such as a video. The timer card stays on top of it and turns red with **Stop** when a timer rings. A tap on the card goes back to Kiosk Satellite, with Cook Mode open.

**To set it up,** open Cook Mode's page in the Plugin Manager. Under **Required system permissions**, grant **Display over other apps**.

**Good to know:**

- The card is there for as long as there is a timer. It is where **Corner of the timer card** puts it, and **Timer card over other apps** turns it off.
- In Lockdown Mode it does not show. Android's own Settings and some payment screens hide it too. The timer rings all the same.
- A remote cannot reach the card. The **Stop the alarm** action works there as well, from a gesture or Home Assistant.
- Cook Mode does not know which app is under the card.

This has yet to be tried on a tablet. If the card does not show on yours, or a tap does not go back, [open an issue](https://github.com/vednolacni/kiosk-satellite-cook-mode/issues/new/choose).

</details>

<details>
<summary><b>Reading aloud</b>: the tablet's voice or Home Assistant's</summary>

The **Voice** that reads a step is the tablet's or Home Assistant's.

**Tablet voice** uses Android's text-to-speech. Not every tablet has one, few speak Slovenian, and Kiosk Satellite's permissions may keep it from working on Android 11 or newer. The plugin's page says when it cannot speak.

**Home Assistant** calls the kiosk's own action, `esphome.<node>_announce`, with the card turned off. The engine and voice are the ones under **Settings > ESPHome > Announcements** on the kiosk. The plugin works out the node from the device's name, so a kiosk called Letna Kuhinja is `ks_letna_kuhinja`. If yours is named otherwise, copy the middle of the action's name into **ESPHome node of this kiosk**. A node has only letters, digits and underscores; anything else is ignored, and the node is worked out from the name again. The plugin never tries the bare name without `ks_`, which could be another ESPHome device.

</details>

<details>
<summary><b>Installing and updating</b>: by hand, from a ZIP, and when a new release comes</summary>

**Installing by hand:**

1. Open **Settings > Plugin Manager** in Kiosk Satellite and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste `https://github.com/vednolacni/kiosk-satellite-cook-mode` and choose **Preview**.
3. Review the plugin and choose **Trust and install**.

The **Install in Kiosk Satellite** button does the same in your kiosk's remote admin, which must be on, under **Settings > Device > Remote Administration** on the kiosk.

**Installing from a ZIP:** each [release](https://github.com/vednolacni/kiosk-satellite-cook-mode/releases/latest) also has the ZIP, for **Plugin Manager > Developer Tools > Install from ZIP**. A ZIP from a [**Build** run on `main`](https://github.com/vednolacni/kiosk-satellite-cook-mode/actions/workflows/ci.yml?query=branch%3Amain+event%3Apush) is what comes next, never one from a run for a pull request.

**Updates:** Kiosk Satellite looks for a new release every 12 hours and then shows **New version** on Cook Mode's row in the Plugin Manager. The check for updates button there looks at once. Nothing installs until you have read what is new and chosen **Trust and update**, and your settings stay. A Cook Mode installed from a ZIP is not checked for updates, until you install it from GitHub as above. A ZIP cannot replace one installed from GitHub: uninstall that first, which also removes its settings.

**An older Kiosk Satellite:** 2026.12.46 is needed since the timer card shows over other apps. An older one refuses the update and keeps running the Cook Mode it has. It may only say **Unsupported plugin capability**, in its own language, and not which version it needs. Update Kiosk Satellite first, then Cook Mode.

</details>

## Where data goes

Cook Mode talks to your own recipe server, with your token or key, or to AnyList, with your email and password, and loads the pictures from wherever your recipe app keeps them. Home Assistant gets the steps and ingredients that are read aloud only if you choose its voice, the recipe and the step only if you turn ESPHome entities on, the timers only with those or with **Use the kiosk's timers**, and the ingredients to buy only when you put them on one of its lists. Nothing goes anywhere else, and there is no telemetry.

<details>
<summary><b>What goes where, exactly</b></summary>

- **Your recipe server.** The plugin calls the address in **Server address** with your token or key, to read the meal plan and recipes and, unless **Record the meal in Tandoor or Mealie** is **Never**, to record with Tandoor what you opened and cooked, and with Mealie the day a recipe was last made. Mealie passes that on to the household's notifiers and webhooks, as it does when the day is set in its own app, so a notifier or an automation listening for it hears of each meal recorded here. When you put a recipe on the app's own shopping list, the plugin sends what goes there, and nothing before that. With Mealie it makes a list when there is none, and Mealie passes both on in the same way. Norish's health check and Mealie's version, which Test connection asks first, get no key or token. The token or key never goes to any other host: a redirect to another host is not followed, nor to another port unless it goes from http up to https on the same host, nor from https back to http, and a next-page link from another host is rewritten to your server. With Fleet Management, Kiosk Satellite copies it to other kiosks only if a profile includes **Plugin secrets**. Plugin settings are not part of a configuration export, so a replaced tablet needs it again.
- **AnyList.** With AnyList the plugin signs in at `www.anylist.com` with your email and password, over https, and keeps the password as a Kiosk Satellite secret and the tokens AnyList sends back only in memory. It then asks for the account's data, reads the recipes, the meal plan and the names of your shopping lists from it, and keeps those for a minute. When you put a recipe on a shopping list, it sends each food there as a new item. Nothing else is written to the account. A password AnyList refuses is not sent again for ten minutes, except by Test connection. Its pictures load from `photos.anylist.com`, which are public, so nothing goes with them, and the password and tokens go to no other host.
- **Pictures.** They load from wherever the app says they are, which can be S3 storage if you set that up in Tandoor. Each is fetched once and kept in a folder of Kiosk Satellite's cache on the tablet, at most 48 MB unless the pictures the panel shows take more, which Android may empty. Tandoor's signed S3 links change with every answer, so those are fetched each time and not kept. One the server says does not exist is not asked for again for a quarter of an hour, and one the tablet cannot show, such as AVIF before Android 12 or one over 8 MB, not until the plugin starts again. Tandoor's media is public, so the token is not sent with them. Norish's pictures need the key, so it goes with the pictures on your Norish server, under its base path, and with no others. While Norish has asked the plugin to wait, the pictures the tablet does not have yet wait too. Mealie's pictures are public, so the token is not sent with them. A replaced picture in Mealie keeps its address, so the plugin names each one by the key Mealie gives it, after a `#` that never reaches the server, and fetches a new picture once more. The photos in a Mealie step are files of a recipe on your Mealie server, and only those are fetched, whatever address the step's words give for them: a picture a step links from anywhere else is neither fetched nor shown. They are named by when the recipe was last saved, after the same `#`, so they are fetched again after the recipe changes.
- **Home Assistant.** Only with the Home Assistant voice: the text of a step or the ingredient list goes through Kiosk Satellite's own connection to the kiosk's announce action, and on to whichever text-to-speech engine you chose, which may be a cloud service. The plugin never sees your Home Assistant token.
- **A to-do list in Home Assistant.** With one chosen, a tap on **Add to shopping list** sends the ingredients to it, one at a time and through Kiosk Satellite's own connection, and on to whatever keeps the list, which may be a cloud service such as Bring!. Before that the plugin asks Kiosk Satellite what the list can do. It does not read what is on it. What went to a list, this one or your recipe app's, is kept in memory for a day and not on the tablet.
- **ESPHome entities.** With them on, the recipe, the step, the timers and today's meals go to Home Assistant.
- **The kiosk's timers.** With **Use the kiosk's timers** on, the name and length of each timer started here, such as "Step 3 · 20 minutes", go to Home Assistant, which holds the kiosk's timers, and to the kiosks that this one shares its timers with.
- **Cards on a native dashboard.** What the cards show goes to Kiosk Satellite on the same tablet: the meals of the days ahead, the recipe and step being cooked and the timers. Kiosk Satellite keeps it only while the plugin runs. A meal's picture is loaded by Kiosk Satellite itself, from the address the recipe app gave, with no token or key sent along. An address that needs the key, as Norish's do, is never given to a card.
- **The tablet.** With the tablet voice, Android's text-to-speech engine reads the step. Which engine that is, and what it does with the text, is up to the tablet. The **Saved session** setting holds the recipe's id and name, the servings, the step and the timers, in Kiosk Satellite's settings. It never holds the token. It is stored as a secret, so Fleet Management leaves it out unless a profile includes **Plugin secrets**. With Plugin secrets the leader's value replaces each follower's, so a follower's session does not survive a restart and every step syncs the fleet: keep Cook Mode out of such a profile, or turn Plugin secrets off in it and type the token on each kiosk.
- Nothing is sent anywhere else, and there is no telemetry.

</details>

## Contributing

Reports, translations and pull requests are welcome. [CONTRIBUTING.md](CONTRIBUTING.md) says how to report a problem, how to send a change and how to add a language, and [CHANGELOG.md](CHANGELOG.md) what each release changed. KitchenOwl and Grocy fit the same design too: see [docs/DESIGN.md](docs/DESIGN.md).

<details>
<summary><b>How it is built, tested and released</b></summary>

The plugin is built from the [Kiosk Satellite plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins). `sdk/` and `tools/` are the template's, unchanged except for the test list in `tools/test.py`. `sdk/` is the template's of January 2027, at its commit `bf88a65`, which has the overlays over other apps. `tools/` are the ones the plugin started from.

| Path | What it holds |
| --- | --- |
| `src/io/github/vednolacni/cookmode/` | `CookModePlugin` is the entry class. `Cook` is the controller, with no Android in it. `RecipeSource` is what a recipe app must offer, and `TandoorSource`, `NorishSource`, `MealieSource` and `AnyListSource` are the four so far. `AndroidUi`, `CookView` and the `*Screen` classes are the views. |
| `assets/cards/`, `assets/templates/` | The templates of the three cards for native dashboards, which Kiosk Satellite draws, and the Kitchen dashboard to start from. `CardData` makes what the cards read. |
| `tests/io/github/vednolacni/cookmode/` | Tests that run without a device, including against local HTTP servers that answer like Tandoor, Norish, Mealie and AnyList, for Mealie one like v2.3, v3.0 and v3.31. Nothing here can draw a card, so `ManifestTest` reads each template by name against what the plugin publishes. |
| `tests-views/` | The real views under Robolectric, with real drawing, touched the way a finger touches them through the whole of cooking, on the screens the kiosks have, down to Android 8.1. The **Views** workflow saves a screenshot of every page. |
| `docs/DESIGN.md` | How it fits together, what a real cook mode needs, how other recipe apps map, and what comes next. |

It has also been tried by hand on three different kiosk tablets, with self-hosted Tandoor, Norish 0.25 and a current Mealie, from the meal plan and the list of recipes through every step of one to its last page. Of the cards, **Meal plan** and **Cooking now** have been seen on kiosk tablets, and the shopping list has been tried on one with Tandoor. **Cooking timers**, the view in Compass, one list with the kiosk's timers, the shopping lists of the other apps and Mealie's cookbooks have not yet. AnyList was tried on a kiosk tablet with a real account by [jbergler](https://github.com/jbergler), who wrote it.

**Build**, with Python 3, JDK 18 or newer and an Android SDK with `platforms;android-35` and `build-tools;35.0.0`:

```sh
python3 tools/test.py
python3 tools/build.py --android-platform 35
```

Without a local Android SDK, push to `main` or run **Build** by hand on your branch (Actions > Build > Run workflow). The run holds the ZIP as an artifact. A push to another branch starts no Build, and a pull request's run has no ZIP.

**Release:** raise `version` in `kiosk-satellite-plugin.json`, add the release to [CHANGELOG.md](CHANGELOG.md), then publish a GitHub release with the tag `v` and that version, such as `v0.1.0`. The **Release** workflow builds it and attaches the manifest, the ZIP and its checksum.

</details>

## Credits

Built for [Kiosk Satellite](https://github.com/jxlarrea/kiosk-satellite), the kiosk app by [@jxlarrea](https://github.com/jxlarrea), whose plugin SDK, overlays and theme give Cook Mode a native look. It started from the [Kiosk Satellite plugin template](https://github.com/jxlarrea/kiosk-satellite-plugins). French, and the reading of times in French recipes, are by [@amiel-35](https://github.com/amiel-35), who also had the idea of one list with the kiosk's timers and wrote its first version. German is by [@andreasbrett](https://github.com/andreasbrett), and AnyList by [@jbergler](https://github.com/jbergler).

The cooking view takes ideas from [Norish](https://norish.dev/), but no code. `NorishSource` is written from Norish's API docs and its source, read only to learn how its API answers, and no Norish code is in the plugin. `MealieSource` is written from Mealie's OpenAPI description and documentation, and no Mealie code is in the plugin either. `AnyListSource` is written from what community projects have learned about AnyList's API, with nothing of theirs in it.

The food photos in the screenshots are from Wikimedia Commons, under CC0 or in the public domain. [SOURCES.md](tests-views/src/test/resources/food/SOURCES.md) names each photo and who took it.

## License

[Apache-2.0](LICENSE). The icon is this project's own. Not affiliated with Kiosk Satellite, Tandoor Recipes, Norish, Mealie, AnyList or any other recipe app.
