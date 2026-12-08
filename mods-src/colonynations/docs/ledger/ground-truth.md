# Realm Ledger (spec 09): Phase 0 ground truth

Read in source and on the web on 2026-12-08. Nothing here was tested in game yet; the items marked "test in Phase 1"
are exit criteria in [roadmap.md](roadmap.md).

## Sources

| Prefix | Source | Version |
|---|---|---|
| `BUI:` | BlockUI `src/main/java/com/ldtteam/blockui/` | tag `v1.21.1-1.0.212-snapshot`, the version MineColonies 1.1.1420 builds against (`../factions/ground-truth.md`). Whether it is byte-identical to the pack's CurseForge file 7541336 is `UNVERIFIED`. |
| `MC:` | MineColonies `src/main/java/com/minecolonies/` | tag `v1.21.1-1.1.1420` (the pinned release) |
| `MCR:` | MineColonies `src/main/resources/assets/minecolonies/` | same tag |
| `NF:` | NeoForge `src/main/java/net/neoforged/neoforge/` | commit `371c514c8` = 21.1.238 (`git describe --match 21.1` gives `21.1-238`; NeoForge has no per-version tags). The instance runs 21.1.268 (`2ffbdab6d`); none of the NeoForge files cited here changed between the two. |
| `NFP:` | NeoForge `patches/` (vanilla code with NeoForge's edits) | same commit |
| `FML:` | FancyModLoader `loader/src/main/java/net/neoforged/fml/` | 4.0.43 (`15c77cf`), the FML of 21.1.238 |
| `CN:` | `mods-src/colonynations/src/main/java/com/aexm/colonynations/` | `main` at `8f66bd6` |
| `CR:`, `CF:`, `CM:` | the same path in `colonyrelations`, `colonyfreight`, `colonyminds` | `main` at `8f66bd6` |

Vanilla Minecraft source is not available here (Mojang's servers are blocked), so vanilla facts come from NeoForge's
patch context or from the Minecraft Wiki and are labelled. The research notes behind this file, with every line
reference, are in the project's notes folder (`notes/ledger/research-blockui-mc.md` and `research-web.md`).

## Answers in one screen

| # | Spec 09 Phase 0 question | Answer |
|---|---|---|
| 1 | BlockUI capabilities | Enough for the whole book, with four gaps we fill ourselves: clickable text spans, mouse back/forward buttons, a book-style scrollbar, and timed animation (section 1). |
| 2 | Open a hut window remotely? | It opens, but away from the hut it is a stale, mostly dead view: 38 building actions are silently dropped beyond 15 blocks. So the Ledger offers "Open hut window" only within 15 blocks and "Locate building" otherwise (section 2, D-L2). |
| 3 | Patchouli and Modonomicon | Both run on 1.21.1 NeoForge; neither has live server data, so live pages need BlockUI anyway. Recommendation: BlockUI throughout, Codex included (section 3, D-L1). |
| 4 | HUD tracker | `RegisterGuiLayersEvent`, ordered only against vanilla layers; our layer must hide itself under F1 and F3; MineColonies has no HUD layer; Xaero's minimap sits top-left by default (section 4). |
| 5 | MineColonies' look | Vanilla font, black body text, red titles, `builder_paper` pages, the 374x243 `townhall_book.png`, ribbon bookmarks, red wax seals (section 5). |
| 6 | Pause | BlockUI windows choose: XML `pause` attribute, default off. The single-player game pauses while a pausing screen is open and the world is not open to LAN (section 6). |
| 7 | Sleep and `/time` | Both change only the day-time counter; the game-time (total ticks) counter is untouched. `/time set` can move the day number backwards (section 7). |
| 8 | Config storage | NeoForge 21.1 reads SERVER configs from the instance's `config/` folder for every world; a world's `serverconfig/` copy wins only if it exists. NeoForge's own config screen can edit them in a local world (section 8). |

---

## 1. BlockUI capabilities

### 1.1 Custom widgets

- An addon can add its own pane type and use it as an XML tag: `Loader.INSTANCE.register(String name,
  Function<PaneParams, ? extends Pane>)` is public (`BUI:Loader.java:80-88`); a duplicate name throws
  `IllegalArgumentException` (`:82-85`). Built-in tags are registered in the Loader's constructor (`:34-54`): `view`,
  `group`, `scrollgroup`, `list`, `text`, `button`, `toggle`, `input`, `image`, `box`, `itemicon`, `entityicon`,
  `switch`, `dropdown`, `overlay`, `gradient`, `zoomdragview`, `checkbox`; `layout source="..."` includes another file
  (`:117-121`).
- A pane subclass takes a `(PaneParams)` constructor and overrides `drawSelf` (`BUI:Pane.java:406`), `drawSelfLast`
  (`:419`), `handleClick` (`:634`), `onKeyTyped` (`:674`), `onUpdate` (`:682`), `scrollInput` (`:797`) or
  `onMouseDrag` (`:905`). Containers extend `View` (`BUI:views/View.java:54-67`).
- Panes can also be built in Java (`View.addChild`, `BUI:views/View.java:294-309`). Colony Freight already adds its own
  `NetworkMapPane extends Pane` this way (`CF:ui/NetworkMapPane.java:14`, `CF:ui/WindowDispatch.java:96-99`).
- Every `assets/<ns>/gui/**/*.xml` is parsed on resource reload (`BUI:Loader.java:194`); a fragment can be loaded into an
  existing view with `Loader.createFromXMLFile(rl, view)` (`:154-171`), as `CN:ui/TownHallTabs.java:70` does.

### 1.2 Scroll views

- `list` (`BUI:views/ScrollingList.java:20`) is a virtualised list: rows come from a `DataProvider`
  (`getElementCount`, `updateElement(index, row)`, optional variable row heights, `:103-128`, `:189-236`) and only
  visible rows get panes (`BUI:views/ScrollingListContainer.java:101-187`). It needs an XML row template (`:110-114`).
- `scrollgroup` (`BUI:views/ScrollingGroup.java:12`) stacks fixed children and scrolls them.
- The scrollbar's colours are hard-coded fields (`BUI:controls/Scrollbar.java:25-78`): a parchment scrollbar needs a
  subclass.
- `switch` (`BUI:views/SwitchView.java`) shows one child at a time with `nextView()`/`previousView()`; MineColonies'
  own page arrows use it (`MC:core/client/gui/AbstractWindowSkeleton.java:74-90`).

### 1.3 Rich text with clickable spans

- `Text` draws Minecraft `Component`s with their styles (colour, bold, italic, underline) through the vanilla font
  (`BUI:controls/AbstractTextElement.java:204-222`, `:363`).
- **Gap:** it ignores `ClickEvent` and `HoverEvent`; no text class overrides `handleClick`. `AbstractTextBuilder` can
  put a ClickEvent into a span (`BUI:controls/AbstractTextBuilder.java:359-363`) but nothing reads it back.
- MineColonies makes links with buttons (`MC:core/client/gui/townhall/WindowMainPage.java:349-362`).
- **Ledger plan:** a `LinkText` pane (our own tag) that maps a click to the line in its wrapped text and the span's
  style at that x, then follows our own link id. The vanilla method to find the style at a width
  (`StringSplitter#componentStyleAtWidth`) is `UNVERIFIED`; fallback: lay out each link as its own transparent button
  over the text, which BlockUI supports today.
- Gotchas: text without `wrap="true"` keeps only its first line (`BUI:controls/AbstractTextElement.java:262-266`);
  wrapped text is cut at the box height with no ellipsis (`:228-236`). Long translations need `wrap` and a scroll view.

### 1.4 Item and entity rendering (portraits)

- `itemicon` takes an item id or `setItem(ItemStack)` (`BUI:controls/ItemIcon.java:69-87`) and adds the item tooltip
  (`:207-214`).
- `entityicon` takes an entity id, `EntityType` or a live `Entity`, plus `yaw`, `pitch` and `head`
  (`BUI:controls/EntityIcon.java:36-110`); `setEntity(EntityType)` creates a new entity in the client level (`:65-77`).
  The Faction panel already uses both for card portraits and banners (`colonynations` resources `gui/factions.xml`).

### 1.5 Image textures

- `image` draws an atlas sprite (with the sprite's own stretch, tile or nine-slice scaling from its `.mcmeta`) or a
  plain texture region (`BUI:controls/Image.java:57-72`, `:219-253`; nine-slice in `BUI:UiRenderMacros.java:403-450`).
- A mod atlas is added with `AtlasManager.INSTANCE.addAtlas(...)` from `RegisterClientReloadListenersEvent`
  (`BUI:AtlasManager.java:43-50`), as MineColonies does (`MC:core/event/TextureReloadListener.java:73-79`).
- Buttons (`button`) use the same image resolver, so atlas and nine-slice buttons work
  (`BUI:controls/ButtonImage.java:67-77`, `:233-241`).

### 1.6 Animations (page turns)

- No partial tick reaches a pane: `BOScreen.render` ignores it (`BUI:BOScreen.java:52-144`) and `drawSelf` has no time
  argument. `onUpdate` runs 20 times a second (`BUI:BOScreen.java:283-305`); `drawSelf` runs every frame.
- **Ledger plan:** time the page turn from the clock in `drawSelf` (start time stored on the page change), with
  `BOGuiGraphics`'s pose stack for the fold (`BUI:BOGuiGraphics.java:30`). This is render timing and changes no game
  state, so a real-time clock is allowed here (audit fix S09-2). Skippable with a setting and by any click.

### 1.7 Keyboard and mouse input

- Keys go to the focused pane, then to `BOWindow.onUnhandledKeyTyped` (`BUI:views/BOWindow.java:205-239`); Escape
  clears focus first, then closes (`:224-239`). `BOScreen.keyPressed` passes `('\0', keyCode)` and `charTyped` passes
  `(char, …)`, so a printable key reaches `onKeyTyped` twice (`BUI:BOScreen.java:146-183`): handlers check `ch == '\0'`.
  A focused text field eats arrow keys (`BUI:controls/TextField.java:216-246`), so page-turn keys apply only without
  focus.
- **Gap:** `BOScreen.mouseClicked` handles only the left and right buttons and returns false for the rest
  (`BUI:BOScreen.java:185-212`), so mouse back/forward never arrive. BlockUI's own `HookWindow` installs a `BOScreen`
  subclass through the protected `screen` field (`BUI:hooks/HookWindow.java:21`, `BUI:views/BOWindow.java:37`); the
  Ledger does the same to read buttons 4 and 5 (GLFW constant names `UNVERIFIED`, values 3 and 4 zero-based).
- The wheel reaches `window.scrollInput` only when the vertical delta is not zero (`BUI:BOScreen.java:214-233`) and goes
  to the child under the cursor first (`BUI:views/View.java:138-142`); the book turns pages when no child used it.

### 1.8 GUI scales 1 to 4 and small screens

- A window has a fixed logical size (XML `size`, default 420x240, `BUI:views/BOWindow.java:27-32`) and a render type that
  sets its scale every frame (`BUI:BOScreen.java:69-81`). The default, `OVERSIZED_VANILLA` (`BUI:views/BOWindow.java:52`,
  `:311-315`), uses `fs = min(max(screenW,320)/w, max(screenH,240)/h)`; the scale is `fs` when `fs < 1`, else
  `min(floor(fs), userGuiScale)`.
- Worked example for a 374x243 book (the size of MineColonies' town hall book):

  | Screen | fs | GUI 1 | GUI 2 | GUI 3 | GUI 4 |
  |---|---|---|---|---|---|
  | 1920x1080 | min(1920/374, 1080/243) = min(5.13, 4.44) = 4.44 | 1 | 2 | 3 | 4 |
  | 1366x768 | min(3.65, 3.16) = 3.16 | 1 | 2 | 3 | 3 |
  | 1280x720 | min(3.42, 2.96) = 2.96 | 1 | 2 | 2 | 2 |
  | 640x480 | min(1.71, 1.98) = 1.71 | 1 | 1 | 1 | 1 |

  A screen smaller than 320x240 is treated as 320x240 (`BUI:BOScreen.java:63-64`), so a 374-wide book can run off
  the edge there; below `fs = 1` text is scaled down and goes soft (`BUI:controls/AbstractTextElement.java:323`).
- **Ledger plan:** two layouts, a two-page spread (about 374x243) and a single page (about 190x243). The book picks the
  single page when the spread's `fs` would fall below 1, which matches spec section 1 ("on narrow screens it collapses
  from two-page spreads to a single page"). Tested at GUI scales 1 to 4 on 1920x1080, 1366x768 and 1280x720 in
  Phase 6.

### 1.9 Tooltips

- Any pane takes `tooltip="…"` or a hover pane (`BUI:Pane.java:87-89`, `:836-888`); tooltips stay on screen and wrap at
  208 px (`BUI:controls/Tooltip.java:25`, `:121-200`). Item and entity icons add their own.

## 2. Opening a MineColonies hut window from the book

- A client opens a hut window with `IBuildingView#openGui(false)` (`MC:api/colony/buildings/views/IBuildingView.java:143`).
  The implementation has no range or permission check (`MC:core/colony/buildings/views/AbstractBuildingView.java:353-367`);
  the hut block checks `Action.ACCESS_HUTS` on the client first (`MC:api/blocks/AbstractColonyBlock.java:186-229`).
- **Data is stale away from the colony.** Owners and officers get a full colony view at login
  (`MC:core/event/EventHandler.java:352-366`). After that, views and building updates go only to "close subscribers",
  the players standing in one of the colony's claimed chunks (`MC:core/colony/managers/ColonyPackageManager.java:111-135`,
  `:202-254`; `MC:core/event/EventHandler.java:243-282`).
- **Actions fail away from the hut.** `AbstractBuildingServerMessage.onExecute` is `final` and returns silently, with no
  message, when the player is more than 15 blocks from the hut
  (`MC:core/network/messages/server/AbstractBuildingServerMessage.java:69-75`; `DEFAULT_RANGE = 15` in
  `MC:core/network/IRangeRestrictedPacket.java:13-21`). 38 message types extend it, among them hire and fire, build
  requests, renames, recalls, recipes and minimum stock. The hut inventory also needs 15 blocks
  (`MC:core/network/messages/server/colony/OpenInventoryMessage.java:136`, `:152`).
- Settings toggles work from anywhere with `MANAGE_HUTS`
  (`MC:core/network/messages/server/colony/building/TriggerSettingMessage.java:23`, `:83-96`).
- MineColonies itself never opens a hut window remotely: every `openGui` caller is the hut block, a "back" button of a
  window opened from the hut, or the town hall after founding. Its remote items open other windows (colony map,
  clipboard, resource scroll; `MC:core/items/ItemColonyMap.java:93-104`, `ItemClipboard.java:108-128`,
  `ItemResourceScroll.java:60-89`).
- Lifting the 15-block rule would need a Mixin into MineColonies' networking: not allowed without Scott (CLAUDE.md).
- **Decision D-L2 (ours, flagged):** "Open hut window" is offered only when the player is within 15 blocks of that hut
  and has `ACCESS_HUTS`; it opens with `openAsLayer()` so Escape returns to the book (`BUI:views/BOWindow.java:166-169`,
  `:244-247`; whether MineColonies' internal `.open()` calls keep the book underneath is a Phase 1 test). Otherwise the
  link offers "Locate building" (waypoint or particle trail) and the Ledger's own read-only page, built from our own
  server snapshot, never from the client's stale colony view.

## 3. Guidebook mods: Patchouli and Modonomicon

| | Patchouli | Modonomicon |
|---|---|---|
| Latest for 1.21.1 NeoForge | `Patchouli-1.21.1-93-NEOFORGE.jar` (Modrinth, 2026-03-08; git tag `release-1.21.1-93`) | `modonomicon-1.21.1-neoforge-1.123.3.jar` (Modrinth, 2026-12-06; tag `release/v1.21.1-1.123.3`) |
| Dependencies | NeoForge only (its `neoforge.mods.toml`) | NeoForge only; JEI and Patchouli optional |
| In Scott's packs | In Arcanus Ex Machina (CurseForge 306770, file 7730942, `pack/manifest.json` on branch `chore/repo-scaffold`). In the MineColonies Addons Test instance: `UNVERIFIED` (its 33-mod list is not in the repo). | Not in Arcanus Ex Machina |
| License | Code and assets CC BY-NC-SA 3.0 (`README.md` line 50, `LICENSE`) | Code MIT; assets stated as CC BY 4.0 (Modrinth, `gradle.properties`) and as CC BY-SA 4.0 (README, license file): conflicting |
| Custom page content in Java | Yes: `patchouli:custom` components implementing `ICustomComponent` (`render` every frame, `onDisplayed`, `mouseClicked`) | Yes: `LoaderRegistry.registerPageLoader` + `PageRendererRegistry.registerPageRenderer` |
| Live server data | No channel; a custom component can draw from a client cache our own mod syncs | No live channel; the only server text hook runs once per book at pre-render (`LoaderRegistry.registerDynamicTextMacroLoader`) |
| Open at an entry from code | `PatchouliAPI.openBookEntry(...)` (public API) | `BookGuiManager.openEntry(...)`, public but not in its API package |
| Link to another mod's screen | Only through our own Java click handler | Same |
| Search | Entry titles and item names only (`client/book/BookEntry.java:197-209`) | Full text |
| Bookmarks | Client-side file `patchouli_data.json` in the game folder (outside the world) | Server-side per player |
| Pauses the game | Only with `pause_game: true` | Never (`isPauseScreen` returns false) |
| Content | `book.json` in a datapack, entries in resource-pack assets | Datapack |

Sources: each mod's source at the tags above and its Modrinth API entry; the full quotes are in the research notes.

**Decision D-L1 (the spec's default, kept): BlockUI throughout, Codex included.** Reasons:
1. Neither mod shows live data; every live chapter needs BlockUI anyway.
2. The spec wants one search over pages, entities and Codex articles, one A-Z index, one set of bookmarks and links from
   every term to the Codex and back. A second book engine splits all four: Patchouli searches titles only and keeps
   bookmarks outside the world save; Modonomicon's links and search stay inside its own book.
3. Adding a mod to the test instance is a charter item for Scott, and Patchouli's NonCommercial/ShareAlike license or
   Modonomicon's unclear asset license would need his check.
4. The Codex text already exists as data in Colony Nations (government, religion and capitals historical basis pages,
   generated by `tools/textgen`), so a BlockUI "Codex article" template reads the same data the Town Hall pages read.

If Scott later wants Patchouli for the Codex (it is in Arcanus Ex Machina), the Codex template can export the same
articles to a Patchouli book; nothing in the Ledger depends on it.

## 4. HUD tracker registration

- Register on the mod bus with `RegisterGuiLayersEvent` (`NF:client/event/RegisterGuiLayersEvent.java:33`):
  `registerAbove/Below(other, id, layer)` or `registerAbove/BelowAll`; `other` must be a vanilla layer from
  `VanillaGuiLayers` or one of our own ("Do not use other mods' layers", `:54-55`; enforced at `:138`).
- Vanilla layer order (`NF:client/gui/VanillaGuiLayers.java:18-42`): camera overlays, crosshair, hotbar, jump meter,
  experience bar, health, armour, food, vehicle health, air, selected item name, spectator tooltip, experience level,
  effects, boss overlay, sleep overlay, demo overlay, debug overlay, scoreboard sidebar, overlay message, title, chat,
  tab list, subtitles, saving indicator.
- Vanilla layers are hidden under F1 by a wrapper (`NFP:net/minecraft/client/gui/Gui.java.patch` line 89); modded layers
  are inserted without it (`NF:client/event/RegisterGuiLayersEvent.java:144`), so **our layer must return early when
  `options.hideGui` is set and when the F3 screen shows** (`gui.getDebugOverlay().showDebugScreen()`, the check
  NeoForge itself uses at `Gui.java.patch` line 274).
- Neighbours: MineColonies registers no HUD layer; it adds F3 text, a vanilla "Colony Raid" boss bar at the top centre
  and action-bar messages (`MC:core/event/ClientEventHandler.java:413-445`,
  `MC:core/colony/events/raid/HordeRaidEvent.java:82`). Xaero's Minimap sits in the top-left corner by default and can be
  moved ("Can be placed anywhere on the screen using the 'Change Position' setting", its Modrinth page); where Scott has
  it is `UNVERIFIED`. Vanilla status-effect icons sit top right.
- **Ledger plan (Phase 4):** register `colonynations:ledger_trackers` above `minecraft:boss_overlay`, anchored to the
  right edge below the status-effect icons by default, so it clears Xaero's default corner, the boss bar and the effect
  icons; position, scale and opacity are display options. Trackers are also drawn, clickable, over the chat and
  inventory screens (spec 4.3).

## 5. How MineColonies' windows look

- Pages: `textures/gui/builderhut/builder_paper.png` (192x240, drawn at 190x244) is the base of every hut window
  (`MCR:gui/layouthuts/layouthutpageactionsminwoinv.xml:4`). The town hall is a book: `textures/gui/townhall_book.png`
  (374x243) at 75,0 in a 524x290 window, with ribbon bookmarks `bookmark_short_ribbon_0[1-6].png` (31x14), hover labels
  `bookmark_ribbon_0N.png` and red wax seal buttons `red_wax_*.png` (17x17) (`MCR:gui/townhall/windowtownhall.xml:1-70`).
  Colony Nations' Faction panel already draws `townhall_book.png` by reference.
- Buttons: `builderhut/builder_button_medium.png` (86x17) and `builder_button_medium_large.png` (129x17) are the common
  ones, with `_disabled` variants, `button_x.png` to close and `builderhut/turn_page_left|right.png` (18x10) for pages
  (`MCR:gui/windowinfo.xml:10-12`).
- Text: the vanilla font only (no `assets/minecolonies/font`; BlockUI draws with `mc.font`), no shadow; body text
  black, titles red, white on ribbons; `textscale` 0.8 is common. MineColonies reuses layouts through
  `<layout source>` includes, not style sheets.
- Licence: MineColonies is GPL-3.0. The Ledger references its textures from MineColonies' own jar, as the Faction panel
  does, and ships no copy. Any texture of our own is drawn for this project and listed in CREDITS.md.

## 6. Pause

- `BOScreen.isPauseScreen()` returns `window.doesWindowPauseGame()` (`BUI:BOScreen.java:339-343`), which is the XML
  `pause` attribute, default `false` (`BUI:views/BOWindow.java:42`, `:107`), or a subclass override.
- The game pauses when a single-player server exists, the open screen's `isPauseScreen()` is true and the world is not
  open to LAN (`NFP:net/minecraft/client/Minecraft.java.patch` lines 174-183). NeoForge adds a cancellable
  `ClientPauseChangeEvent.Pre`.
- No screen of our four mods pauses today (single-player audit, code finding F5).
- **Unknown, test in Phase 1:** whether the paused integrated server still answers the book's page requests
  (`UNVERIFIED`, R-L3). Until it is tested the design does not depend on it: the book asks for its first page's snapshot
  before it pauses, keeps a client cache and shows cached pages while paused.

## 7. Time counters: sleep and `/time`

- Sleep: when everyone sleeps and `doDaylightCycle` is on, `ServerLevel.tick` sets only the day time, to the next
  multiple of 24000, through NeoForge's `SleepFinishedTimeEvent` (`NFP:net/minecraft/server/level/ServerLevel.java.patch`
  lines 33-40; `NF:event/level/SleepFinishedTimeEvent.java`). Game time advances only in `tickTime` (patch lines 62-66).
- `/time set` sets the daylight-cycle time; "the 'day' value returns to 0" after `/time set day` (Minecraft Wiki,
  Commands/time). `/time add` adds to it. Neither touches game time; this follows from `setGameTime` being called only
  in `tickTime`.
- A paused single-player game "completely freezes" (Minecraft Wiki, Pause menu), so both counters stop.
- NeoForge 21.1 also lets a mod or `/neoforge day` change how fast the day time runs (`ServerLevel.setDayTimePerTick`,
  patch lines 319-341), so day time and game time can drift apart in rate too.
- Today the mods count days four ways (audit code finding F3): Colony Nations from day time (a slept night is a day),
  Colony Relations from its own hour clock on day time, Colony Freight and Colony Minds from game time, and Freight's
  daily count from MineColonies' colony day. Spec 09's default is game time. This is question Q-L1 for Scott.

## 8. Where settings are stored, and editing them in game

- `ModConfig.Type.SERVER` is loaded when a server starts: `ConfigTracker.loadConfigs(SERVER, FMLPaths.CONFIGDIR,
  <world>/serverconfig)` (`NF:server/ServerLifecycleHooks.java:62`, `:96`); the integrated server calls this each time
  a single-player world loads.
- The world folder is only an override: `resolveBasePath` uses `<world>/serverconfig/<file>` if that file exists, else
  the instance's `config/` folder (`FML:config/ConfigTracker.java:149-158`). A missing file is seeded from
  `defaultconfigs/` (`:59`, `:173-176`). NeoForge's 1.21.1 docs say the same: SERVER configs load "from the config
  folder" and "can be overridden for each world" (docs.neoforged.net, 1.21.1, Configuration). So **today every world
  shares one `colonynations-server.toml`**, which matches the instance (`config\colonynations-server.toml`, no
  `serverconfig` copy in `saves\TEST`, per the 2026-12-08 install notes).
- NeoForge's built-in `ConfigurationScreen` can edit SERVER configs while a local, non-LAN world is loaded
  (`NF:client/gui/ConfigurationScreen.java:301-312`; docs: "Server configs are only editable in the screen when playing
  on a world locally"). It saves back to the file it loaded (`FML:config/ConfigTracker.java:197`), usually the shared
  one. None of our mods registers it (`IConfigScreenFactory`: no hits).
- **Ledger plan (D-L6, ours, flagged):** the Settings chapter's World Settings edit the SERVER options of every module
  on the integrated server (the client sends a validated change; the server sets the `ModConfigSpec` value and saves).
  The first edit in a world copies the shared file to `<world>/serverconfig/` and writes there, so settings become per
  world as the spec asks; the switch to that copy takes effect from the next world load (FML picks the file at load),
  which the page says. Display options (scale, palette, text size, HUD position) stay in a CLIENT config.
