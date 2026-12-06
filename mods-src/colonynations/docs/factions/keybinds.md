# Shared keybind registry (spec 00 "KEYBIND REGISTRY", spec 02 section 5.1)

Every key an in-house addon registers, its default, and the keys found taken. The same list is in code:
`src/main/java/com/aexm/colonynations/faction/KeybindRegistry.java`, kept consistent by `KeybindRegistryTest`
(no in-house default on a key listed as taken, no two in-house keys on the same key). Add a row here and an entry
there when a module adds a key.

## In-house keys

| Addon | Key mapping | Default | Purpose | Since |
|---|---|---|---|---|
| Colony Nations | `key.colonynations.panel` | Comma | Faction panel (spec 02 section 5) | 0.9.0-factions2 |
| Colony Relations | `key.colonyrelations.talk` | Mouse button 4 | Talk to the citizen under the crosshair | 0.4.1-keys (was G) |
| Colony Relations | `key.colonyrelations.journal` | Shift + Left Alt | Relationship Journal | 0.4.1-keys (was J) |

All three use NeoForge's `KeyConflictContext.IN_GAME`, so none of them fires while a screen is open. A player who
already changed a binding keeps it: Minecraft stores bindings in `options.txt` and only uses a default for a key that
has never been changed.

The Colony Relations defaults are the bindings Scott chose in the pack (`options.txt`: `key.mouse.4` and
`key.keyboard.left.alt:SHIFT`). Note: on Windows, Left Alt + Shift is also the default shortcut for switching the
input language; that only matters on a PC with more than one keyboard language.

## Keys found taken

| Key | Taken by | Source |
|---|---|---|
| K | Xaero's World Map x MineColonies (claim areas) | spec 02 section 3, its [listing](https://www.modpackindex.com/mod/233185/xaeros-world-map-x-minecolonies) |
| J | Xaero's World Map x MineColonies (building icons) | same |
| G | Fyrd 'N Fealty | Scott's `options.txt`; ground truth section 4 |
| O | Iris (shader pack selection) | Scott's `options.txt` |
| A to Z | Every letter is bound by some mod in the pack | Scott's `options.txt` |

Scott's `options.txt` was read (read only, through a session on his PC) on 2026-12-06; the file was dated
2026-12-06 06:51 UTC. Keys that were free there: comma, semicolon, F4, F6, F12, keypad 6 and keypad 7. Comma was
chosen for the panel because it is next to the letters and has no vanilla use.

## How a clash is found in another pack

On the first client tick in a world, Colony Nations logs every other key mapping bound to the panel key:
`[colonynations] the Faction panel key (,) is also bound to <mapping> (<category>); change one under Options, Controls`.
Minecraft's Controls screen also shows clashing keys in red.
