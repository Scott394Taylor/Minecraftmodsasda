# Open questions

Spec defaults are used until Scott says otherwise.

| # | Question | Default in code |
|---|---|---|
| Q1 | Officers resolve colony events? | No (`officersCanLead = false`) |
| Q2 | Leader household children on? | Yes (`leaderHouseholdChildren = true`, Phase 4) |
| Q3 | Can citizens start romance with the player? | Only interest through dialogue at Romance ≥ 40; never Courting on their own (Phase 3) |
| Q4 | Final mod name/id | `colonyrelations` / "Colony Relations" |
| Q5 | Affinity drift only on days apart (D3)? | Yes |
| Q6 | Player romance pool | `adult_female` (spec default); `adult_male`/`adult_any` in server config |
| Q7 | Should Colony Minds' Mind tab drop its now-empty relationships section, or show Colony Relations' data? | Left as is (empty) |
| Q8 | Who citizens court on their own (spec only sets the player pool) | `citizenPairing = OPPOSITE` (a man and a woman); `ANY` available in the server config |
| Q9 | Marriage pace: the model gives about 7 married couples per 40 adults after 20 days | Kept for now; fewer `leisureHours` slows it. Phase 5 balance pass, after play. |
| Q10 | Default choice of events with no Ignore (Wedding Blessing → Simple ceremony, Grief → Keep working, New Arrival → Parents name it) | As listed (D17 in phase-2-report) |
| Q11 | Should a refused wedding come back after 10 days if they don't elope? | Yes (D18) |

