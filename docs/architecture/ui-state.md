# UI state

How the screens hold and load their state, what goes wrong today, and the model
to move to. It covers `ui/`; `data/` comes in where the screens read from it.

## What's wrong

The lower screen draws wrong frames as it loads and as focus moves. The frames
below come from the fake library, stepped one 16 ms frame at a time with 16 ms
of real time between them, so the cache's queries land when they would on a
device. A device's slower storage only adds frames.

- **Home, F-Zero GX to Banjo-Kazooie.** Frame 1: Banjo's title, with F-Zero's
  "On this device", "Played 2 days ago" and Play, and Banjo's art in F-Zero's
  cover size. Frame 2: Banjo's own "Not on this device" and Download, and the
  cover widens to its art, moving the title and facts 145 dp.
- **Home, Chrono Trigger to Final Fantasy V.** The same: FF V's first frame has
  Chrono Trigger's status, record, Play and cover size.
- **Library, the Dreamcast to the Game Boy Advance.** Frame 1: "Game Boy
  Advance" over the Dreamcast's covers. Frame 2: its own covers. Frame 3: a
  cover shifts as its art loads.
- **Home to a Game page.** Frame 1: blank. Frame 2: the screenshot at its 4:3
  stand-in. Frame 3: at the art's shape.
- **Back from a Game page to Home.** Frames 1 to 4: blank. Frame 5: "n64" for
  the platform's name, no record, and Game page alone at full width. Frame 6: as
  it should be.

Five causes.

1. **A new item shows the last item's values.** `FocusedGame`, `FocusedPlatform`
   and `FocusedCollection` (`places/Descriptions.kt`) start a query for the
   focused item with `remember(game) { flow }.collectAsState(..)`.
   `collectAsState` is `produceState`, which keeps one state object across key
   changes, so until the new query emits, the new item shows the old item's
   status, record, touch buttons and covers. That's frame 1 of every focus move.
2. **Each lower screen queries for itself, from cold flows, at the moment it
   shows.** The `LibraryCache` flows are sqldelight queries on `Dispatchers.IO`,
   started per collector. A description that composes starts its queries then,
   and draws its initial values (`null`, `emptyList()`) first: no record line,
   the platform's slug in place of its name (`rememberPlatformNames`,
   `places/Games.kt`), no primary button (`touchPrimary(game, null)`), an empty
   cover strip. Each is a line or a button that appears a frame later and moves
   what's below it. `GameSecondary` and `DetailsSecondary` load the game with
   `produceState(null)` and draw nothing until it's there; `GameScreen` and
   `DetailsScreen` load the same game again, separately.
3. **State dies with the composition.** navigation3 keeps only the top entry
   composed. While a Game page shows, the Places entry leaves the composition:
   Home's flows stop, and `DescribesNode.onDetach` (`places/Focused.kt`) clears
   `AppState.focused`. Back on Home, the lower screen has nothing to describe
   until Home has queried its shelves again, composed them, and focus has come
   back to the cover, which is the 4 blank frames, then the fresh description
   with its own initial values, which is frame 5. Opening the app takes the same
   path.
4. **A cover's size depends on its art having loaded.** `Cover`
   (`design/Cover.kt`) takes its width from the loaded image's aspect, and until
   then from `PlatformLook.boxAspect`. RomM doesn't tell us the art's size, and
   the art isn't the box: IGDB's covers are portrait for every platform, and the
   fake library's Super Famicom art is 1.37 wide where its look says 0.73. So
   the cover resizes when its art arrives, and the description puts the title
   beside the cover, so the title and facts move with it. Coil also reuses the
   painter across items: for the first frame after focus moves, `Cover` still
   reads the last art's `Success` and sizes the new art to it, even when the new
   art is in memory. `Picture` has the same stand-in, at 4:3.
5. **Two screens, one global focus.** The lower screen learns what's focused
   from `AppState.focused`, a single variable each focused item writes into and
   clears when it goes away. It isn't anyone's state, so nothing keeps it while
   its screen isn't composed, and nothing owns its lifetime.

The same pattern, not recorded here: `GameScreen`'s `rememberShownGame` and its
sections' saves, kept saves and achievements (`game/GameSections.kt`), which
grow the page as they load; `DetailsScreen`, `OpenWithScreen`, `ManualScreen`,
`SearchScreen`, `AboutScreen`, the Downloads rows (`produceState` per row), and
`HomePlace`'s five `collectAsState(null)`s. Settings is the exception that shows
the way: its lower screen reads `StateFlow`s the data layer keeps, and draws its
final layout on its first frame.

## The model

### Who owns state, and how long it lives

Each screen has one state holder, a `ViewModel`: `HomeModel`, `LibraryModel`,
`GameModel(key)`, `DetailsModel(key)` and so on. It lives exactly as long as its
entry is on the back stack: it's made when the entry is pushed, and cleared when
it's popped. It doesn't care whether the entry is composed, so a Game page over
Home leaves `HomeModel` running, and Back finds it as it was.

The holder takes `HandheldData` and the screen's key, does its work in
`viewModelScope`, and holds what the screen shows, what's focused included. The
composables read it and send it events; they don't query `data` themselves.

The places share the Places entry. Each place has its own holder there, keyed by
the place, and Home's by its start, so `goHome` starts Home over by clearing its
holder. `LibraryState`, which `AppState` holds for the app's life today, becomes
`LibraryModel`. `AppState` keeps what really is app-wide: the navigator, the
place shown, the sign-in, and the main menu.

### One holder for both screens

The lower screen is a second composition, on its own display on the Thor, so it
can't see the upper entry's `LocalViewModelStoreOwner`. navigation3's
`rememberViewModelStoreNavEntryDecorator` keeps each entry's store where only
the entry's content can reach it. So the `Navigator` owns a `ViewModelStore` for
each back stack entry, clears it when the entry leaves the stack (`back`,
`replace`, `backToStart`), and both screens use it:

```kotlin
// The upper screen: a decorator gives each entry its store.
NavEntryDecorator<Screen> { entry ->
  CompositionLocalProvider(LocalViewModelStoreOwner provides navigator.owner(entry.contentKey)) {
    entry.Content()
  }
}

// The lower screen: the current entry's store, so the same viewModel { } finds the same holder.
CompositionLocalProvider(LocalViewModelStoreOwner provides navigator.owner(navigator.current)) {
  MainSecondary(state)
}
```

`GameScreen` and `GameSecondary` both call `viewModel { GameModel(data, key) }`
and get one holder, which loads the game once.

`AppState.focused` goes. A screen's focused item is in its holder, as a key of
the focused game, platform or collection, which `describes` writes and which
isn't cleared when the item's node leaves the composition, only when the item
leaves the data. The lower screen reads its description from the holder.

### How UI state is exposed

A holder exposes one immutable state, or a few independent ones, as `StateFlow`s
made with `stateIn`:

```kotlin
class HomeModel(data: HandheldData) : ViewModel() {
  val focused = MutableStateFlow<HomeItem?>(null)
  val shelves: StateFlow<HomeShelves> =
    combine(data.recentlyPlayed, data.shelves.platforms, ...) { ... }
      .stateIn(viewModelScope, SharingStarted.Eagerly, HomeShelves.Loading)
  val description: StateFlow<Description> =
    combine(focused, shelves, data.downloads.statuses, data.records) { item, shelves, statuses, records ->
      describe(item, shelves, statuses, records)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Description.None)
}
```

Composables read it with `collectAsState()`, which on a `StateFlow` starts from
its current value. Three rules make the first frame the final layout:

- **The data layer keeps what screens share hot.** The platforms and their
  names, the shelves with their counts, download statuses, records and the
  recent games are `StateFlow`s in `HandheldData`, started once in its scope. A
  holder made later starts from their current values, not from a query.
- **A description is a pure function of state already in memory.** Moving focus
  changes a key, and the description is computed from maps the holder already
  has, in the same frame. No query starts because focus moved. What's too big to
  keep for every item, such as a platform's recent covers, is kept for the items
  on screen, or loads into a placeholder of its final size.
- **A changed key never shows the old key's value.** Where a value must load per
  item, it's `flatMapLatest` on the key, with the item's own loading state
  first: `item.flatMapLatest { covers(it).onStart { emit(Loading(it)) } }`.

`SharingStarted.Eagerly` in a holder is right, since the holder's lifetime is
already the entry's. `WhileSubscribed` would stop Home's flows while a Game page
covers it, which is the reload we're removing.

### Loading and placeholders

Loading is part of the holder's state, never a `null` a composable turns into
nothing. Each state that can load says so (`HomeShelves.Loading`,
`GameUi.Loading(title)`), and the design system draws its placeholder at the
loaded layout's size: the description's lines are there, as placeholders of one
line each, the touch buttons are there, the cover strip has its height. A Game
page opens with the title the `Screen` carries, and the cover slot and the
sections at their loading size. Loading only shows the first time a holder
loads; returning to a screen reads its holder.

### Images reserve their size

- **The layout doesn't depend on the art's width.** The lower screen's cover
  sits in a slot of fixed width, `lowerCoverHeight` times the widest box, with
  the cover centered in it, so the title and facts stay put whatever the art is.
- **The art's aspect is known after its first load.** `data` keeps the aspect of
  each cover URL it has loaded, persisted with the library cache and kept in
  memory as a map. The image loader records it on success with an
  `EventListener`; `Cover` reads it, and falls back to `boxAspect` only for art
  it has never loaded. After that, a cover draws at its own shape on its first
  frame, offline and after a restart.
- **The request has its size.** `Cover` knows its height and its aspect, so it
  gives Coil an explicit size, and Coil needn't wait for layout to start, or to
  serve a memory hit.
- **One painter per art.** A description is keyed by its item
  (`key(item) { ... }`), so a new item doesn't read the last art's state.
- The looks' box aspects get checked against the art: the Super Famicom's 0.73
  is the shape of no Super Famicom box.

### Focus and Back

Focus restoration doesn't change: each entry is a `FocusScope` whose saveable
state the navigation keeps, so Back puts focus on the item that opened the next
screen. What changes is that the data the focused item is in is still there when
focus comes back, so the item exists on the first frame and focus lands at once,
without waiting for shelves to load. Home's "focus the first game played when it
lands" logic only runs while `HomeShelves` is `Loading`, which after the first
load it never is. Back during a pop transition shows the holder's current
description on the lower screen at once.

`rememberSaveable` stays for what's view state only (scroll, a section's
position). The holder doesn't survive process death; nothing on these screens
needs to, since the cache reloads it.

## Migration

Each step ships on its own, and each fixes frames above.

0. **A frame test.** A `jvmTest` that steps `mainClock` with `autoAdvance` off,
   16 ms of real time a frame, and checks that the lower screen's text and
   bounds on frame 1 of a focus move, a Game page opening and a Back are what
   they settle to. It fails today, and each step makes a case of it pass.
1. **Hot shared state in `data`.** `platforms`, platform names, `shelves`,
   `statuses`, `recentlyPlayed`, `recentlyAdded`, and a `records` map, as
   `StateFlow`s with `stateIn(scope, Eagerly, ...)`. Screens switch to them,
   with no other change. Fixes the slug, the missing record line and primary
   button, and most of the wait on Back.
2. **Descriptions from memory.** `FocusedGame`, `FocusedPlatform` and
   `FocusedCollection` take what they show from those flows by the item's key,
   are keyed by the item, and the game's cover sits in its fixed slot. Fixes the
   last item's values on frame 1, and the title moving when art loads.
3. **Cover sizes.** The aspect cache, explicit request sizes, and fixed looks.
   Fixes the cover resizing, everywhere covers are.
4. **Holders on the back stack.** The `Navigator`'s per-entry stores, the
   decorator, and the lower screen's owner. `GameModel` first, shared by
   `GameScreen` and `GameSecondary`, then `DetailsModel` and `OpenWithModel`.
   Fixes the blank lower screen on a Game page, and its double load.
5. **Places' holders, and focus in them.** `HomeModel`, `LibraryModel`,
   `DownloadsModel`; `describes` writes to the holder; `AppState.focused` goes.
   Fixes the blank frames on Back and on opening.
6. **The rest:** Search, Manual, About and the Game page's sections, with their
   loading states sized as loaded. Then `mise run check` rejects `produceState`
   and `collectAsState` on a non-`StateFlow` in screens, the way it rejects a
   screen that styles itself.

## Rejected

- **Animating the jumps** (`animateContentSize`, crossfades): the wrong values
  still show, now with motion the vision doesn't want.
- **Keying descriptions without loaded state:** the old values go, but each move
  shows a frame of nothing in their place.
- **navigation3's ViewModel decorator as is:** its stores are reachable only
  from the entry's content, and the lower screen is another composition.
- **Holders in `AppState` for the app's life:** state that outlives its screen,
  that nothing clears, and that grows with every game opened.
- **Cropping every cover to its platform's box:** no shift ever, but it crops
  most art, since the server's art is rarely the box's shape.
- **Presenters (Molecule) or another state library:** `ViewModel` and
  `StateFlow` do it, and are what Compose Multiplatform already ships.
