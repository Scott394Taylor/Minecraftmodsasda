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
   Home opens the contents, Backspace goes back, the search box takes Enter).
2. The search box: typing a comma (the panel key) writes a comma instead of closing the book; Escape leaves the box.
3. The ribbons' dots and the contents' "new" counts, at GUI scales 1 to 4.
4. The book without Xaero's maps (the Territory map button opens the schematic map).

Results of the in-game checks are written here once Scott has done them.
