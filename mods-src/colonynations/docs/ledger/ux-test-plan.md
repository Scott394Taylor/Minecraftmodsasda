# Realm Ledger: UX test plan (spec 09 deliverable 7)

Each task starts at the table of contents (the book opened with the Faction panel key, comma by default, then Home).
A **click** is one press on a row, a ribbon, a letter or the Find button; typing in the search box is not a click.
Pass: the task ends on the page named, within three clicks, and that page shows what the task asks for.

"Automated" names the GameTest that walks the same links on the CI server (the server builds every page the book
shows, so the links and what they show are tested; the window itself is not drawn in CI). "In game" is the check for
Scott in the MineColonies Addons Test instance, where the window is drawn.

| # | Task | Path (clicks) | Pass criteria | Automated | Result |
|---|---|---|---|---|---|
| U1 | Open the Historical Basis for the Jarldom | Codex (1), Forms of government (2), Jarldom (3) | The article shows the model, the institutions with their source labels and "Sources: basis-jarldom ..." | `LedgerCodexGameTests.ledgerCodexJarldomInThreeClicks` | Pass in CI (PR 153, 72 of 72) |
| U2 | Find a faction's leader (the spec's "Find Frostholm's leader's hidden agenda"; leaders' agendas are not built yet, spec 10 plans them) | Index (1), the letter (2), the leader's row (3), which opens the faction's page; or type the name and press Find (1) | The leader's row names the leader and the faction; an unmet faction's leader is never listed | `LedgerIndexGameTests.ledgerIndexFindsALeaderInThreeClicksAndNothingUnknown` | Pass in CI (PR 154, 73 of 73) |
| U3 | Resolve the oldest pending decision | Today (1), the first decision row (2), Choose an answer (3) | Today lists open decisions most urgent first; decisions with the same urgency oldest first (D-L8, `Urgency.order`); the card runs the same action as the Town Hall | `LedgerDecisionsGameTests.ledgerDecisionQueueToastsAndSince` (order and card; the answer itself is the Nations bookmark's own action) | Pass in CI (PR 149) |
| U4 | Pin the siege timer (sieges are spec 10's; the same steps pin any tracked decision or event today) | Today (1), the decision or siege row's Pin (2) | The tracker shows on the HUD with its countdown; clicking it opens its page; it survives a save and reload; it unpins itself when the event ends | `LedgerDecisionsGameTests.ledgerTrackersPinSurviveReloadAndEnd` | Pass in CI (PR 151); siege trackers wait for spec 10 to register their kind |
| U5 | See what is new in War since you last looked | the War ribbon shows a dot; War (1) | The contents row says "N new", the War cover's status line says how many alerts are new; leaving War clears both | `LedgerUnreadGameTests.ledgerChaptersCountWhatIsNewSinceYouLastLooked` | Pass in CI (PR 156, 74 of 74) |
| U6 | Open a met faction's page | Diplomacy (1), the faction (2) | The faction's overview with its tab links; an unmet faction is not listed | `LedgerPagesGameTests.ledgerPagesShowOnlyMetFactions` | Pass in CI (Phase 2) |
| U7 | Open your Government's events | Government (1), Events (2) | The Town Hall's Government events page, its answers working from the book | `LedgerTownHallGameTests.ledgerGovernmentWarAndSettlementPages` | Pass in CI (Phase 3a) |

## In-game checks for Scott (the window drawn)

1. Each task U1 to U7 by mouse, counting clicks; then U1, U2 and U5 by keyboard only (Left and Right step chapters,
   Home opens the contents, Backspace goes back, Up, Down and Enter press a row's button, Tab and Enter search).
2. The search box: typing a comma (the panel key) writes a comma instead of closing the book; Escape leaves the box.
3. The ribbons' dots and the contents' "new" counts, at GUI scales 1 to 4.
4. The book without Xaero's maps (the Territory map button opens the schematic map).

5. Settings, Text size: each of the four sizes; rows stay whole (2 or 3 lines a row), nothing is cut at GUI scales 1 to 4.
6. Settings, Colours: the two sample lines in each palette start with "+" and "!"; Today and a Codex article show the
   marks.
7. Keyboard only: Down and Up move the "> " marker over rows with buttons, Enter presses the button, Page Up and Page
   Down scroll, Tab enters the search box and leaves it.
8. Hover the back, forward, Contents and Find controls: each shows its tooltip with its key.
9. Pseudo-locale: put the pack built by `python3 -I tools/l10n/ledger_text.py pseudo <folder>` into the instance's
   `resourcepacks` folder, enable it above the mods, open the book: every text is bracketed and accented, rows wrap,
   button labels shrink inside their buttons, titles are not cut.

10. World settings: Settings, World settings, Realm Ledger, ledger: switch `pauseWhileOpen` off, close and reopen the
    book (the world keeps running), then quit and load the world again: still off, and
    `saves\<world>\serverconfig\colonynations-ledger-server.toml` exists; another world still pauses.

Results of the in-game checks are written here once Scott has done them.

## Accessibility and localization checks (spec 09 deliverable 9)

What spec 09 section 5.3 and Rule 7 ask for, what the book does (design section 23) and how it was checked. "Pure"
means a JUnit test that runs without the game; "CI" a step of the Colony Nations workflow; "in game" one of the checks
above.

| Requirement | Built | Checked | Result |
|---|---|---|---|
| Colourblind-safe palette (5.3) | Settings, Colours: standard or Okabe and Ito blue #0072B2 and vermillion #D55E00 | Pure `BookAccessTest` (values); in game 6 | Pure pass; in game open |
| Never colour alone (5.2) | "+ " and "! " on every good and warning line, in both palettes; counts and states in words | Pure `BookAccessTest` (marks); in game 6 | Pure pass; in game open |
| Text size option (5.3) | Settings, Text size: 0.6, 0.7, 0.85, 1.0; 3 or 2 lines a row | Pure `BookAccessTest` (lines fit the row); in game 5 | Pure pass; in game open |
| Every action by keyboard (5.3, 3) | Up/Down/Enter rows, Page Up/Down, Tab search, Left/Right chapters, Home, Backspace, Alt+Left/Right, the panel key | Pure `BookAccessTest` (row stepping, scrolling); in game 1 and 7 | Pure pass; in game open |
| Keys listed in Settings (3) | Two Settings rows list every key | In game 7 | Open |
| Tooltips on every icon (5.3) | Back, forward, Contents, Find; ribbons show their title on hover | In game 8 | Open |
| Long translations do not overflow (5.2, Rule 7) | Rows wrap; button labels shrink to fit, down to 0.45 | CI `ledger_text.py check` (estimate, R-L28); in game 9 | CI: English 0 overflowing of 49 one-line texts; pseudo 3 at the 0.45 floor (below) |
| Pseudo-locale (deliverable 6) | `tools/l10n/ledger_text.py pseudo`, a resource pack over en_us.json | CI builds it on every run; in game 9 | CI pass; in game open |

Overflow check at 0.132.0-ledger6b (estimated widths, UNVERIFIED glyph table; a label is drawn at the scale shown):

| Text | Room (px) | Scale English | Scale pseudo | Note |
|---|---|---|---|---|
| Contents button (`colonynations.ledger.contents`), both layouts | 44 | 0.60 | 0.48 | Shrinks in pseudo |
| Row button "Change" | 32 | 0.70 | 0.46 | Shrinks in pseudo |
| Row button "Dismiss" | 32 | 0.70 | 0.45 | Pseudo text wider than the button at the floor |
| Row button "Unpin" | 32 | 0.70 | 0.62 | Shrinks in pseudo |
| Row button "Locate" | 32 | 0.70 | 0.48 | Shrinks in pseudo |
| Spec 10's "Denounce" (`colonynations.overhaul.ledger.leader.confirm`) | 32 | 0.67 | 0.45 | English shrinks a little; pseudo over at the floor |
| Spec 10's "Denounce..." (`...leader.denounce`) | 32 | 0.59 | 0.45 | English shrinks; pseudo over at the floor |
| Spec 10's decree "Issue" (`...decree_issue`) | 32 | 0.70 | 0.59 | Shrinks in pseudo |

Every chapter title (with its numeral) and every breadcrumb fits in English and in pseudo text. The pseudo text doubles
short strings, more than most translations need; a real translation of "Dismiss" up to about 11 characters would fit.

