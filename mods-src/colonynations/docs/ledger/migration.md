# Realm Ledger: migration of earlier screens (spec 09 section 7, Phase 3c)

Phase 3c's exit is that no feature reachable before the book is lost, and that switching the book off
(`ledger.enabled = false` in `colonynations-ledger-server.toml`) brings every earlier screen back (D-L14). This file is
the checklist, one row per earlier screen as the code really is (R-L15: spec section 7 names some screens differently).
"Book" is where the screen's information or controls are now; "Before" is how the player reached the screen.

Status as of 0.116.0-ledger3c2 (provisional, Phase 3c part 2; part 1 was 0.114.0-ledger3c, PR #142). Part 2 added "Open hut window" in range and "Locate
building" (D-L2) on the Settlements Buildings page.

| Earlier screen (owner) | Before | In the book | Still reachable as before? | Status |
|---|---|---|---|---|
| Faction panel and its key (02) | Comma key | Realm (own faction's tabs), Diplomacy (every met faction's tabs), Settlements cover and capital page; the comma key opens the book (D-L3) | Only while the Ledger is off, or from a chapter cover the server does not serve | Done (0.105, 0.108, 0.110) |
| Capitals "Show" news link (08) | Click on the capital news line opened the panel on that faction | Opens the book at that faction's Diplomacy Settlements page (D-L31) | With the Ledger off, the panel as before | Done (3c part 1) |
| Town Hall Nations bookmark (Factions core) | Town Hall window, Nations tab | Diplomacy (factions, talks), Economy (trade board, markets, contracts, projects) | Yes, the window stays; its first row opens the same page in the book (D-L29) | Done (3b, 3c part 1) |
| Nations bookmark's Ledger page (Factions core) | Nations tab, "Ledger" | Becomes the Chronicle in Phase 4; until then the window's book row opens Diplomacy | Yes | Waits for Phase 4 |
| Nations bookmark's events (Factions core) | Nations tab, "Events" | Decision cards in Phase 4 | Yes | Waits for Phase 4 |
| Town Hall Government bookmark and War Room (01) | Town Hall window, Government tab; a faction's Diplomacy tab (War Room) | Government (all pages), War (wars, captives), Economy (Treasury, Markets), Settlements (Outposts); the War Room on a faction's Talks page | Yes, the window stays; its first row opens the same page in the book | Done (3a, 3c part 1) |
| Town Hall Religion bookmark (07) | Town Hall window, Religion tab | Faith (all seven pages) | Yes, the window stays; its first row opens the same page in the book | Done (3b, 3c part 1) |
| Outpost bookmark on an outpost's Town Hall (05) | The outpost's Town Hall window | Settlements, Outposts page (the Government bookmark's list with charter, walls, abandon) | Yes, the window stays (a hut window, spec 7); its first row opens Settlements, Outposts | Done (3a, 3c part 1) |
| Schematic territory map (03) | F6 | Territory cover's "Open" button (D-L25) | Yes, F6 | Done (3b) |
| Xaero map layers (03) | Xaero's maps, semicolon key | Stay on Xaero's maps (spec 7); Territory cover says so | Yes | Done (3b) |
| Balance of Power rows, ranking (04) | Faction panel Statistics tab | Realm, Statistics; Diplomacy, a faction's Statistics | With the Ledger off | Done (2) |
| Treasury, Market, Storehouse windows (06) | The huts | Economy: Treasury and Markets pages (summaries) | Yes, hut windows stay | Done (3a); hut window: Settlements, Buildings page (part 2) |
| Temple window (07) | The temple hut | Faith, Clergy page | Yes, hut window stays | Done (3b); hut window: Settlements, Buildings page (part 2) |
| Core Buildings window (08) | The capital huts | Settlements, capital page (slots, Demolish) | Yes, hut windows stay | Done (3a part 2); hut window: Settlements, Buildings page (part 2) |
| Diplomatic conversation, AI-town talk (01, Factions core) | Talking to an AI town's leader | Stays (spec 7: "opened from Diplomacy"); the Talks page holds the in-person options | Yes | Unchanged |
| Colony Freight Dispatch tab, KPIs | Warehouse window | Logistics: waits for a Colony Freight release that registers pages over IMC (D-L26, R-L9) | Yes | Waits for that release |
| Colony Relations Journal and its key, Social tab, event windows | Shift + Left Alt; Town Hall; pop-ups | People: waits for a Colony Relations release (IMC); the Journal key is retired in that release, not here | Yes | Waits for that release |
| Colony Minds explanations, hazard reports | Colony Minds | People: waits for a Colony Minds release (IMC) | Yes | Waits for that release |
| Hut windows from the book (D-L2) | The hut block | "Open hut window" within 15 blocks with `ACCESS_HUTS`, else "Locate building" | Yes | Done (3c part 2, design 15) |

## Keys (spec 7 "Keybind registry")

- One primary key opens the book: `key.colonynations.panel`, comma (D-L3).
- Chapter keys `key.colonynations.ledger.<chapter>` exist for all 15 chapters and are unbound by default (D-L30). Bind
  one under Options, Controls, "Colony Nations"; it opens the book at that chapter's cover.
- Xaero layer toggles stay with the map modules (semicolon for the territory layer, F6 for the schematic map).
- `docs/factions/keybinds.md` and `faction/KeybindRegistry` list them; `KeybindRegistryTest` checks the chapter keys
  are unbound and that no two bound in-house keys share a key.

## Switching the book off

With `ledger.enabled = false`: the comma key opens the Faction panel (D-L14); the Town Hall bookmark windows get no
book row (the server adds it only while the book is on); chapter keys and the Capitals "Show" link open the Faction
panel (the "Show" link on its faction, as before); hut windows and the Town Hall tabs are untouched either way.
