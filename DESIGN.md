# Tessel: design guideline

Read this before adding a page, a card or a feature. Tessel is a quiet launcher, its look inspired by Minimal OS: black,
one red accent, white text, few words, nothing that competes for attention. Every rule below exists because breaking it
has already happened once.

## 1. Principles

1. **The bar is the centre.** Everything starts by typing at the bottom; results, drafts and cards stack up from the bar,
   the most useful one nearest the thumb.
2. **One action leaves one card.** What the user does (message, task, note, timer, alarm, call) leaves a card in the day's
   history above the bar. The bar stays open after an action, with the new card open.
3. **Draft, then confirm.** Anything that sets something (timer, alarm, event) first shows a *draft card* that says what
   Tessel understood, and a single confirm line `↵ Verbe…`. Enter confirms.
4. **Never pretend.** If Android does not allow something (deleting an alarm, sending an SMS), Tessel opens the right app
   and says so in a toast. No fake progress, no fake states.
5. **Native first.** Data stays in Android (Clock, Calendar, Contacts, notifications). Tessel shows and drives; it does
   not keep its own copy unless there is no other way (notes, tasks, the journal).

## 2. Colour (Tile.java)

| Token | Night | Day | Use |
|---|---|---|---|
| `Tile.bg` | #000000 | #E9E9E9 | page background |
| `Tile.tile` | #1C1C1C | #FFFFFF | cards, chips, sheets |
| `Tile.line` | #242424 | #DADADA | rules, round buttons on a card |
| `Tile.ink` | #F2F2F2 | #111111 | main text, icons in buttons |
| `Tile.dim` | #8A8A8A | #5E5E5E | labels, times, secondary text, chevrons |
| `Tile.ACCENT` | #D71921 | same | fills only: primary button, lit mode, count pill |
| `Tile.accentInk` | computed | computed | red **text or icon** on bg/tile (contrast-checked) |
| `Tile.onAccent` | computed | computed | text/icon **on** an accent fill |

- Never write a hex colour in a view. Use the tokens; they follow the theme.
- Red text or a red icon is always `accentInk`, never `ACCENT` (too dark on black).
- Red is rare: the kind icon of a card, the sign of a command, one primary button per screen, a lit mode. Not for
  decoration.

## 3. Type (Ui.face, Geist)

| Role | Size | Weight | Colour |
|---|---|---|---|
| Page title (lowercase: `hub`, `notes`, `réglages`) | 34sp (pages) / 22sp (sheets) | 700 | ink |
| Card head ("Message · Alex", "Alarme · brouillon") | 13sp | 400 | dim |
| Card title | 19sp | 500 (700 when unread) | ink |
| Big value (timer, alarm time) | 48sp, `tnum` | 400 | ink |
| Body, rows | 15–17sp | 400 | ink |
| Small line (result kind, bar mode) | 13sp, lowercase, no added spacing | 500 | dim / accentInk |

- Titles are lowercase; everything else is sentence case. French, tutoiement.
- Times as `09:41` (24 h). Durations as the timer shows them: `4:56`, `1:02:00`.

## 4. Space and shape

- Spacing steps: 4, 6, 8, 10, 12, 14, 16, 24 dp. Page side margin 12 dp; card padding 16 dp (left) / 12 dp (top).
- Radii: card 18, chip and choice button 14, sheet top 26, pill = height/2, round button = circle.
- Gap between cards 10 dp. Rules are 1 dp `Tile.line`.
- App icons (drawer, search) are cut to the iOS shape as in Opale (`AppIcon`: continuous corners, 22.5 % radius); AOSP and GrapheneOS system icons get Opale's iOS colours. An app with notifications waiting shows a red count pill, or a plain dot (Réglages › Style › Pastilles de notification, pref `badge_style`), hanging past its top right corner (`Tile.badge`, ringed in the background colour; the tile keeps `Tile.INSET` around the icon for it). Only notifications posted since the app was last in front count (`Badges.opened`, from IslandService's foreground app): opening the app clears its badge, even if the app keeps the notification.
- Home quick actions: three rows of four, the third Mail (Proton Mail), Pass (Proton Pass), Drive (Drime) and Fichiers (Files). Hidden buttons leave no hole: the others close up, four to a row, and a short last row shares its width.
- Home cards folded into chips (`Today.chip`, when the home is full): two to a row, so their words stay whole; an odd last one takes the whole width.
- Tools panel (`Shade`, pulled from the top edge over any app): `outils` and a 48 dp round Modifier (pencil; Terminer, a check on the accent, while editing), then a grid of four columns, rows 68 dp, gaps 8 dp; a tool takes 1, 2 or 4 columns (S, M, L) and one that doesn't fit what is left of a row starts the next. S: icon over the name; M/L: icon, name and, for torch/rotation/dark, its state; sliders take M or L, the ringer L only. Tools: Internet, Bluetooth, Lampe, Rotation, Sombre, Réglages, Luminosité, Volume, Sonnerie, Photo, Capture, Alarmes, Minuteur, Calculatrice, Verrouiller, Éteindre (prefs `tools`, "id:width,…"). Editing (Modifier, or a long press on a tool): each tool dims, gets an accent "−" top left and its size chip top right; a tap cycles its size, a long press drags it onto another's place (accent ring on the target); TalkBack has Retirer, Changer la taille, Avancer/Reculer. Below: a hint, Outils d'origine (once changed) and Ajouter, the tools not in use. Notifications are not in the panel: they live in the hub.
  - Above the title, a status line: clock, date, then network (Wi-Fi name, read through Shizuku) and battery, which gives way first. States: a lit tool sits on a plate a step lighter than the tile with its icon in `accentInk`; the accent fill is kept for what should catch the eye (torch on, camera or microphone cut, Ne pas déranger). M/L tools show their state under the name; with Shizuku, Internet, Bluetooth, Mode avion, Caméra and Micro switch in place and a 48 dp chevron at their end opens Android's page (without Shizuku the tap opens it). Sliders are their whole tile (`Shade.Fill`): the level fills from the left on a lighter plate, value in % at the end, a drag moves from where it was, a tap sets; brightness is perceptual (level², as Android's); Luminosité L carries an Auto pill. Ringer labels autosize. Every switch gives `Ui.done`.
  - GrapheneOS tools: Profils (L: the full users as round initials, the current one ringed in the accent; a tap asks "Passer à X ?" inline, then `am switch-user`; from a secondary profile, Terminer ends the session; + opens Android's users page), Caméra and Micro (`cmd sensor_privacy`, state from `dumpsys sensor_privacy`), Mode avion, Redémarrage auto (its delay, read through Shizuku because GrapheneOS protects that setting; opens Security). Settings reads in the panel never throw (`global`, `sys`), and a failure to build the panel is caught so the island survives it.
  - GrapheneOS's mark, small and in `dim`, decorative (hidden from TalkBack): in the search bar at rest (18 dp, where a command's sign shows while typing) and as the owner profile's picture in the Profils tool (in place of its initials). `AppIcon.grapheneLogo` (res/drawable/grapheneos.xml, from grapheneos.org's mask icon), only when `app.grapheneos.apps` is installed; nothing is shown on another Android.
  - Autosized labels use `setMaxLines(1)`, never `setSingleLine` (which measures an endless line, so the text never shrinks).
- Hub: a conversation list, not cards. Header: `hub` then two 48 dp round buttons on `tile`: Choisir (dimmed, never hidden, when nothing is listed) and Réglages; while choosing, `choisir` or the count, then Tout, Marquer comme lu (✓✓), Supprimer and Terminer. Tabs are a segmented capsule (`Tabs.segmented`: Tous, Messages, Manqués, Mails, Applis; words in sentence case on `tile`, the open one on a lighter plate in `accentInk`; a tab holding something unread gets a small accent dot raised against its word; words shrink to 10 sp at large font sizes; docked above the bar by default). Two named parts, each titled in 15 sp `dim` 600 (`Hub.heading`), more room above a title than below: **Aujourd'hui** (edge to edge, its title on the same line as Reçu: the day's card from `Journal.today`: every task not done, dated or not, or only those due today or late (Réglages › Hub › Tâches dans Aujourd'hui), folded to one line like an event, their icon in the hour's column, the newest task and "n à faire" ⌄, timers, alarms; then today's calendar events in one `tile` plate, a 52 dp line each with hairlines between: the hour first in `accentInk` 600 with tabular figures ("journée" for all-day), the title, and "dans 45 min", "dans 2 h" or "en cours" in `dim` when it is near; kept until the event ends, not swipeable, out of the choosing mode; a tap opens the calendar chosen in Réglages, Duo Calendar by default), then **Reçu**. Each row: a 46 dp round avatar (the person's picture when the app gives one, Signal and WhatsApp, else initials, with the kind's 22 dp badge on its corner; else the kind's line icon on `tile`), the name (600 while unread) with the time and an 8 dp accent dot or the unread count on an accent pill, two lines of text, then "app · kind" in `dim`. One person or one app makes one stack (a disc peeking behind the avatar, "n messages"); a tap opens it in place, one row per message, Signal's and WhatsApp's single notification split into its messages. A tap on a row opens it in place (whole text, then 44 dp round buttons: répondre, ouvrir or rappeler, ignorer) and marks it read (prefs `hub_seen`, by notification; a new message makes it unread again). A sideways swipe slides the row over a red backing with a white bin (inset, shadowed, the row lifted; the bin grows past the commit point), then "X ignoré · Rétablir" for 4 s before the notification is really dismissed; an open conversation is swiped from its newest row only; the first swipeable row nudges once to show it. Permission hints keep `Hub.card`.
- App drawer: no scrollbar (the letter index shows where you are); index letters 12 sp, and for TalkBack the index is a slider that steps one letter and jumps there. Long press opens a sheet with the app's icon beside its name, the app's own shortcuts first (LauncherApps, manifest then dynamic, by rank, at most four), then Masquer du tiroir / Infos sur l'app / Désinstaller. Hiding shows "X masquée · Rétablir" for 4 s just above the bar.
- Search results: lowercase small lines ("contact", "calcul · toucher pour copier", "@nom message"); the bar's mode word on the right is lowercase too. Contacts are looked up only for a query with letters that is not a calculation, and kept only when the name holds the query (Android also matches nicknames, e-mails and numbers, which read as noise); numbers go through #. A query that finds nothing says "rien dans les apps ni les contacts" above Tâche · Note · Web (a contact found later takes its place; the line does nothing on tap). Command cells are 48 dp with 12 sp names. Apps stay lowercase in results, as in the drawer.
- Réglages: title and tabs stay fixed, only the tab's content scrolls. Tab words as written (sentence case), 14 sp shrinking to 10 sp at large font sizes, no tracked capitals; the open one in `ink` 700 over a 2 dp accent line. Tabs: **Style** (theme, accent, badges, black wallpaper with its state), **Accueil** (buttons with their own on/off switch, the cards with a sub-line each, weather), **Apps** (hidden apps, navigation app, search bar, the messages app, the commands), **Système** (hub, notification access, Shizuku, permissions, default launcher). A change is saved in place (`Setup.saved`: the home redraws, the page rebuilds at the same scroll); only theme, accent and the weather's city recreate Home (`apply`), and the page reopens where it was (`keepY`). Action words: Choisir (pick), Activer, Autoriser, Ouvrir (system page), Appliquer, Rétablir. Segments and accent dots are 48 dp targets (the lit pill and the dot are drawn inside); TalkBack hears a switch row as one switch, segment parts as radio buttons, dots by colour name with "choisie".
- Réglages › Accueil opens on "Boutons de l'accueil": the twelve buttons as on the home screen (hidden ones greyed with an eye-off). A tap opens that button's sheet: what it opens (Tessel's actions with their icons, or any app), its name (a field, keyboard up, 20 characters; empty or "D'origine" gives back the action's), its icon (a 6-column grid of `Setup.ICON_CHOICES`, the current one ringed in the accent, "D'origine" gives it back), hide or show, and back to the original button. A long press lifts the button (native drag and drop); dropped on another, it takes that place and the others shift along. Changes redraw the home without recreating the activity, so Réglages stays where it was. Prefs per place: `quick_<i>` (action), `quick_icon_<i>`, `quick_label_<i>`, `quick_hidden_<i>`; a new action drops its icon and name.
- Touch targets: **48 dp minimum** (44 dp only for round buttons inside a card, with 10 dp between them).

## 5. Components (reuse, do not redraw)

| Need | Use | Where |
|---|---|---|
| A card (hub hints, history) | `Hub.card(ctx, icon, head, title, when, open, unread, fold)` | Hub.java |
| Actions of an open card | `Hub.actions(ctx)` + `Hub.action(ctx, icon, word, say, click[, sizeDp])`; `Hub.lit(b)` for the mode in use | Hub.java |
| Day history above the bar | `Journal.today(home, redraw)`; record with `Journal.add(...)`. Tasks gather in one "Tâches" card (folded: the newest task only; open: one line each, newest at the bottom, ring to tick, trash for delete mode) | Journal.java |
| Open card frame (task, note, message, call) | `Journal.open(...)`: head, rule, body, rule, "Ouvrir … ↗" link + 56 dp round buttons | Journal.java |
| Draft card (timer, alarm) | `Home.timerDraft` / `Home.alarmDraft` pattern: head, rule, big value, rows with chevron, rule, `↵ Verbe` | Home.java |
| Open live card (running timer, set alarm) | `Journal.timer` / `Journal.alarm`: head, rule, big value, state, rule, "Ouvrir l'Horloge ↗" + 56 dp round buttons | Journal.java |
| Choice above the bar | `Home.choice()`: three equal tiles, icon + word | Home.java |
| Tabs | `Tabs.make(ctx, names, open, pick)` | Tabs.java |
| Dialog, form, picker | `Sheet` (never `AlertDialog`); inputs with `Sheet.field` | Sheet.java |
| Toggle | Setup's drawn switch (`pill()`, `knob()`) | Setup.java |
| Notification button press | `Badges.press(pkg, labels…)` | Badges.java |

The island (`Island`, around the camera, outside Tessel's home where the activity card does the job) speaks Tessel, not
iOS: black in either theme (it hides the camera), night tokens (`INK`, `DIM`, `PLATE`), Tessel's line icons in
`accentInk` for the kind and ink for what is read, a dot-matrix equalizer. Compact: music, call, timer or alarm, app
limit (red digits in its last two minutes). Open, it is a home card: the head line ("Code · Banque", "Appel entrant ·
Signal") and the age in the band beside the camera, the kind's icon on a plate (a caller's photo when there is one), the
one thing to read (a code at 34 sp, tabular, grouped; a caller at 19 sp), 48 dp round buttons (copy then check; decline
in `accentInk`, answer green). It opens only for a one-time code and a ringing call; every other notification is
Android's own banner and the hub's.

If a new screen needs something not in this table, build it once as a static helper next to the closest component and
add it here.

## 6. Iconography (Icons.java)

All icons are drawn by Tessel from path strings on a **24 × 24 grid**, stroked at 1.6 dp, round caps, no fill.

- **One idea, one icon.** An icon names a thing (`task`, `note`, `alarm`, `timer`, `message`, `phone`, `calendar`) or a
  thing plus what you do to it. Actions combine the thing with one modifier, always in the top-right or bottom-right
  corner:
  - `+` add to it: `task-add`, `note-add`
  - `↗` open it in its app or page: `tasks-open`, `notes-open`, `clock-open`, `app-open`
  - `↩` answer it: `reply`
  - plain verbs: `pause`, `play`, `stop`, `bellslash` (turn off), `bell` (turn on), `trash`, `pencil` (edit)
- Card kind icons are in `accentInk`; action icons in round buttons are `ink` on `Tile.line`; chevrons and secondary
  icons are `dim`.
- **Universal icons stand alone**: `trash`, `pause`, `play`, `stop`, `bell`, `bellslash` in the 56 dp
  footer buttons of an open card have no word. A lit button (accent fill) shows the mode in use.
- **Any other icon is never alone**: every round button has one short word beneath it (11sp, dim): "Ajouter", "Écrire",
  "Tâches", "Notes", "Répondre", "Rappeler", "Horloge", "Pause", "Arrêter", "Désactiver", "Supprimer". One word, a verb
  for what it does or the name of where it goes. The full action ("Ajouter à cette note") is its `contentDescription`.
- Before drawing a new icon, check the list (`grep SRC.put Icons.java`). Keep the modifier at least 1.5 units away from
  the main shape so they do not touch at 20 dp.
- Text buttons are for the single confirm line of a draft (`↵ Régler l'alarme`) and for links that leave Tessel
  ("Ouvrir l'Horloge ↗"). Everything else on a card is an icon.

## 7. Behaviour

- **Back** closes, in order: sheet → page → chat → list/hub. Home's `OnBackAnimationCallback` previews it: what it
  would close draws back under the finger (a fifth of the way at most), closes from there, or returns if cancelled.
- **Never block the main thread.** Content queries (contacts, calendar, call log) go through `Home.io`; redraw only
  when a signature changes.
- **Async results** keep their place: a slow query adds rows, it does not reorder what the thumb is about to hit.
- **Live values** (countdowns) tick with `postDelayed` and stop when the view is detached.
- **Past things go**: a rung timer, a passed alarm, an ended event leave the lists.
- **Modes are visible**: when the bar writes into a card ("Ajouter à cette note"), its button is lit and the bar's hint
  says so. Touching any card leaves the mode.
- **Other apps** are driven only through public intents or their notification buttons. When the Clock or another app
  must come forward, return home after (`Journal.back()`).

## 7b. Motion and gestures (Ui.java, "Motion")

One table; never a raw duration or an Android interpolator in a view.

| Token | Value | Use |
|---|---|---|
| `Ui.SPRING` | spring, no bounce | everything that moves: panels, sheets, pages, cards, fades |
| `Ui.JELLY` | spring, 0.72 damping | the island only (it lives and bounces) |
| `Ui.T_TOUCH` | 100 ms | press feedback, the index wave |
| `Ui.T_FADE` | 200 ms | fades, the bar's outline |
| `Ui.T_CLOSE` / `Ui.T_OPEN` | 220 / 280 ms | something leaves / arrives without a finger |
| `Ui.T_ISLAND` | 420 ms | the island opening |
| `Ui.settle(view, vertical, to, velocity, end)` | spring, `Ui.RESPONSE` 0.32 s | panels and anything a finger lets go of |

- **A release keeps the finger's speed**: end every drag with `Ui.settle(…, velocity)`, never a fixed duration. Panels
  opened by code settle too (velocity 0), so a finger can catch them mid-way (`Ui.stop`).
- **Exits decelerate** like entrances; nothing speeds up into the edge.
- **One rule to commit**: past `Ui.COMMIT` (30 %) of the travel, or flicked faster than `Ui.FLICK_DP` (400 dp/s) its way.
  A gesture starts after `Ui.slop(view)` (Android's touch slop) and locks to the axis moving 1.5× more.
- **When a gesture takes over**, send ACTION_CANCEL to the view under the finger so nothing clicks.
- **Haptics**: `Ui.done(view)` (a light tick) when a gesture goes through (panel, card, sheet); `CONFIRM` when a task is
  done; `LONG_PRESS` on a touch-and-hold; `CLOCK_TICK` on the index letters. Nothing else.
- **TalkBack takes swipes**: every swipe has an action too, with `Ui.action(view, "Ouvrir le hub", …)`.
- Android's "Remove animations" setting is honoured by all of the above (they are animators).

## 8. Words

- Short, concrete, French: "Régler l'alarme", "Lancer le minuteur", "Rien de neuf". No "Veuillez", no exclamation marks.
- Empty states say what will appear there and how: "Rien pour l'instant. Ce que tu fais avec Tessel s'affiche ici."
- Toasts say what happened or what the user must do: "Fais-le dans l'Horloge".

## 9. Checklist before shipping a screen

- [ ] Only tokens from §2, sizes from §3, spacing from §4.
- [ ] Built from §5 components; no new dialog, tab bar or card style.
- [ ] Icons from §6, each with its word beneath and a spoken label; no text button except a draft's confirm or an outbound link.
- [ ] Every target ≥ 48 dp; the main action reachable with the thumb, near the bar.
- [ ] No content query on the main thread; back closes it.
- [ ] An animation that plays by itself (no finger) runs only while its window shows (`onWindowVisibilityChanged`), asks for 30 Hz (`setRequestedFrameRate`, Android 15+), and fades a colour rather than a view's alpha (alpha draws through an offscreen layer). At rest the home renders nothing between two hint changes.
- [ ] Never rebuild a view tree while it slides: gather background answers into one redraw after the motion ends (`Shade.later`), and redraw only when a value really changed (compare arrays with `Arrays.equals`). Nothing slow on a touch-down at the screen's top edge: a stall lets Android take the pull-down.
- [ ] Motion from §7b only; every drag ends with `Ui.settle`; every swipe has a `Ui.action`.
- [ ] Checked on the Pixel by screenshot, night theme (and day theme if colours changed).
- [ ] Nothing typed by the user, nor read from a notification or another app, goes into a `Shell.run` command: Shizuku runs it with ADB's rights. Commands are constants or numbers Tessel computed.
- [ ] A new parser (commands, times, dumpsys output) gets its lines in `test/app/tessel/Check.java`; `build.sh` runs them and stops on a failure.
