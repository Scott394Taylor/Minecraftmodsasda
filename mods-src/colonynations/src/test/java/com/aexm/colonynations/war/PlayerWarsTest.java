package com.aexm.colonynations.war;

import com.aexm.colonynations.TestContent;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.diplomacy.Diplomacy;
import com.aexm.colonynations.diplomacy.LedgerEntry;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.persist.WorldStateJson;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.trade.Caravan;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static com.aexm.colonynations.war.WarsTest.DAY;
import static com.aexm.colonynations.war.WarsTest.faction;
import static com.aexm.colonynations.war.WarsTest.world;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Government Phase 5 (design section 19): wars that involve a player's faction. */
class PlayerWarsTest
{
    private static final Content C = TestContent.get();
    /** The defaults with war against players switched on (it is off by default). */
    private static final Wars.Settings S = Wars.Settings.defaults().withPlayers(true, false, false);
    /** The hostility hook that lets everything through. */
    private static final Diplomacy.Hostility ALLOW = (k, x, y) -> true;

    /** A player's faction with one real MineColonies colony (colony id {@code colony}) at x. */
    static Nation player(final WorldState state, final String id, final int x, final int colony)
    {
        final Nation p = faction(state, id, 1, x);
        p.kind = NationKind.PLAYER;
        p.ownerUuid = "00000000-0000-0000-0000-00000000000" + colony;
        final Settlement s = state.settlement(p.capital);
        s.state = SettlementState.REAL;
        s.colonyId = colony;
        return p;
    }

    private static War war(final WorldState state, final Nation a, final Nation d, final Wars.Settings s)
    {
        final Wars.Declaration dec = Wars.declare(state, C, a, d, null, "tribute", DAY, s, ALLOW);
        assertNull(dec.refused());
        return dec.war();
    }

    private static Caravan caravan(final WorldState state, final Nation p, final Nation to, final int colony)
    {
        final Caravan c = new Caravan();
        c.id = state.newId("c");
        c.playerNation = p.id;
        c.colonyId = colony;
        c.dimension = "minecraft:overworld";
        c.nation = to.id;
        c.town = to.capital;
        c.sentDay = DAY;
        c.arriveDay = DAY + 2;
        state.caravans.add(c);
        return c;
    }

    @Test
    void aPlayersFactionGetsAnUltimatumFirst()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = player(state, "p", 2000, 7);
        p.treasury.put("currency", 50.0);
        state.relationOrCreate(a.id, p.id).base = -40;
        Wars.addGrievance(state, C, a.id, p.id, "broken_treaty", DAY);
        final Wars.News n = Wars.review(state, C, a, DAY, S, ALLOW);
        assertNotNull(n);
        assertEquals(Wars.Kind.DEMANDED, n.kind());
        assertTrue(state.wars.isEmpty(), "an AI never declares on a player's faction without an ultimatum, however strong it is");
        final Demand x = state.demands.get(0);
        assertEquals(n.detail(), x.id);
        assertEquals("tribute", x.term);
        assertEquals("broken_treaty", x.casusBelli);
        assertEquals(DAY + 3, x.until, "ultimatumDays 3");
        assertEquals(List.of(x), Wars.demandsOn(state, p.id));
        assertEquals(x, Wars.demand(state, a.id, p.id));
        final List<LedgerEntry> ledger = state.ledgers.get(p.id);
        assertEquals("colonynations.ledger.news.demand", ledger.get(ledger.size() - 1).key);
        assertNull(Wars.review(state, C, a, DAY + 1, S, ALLOW), "no second ultimatum while one waits");
        // The player meets it: the term as after a lost war, a truce, the casus belli spent.
        final double fifth = Math.round(com.aexm.colonynations.government.Treasury.wealth(state, p, DAY + 1) * 0.2 * 100) / 100.0;
        final Wars.News met = Wars.meetDemand(state, C, x, DAY + 1, S);
        assertEquals(Wars.Kind.DEMAND_MET, met.kind());
        // Emerald Economy Phase 1b (design 2.5): a player's faction owes it, paid by the player's own action
        assertEquals(fifth, com.aexm.colonynations.economy.treasury.Dues.total(state, p.id), 1e-9, "tribute: a fifth of its emeralds, owed");
        assertEquals("f:" + a.id, com.aexm.colonynations.economy.treasury.Dues.of(state, p.id).get(0).creditor);
        assertEquals(50, p.treasury.get("currency"), 1e-9, "nothing is taken without the player");
        assertTrue(Wars.truce(state, a.id, p.id, DAY + 2));
        assertTrue(state.demands.isEmpty());
        assertFalse(Wars.hasCasusBelli(state, a.id, p.id, "broken_treaty", DAY + 1));
        assertTrue(state.wars.isEmpty());
    }

    @Test
    void aRefusedOrIgnoredUltimatumMeansWar()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = player(state, "p", 2000, 7);
        state.relationOrCreate(a.id, p.id).base = -40;
        Wars.addGrievance(state, C, a.id, p.id, "broken_treaty", DAY);
        Wars.review(state, C, a, DAY, S, ALLOW);
        final List<Wars.News> out = Wars.refuseDemand(state, C, state.demands.get(0), DAY + 1, S, ALLOW);
        assertEquals(Wars.Kind.DEMAND_REFUSED, out.get(0).kind());
        assertEquals(Wars.Kind.DECLARED, out.get(1).kind());
        assertTrue(Wars.atWar(state, a.id, p.id));
        assertEquals("broken_treaty|tribute", out.get(1).detail());

        // Nobody answers: on the day after the deadline the AI declares.
        final WorldState s2 = world();
        final Nation a2 = faction(s2, "a", 5, 0);
        final Nation p2 = player(s2, "p", 2000, 7);
        s2.relationOrCreate(a2.id, p2.id).base = -40;
        Wars.addGrievance(s2, C, a2.id, p2.id, "broken_treaty", DAY);
        Wars.review(s2, C, a2, DAY, S, ALLOW);
        assertFalse(Wars.day(s2, C, DAY + 3, S, new SplittableRandom(1), ALLOW).stream().anyMatch(x -> x.kind() == Wars.Kind.DECLARED),
            "the last day to answer");
        assertTrue(Wars.day(s2, C, DAY + 4, S, new SplittableRandom(1), ALLOW).stream()
            .anyMatch(x -> x.kind() == Wars.Kind.DECLARED && x.a().equals(a2.id) && x.b().equals(p2.id)));
        assertTrue(s2.demands.isEmpty());
    }

    @Test
    void switchingPlayerWarsOffEndsThem()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation b = faction(state, "b", 2, 8000);
        final Nation p = player(state, "p", 2000, 7);
        final War w = war(state, a, p, S);
        state.demands.add(new Demand("u1", b.id, p.id, null, "tribute", "tribute", DAY, DAY + 3));
        final List<Wars.News> news = Wars.day(state, C, DAY + 1, S.withPlayers(false, false, false), new SplittableRandom(1), ALLOW);
        assertTrue(news.stream().anyMatch(x -> x.kind() == Wars.Kind.PEACE && x.war() == w && Wars.WHITE_PEACE.equals(x.detail())));
        assertFalse(w.running());
        assertTrue(state.demands.isEmpty(), "waiting ultimatums are dropped");

        // Two players' factions at war with PvP on; turning PvP off, or a war addon appearing, ends it.
        final Wars.Settings pvp = S.withPlayers(true, true, false);
        final WorldState s2 = world();
        final Nation p2 = player(s2, "p", 0, 7);
        final Nation q2 = player(s2, "q", 2000, 8);
        final War w2 = war(s2, p2, q2, pvp);
        assertTrue(Wars.day(s2, C, DAY + 1, pvp, new SplittableRandom(1), ALLOW).stream().noneMatch(x -> x.kind() == Wars.Kind.PEACE));
        assertTrue(w2.running());
        Wars.day(s2, C, DAY + 2, S.withPlayers(true, true, true), new SplittableRandom(1), ALLOW);
        assertFalse(w2.running(), "a war addon owns player against player");
    }

    @Test
    void abstractRaidsNeverHurtTheColony()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = player(state, "p", 2000, 7);
        final Settlement colony = state.settlement(p.capital);
        final int people = colony.population;
        final War w = war(state, a, p, S);
        // The AI's side: 5 hamlets x power 4 x factor 0.75 = 15. The colony holds with 1.25 x 3 + 0.5 x (3 - 3) = 3.75.
        final double local = Wars.power(colony) * Wars.factor(C, p);
        final double held = Wars.SIEGE_DEFENCE * local + Wars.REINFORCE_SHARE * Math.max(0, Wars.side(state, C, p, w.defenderAllies) - local);
        final double pr = Wars.chance(Wars.side(state, C, a, w.attackerAllies), held);
        assertEquals(0.8, pr, 1e-9, "15 / (15 + 3.75)");
        final double u = new SplittableRandom(3).nextDouble();
        final Wars.News r = Wars.engage(state, C, w, a, p, DAY + 5, new SplittableRandom(3), Wars.ABSTRACT_RAIDS);
        assertEquals(Wars.Kind.RAID, r.kind());
        assertEquals(1, w.raids);
        if (u < pr)
        {
            assertEquals(colony.id + "|won", r.detail());
            assertEquals(Wars.RAID_WON, w.score, 1e-9);
        }
        else
        {
            assertEquals(colony.id + "|lost", r.detail());
            assertEquals(Wars.RAID_LOST, w.score, 1e-9);
            assertTrue(w.casualtiesAttacker >= 1, "the beaten raiders' town loses people");
        }
        assertEquals(people, colony.population, "a player's colony loses nobody to an abstract raid");
        // The next engagement is a field battle; a strong AI never besieges a player's colony.
        final Wars.News b = Wars.engage(state, C, w, a, p, DAY + 10, new SplittableRandom(5), Wars.ABSTRACT_RAIDS);
        assertTrue(b.kind() == Wars.Kind.BATTLE || b.kind() == Wars.Kind.LIBERATED, b.kind().name());
        assertEquals(0, w.sieges);
        assertTrue(w.occupied.isEmpty());
        assertEquals(Wars.Kind.RAID, Wars.engage(state, C, w, a, p, DAY + 15, new SplittableRandom(6), Wars.ABSTRACT_RAIDS).kind());
        assertEquals(people, colony.population);
    }

    @Test
    void minecoloniesRaidsScoreWhenTheyEnd()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 5, 0);
        final Nation p = player(state, "p", 2000, 7);
        final Settlement colony = state.settlement(p.capital);
        final War w = war(state, a, p, S);
        final List<String> launched = new ArrayList<>();
        final Wars.Raider raider = (war, ai, pl, col) -> launched.add(ai.id + ">" + col.id);
        final Wars.News r = Wars.engage(state, C, w, a, p, DAY + 5, new SplittableRandom(3), raider);
        assertEquals(Wars.Kind.RAID_STARTED, r.kind());
        assertEquals(List.of("a>" + colony.id), launched);
        assertEquals(colony.id, w.raidSettlement);
        assertEquals(7, w.raidColonyId);
        assertEquals(0.0, w.score, 1e-9, "nothing is scored until the raid ends");
        // While MineColonies runs it, the next engagement is a battle.
        final Wars.News b = Wars.engage(state, C, w, a, p, DAY + 10, new SplittableRandom(5), raider);
        assertTrue(b.kind() == Wars.Kind.BATTLE || b.kind() == Wars.Kind.LIBERATED);
        assertEquals(1, launched.size());
        // 2 citizens lost, 3 raiders killed: 4 x 2 - 1 x 3 = +5 for the raider (the attacker).
        w.raidLost = 2;
        w.raidKilled = 3;
        final double before = w.score;
        final double wear = p.gov.warWeariness;
        final int dead = w.casualtiesDefender;
        final Wars.News e = Wars.raidEnded(state, w, DAY + 12);
        assertEquals(Wars.Kind.RAID_ENDED, e.kind());
        assertEquals(colony.id + "|2|3", e.detail());
        assertEquals(5.0, e.delta(), 1e-9);
        assertEquals(before + 5, w.score, 1e-9);
        assertEquals(wear + 0.4, p.gov.warWeariness, 1e-9);
        assertEquals(dead + 2, w.casualtiesDefender);
        assertNull(w.raidSettlement);
        assertNull(Wars.raidEnded(state, w, DAY + 12), "a raid ends once");
        // Limits: at most +15 and at least -10.
        w.raidSettlement = colony.id;
        w.raidLost = 10;
        assertEquals(15.0, Wars.raidEnded(state, w, DAY + 13).delta(), 1e-9);
        w.raidSettlement = colony.id;
        w.raidKilled = 20;
        assertEquals(-10.0, Wars.raidEnded(state, w, DAY + 14).delta(), 1e-9);

        // The player started the war: the defending AI raids, and its gains count against the attacker.
        final WorldState s2 = world();
        final Nation a2 = faction(s2, "a", 5, 0);
        final Nation p2 = player(s2, "p", 2000, 7);
        final War w2 = war(s2, p2, a2, S);
        assertEquals(Wars.Kind.RAID_STARTED, Wars.engage(s2, C, w2, p2, a2, DAY + 5, new SplittableRandom(3), raider).kind());
        w2.raidLost = 1;
        assertEquals(-4.0, Wars.raidEnded(s2, w2, DAY + 6).delta(), 1e-9);
        assertEquals(-4.0, w2.score, 1e-9);
    }

    @Test
    void caravansOfAPlayerAtWarAreInterdicted()
    {
        assertEquals(300.0, Wars.segmentDistance(2000, 300, 0, 0, 4000, 0), 1e-9);
        assertEquals(1000.0, Wars.segmentDistance(5000, 0, 0, 0, 4000, 0), 1e-9, "past the end of the road");
        assertEquals(500.0, Wars.segmentDistance(300, 400, 0, 0, 0, 0), 1e-9, "a road of length 0");

        final WorldState state = world();
        final Nation p = player(state, "p", 0, 7);
        final Nation e = faction(state, "e", 1, 2000);
        final Nation b = faction(state, "b", 1, 4000);
        final Nation far = faction(state, "f", 1, 0);
        state.settlement(far.capital).z = 5000;
        final War w = war(state, e, p, S);
        final Caravan seized = caravan(state, p, e, 7);
        final Caravan safe = caravan(state, p, far, 7);
        final List<Caravan> risky = new ArrayList<>();
        for (int i = 0; i < 400; i++)
        {
            risky.add(caravan(state, p, b, 7));
        }
        final List<Wars.News> news = Wars.interdict(state, C, DAY + 1, S, new SplittableRandom(11));
        assertTrue(seized.lost, "a caravan already on its way to the enemy is seized");
        assertEquals(e.id, seized.interceptedBy);
        final Wars.News first = news.get(0);
        assertEquals(Wars.Kind.INTERCEPTED, first.kind());
        assertEquals(e.id, first.a());
        assertEquals(p.id, first.b());
        assertEquals(seized.id, first.detail());
        assertEquals(Wars.INTERCEPT_SCORE, first.delta(), 1e-9, "the interceptor is the attacker: +3");
        assertFalse(safe.lost, "its road passes 2000 blocks from the enemy");
        assertTrue(safe.interdictionChecked);
        // The road to b runs through the enemy's town: chance 0.5 x P 0.5 = 0.25 each.
        final long lost = risky.stream().filter(c -> c.lost).count();
        assertTrue(lost > 70 && lost < 130, "about a quarter of 400: " + lost);
        assertEquals(lost + 1, news.size());
        assertEquals(news.size(), Wars.interdict(state, C, DAY + 2, S, new SplittableRandom(12)).size() + news.size(),
            "each caravan is rolled once");
        // A player's caravan in peacetime is left alone (and rolled when a war starts).
        Wars.makePeace(state, C, w, Wars.WHITE_PEACE, null, DAY + 3, S);
        final Caravan peace = caravan(state, p, e, 7);
        assertTrue(Wars.interdict(state, C, DAY + 3, S, new SplittableRandom(13)).isEmpty());
        assertFalse(peace.lost);
        assertFalse(peace.interdictionChecked);
    }

    @Test
    void peaceWithAPlayerWaitsForTheirAnswer()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = player(state, "p", 2000, 7);
        p.treasury.put("currency", 100.0);
        final War w = war(state, a, p, S);
        w.score = 25;
        final Wars.News o = Wars.talks(state, C, w, a, p, DAY + 7, S);
        assertEquals(Wars.Kind.OFFERED, o.kind());
        assertEquals(a.id, o.a());
        assertEquals(p.id, o.b());
        assertEquals("tribute", o.detail());
        assertTrue(w.hasOffer(DAY + 7));
        assertTrue(w.running(), "nothing is decided for the player");
        assertNull(Wars.acceptOffer(state, C, w, a, DAY + 8, S), "the AI cannot accept its own offer");
        final Wars.News no = Wars.refuseOffer(w, p, DAY + 8);
        assertEquals(Wars.Kind.OFFER_REFUSED, no.kind());
        assertEquals(p.id, no.a());
        assertEquals(a.id, no.b());
        assertFalse(w.hasOffer(DAY + 8));
        assertTrue(w.running());
        Wars.talks(state, C, w, a, p, DAY + 12, S);
        assertNull(Wars.acceptOffer(state, C, w, p, DAY + 17, S), "an offer runs out before the next talks (battleInterval 5 - 1 days)");
        Wars.talks(state, C, w, a, p, DAY + 17, S);
        final double fifth = Math.round(com.aexm.colonynations.government.Treasury.wealth(state, p, DAY + 18) * 0.2 * 100) / 100.0;
        final double owed = com.aexm.colonynations.economy.treasury.Dues.total(state, p.id);
        final Wars.News peace = Wars.acceptOffer(state, C, w, p, DAY + 18, S);
        assertEquals(Wars.Kind.PEACE, peace.kind());
        assertEquals("tribute", peace.detail());
        assertEquals(a.id, w.winner);
        assertEquals(owed + fifth, com.aexm.colonynations.economy.treasury.Dues.total(state, p.id), 0.011, "owed by the player");
        assertFalse(w.hasOffer(DAY + 18));

        // An AI behind by more than 15 offers to give in only when its acceptance is 0 or more.
        final WorldState s2 = world();
        final Nation a2 = faction(s2, "a", 2, 0);
        final Nation p2 = player(s2, "p", 2000, 7);
        final War w2 = war(s2, a2, p2, S);
        w2.score = -22;
        // reparations: 22 + 0.5 x 0 + 0.5 x (50 - 60) - 25 = -8: the AI fights on.
        assertEquals(-8.0, Wars.acceptanceFor(C, w2, a2, p2.id, "reparations"), 1e-9);
        assertNull(Wars.talks(s2, C, w2, a2, p2, DAY + 7, S));
        w2.score = -35;
        final Wars.News give = Wars.talks(s2, C, w2, a2, p2, DAY + 7, S);
        assertEquals(Wars.Kind.OFFERED, give.kind());
        assertEquals(p2.id, w2.offerWinner);
        assertEquals("reparations", w2.offerTerm);
    }

    @Test
    void aiFactionsAnswerAPlayersProposalAtOnce()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = player(state, "p", 2000, 7);
        final War w = war(state, a, p, S);
        assertEquals(List.of(Wars.WHITE_PEACE, Wars.HUMILIATION, "tribute", Wars.REPARATIONS, "vassal_treaty", Wars.RELEASE_VASSAL),
            Wars.proposable(C), "Balance of Power Phase 3c adds the vassal treaty and the release of a vassal");
        assertEquals("invalid", Wars.propose(state, C, w, p, "tribute", null, DAY + 1, S).refused(), "a term needs a winner");
        assertEquals("invalid", Wars.propose(state, C, w, p, Wars.WHITE_PEACE, p.id, DAY + 1, S).refused(), "a white peace has none");
        assertEquals("invalid", Wars.propose(state, C, w, p, "border_settlement", p.id, DAY + 1, S).refused());
        w.score = 20;
        assertEquals("refused", Wars.propose(state, C, w, p, Wars.WHITE_PEACE, null, DAY + 1, S).refused(), "fresh and 20 ahead");
        w.score = 10;
        final Wars.Proposal ok = Wars.propose(state, C, w, p, Wars.WHITE_PEACE, null, DAY + 1, S);
        assertNull(ok.refused());
        assertFalse(ok.pending());
        assertEquals(Wars.Kind.PEACE, ok.peace().kind());
        assertFalse(w.running());

        // The player ahead asks for reparations: 30 + 0 + 0.5 x (50 - 60) - 25 = 0, so the AI accepts.
        final Nation b = faction(state, "b", 2, 6000);
        final War w2 = war(state, b, p, S);
        state.settlement(b.capital).stock.put("food", 100.0);
        w2.score = -28;
        assertEquals("refused", Wars.propose(state, C, w2, p, Wars.REPARATIONS, p.id, DAY + 1, S).refused());
        w2.score = -30;
        final Wars.Proposal rep = Wars.propose(state, C, w2, p, Wars.REPARATIONS, p.id, DAY + 1, S);
        assertNotNull(rep.peace());
        assertEquals(p.id, w2.winner);
        assertEquals(80.0, state.settlement(b.capital).stock.get("food"), 1e-9);
        assertEquals(20.0, state.settlement(p.capital).stock.get("food"), 1e-9);

        // Giving in to an AI is always accepted.
        final Nation c = faction(state, "c", 2, 9000);
        final War w3 = war(state, c, p, S);
        assertNotNull(Wars.propose(state, C, w3, p, Wars.HUMILIATION, c.id, DAY + 1, S).peace());
        assertEquals(c.id, w3.winner);
    }

    @Test
    void twoPlayersNegotiateThemselves()
    {
        final Wars.Settings pvp = S.withPlayers(true, true, false);
        final WorldState state = world();
        final Nation p = player(state, "p", 0, 7);
        final Nation q = player(state, "q", 2000, 8);
        final War w = war(state, p, q, pvp);
        w.score = 40;
        assertNull(Wars.talks(state, C, w, p, q, DAY + 7, pvp), "no automatic talks between players");
        final Wars.Kind fought = Wars.engage(state, C, w, p, q, DAY + 5, new SplittableRandom(1), (x, y, z, v) -> true).kind();
        assertTrue(fought == Wars.Kind.BATTLE || fought == Wars.Kind.LIBERATED, "players' factions do not raid each other through this module: " + fought);
        assertEquals(0, w.raids);
        final Wars.Proposal r = Wars.propose(state, C, w, p, Wars.WHITE_PEACE, null, DAY + 7, pvp);
        assertTrue(r.pending());
        assertEquals(p.id, w.offerFrom);
        assertNull(Wars.acceptOffer(state, C, w, p, DAY + 8, pvp), "not one's own offer");
        assertEquals(Wars.Kind.PEACE, Wars.acceptOffer(state, C, w, q, DAY + 8, pvp).kind());
    }

    @Test
    void theWarRoomOffersOnlyLawfulDeclarations()
    {
        final WorldState state = world();
        final Nation p = player(state, "p", 0, 7);
        final Nation a = faction(state, "a", 1, 2000);
        assertEquals(List.of(new Wars.Option(null, "tribute"), new Wars.Option(null, Wars.HUMILIATION), new Wars.Option(null, Wars.VASSALIZATION)),
            Wars.declarable(state, C, p, a, DAY, S, 6),
            "without a casus belli only the goals that need none, and vassalization (Phase 3c); no release: they hold no vassal");
        Wars.addGrievance(state, C, p.id, a.id, "raid", DAY);
        final List<Wars.Option> withCb = Wars.declarable(state, C, p, a, DAY, S, 6);
        assertEquals("raid", withCb.get(0).casusBelli(), "the casus belli it holds comes first");
        for (final Wars.Option o : withCb)
        {
            assertNull(Wars.check(state, C, p, a, o.casusBelli(), o.goal(), DAY, S, null), o.toString());
            assertTrue(o.casusBelli() == null || Wars.goalsFor(C, o.casusBelli()).contains(o.goal()));
        }
        assertEquals(1, Wars.declarable(state, C, p, a, DAY, S, 1).size());
        assertTrue(Wars.declarable(state, C, p, a, DAY, Wars.Settings.defaults(), 6).isEmpty(), "war against players is off by default");
        state.relationOrCreate(p.id, a.id).truceUntil = DAY + 5;
        assertTrue(Wars.declarable(state, C, p, a, DAY, S, 6).isEmpty(), "a truce binds");
    }

    @Test
    void phaseFiveStateSurvivesSaveAndLoad()
    {
        final WorldState state = world();
        final Nation a = faction(state, "a", 2, 0);
        final Nation p = player(state, "p", 2000, 7);
        final War w = war(state, a, p, S);
        w.raids = 2;
        w.raidSettlement = p.capital;
        w.raidColonyId = 7;
        w.raidDimension = "minecraft:overworld";
        w.raidDay = DAY + 5;
        w.raidTick = 12345;
        w.raidKilled = 3;
        w.raidLost = 1;
        w.offerTerm = "tribute";
        w.offerWinner = a.id;
        w.offerFrom = a.id;
        w.offerUntil = DAY + 9;
        state.demands.add(new Demand("u9", a.id, p.id, "insult", "humiliation", "humiliation", DAY, DAY + 3));
        final Caravan c = caravan(state, p, a, 7);
        c.lost = true;
        c.interceptedBy = a.id;
        c.interdictionChecked = true;
        final WorldState back = WorldStateJson.read(WorldStateJson.write(state), m -> { });
        final War bw = back.wars.get(0);
        assertEquals(2, bw.raids);
        assertEquals(p.capital, bw.raidSettlement);
        assertEquals(12345, bw.raidTick);
        assertEquals(3, bw.raidKilled);
        assertEquals(1, bw.raidLost);
        assertTrue(bw.hasOffer(DAY + 9));
        assertEquals(a.id, bw.offerWinner);
        assertEquals("u9", back.demands.get(0).id);
        assertEquals(DAY + 3, back.demands.get(0).until);
        assertEquals(a.id, back.caravans.get(0).interceptedBy);
        assertTrue(back.caravans.get(0).interdictionChecked);
    }
}
