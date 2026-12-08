# Open questions

Spec defaults are used until Scott says otherwise.

| # | Question | Default in code |
|---|---|---|
| Q1 | Officers resolve colony events? | Settled by Scott's single-player rule (2026-12-08): the player resolves every event; an Officer-rank player counts as the leader, without a setting (D48) |
| Q2 | Leader household children on? | Yes (`leaderHouseholdChildren = true`, Phase 4) |
| Q3 | Can citizens start romance with the player? | No: they become Interested at Romance 20 and the player does the asking (Phase 3) |
| Q4 | Final mod name/id | `colonyrelations` / "Colony Relations" |
| Q5 | Affinity drift only on days apart (D3)? | Yes |
| Q6 | Player romance pool | `adult_female` (spec default); `adult_male`/`adult_any` in server config |
| Q7 | Should Colony Minds' Mind tab drop its now-empty relationships section, or show Colony Relations' data? | Left as is (empty) |
| Q8 | Who citizens court on their own (spec only sets the player pool) | `citizenPairing = OPPOSITE` (a man and a woman); `ANY` available in the server config |
| Q9 | Marriage pace: the model gives about 7 married couples per 40 adults after 20 days | Kept for now; fewer `leisureHours` slows it. Phase 5 balance pass, after play. |
| Q10 | Default choice of events with no Ignore (Wedding Blessing → Simple ceremony, Grief → Keep working, New Arrival → Parents name it) | As listed (D17 in phase-2-report) |
| Q11 | Should a refused wedding come back after 10 days if they don't elope? | Yes (D18) |
| Q12 | Can a married player divorce their spouse? (Spec 13 mentions "leader divorce: colony −2 happiness 5 days" but no way to do it) | Not possible in 0.3.0; parting ways works while courting or engaged |
| Q13 | Citizens now need a real Wedding Ring (shared rules). Keep, or let them propose without one after 2 days as in Phase 2? | Ring needed (`ringlessProposals = false`) |
| Q14 | Default keys Talk = G, Journal = J (spec: J) | Changed in 0.4.1: Talk = mouse button 4, Journal = Shift + Left Alt (Scott's own bindings; J clashes with Xaero's World Map x MineColonies per Factions spec 00, G with Fyrd 'N Fealty in the pack). Rebindable. 0.7.0: the Journal key is retired (Factions spec 09; D51). |
| Q15 | Date invitation odds (spec gives none): clamp(0.35 + R/100 + A/200 − T/100, 0.10, 0.95) | As listed (phase-3-report) |
| Q16 | Defaults for events the spec gives no Ignore: Rival Suitors → Compete, Adoption → Deny, Broken Engagement → Accept split, Elopement → Bless, Secret Admirer → Encourage, Inheritance → Split evenly, Household Arrival → spouse names the child | As listed (D42) |
| Q17 | Reputation points for choices spec 7 does not score (list in phase-4 report, "Numbers and formulas"), and which traits favour Just, Generous and Romantic | As listed; Loyalty gains ×1.2 |
| Q18 | Leader's children: a child every 20 days at most while married, Romance > 70, a free bed in the household and room in the colony | As listed |
