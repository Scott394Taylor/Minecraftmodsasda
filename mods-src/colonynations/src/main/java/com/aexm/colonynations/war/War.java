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
    /** Factions whose treaties brought them in, contributing strength (design 18.3). */
    public List<String> attackerAllies = new ArrayList<>();
    public List<String> defenderAllies = new ArrayList<>();
    public int casualtiesAttacker;
    public int casualtiesDefender;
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

    public void repair()
    {
        if (occupied == null) occupied = new ArrayList<>();
        if (attackerAllies == null) attackerAllies = new ArrayList<>();
        if (defenderAllies == null) defenderAllies = new ArrayList<>();
        if (log == null) log = new ArrayList<>();
    }
}
