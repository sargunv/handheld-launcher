# Screens

The screens' structure, taking Steam Deck's layout as the model. It settles
layout, behavior and wording, not the visual design.

## Structure

- **The buttons mean the same thing on every launcher screen:**
  - A confirms and B goes back, wherever the device puts them, as Android maps
    them. Enter and the d-pad's centre confirm too.
  - X opens the focused item's menu.
  - Y opens search.
  - Select opens the current page's options: Home's shelves, a grid's sort,
    filter and A–Z jump.
  - L and R switch the current page's tabs, wherever a page has them. Inside a
    platform or collection, they step to its neighbor.
  - Start opens the main menu.

  In a built-in game, Select and Start are the game's.

- **The main menu** is a side menu over the current screen, sign-in included. It
  holds **Home**, **Library**, **Downloads** (with the number of games in the
  queue) and **Settings**. Choosing one goes there. Home is where the app opens,
  and B on another top-level page goes back to Home. Before sign-in it offers
  only Settings, with Built-in player and About.
- **The scope of a choice comes from where it was made.** Something chosen from
  a game's menu applies to that game, from a platform's menu to the platform,
  and from a collection's menu to the collection. A page's options apply to that
  page. No screen asks which of them a choice is for.
- **Every screen shows its button hints** along the bottom edge of the upper
  screen.
- **The upper screen is complete on its own.** Anything a player needs is on it,
  or one press away. On a device with one screen, the upper screen is all there
  is: no side panel, no sheet.
- **The lower screen adds to the upper one.** It shows whatever is focused
  above, at more length than the upper screen has room for: large art,
  screenshots, the full summary, the player's history with it. Its buttons are
  touch shortcuts. Nothing on it is needed with a controller.
- **Status shows once.** The sync state is in the page header and nowhere else.
  A problem that needs the player, such as a refused sign-in, is an item that
  goes to its fix.
- **Nothing waits on a blank screen.** Before the first sync, shelves and grids
  show placeholders. An empty list names what's missing and where to get it.
- **No machinery outside Details.** Platform slugs, file paths, exception text,
  ROM headers, rule chains, licence identifiers and byte counts show only on a
  game's Details page and on About.
- **Covers show their state:** on the device, downloading with its percentage,
  queued, failed, or not on your server. The focused cover shows its title.

## Words

- **Labels, not sentences.** A label names a thing or states a fact: "On this
  device", "Saved 2 days ago", "Download failed". It doesn't address the player,
  explain itself or chat.
- **A setting is its name and its value,** such as "A button position" and
  "Bottom". When a setting has a consequence nobody would guess, one short line
  under it states it, such as "No save states or fast forward".
- **Facts join with " · ",** most important first: "PS2 · 2001 · Platformer".
- **A confirm dialog names the action and its object,** such as "Remove Ico?",
  and its button repeats the verb: "Remove".
- **A failure says what failed,** then the reason when there's a useful one:
  "Download failed · No space". RomM's own refusals show in its words.

## Sign in

The user enters the server address, then approves a code from another device
through RomM's device sign-in. The code's page shows the address to open, a QR
code of it, and the code. A pasted API token is the fallback. The app doesn't
discover servers on the local network, because RomM doesn't advertise itself
there. Each field's label shows above it. Each page's title and content sit
together in the middle of the screen.

The code asks RomM for every permission the app uses, uploading games and
scanning them into the library included. RomM's approval page lets the person
leave some out, and the app works with what it gets. A pasted token's
permissions are set where it was made.

## Home

Shelves, in order: **Recently played**, **Platforms**, **Collections** and
**Recently added**. The first game of Recently played is larger, and the screen
opens with it focused. A plays a game that's on the device, and opens the Game
page of one that isn't, with Download focused. X opens the focused item's menu,
the same as on its own page. A on a platform or collection opens its games, as
in the Library.

Home's options turn each shelf on or off and reorder them. They're all on by
default. A sync that lands while the player browses doesn't move focus.

The lower screen describes the focused item:

- **A game:** its artwork or a screenshot, its title, platform, year and genres,
  its full summary, when it was last played and its saves' state. Touch: Play or
  Download, and Game page.
- **A platform:** its hardware's tone, its number of games and how many are on
  the device, and a strip of its recent covers. Touch: Open, and Open with.
- **A collection:** the same, with a mosaic of its covers.

## Search

Y opens search from any launcher screen: a text entry and, below it, a grid of
the games whose titles match, from the server's library and the local games, as
the player types. It works offline. The grid acts like the Library's: A opens a
game, X opens its menu.

## Library

Four tabs, switched with L and R: **On device**, **Platforms**, **Collections**
and **All games**. The Library opens on the tab it was last left on, Platforms
the first time.

- **On device** and **All games** are grids of games. On device includes the
  games queued and downloading.
- **Platforms** is a grid of platforms, each a picture of its hardware with its
  name, its number of games and how many of them are on the device under it.
  **Collections** is a grid of the server's collections, with the same text.
  Neither lists an empty one.

A opens a platform's or collection's games. L and R move to the previous or next
platform or collection, a shortcut that stops at the ends. B goes back to the
tab, with the one you were in focused. X on a game opens its menu, and on a
platform or collection opens its menu, which holds **Open with** for all of its
games.

A grid's options hold its sort, its filter and an A–Z jump. Inside a platform or
collection they also hold its Open with. Each tab, platform and collection keeps
its own sort and filter, across launches.

The lower screen describes the focused game, platform or collection, as on Home.

A file in a platform's folder on the device that matches none of the server's
games, by name or content, is a **local game**. It's in its platform's games, On
device and All games, titled by its file name, with a plain tile for a cover.
The tile and the lower screen say it's not on your server.

A disc set copied in loose, a playlist (`.m3u`), cue sheet (`.cue`) or GDI with
the files it lists beside it, is one local game, which opens the playlist or
sheet. Once a scan matches a local game's file to a game of the server, what was
kept for the file goes to that game: its Open with choice, unless the server's
game has its own, and its built-in saves. When the server's game has saves of
its own, those stay, and the local game's go to its save history.

## Game

One primary action, focused first: Play when the game is on the device, Download
with its size when it isn't. Under it, a line of the player's record with the
game: when it was last played and its saves' state. Below, the page scrolls
through:

- **About:** the full summary, the release date, developer and publisher,
  players, regions, and the collections it's in.
- **Saves:** the five newest saves on RomM, each with its device and how long
  ago, then the count of the rest, such as "7 older", then the copies kept on
  the device. A device RomM doesn't name is "Another device". A save names its
  emulator, as "Built-in" or the app's name, only when the game has saves of
  more than one.
- **Achievements:** each one and whether it's unlocked, for games that have
  them.

Everything else is in the menu on X: Open with, Remove from device, Cancel
download, Manual where RomM has one, and Details. **Details** is a page of the
game's machinery: its file and where it is, what the copy on the device says
about itself in its header, such as its serial and region, and where the game
opens, with the rule chain that decides it.

The lower screen shows the game's screenshots, which touch steps through.

A local game always has Play. Its menu holds:

- **Open with**, for its file.
- **Remove from device**, which deletes the file after asking.
- **Upload to RomM**, which sends the file to its platform's folder on the
  server after asking, and only then. A sign-in without permission to upload
  says so first, and offers to sign in again, to the same server, keeping the
  device's games, saves and settings. An account that may not upload is told so
  instead. Its progress shows on the primary action, which offers Stop. Leaving
  the page leaves the upload running, and signing out stops it. RomM's refusal
  shows in its words, and when the sign-in's permissions aren't known, as for a
  pasted token, it offers the same sign-in again. Once uploaded, RomM is asked
  to scan the platform and the library syncs.
- **Details**.

Its saves don't sync, since RomM files saves by its own games. Its Saves section
says they stay on the device until the game is on your server. Once a scan
matches the file to a game of the server, the page becomes that game's.

## Open with

From the menu of a game, a platform or a collection, from a grid's options, or
from Settings → Open with for a platform. It lists Built-in, the app's own
player, and every installed app, and A chooses one for what it was opened from.
The lower screen names where the game, or the platform's games, open and the
rule that decides it. The whole chain is on a game's Details.

## Downloads

The queue: each game's cover, title, platform and progress. A on a game opens
its Game page, and X opens its menu: retry, and cancel while the download can
still stop. The lower screen shows the focused download's game, the storage
volume it's going to, and that volume's free space.

## Settings

Sections in a list on the left, the focused section's settings on the right.
Each setting reads plainly from its name and value; none needs help to explain
it. Every on/off setting is the same toggle, and an action that can't be undone,
such as signing out, asks first. Before sign-in, it offers only Built-in player
and About.

- **RomM:** the server and account, whether uploads are allowed, Sync now, and
  Sign out. When the server refuses the sign-in, it says so here, with Sign in
  again.
- **Open with:** Close emulators where the device allows it, and every
  platform's app, each opening Open with for that platform.
- **Built-in player:** the A button's position, Bottom or Right, and the
  RetroAchievements account with hardcore mode, or its sign-in when there's no
  account.
- **Storage:** each storage volume with its free space, turned on or off, in the
  order new games fill them. Confirm turns one on or off, and its menu moves it
  up or down. New games go to the first that's on and has room; the last one on
  can't be turned off. Finding games looks on every volume, so a game on a
  volume that's off still shows and plays.
- **About:** the version, the licence and source, and the third-party
  components' licences.

The lower screen pictures the focused section's state:

- **RomM:** the server, the account, the last sync, the library's size, and
  whether uploads are allowed.
- **Open with:** each platform's app.
- **Built-in player:** the A button's position, and the RetroAchievements
  account and its points, or "Not signed in".
- **Storage:** each volume's fill.
- **About:** the app's version and licence.

## During play

A game that doesn't use the lower screen leaves it black. For its first half
minute, a dim label drifts across it, "Tap for manual and saves", and then it's
fully black. A tap wakes it, and a couple of idle minutes put it back to black.
Awake, it shows:

- **The manual**, where RomM has one, to read beside the game.
- **The saves' state:** which device's save is playing, and when it syncs.
- **Achievements**, in a built-in game: each one and whether it's unlocked.

It has no actions. Quitting and syncing are the quick menu's, or for a
standalone emulator, its own menu's and the sync on returning to the launcher.
On a device with one screen, the manual is in the game's menu and the quick
menu.

## Quick menu

Back, or a controller's guide button, pauses a built-in game and opens the menu
over it, headed with the game's title: resume, save and load state, rewind, fast
forward, controls, screen and shaders, manual, achievements, quit. Start and
every other game button stay the game's.

Save and load list the slots, each with its picture and when it was saved.
Saving over a filled slot asks first. While fast forward is on, a mark on the
game says so. The lower screen shows the slots for touch. After a few idle
minutes paused, both screens dim.

Standalone emulators get a cut-down version (quit and sync) only if an overlay
can do that without trading away something else.

## About

From Settings. The app's version, its licence and where its source is, and the
third-party components it's built from, each with its version and licence. A
shows a component's full licence text. The lower screen describes the focused
component.

## Save conflicts

Shown before launch, only when both copies changed since the last sync. The
newer copy is focused, choosing takes one press, and the other copy is kept in
the game's save history.
