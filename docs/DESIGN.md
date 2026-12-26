# Cook Mode design

## What it is for

A recipe app's own web page is a poor thing to cook from on a wall tablet. It shows everything at once in small type, sleeps while the pot boils, and knows nothing of the tablet. Cook Mode keeps the recipe app as the server and does the cooking itself: its own screens, timers, sound, voice and screen hold, in a plugin that talks to the app's REST API.

## What a real cook mode needs

Each row is something cooks run into at the stove, and how the plugin answers it.

| The need | In the plugin |
| --- | --- |
| Find today's meal without searching | Today's meals first, one tap away, and **Cook today's meal** without a tap |
| Cook with no meal plan at all | Every recipe with search on the same page |
| Search on a kiosk with no keyboard | The plugin's own keys, laid out for the panel's language, with its accented letters |
| Find one recipe among hundreds | With Mealie, a chip for each of the household's cookbooks, and a search that shows the recipes with every word in their name first |
| Read it from across the kitchen | One step at a time, the text filling the room the step leaves. A timer chip cannot wrap, so one wider than its line takes the text below the chosen smallest size, down to 20 sp, rather than be cut off |
| Have the whole method in view, and measure as it goes | A setting puts every step on one page beside the ingredients. A touch folds a step to its number, as done, and another opens it again. The first step not folded is the one at hand |
| Know where you are | Step count, a progress line, the steps around it in smaller, quieter type, "Ready around 18:30" |
| Move with dirty hands | Big fixed Next button, swipes in any direction, gestures and claps through KS |
| One press that lands twice | Steps move at most once in 350 ms, and a timer chip starts once. For 350 ms nothing takes a touch after a page, a question, the timer sheet or its rows or the strip have come or gone, or after the keys have gone, or after a step in the list of them all has folded or opened. Keys coming up start no such wait, except on a short screen, where the date makes way and the page moves under the finger. Neither does an alarm, which takes the first touch once any wait already running has ended |
| Enough for four, not two | Servings rescale ingredient amounts and the amounts inside the steps |
| A number typed into a step | It does not scale, so the step says for how many servings its words were written |
| Not be surprised at step 3 | Chips before starting: overnight, long waits, the oven's temperature |
| Not forget an ingredient | Tick-off circles, with the step's own ingredients under it and the whole list beside it |
| Buy what is missing | One tap puts the ingredients on a shopping list, for the servings chosen and without what is ticked off or in the house. A second tap asks first |
| Timers without typing | Durations in the text are chips to tap, plus presets |
| Several things at once | Up to six timers, named by their step, with pause and plus or minus a minute |
| Timers by voice | With a setting on, one list with the kiosk's own timers, and the kiosk rings them. The ones here still count and ring by themselves when it does not |
| Hear the timer | The alarm tone or beeps, on the alarm or media stream, a test button, a warning when the volume is at zero, and each new ring gets its full time of sound |
| A false clap | A step, read or stop command only silences a ringing timer. It stays on show until a second command or a touch. One more minute starts it again for a minute, and it rings again after that |
| A little longer | "+1 min" on the alarm, and as a command |
| Not touch the screen to read | Read-aloud, on request or by itself at each step, with no card over the step |
| A screen that stays on | The screensaver held back while a recipe is up, an idle limit for a forgotten one |
| Leave and come back | The place and the timers stay until End cooking, and a small card shows them meanwhile |
| The kiosk restarts mid-braise | The step comes back from a setting, unless the kiosk stayed off for about 12 hours, and the timers however long it was off. A timer that ended less than half an hour ago rings, also one that was ringing, and the plugin's page mentions an older one. If the server is not up or not ready yet, a card and the first page hold the place, and its recipe is asked for again every minute |
| Not lose a place by accident | Opening another recipe, or ending one past its first step, asks first, and the first one comes back if the other cannot be read |
| Close the last page | The meal is ready, so that ends cooking. Only a timer's card stays |
| Imported recipes with one huge step | Long steps split into paragraphs |
| Record what was cooked | Tandoor's cook log, or Mealie's last made day, asked, always or never. Norish and AnyList keep none |

Worth adding later is in [What comes next](#what-comes-next).

## How it fits together

```
 KS callbacks       taps, swipes         answers from the server
 (plugin worker)    (main thread)        (network threads)
       \                 |                   /
        v                v                  v
     +------------------------------------------+
     | Cook: the controller. One lock, no       |
     | Android, no network while it is held.    |
     +------------------------------------------+
        |              |                 |
        v              v                 v
   Timers, Awake,   Ui: AndroidUi,    RecipeSource:
   KioskTimers,     CookView, screens TandoorSource,
   Shopping,                          NorishSource,
   Pages, StepText                    MealieSource,
                                      AnyListSource
```

- **`Cook`** owns all state. Every way in holds its lock, and nothing holds it across a network call. Answers carry a generation number, so a late answer to an old question is dropped.
- **`Model`** is what the views show, worked out by the controller, so the views only lay it out.
- **`Screen`** classes stay while their page does and change in place. Rebuilding under a finger would swallow its tap, so only the words change when a step does, and a held plus button keeps working. The first page stays across visits, so coming back is instant and the lists are where they were. More of the same recipes only adds rows, and an answer with nothing new changes nothing.
- **`StepScreen` and `MethodScreen`** are the two ways to cook: a step with the screen to itself, and every step on one page. What must not differ is shared: `CookingFrame` has the recipe, the progress and the tools around the steps, and `StepWords` their words with the timers in them. On a screen that stands up and is narrower than 500 dp, as a phone's, Next stands under the tools in both.
- **Folded steps** are kept by `Cook`, and the page at hand follows from them: the first one not folded, or the last when they all are. So a step done ahead of its turn moves nothing, and the sensors, the cards, reading aloud and the commands go by the same page in both layouts. Next folds the page at hand, and Back opens the one before it. The folds are not in the snapshot, which has no room for them: after a restart, as after a change of the setting, every page before the one at hand is folded. A row hands the controller its step and not a number, so a touch that was on its way while the steps were split otherwise lands on none of the new ones. A timer started in the list belongs to the step it stands in, and one from the sheet to none, since it can be for any of them. What it keeps is the recipe's own step and the part of it, not the page's number, which changes when long steps are split or put together.
- **`RecipeSource`** is the only thing that knows a recipe app. Everything past it uses `Recipe`, `Planned` and `Summary`. A recipe's ingredients sit in its steps, as Tandoor keeps them, or in a list of its own, as Norish and Mealie do, whose steps then hold their share of its lines. What only some apps have, such as cookbooks and shopping lists, is a method that says there is none until a source has something to say. `Strings` names the chosen app in what the views say.
- **`Snapshot`** is what a restart must not lose, in one setting of at most 512 characters. Labels shorten, then the timers' recipes go, which only keep a step's timer from starting twice, and then what the kiosk's timers are known by, together with the furthest timers. Tandoor's ids are numbers and sit in each timer. Longer ones, such as the 36 characters of Norish's and Mealie's, are written once, so six timers fit. It names its device, because fleet sync can copy it to another kiosk. It is a `secret` setting, because a plain one would count as a change to a synced plugin at every step. That holds unless a profile includes Plugin secrets, where the leader's value also replaces a follower's. It is written again every half hour, or 65 minutes with Norish 0.25, while a recipe is being cooked, so its time says when the kiosk was last up, not when a step last changed.
- **`KioskTimers`** keeps the timers here and the kiosk's own as one, with **Use the kiosk's timers** on. [The kiosk's timers](#the-kiosks-timers) has its rules.
- **`Shopping`** takes a recipe's ingredients to a to-do list in Home Assistant or to the recipe app's own list. [The shopping list](#the-shopping-list) has its rules.
- **The kiosk view** is a second `CookView`, which Kiosk Satellite builds in its own full-screen view for Compass, Quick Controls, gestures and `ks://view` links. Both views show the controller's one model, so a step taken in one is the step in the other. `Cook` counts the panel as on screen while either shows or is on its way, and the header, its tabs and its Timers come from the same model through `Ui.viewHeader`. In the view the pages leave out their close button, since KS's header has one, and the header's back goes where the page's own back goes.
- Everything except the views runs on a plain JVM, so most tests need no device. `tools/test.py` still needs an installed Android platform to compile against. The views have their own tests under Robolectric.

### Kiosk Satellite's rules, and what they shaped

| The rule | What follows |
| --- | --- |
| Creating an overlay takes seconds on a slow tablet | One long-lived full-screen overlay whose pages swap, and a small dock for while it is closed |
| A resized wrapped overlay can show stale frames | The dock keeps one size |
| An exception in a listener, in `onDraw` or `onTouchEvent`, or on a plugin thread ends the app | Listeners and posted view tasks go through `Parts.guard`, the controller's posted tasks catch what the host throws, and network tasks catch everything. So does `guard`: half a page, left by running out of memory, is better than a kiosk that has gone |
| An exception in a callback disables the plugin | After the start, `CookModePlugin` turns one into a status |
| A callback has three seconds | Network work runs on the plugin's own threads |
| KS's typeface at weight 600, built from Rubik's variable axis, can draw wider than Android measures it, and TextView cuts text off at the measured edge | Pills carry a shadow that shows nothing, which moves that edge into their padding, so a long label keeps its last letter |
| Host calls throw once the session ends, and commands throw with 8 pending, which a slow Home Assistant can reach | Tasks on the main thread catch that, and a command nothing waits for is sent best effort, so a ring never depends on one |
| A plugin may start twenty calls a second, KS's commands and calls to Home Assistant together | Shopping sends one item, waits for the answer and 80 ms more, and tries one that KS refuses again a second later |
| Android refuses to draw a bitmap over 100 MB, with an exception in the draw pass | `Images` samples a picture by its pixels as well as its width |
| A plugin has no storage of its own | `Images` keeps pictures in a folder of the cache of the context the first view brings, at most 48 MB, by a hash of their address, so Norish's key pays for each once. A picture asked for within the hour is not removed to make room, so a long list does not fetch itself again at every opening, and the first count after a start removes nothing within the size. Signed links are not kept, and one size waits for another's download of the same picture |
| Home Assistant turns a state over 255 characters into `unknown` | Text sensors stop at 255 |
| Before 2026.11.1 a kiosk refuses to announce while it announces, with no way to stop it | The newest text waits and is tried every 1.5 seconds for two minutes, and the plugin's page says if it gives up. From 2026.11.1 the stop action and taking over do the job |
| Plugin views sit under the screensaver, and plugins cannot pass `hold` to a page | `Awake` reports activity before each deadline, and leaves alone a screensaver that was asked for |
| A tablet with no battery can start with its clock far behind, and learn the time later | A timer started here also counts on a clock nobody can set, so setting the wall clock does not move it. One from before a restart waits for the clock to be set, and then rings or is only mentioned, by how long ago it ended |
| Back closes an overlay | The pages have their own back buttons, and reopening returns to the same place. On the last page that ends cooking |
| KS before 2026.12.29 refuses a manifest with views, and the Community Plugins check asks for 2026.12.29 with `view` | `minAppVersion` is 2026.12.29. An older KS reads the capabilities before the version, so all it says is "Unsupported plugin capability", and the README has those words. `registerView` is still tried, and the window alone stays where it throws |
| Compass takes a sideways swipe for itself, and hands a drag to a ScrollView, ListView or RecyclerView only at its edge | In the view a swipe does not change the step: Next and the arrows do. The timers' strip scrolls sideways, which Compass does not know, so it claims its sideways drags with `claimTouch` |
| KS draws the view's header, of a height it does not say before the first layout | The first page is laid out for the screen less 56 dp, and once more when the first layout differs by 48 dp or more, as under a header whose tabs drop to a second row |
| `setHeader` throws at a trail over 40 characters, and an exception out of a view's callbacks turns the plugin off, timers and all | The header shortens a recipe's name to 40, and a header KS refuses is only logged |
| KS empties a view's header each time it shows the view, and says nothing when it draws a screen under 640 dp wide its own way: there the header's only action floats over the bottom right of the page | The header goes to KS again at every showing and every change of the layout, and on a narrow screen without **Timers**, which would lie over Next step. The pages with the steps have a button of their own for them |
| Only KS knows whether the view has a place in Compass that the active user may go to, since 2026.12.30, and it says nothing when that changes | `getPluginViews` is asked at every opening, as told below |
| Compass goes back to its center after 5 minutes without a touch, by **Return to center**, and nothing a plugin may call counts as a touch | The README says what to set. The dock comes with the center, and a tap on it brings the step back |
| A plugin view's back, tabs and close are KS's | The pages leave out their close button in the view. Back asks the page first, and on the first page lets KS close the view |
| Several fast taps anywhere are Kiosk Mode's exit gesture | Plus and minus repeat while held instead of asking for fast taps. Typing on the keys is the one exception, which the README notes |
| A kiosk may have no keyboard, and one resizes the overlay | The search draws its own keys |
| A `Context` exists only in `OverlayFactory.create` | Beeps need none, and the alarm tone and the tablet voice use the one the first view brought |
| `assist_satellite.announce` shows a card, and the kiosk's action can leave it out | Home Assistant's voice goes through `esphome.<node>_announce` with `audio_only` |
| KS has had timers for plugins since 2026.12.11, but only with Voice Satellite on, and it is Home Assistant that holds them, in memory | The timers here count and ring by themselves. A setting makes the kiosk's their bell |
| The SDK has no sound or speech | The plugin has its own |

### The look

Every color is a KS role, so each choice holds in Kiosk Satellite's colors and in Warm kitchen's, dark and light. The dock keeps KS's. Text reads at 4.5:1 on its ground, or 3:1 when it is large, which the views tests check on every page in all four. The same check fails where one of the panel's own words is cut short, and the tests walk through the pages in every language. Warm kitchen passes as it is. A few ideas came from Norish's look, taken only where they work in both looks, on a 480 dp tall screen and upright:

| The idea | In the plugin |
| --- | --- |
| A large rounded photo on a recipe | KS's card radius. Beside the ingredients it takes 32% of the height, at most 280 dp, and a short or narrow screen keeps 24%, at most 240 dp |
| Photos at the top of the grid's cells | From edge to edge, cut by the cell's rounded corners |
| A step's own photo | Whole and never cut, since what a crop loses may be what the step is about. `PhotoGrid` puts it where a four-by-three photo comes out larger: beside the words in five elevenths of the width, which is a tablet lying down, also with the ingredients open on a wide one, or under them in half the height, which is one standing up. Two to six share that room in the grid that shows them largest. A step that is only its photo gives it the words' room. Nothing to tap, and a swipe over it moves on. In the list of every step they stand in rows under the words and start where those do, at most 220 dp or 35% of the screen high. Only those of open steps, on the screen and a screenful around it, are in memory there, so a long recipe with a photo in every step does not fill an old tablet |
| Every step on one page | Only the step at hand has the teal number and a ground of its own, surfaceContainerHigh. A folded one is a check mark and its name in onSurfaceVariant. The words are three quarters of the chosen size, so that several steps are in view, and smaller only where a timer chip is wider than its line, down to 14 sp. The ingredients take 38% of the width, between 280 and 400 dp, and below 720 dp of width they take the steps' place instead. Where some of a recipe's typed numbers scale and others do not, each step says so of its own, and otherwise one line above them says it for all |
| The step's number at a glance | A teal circle in the header. White on KS's teal is 4.37:1, so the digits are 19 sp bold, which needs 3:1 |
| Units apart from amounts | In secondary, KS's teal lifted for text, where it reads at 4.5:1. On the card beside the steps in KS's dark colors it reads at 4.22:1, so there they stay onSurfaceVariant |
| A rounded progress bar | 6 dp, primary on surfaceContainerHighest. In KS's dark colors that is 2.67:1, so the step count under it says the same in words |
| The search field's input look | KS's own: white with an outlineVariant hairline in the light theme, its tonal fill with the same hairline in the dark one |

Rows and cards stay borderless, as KS draws them, and no text goes over a photo.

In the kiosk view the pages stand on `groundColor()`, the ground of KS's own views such as Calendar and To-do, which in the dark theme is surfaceContainerLowest rather than surface. Warm kitchen keeps its cream and its dark brown there too. The views tests check the view's text at 4.5:1 in all four, as they do the window's.

### The view in Compass

The view comes in by Kiosk Satellite's own ways: a slot in the Compass layout, its Quick Controls tile, a gesture, and `ks://view/cook-mode/cook`. `ks://view/cook-mode/cook/cooking` goes to the step being cooked and `.../meal/ID` to a planned meal, as `openCookMode`'s links do. When the view is already on screen, a command acts in it and the window stays closed, so the cook never has both.

Everything else goes through `Cook.open()`: the actions, the cards' links and the dock. The window belongs to the dashboard, so it comes up under KS's own screens when it is opened from Quick Controls or from one of KS's views. The view does not, so with a place in Compass it is the view that comes:

1. `getPluginViews` says whether the view has such a place, in `inCompass`, which a KS before 2026.12.30 leaves out. It is asked each time, because KS has no event for a changed layout, and an old answer would send the first tap after a change to the wrong place.
2. With a place, `openPluginView` has KS slide Compass to it. KS says yes before the view is there, so the opening ends at the view's `onShow` and not at that answer.
3. Without one, when KS refuses, as in Lockdown Mode, or when the view is not there after five seconds, the window opens as it always did. A view that comes later still takes the window's place.

Meanwhile the panel counts as on screen. A link's meal starts to load at once, a second command waits for the same panel instead of asking for another, and a step does not move while nobody can see it. A close or End cooking in between takes back what has not come yet, and closes the view if it comes all the same. Each opening has a number, so an answer to one that was taken back does not decide for the next. The dock stays until something is sure to open.

A view with no place in Compass would open over the screen at hand, and could do that for the actions too. The window stays there, since it needs no **Plugin views** for the role, turns the steps by a swipe, and is what has been in use so far. Nothing of the view has been tried on a tablet yet.

Swiped away in Compass, the view is hidden and the dock comes back with what is cooking. Coming back finds the same page. The tabs show only while a recipe is being cooked: today's meals, or the recipes when the plan is off, and the step. Timers is an action in the header, which opens the sheet.

### The screen hold

`Awake` is held while the main view shows anything but the first page, while a timer rings, or while a KS page opened from here may be up. It calls `postponeScreensaver` 15 seconds before each deadline KS announces, or halfway to a near one, with a beat every 30 seconds for a deadline it has not heard of. The margin is wide because the command crosses a main thread that a slow view can stall.

`postponeScreensaver` also dismisses a screensaver that is up, so during one the beats wait: one that starts during a hold was asked for, by a schedule, a gesture or Now Playing. The exception is one that starts within 10 seconds of the deadline, which means a beat came too late. It gets one postpone, and a second such start within two minutes is left alone.

With nobody touching the tablet for **Let the screen rest after**, the hold ends, also for a ringing timer, whose sound has stopped long before. A new ring starts that wait over, and the next touch or action holds again.

### The kiosk's timers

With **Use the kiosk's timers** on, a timer started here is also started at the kiosk, every timer the kiosk shows is in the list, and the kiosk rings. Two alarms are a nuisance and none is a burnt dinner, so where it is not clear what became of the kiosk's timer, the one here goes on.

- **The one here is no picture of the kiosk's.** It runs from the tap on and keeps its own end. If the kiosk has not rung five seconds after that end, it rings here. One that rings here does until someone stops it here.
- **Finding the kiosk's.** `startTimer` does not say which timer it started. It is the first one with an id not seen before, of the same name and length, within a minute. A refusal that says for sure that none comes ends the wait, and KS's time limit does not: a slow Home Assistant still starts it. If the one here is over by then, the kiosk's is cancelled as soon as it shows up.
- **What changes here goes there, one change at a time.** `setTimerRemaining` makes KS send Home Assistant the difference to what KS last heard, so a second one on the heels of the first adds up. The next waits for the first to come back, and after three tries the kiosk's timer is given up and cancelled. While Home Assistant is away a change would be lost without a word, so it waits.
- **What changes there comes here,** unless something was changed here that has not arrived there yet, or that can still arrive late.
- **One that goes there goes here,** since someone cancelled it or stopped its ring, unless Home Assistant may have lost it: it is away, it came back less than ten minutes ago and has not shown the timer since, or the kiosk's timers are off. KS drops lost timers just like cancelled ones, some up to nine minutes after a restart. Then the one here goes on, and is joined to the kiosk's again if that comes back.
- **Knowing that Home Assistant went.** KS tells a plugin only through a subscription of its own, so there is one, to an event that is open to every user and hardly ever comes, for as long as the kiosk has a timer of its own.
- **One stop stops them all.** With one ring KS ends every other of the same kiosk. When only one is ended here, the others ring on here.
- **Over a restart** the snapshot has the last eight characters of the id, which are random there, with a plus when the kiosk's was still to follow. KS has its timers back only after it has compared them with Home Assistant's, so until then the one here waits for it.
- **The tablet's clock** can be set, so all waits go by the steady clock, and of what KS says the time left counts, not the end.
- **Another kiosk's timers,** which it shares, can be changed and stopped here, but that kiosk has the last word.

What it cannot know: whether the kiosk's ring is to be heard, since **Mute timer alerts** is not told to plugins, and that Home Assistant forgot the kiosk's timers because its ESPHome entry there was loaded again. That looks like a cancel.

`KioskTimersTest` has a stand-in for KS and Home Assistant that loses, delays and repeats what the real ones do, and spends eight hundred random afternoons with it at every build. `-Dkiosk.runs` and `-Dkiosk.seed` make it more, or a certain one again.

### The shopping list

A button beside the ingredients takes them to a to-do list in Home Assistant, whichever app the recipe is from, or with Mealie to one of its own lists. Somebody chose the list in Home Assistant, while Mealie's is on by itself, so the chosen one comes first. With neither there is no button.

- **What goes:** every line that is not ticked off and not on hand, for the servings on the page. The recipe app says what is on hand, whichever list it is for: Tandoor's `food_onhand`, its `ignore_shopping` for foods nobody buys, and Mealie's list of the households that have a food. When that leaves nothing, the button says so and takes no tap.
- **What went is remembered for a day,** so that nothing is bought twice. It is kept by the recipe, line for line and only in memory. A recipe that was read again has new lines, so a line went when one that says the same did, and of two that say the same each counts for one. Once a line is ticked off or on the list, the button offers the rest. Once they all are on it, a tap asks before it adds them again. More servings after that change nothing on the list, since the plugin cannot take anything off it.
- **Home Assistant gets one item for each food,** with the amounts of one unit added up. A list that takes descriptions, 64 in its `supported_features`, gets the food by its plain name, which is the same from every recipe, and the amount and the notes beside it. Any other gets it all in one text. The amounts are in digits, 1.5 rather than 1½, because the integrations of some recipe apps read them. FragForward's for Tandoor reads a unit only out of the description, which is an option there.
- **The list is looked at first.** Home Assistant passes over a list that is missing or unavailable without a word, so `getHaEntityState` says whether it is there and takes new items. KS opens its connection with the first question, so that is asked up to six times while it is still connecting.
- **One item at a time,** as `todo.add_item` takes them. What went counts as gone at once, so after a failure halfway **Try again** goes on with the rest.
- **Mealie gets the recipe as a whole** and does the sums itself, as told [below](#mealie-as-verified). With several lists the panel asks which one, each time, since the last answer may not be this one's. With none it makes one, named in the panel's language.
- **A failure shows on whichever page is up,** because by then the cook may be at the stove. The banner is short, and the plugin's page says what went wrong with which list.

What it cannot know: whether something that got no answer in time went on the list all the same. It counts as not there, so another try can put one item on it twice, or with Mealie the recipe. That shows on the list, and a missing egg shows only at the stove. Nor does it know what others did on the list since, because it never reads one.

`ShoppingTest` has a stand-in for KS and Home Assistant that is slow, away or refuses, and `MealieTest` has shopping lists as three versions of Mealie keep them.

### Commands

A command comes from a gesture, a clap, a key or Home Assistant, none of which the cook can see land. So:

1. The same command within 700 ms is an echo and is dropped.
2. While a timer rings, a step, read or stop command only silences it. Another one clears it. A touch on the alarm clears it at once. One more minute starts it again for a minute. The panel commands, Cook today's meal and End cooking do what they say and leave the ring alone. A ring of the kiosk cannot be silenced, only ended, so there the first command ends it, and the timer stays on show here, silent, for the second. The stop word KS follows by itself, and tells the plugin that its timer is gone.
3. With the panel closed or under a screensaver, a step command only brings it into view, so nothing moves unseen. Toggle shows it there too, rather than closing what nobody sees.
4. Next means the obvious thing for the page: today's meal, start cooking, or the next step.

### Tandoor, as verified in its source

- `Authorization: Bearer <tda_...>`. A token needs the scope `read write`, and 2.5.0 and 2.5.1 also check `mealplan`.
- 401 and 403 on a read mean the token, except a 403 on one recipe, which means it is private and not shared with the token's user, while the meal plan lists it all the same. A token gone bad answers the same there, so the list, which any good token can read, says which it was. A 404 in JSON means a recipe is gone, and any other 404 comes from something in front of Tandoor, such as a proxy while it starts. A 403 on a write means a token that can only read. A 400 with an HTML body means `ALLOWED_HOSTS`, empty by default from 2.6.1, and with a JSON body whatever it says. Tandoor 2.x answers unknown paths with its page and a 200, so an HTML body is never treated as data, and paths keep their trailing slash.
- `GET /api/meal-plan/?from_date&to_date&page_size=200`. Both bounds filter on `to_date`. 1.5 returns an array, and 2.x pages it.
- `GET /api/recipe/?query&page&page_size&sort_order=-lastviewed` and `GET /api/recipe/{id}/`.
- `instructions_markdown` is HTML whose amounts are `<scalable-number>` and `<plural-name>` tags for the client to scale. 2.6.7 sends raw Markdown, and 2.6.7 and 2.6.8 escape `plural-name` as text. `Instructions` handles all of them.
- A food has `food_onhand` when the household has it and `ignore_shopping` when it never goes on a shopping list. Both keep it off the list in Home Assistant.
- `POST /api/cook-log/ {recipe, servings}` takes decimal servings only from 2.7, so older servers get whole ones. `POST /api/view-log/ {recipe}`.
- `/media/` is public. `GET /api/server-settings/current/` is public and tells the version from 2.0.
- A step's time is in minutes, a header ingredient has its text in `note`, and `step_recipe_data` holds a sub-recipe. A step with nothing else than that is no page of its own, as on Tandoor's own page.

### Norish, as verified in its source

Read at 0.26.1-beta, with 0.26.0 and 0.25.1 where they differ, to learn the contract only. No Norish code is in the plugin.

- `x-api-key: <key>`, 64 letters. A shorter one counts as no key. Its docs also name `Authorization: Bearer`, which 0.26.1 reads as no key, so it is never sent. A key is its user, with no scopes: it can also change recipes, and an admin's key reaches the admin routes.
- Errors are JSON, `{message, code, data: {httpStatus, path}}`. A 401 means no key or a bad one, and also a database or cache that failed during the check, so a 401 asks `/api/v1/health/ready` without the key, and a 503 there is the server's trouble, not the key's. A 404 with `data.path` is a recipe that is gone or that the key's user may not see, which Norish does not tell apart. A 404 without it is a path Norish does not have. Anything not JSON came from something in front of it, and a proxy's 5xx while Norish is stopped counts as no answer, also for Test connection, so a session from before a restart keeps asking every minute. A 401 that asks for a password is a prompt in front of Norish, which asks for none. The JDK leaves out the body of a refused POST, which Android keeps, so an empty 401 to a POST counts as Norish's own, and an empty one to a GET, as from a password prompt in front of it, does not.
- 500 counted requests per key in a fixed hour from the first one, pictures included. Over it a 429 with `Retry-After`, and the source sends nothing with that key until it has passed. Pictures over the limit answer 404 with `no-store`, like a wrong key, which `Images` does not take for a missing picture. During the wait they are not asked for at all, since without the key Norish sends its sign-in page, and neither is anything of Norish's but its two picture routes. The wait runs on a clock that counts while the tablet sleeps. 0.25 has Better Auth's own limiter, whose hour starts again at each allowed request, and refuses a key past it with a wrong key's 401. The source learns 0.25 from its missing `/health/ready` before the first plan read, and the plan is then read every 65 minutes while nobody uses the first page, so the key gets its pause. Cook today's meal reads it first when it is over five minutes old. A refusal of a key that has had an answer, or one that comes while such a wait runs, is taken for the limit: the source waits an hour and says it is its own wait. A refusal right after that wait is the key's, with a word about the limit, and so is one after a restart, when the panel says it may be the limit. Test connection asks through a twin of the running source, which knows all this.
- `/api/v1/health/ready` from 0.26 and `/api/v1/health` in 0.25, with `versions.root`, take no key and are never sent one. A key sent there would be checked and counted.
- `GET /api/v1/planned-recipes/week?include=notes` and `/month?include=notes`: Monday to Sunday and the calendar month in the server's time zone, UTC unless the admin sets `TZ`. There is no other range, so both are read and each meal goes by its own date. Days past the later of the two ends are missing, not empty, and `planReach` lets the first page say where Norish's plan ends, counted from the earlier of the tablet's day and UTC's when the plan was read: the server's day by default, or with `TZ` set to the tablet's zone. Notes, `itemType` and `title` come from 0.26.1, and an item without a type is a recipe. A plan entry has no servings, time or colour of its own. The slots, Breakfast, Lunch, Dinner and Snack, which `Strings` translates, count as 8:00, 12:00, 18:00 and 21:00, so Cook today's meal finds the one that comes next and they keep Norish's order.
- `POST /api/v1/recipes/search {cursor, limit, search, sortMode}`. The cursor is an offset, and `nextCursor` is null on the last page. Words match as prefixes joined by OR, lowercased but not folded, so `ricet` does not find Ričet. The list is `titleAsc`, and recent is `dateDesc`, the newest added, since Norish records no views.
- `GET /api/v1/recipes/{uuid}`, with the id checked against Norish's UUID rule first. Both measuring systems arrive at once, and only the recipe's own `systemUsed` shows. The ingredient list belongs to the recipe, a line starting with `#` is a heading, `amount` is a number or null, and `unit` is an id such as `tablespoon`, or the text as typed. Steps are Markdown, a step starting with `#` is a heading that titles the steps after it, and `stepIngredients` name a line by its `order` in the same system, with the `share` of it the step uses. All of a line that no other step names is the line itself, so ticking it in a step ticks it in the list, and a line several steps name has a copy in each. A unit with no amount, such as a pinch, still shows. Prep and cook are the work, labelled so, and the rest of the total is the wait.
- A unit comes as an id in English, such as `tablespoon`, so `Units` names all 68 in each of the panel's languages, with the forms that language counts in, such as Slovenian's four. An id it does not know shows as Norish sent it.
- Pictures are paths under the server's address, base path included, served by the web app, which wants the key too. Without one it redirects to its login page. Their names come from their content, so an address never changes what it shows.
- No cook log and no view log. `/recipes/{id}` is the recipe's page, and paths take no trailing slash, unlike Tandoor's.

### Mealie, as verified

Learned from Mealie's OpenAPI description, documentation and release notes at v3.31.0, with where earlier versions differ back to v2.3, and from its source where they leave a gap, to learn the contract only. Search by name, cookbooks and shopping lists were read in its source at v2.3.0, v3.0.2 and v3.33.0. No Mealie code is in the plugin. The plan, the recipes and cooking have also been tried on a tablet with a real Mealie. The search by name, the cookbooks and the shopping lists have so far met only a stand-in server that answers like v2.3, v3.0 and v3.31.

- `Authorization: Bearer <token>`, a long-lived token made under the profile's API Tokens and shown once. A token is its user, with no scopes, and there is no limit on requests. A wrong token answers 401 `{"detail": "Could not validate credentials"}` with `WWW-Authenticate: Bearer`, so unlike with Norish that header says nothing of a prompt in front of it, and only a 401 that is not JSON is one. Whatever a server sends back, the token is taken out of every message, and no message names a user or password typed in the address.
- `GET /api/app/about` takes no token and is never sent one. It names the version, such as `v3.31.0`, or `nightly`. Test connection refuses anything before v2.3, which brought servings as numbers after 2.0 brought households, and lets a nightly through. `GET /api/users/self` then checks the token and names the group, whose slug the recipe's page needs: `/g/{groupSlug}/r/{slug}`.
- Mealie runs only at the root of a host, so the source keeps the scheme, host and port. The setting keeps a path that was typed, so Test connection, and an error about the address, say that it was left out.
- Errors are `{"detail": ...}`, where the detail is words, an object with a `message`, such as a gone recipe's "No Entry Found", or a list of what a request got wrong, as a 422 has it. A 401 means the token. A 403 on a write means the user may not change the recipe, which `Strings` says in Mealie's own words, since its tokens cannot be read-only, and on reading a recipe that the user may not open it. A 404 in JSON is a gone recipe on a recipe's route, and elsewhere a route the server does not have, as before 2.0. Anything not JSON came from something in front of Mealie, or from another app at the address, and a 5xx or 404 that is not JSON counts as no answer, as a proxy's while Mealie starts. FastAPI's own unhandled 500 is plain text too, so it counts the same.
- `GET /api/households/mealplans?start_date&end_date&perPage=-1&include_week_entries=true`, always for the token user's household. Dates are plain calendar dates. The `entryType` is breakfast, lunch, dinner, side, snack, drink or dessert, the last three from 3.7, which `Strings` names in each of the panel's languages. They have no time, so they count as 8:00, 12:00, 18:00 and 21:00 for the main three and a snack, a side right after dinner, which keeps the main dish first, a dessert at 19:00 and a drink after the day's meals. An entry with a `title` or `text` and no recipe is a note, and with a recipe both its words go under it. `recipeScale`, from 3.29, multiplies the recipe's servings, or its yield, or one where it says neither. A week's entry, from 3.30, has an `endDate` and shows on each of its days, as Tandoor's long entries do, and older servers ignore the word that asks for them. Such a meal is `spread`, so Cook today's meal takes it only when nothing else is planned that day.
- `GET /api/recipes?page&perPage=24&orderBy=name&orderDirection=asc`, with `search` for words, which Mealie folds, so `ricet` finds Ričet. Recent is `orderBy=lastMade&orderDirection=desc&orderByNullPosition=last`, what the household made last. Mealie takes field names to order by in camelCase only from 2.5, and in snake_case before, so a 400 that says the order_by statement is invalid tries `last_made`, and after that the newest added, `createdAt` and `created_at`. The source keeps what worked. Any other 400 is trouble, not a missing field. The newest added still shows as Recently made, which a supported server never needs, since all of them have a last made in one spelling. `next` and `total_pages` say whether more follow. Recipes come from every household of the group.
- **A search shows the names first.** Mealie takes any one of the words, in the description and the ingredients too, and lists what it finds by name, so a search for chicken soup would begin with whatever has chicken in it. So the same search goes out twice, first with the `queryFilter` `nameNormalized LIKE "%chicken%" AND nameNormalized LIKE "%soup%"` and then with its opposite, `NOT LIKE` and `OR`. Every recipe passes one of the two, so together they are what Mealie finds, each recipe once. The second begins on the last page of the first. The words are lowercased with the marks off their letters, as Mealie keeps `nameNormalized`. A search in quotation marks, with letters outside the Latin ones or with more than ten words goes as it is. A server that answers the filter with 400 or 422 is not asked with one again, and every other trouble is the plain search's to report.
- **Cookbooks** come from `GET /api/households/cookbooks?page=1&perPage=-1`, with those of every household in the group. The panel shows the token's household's, by `position`, or everyone's when it has none. `cookbook=<id>` narrows the list of recipes, a search included. One whose `queryFilterString` is empty holds every recipe and is not named in the request, because Mealie, at least up to v3.0, then drops the filter on the names. A 404 in JSON means that the cookbook is gone. When the cookbooks do not come, the panel only goes without their chips.
- **Shopping lists** are `GET /api/households/shopping/lists`, newest first, whose `name` can be null, and a `POST` there with a `name` makes one. `POST …/lists/{id}/recipe` takes `[{recipeId, recipeIncrementQuantity, recipeIngredients}]`. v2.3.0 does not have it, and takes the same without the id at `…/recipe/{recipeId}`, which later versions still have and mean to drop. A missing place and a missing list both answer 404, so the older place is tried after one, and remembered only once it took a recipe. Mealie multiplies the amounts by `recipeIncrementQuantity`, the servings wanted over the recipe's own, and adds a food to the same one waiting on the list, so asked twice it adds it twice.
- **What stays off a list in Mealie.** Without `recipeIngredients` the whole recipe goes on the list, and only newer versions then leave out what is on hand. So the recipe is read first, and when a line is ticked off, went before or is on hand, the others go along in `recipeIngredients` just as Mealie sent them. A food is on hand when `householdsWithIngredientFood` names the token's household by its slug, or in v2.3.0 when `onHand` says so. The lines of a recipe that a line stands for count too, each for itself, as in Mealie's own dialog. When nothing is left, nothing is sent.
- `GET /api/recipes/{id}`, with the id checked as a UUID first. The list belongs to the recipe. A line's `title` starts a section, and `quantity` null or 0 is none, which is its default, so a quantity with nothing else, such as 2 and "7-spice blend", is an amount. `unit` is its abbreviation when `useAbbreviation` says so, each form falling back to the name, as a unit with only a plural abbreviation has it. Plurals are for more than one, as Mealie writes them, ½ cup and 2 cups, and a food's only without a unit. `referencedRecipe` is named as the food. Units and foods are the household's own words, not translated. The plugin writes amounts itself, with decimal commas and fractions, so `display` names a line only when nothing else does. Before 3.1, `settings.disableAmount` keeps every line as text.
- Steps are `recipeInstructions` in Markdown. A `title` starts a section that names the steps after it, a `summary` follows it after a colon, and a step with only a summary says that. `ingredientReferences` name lines by their `referenceId`. A line one step names is the line itself, so ticking it in the step ticks it in the list, and a line several steps name has a copy in each, as with Norish. `noteReferences` name the recipe's `notes`, whose words follow the step's own. Notes no step names are not shown yet. `durationSeconds`, from 3.30, is the step's own time.
- The times are `prepTimeSeconds`, `performTimeSeconds` and `totalTimeSeconds` from 3.29, and before that `prepTime`, `performTime` and `totalTime` as free text, which `Durations` reads, with days counted apart: "1 day 2 hours", `PT20M`, or a number alone as minutes. Prep and cook are the work, labelled so, and the rest of the total is the wait. Servings are `recipeServings`, or else `recipeYieldQuantity` with `recipeYield`'s words, such as 6 bowls, or else one, the multiple Mealie scales such a recipe by.
- Pictures are `/api/media/recipes/{id}/images/min-original.webp` for lists and `original.webp` for the recipe's page, public and WebP only, with `image` null for none. A replaced picture keeps its address, and Mealie's own page adds `?version=<image>`. `Images` keeps no address with a query, so the key follows a `#` instead: a new key is a new name in the tablet's cache. `Http` takes off what follows a `#` before every connection, redirects included, since a plain http proxy could otherwise be sent it. An old version leaves the cache as any unused picture does.
- A photo uploaded into a step is one of the recipe's assets, at `/api/media/recipes/{id}/assets/{fileName}`, as public as its pictures. Mealie's page appends `<img src="…" height="100%" width="100%"/>` to the step's `text`, with the path from the server's root. The embed button of the assets panel writes the same tag with the whole address, as the browser that wrote it knew the server, which need not be the address set here. So only the path counts: `MealieSource` takes such a tag, or Markdown's `![]()`, for the step's picture when what follows the origin is an asset or a picture of a recipe, with a UUID and a plain file name and no query, `#` or `%`, and asks this server for it. Any other picture in a step is taken out and never fetched, as before. So is one inside an HTML comment, whose mark would go out of the words with the comment and leave the marks after it one picture behind: nothing from `<!--` to the next `-->` is a picture, however long it is. A step that is only its photo stays a step. At most twelve to a step. The search reads no more of a step than its 64 KiB, and in a time that grows with the words and not with the openers in them: every run in the pattern has a limit, a tag settles on its first `src`, and a comment's end is looked for once.
- A picture stands in the step's text as U+FFFC, `Recipe.PICTURE`, in the order of `Recipe.Step.pictures`. `Instructions.render` takes the marks out, so the words, the timers in them, the hints and what is read aloud are what they were, and `Pages` reads them from `Instructions.marked` to give each page of a split step its own: a photo among words goes with those words, and one on a line of its own with the words before it. An upload under the same name keeps its address, so the recipe's `dateUpdated`, or else its `updatedAt`, follows the `#`, and a recipe that says neither has the plain address. Mealie keeps an asset as it was uploaded, with a phone's Exif orientation, which Android's decoder leaves alone, so `Images` turns a JPEG as `Exif` reads it, as a browser does. That goes for every picture, whichever app it is from. A photo is read at the size of its room and again when the room grows by a quarter, as when the ingredients close. `Images` puts a picture only into a view that asked for that address at that size last, so a smaller reading that comes late does not take the larger one's place, and `StepPhotos` asks only while its page is in the window, so nothing is read back into memory after the panel has let its pictures go.
- No view log. Cooked reads the slug by the recipe's id first, since a rename changes it and another recipe may take the old one, then the household's day from `GET /api/households/self/recipes/{slug}`, from 2.5, checking that it is about the same recipe. Before 2.5 that route is missing, which FastAPI answers `{"detail": "Not Found"}`, and the day is the recipe's own `lastMade`. Mealie's own 404 there, "Recipe not found", is a gone recipe. `PATCH /api/recipes/{slug}/last-made {timestamp}` goes only when now is later, since Mealie writes over what is there. A later day means the meal was recorded since, so it counts as recorded with nothing sent. No timeline event goes with it, which the whole group would see, and the servings are not kept. Mealie passes the change to the household's notifiers and webhooks. Android's `HttpURLConnection` sends PATCH as it is. The JDK's refuses it, so `MealieTest` talks through a plain HTTP connection of its own, and its servers see the method that went on the wire.

### Cards on a native dashboard

A card is a template under `assets/cards` that Kiosk Satellite draws, so it shows only what the plugin publishes for it. `CardData` makes that from the controller's state as four keys: `plan`, `cooking`, `timers` and `words`, the last because a template cannot read the plugin's language.

- **Only changes go out.** KS takes ten changes of card data a second. `Cook` sends a key only when its data differs from what it sent, and what changes within 600 ms of the last send goes out together, so taps through the steps are one change. A running timer goes out as the time it ends, and its card counts down by the kiosk's clock, so a second that passes changes nothing.
- **Everything has a limit.** KS keeps 64 KB for all of a plugin's keys and refuses a change past that. Titles, step text and labels are cut, a day shows twelve meals, and a long plan first loses its later pictures and then ends early.
- **Pictures.** KS loads a card's picture with nothing sent along, so a card gets only an address that needs no key. It must start with `http://` or `https://`: KS reads anything else as a path on Home Assistant and sends Home Assistant's token with it.
- **Words.** A card says nothing in a language of its own. Its headings, **Stop** and `+1 min` come from `words`, in the panel's language, and a template writes out only the plugin's name. With no data at all, as right after a start, a card shows that name beside a plug that is out, which reads the same in every language. Of a plugin that is turned off KS draws no card: it shows the card's type in its place. The names of the cards and of their settings in the editor are the manifest's, which has one string for each, so they are English, as the plugin's own settings are.
- **A touch is a link.** `ks://plugin/cook-mode/openCookMode/meal/ID` opens the planned meal with that id, if the plan in hand has it, and `openCookMode/cooking` goes to the step of what is being cooked. On the timers' card each row that rings has `stopAlarm/dismiss/N` and `addMinute/N` with its timer's number. They act on that timer alone and only while it rings, so a touch that comes late changes nothing, and neither does a number no timer has. `stopAlarm/dismiss` with no number clears every ringing timer at once, as the panel's **Stop** does, because whoever touched it saw it ring. Whatever else follows a command counts as nothing, since a link's words are whatever the author of a dashboard typed.
- **Older releases.** A Kiosk Satellite without card data throws at the first change, and the plugin then leaves the cards alone. `minAppVersion` is 2026.12.22 all the same: the oldest releases refuse a manifest with cards, those before 2026.12.18 run a card's link without what follows the command, and those before 2026.12.22 keep room for hidden blocks.
- **Nothing here draws a template.** `ManifestTest` reads each one instead: the keys of every block, every name an expression reads, both that it is in sight there and against what `CardData` makes, and every link against the commands, what `Cook` reads after them and the one value a template may join on there. It also checks that a template writes out no word but the plugin's name, that each word sent is one a card says, and that a list hides when it is empty, because only a hidden block keeps no gap. Only a tablet shows how a card looks. The README's pictures of the cards were drawn outside one, from the templates and from what `CardData` makes, by KS's documentation of the blocks, and screenshots of a tablet should take their place.

## AnyList

AnyList is the one app here that is not a server of the household's own and has no documented API. `AnyListSource` speaks the one its own apps use, which community projects have written down; nothing of theirs is in the plugin, and what follows is only what each of them says about the wire. The tests run only against a stand-in server with a made-up account. The wire details were also checked by hand once against a real account, which no test or fixture holds.

- Sign-in is a multipart form of `email` and `password` posted to `/auth/token`, answered with JSON `access_token` and `refresh_token`. `/auth/token/refresh` takes `refresh_token` the same way. A refused refresh signs in again with the password, which the source keeps in memory. Every request carries `X-AnyLeaf-API-Version: 3`, and the data request also `Authorization: Bearer` and a client id the plugin makes up. Nothing but the sign-in and the refresh carries the password or the refresh token, and a redirect to another host is not followed.
- `POST /data/user-data/get` with no body answers the whole account as one protocol buffer: shopping lists, recipes and the meal plan. `Proto` reads only field 3 (the recipes, each field 3 of that) and field 4 (the calendar's events, field 4, and labels, field 6) and passes over the rest, and a field of another kind than expected reads as empty, so a change that adds or retypes one does not break the ones around it. The schema is not copied from anywhere; the numbers used are those in `AnyListSource.parse`.
- The answer is kept for a minute, so opening a recipe, a search and the plan share it. Test connection and a recipe that is not in it ask again. A 24 MB limit stops an account too large for an old tablet's heap, with a message that says so.
- A recipe has a name, a note (its description), a source address, steps as plain strings, photos, `prepTime` and `cookTime` in seconds, and servings as free text, whose first number is the servings and whose word after it names a serving unless it is only "servings". Prep and cook are both the work.
- Ingredients are lines of `name`, `quantity` (free text that holds the unit: `1 1/2 cups`), `note` and the line as first written, with a heading flag. The amount is read from the start of the quantity: a whole number, a decimal, a fraction, a mixed number or a vulgar fraction. A range, words or a quantity too long for a unit stay beside the name as written. The unit stays as written, since AnyList gives no singular and plural, so scaled amounts say `½ cups`.
- Pictures are `https://photos.anylist.com/<photoId>.jpg`, public, or an https address the recipe names itself. A photo id that is not letters, digits, `_` and `-` never reaches an address.
- The meal plan has events with a `date` (YYYY-MM-DD), a title, details, a recipe id, a label, a scale of the recipe and an order within the day, and labels with a name and a `#RRGGBB` color. A label has no time, so Breakfast, Lunch, Dinner, Dessert and Snack count as the hours they are usually eaten, and any other label comes after them in the account's order. An event whose recipe is gone from the account stays as a note.
- No cook log and no view log, and nothing is written to the account.

## Other recipe apps

A new app is one class implementing `RecipeSource`, one more choice in the settings with its manifest entry, its names in `Strings`, and tests against its answers. Whatever its recipes or errors bring beyond that goes in too: Norish added a recipe's own ingredient list to `Recipe`, `Units` for its unit ids, and the `LIMIT` kind for its rate limit, and Mealie added the names of its meal types to `Strings`, plurals only for more than one to `Recipe`, meals planned over several days to `Planned`, and taking off what follows a `#` to `Http`. What the others offer, read from their API documentation and source:

| | KitchenOwl | Grocy |
| --- | --- | --- |
| **Auth** | `Bearer` token | `GROCY-API-KEY` |
| **Meal plan** | `/api/household/{hid}/planner` | `/api/objects/meal_plan` |
| **Recipes** | Per household | `/api/objects/recipes` |
| **A recipe** | `/api/recipe/{id}` | `/api/objects/recipes/{id}` |
| **Steps** | One Markdown description | One HTML description |
| **Step format** | `MARKDOWN`, split by `Pages` | `PLAIN` after stripping tags, split by `Pages` |
| **Scaling** | Yields | Desired servings |
| **Step times** | None | None |
| **Pictures** | Check | Need the key |
| **Recording cooked** | None | `consume` affects stock, so opt-in only |

Grocy's `consume` changes stock, which goes further than a cook log and needs its own setting.

## What comes next

Roughly in order of how much they would help.

1. **Try it on the tablets.** The views run under Robolectric, not on a panel. These need a real device:
   - how long `main` and `dock` take to create on the ThinkSmart
   - the heartbeat through several screensaver timeouts
   - a timer ringing with the view open, closed, under the screensaver and with the screen off
   - the alarm's volume and streams
   - the stop word during an alarm
   - the tablet voice on Android 11 or newer, since KS's manifest has no `TTS_SERVICE` query
   - how soon the announce action answers
   - gestures and their toasts
   - scrolling the recipe grid on a weak panel
   - the page with every step: scrolling it on a weak panel, with photos in the steps, and whether a finger that means to scroll folds a step
   - a three-hour soak for memory
   - the kiosk view: what KS's header takes, with tabs and without, on a 480 dp tall screen and upright, a swipe at the edges of the step's words and of the recipes, the timers' strip under Compass, and whether a Quick Controls tile or a link opens it on top
   - the kiosk's timers: how soon after a tap the kiosk has the timer, whether both ever ring, which volume the ring has, and what KS's own screens do meanwhile with each choice of **Show timers as**
   - the shopping list: how each kind of to-do list in Home Assistant shows the items, how long twenty of them take, and Mealie's own list on a real server
   - the actions, a card's tap and the dock with the view in Compass: how long the view takes to come, against the five seconds after which the window does, and what **Return to center** leaves on the screen while a recipe is being cooked
2. **Two recipes at once.** Opening another recipe asks first and then forgets the first one's place, though its timers run on and name their own recipe on the strip, in the sheet and in the dock. That name is not saved, as the snapshot has no room for it, so after a restart only the timers of the recipe being cooked have it. A main and a side dish deserve a list of recipes in progress.
3. **A question before the screen rests.** "Still cooking?" a minute before the idle limit, so the screensaver does not surprise anyone.
4. **An alarm over everything.** With the panel closed the dock now turns red while a timer rings, over the dashboard and the screensaver: 0:00 large on top, "Time is up" below it and a Stop button. Otherwise its top line is the soonest timer's time, large enough to read from the stove, with +N for the other timers, and below it what is cooking or that timer's name. A black screensaver still hides the red dock until the ring ends that screensaver. A full-screen alarm overlay would be harder to miss, at the cost of seconds to build it on a slow tablet.
5. **Smarter choice of today's meal.** By the meal type's name when it has no time, and leading with tomorrow in the evening, so there is time to thaw or soak.
6. **Pages instead of a scrolling grid**, if scrolling proves slow on a weak panel: six big cards and arrows, which also suits wet hands.
7. **Bluetooth page turners** through `device.key`.
8. **Opening today's recipes before they are asked for**, so they open at once and survive Wi-Fi dropping.
9. **More of the shopping list.** The whole week's plan in one tap, and one ingredient by itself when it runs out at the stove. Tandoor's own list without an integration: `PUT /api/recipe/{id}/shopping/` takes the servings and the ids of the lines, which `TandoorSource` does not keep yet. Norish's and AnyList's own lists.
10. **Pictures in Tandoor's and Norish's steps.** Mealie's show with the step. Tandoor and Norish steps can carry their own, for which `Recipe.Step.pictures` is the place. A photo that never comes, such as one over 8 MB, leaves its grey sign in the photo's whole room, since `Images` does not say that it gave up. Where a step's words are longer than their room, a drag up or down over the photo does nothing: `Swipes` leaves such drags to the words wherever the finger began, so a hand that means to scroll never turns the page. Left and right turn it, and whether the drag should scroll the words from there is for a real tablet to say.
11. **Sub-recipes** as their own section, instead of only their ingredients. Norish links another recipe from a step's words, and a Mealie line can stand for another recipe.
12. **Requests upstream:** a session-scoped screensaver hold for plugins, an event when a link page closes, documented keyboard behavior in overlays, and a sound and speech API, so the plugin need not bring its own.
