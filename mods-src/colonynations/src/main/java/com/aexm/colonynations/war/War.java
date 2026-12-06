package com.aexm.colonynations.war;

import java.util.ArrayList;
import java.util.List;

/**
 * A war between two factions (Government Phase 4, design section 18), saved in {@code WorldState.wars}. The war score
 * is kept from the attacker's side: +100 is total victory for the attacker, -100 for the defender. Plain public fields,
 * like the rest of the saved state.
 */
public final class War
{
    public String id;
    public String attacker;
    public String defender;
    /** Casus belli id the attacker declared on; null for a war without one. */
    public String casusBelli;
    public String goal;
    public long startDay;
    /** -1 while the war runs. */
    public long endDay = -1;
    public double score;
    public int battles;
    public int sieges;
    /** Defender settlements the attacker holds (abstract occupation; nothing in the world changes hands). */
    public List<String> occupied = new ArrayList<>();
    /**
     * Phase 5 part 2 (design 20.3): attacker settlements the defender holds, taken by a player who held their Town Hall
     * area. Abstract like {@link #occupied}.
     */
    public List<String> occupiedByDefender = new ArrayList<>();
    /** Factions whose treaties brought them in, contributing strength (design 18.3). */
    public List<String> attackerAllies = new ArrayList<>();
    public List<String> defenderAllies = new ArrayList<>();
    public int casualtiesAttacker;
    public int casualtiesDefender;
    /** Government Phase 7 (design section 23.1): captives each side took in this war (part of the other side's casualties). */
    public int captivesAttacker;
    public int captivesDefender;
    /** Raids on a player's colony (Phase 5, design 19.3), abstract or through MineColonies' raid manager. */
    public int raids;
    /**
     * A raid MineColonies is running for this war (Phase 5): the player settlement it struck, its colony, when it began
     * and what it cost so far. {@code raidSettlement} is null when no raid runs.
     */
    public String raidSettlement;
    public int raidColonyId = -1;
    public String raidDimension;
    public long raidDay = -1;
    public long raidTick = -1;
    public int raidKilled;
    public int raidLost;
    /**
     * A peace offer waiting for a player's answer (Phase 5, design 19.5): the term, who would win by it (null for a
     * white peace), who made the offer and the last day it stands. {@code offerTerm} is null when none waits.
     */
    public String offerTerm;
    public String offerWinner;
    public String offerFrom;
    public long offerUntil = -1;
    /** After peace: the term imposed and who won (null for a white peace). */
    public String term;
    public String winner;
    /** The last few things that happened, newest last ("day kind detail delta"), at most {@code Wars.LOG_CAP}. */
    public List<String> log = new ArrayList<>();

    public boolean running()
    {
        return endDay < 0;
    }

    public boolean involves(final String nation)
    {
        return nation.equals(attacker) || nation.equals(defender);
    }

    public boolean between(final String x, final String y)
    {
        return (x.equals(attacker) && y.equals(defender)) || (x.equals(defender) && y.equals(attacker));
    }

    public String enemyOf(final String nation)
    {
        return nation.equals(attacker) ? defender : attacker;
    }

    /** The war score from {@code nation}'s side. */
    public double scoreFor(final String nation)
    {
        return nation.equals(attacker) ? score : -score;
    }

    public boolean hasOffer(final long day)
    {
        return offerTerm != null && day <= offerUntil;
    }

    public void clearOffer()
    {
        offerTerm = null;
        offerWinner = null;
        offerFrom = null;
        offerUntil = -1;
    }

    /** Settlements of {@code nation}'s enemy that {@code nation} holds in this war. */
    public List<String> heldBy(final String nation)
    {
        return nation.equals(attacker) ? occupied : occupiedByDefender;
    }

    public void clearRaid()
    {
        raidSettlement = null;
        raidColonyId = -1;
        raidDimension = null;
        raidDay = -1;
        raidTick = -1;
        raidKilled = 0;
        raidLost = 0;
    }

    public void repair()
    {
        if (occupied == null) occupied = new ArrayList<>();
        if (occupiedByDefender == null) occupiedByDefender = new ArrayList<>();
        if (attackerAllies == null) attackerAllies = new ArrayList<>();
        if (defenderAllies == null) defenderAllies = new ArrayList<>();
        if (log == null) log = new ArrayList<>();
    }
}
