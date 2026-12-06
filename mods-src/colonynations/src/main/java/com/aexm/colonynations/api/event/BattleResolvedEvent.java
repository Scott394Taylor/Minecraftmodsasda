package com.aexm.colonynations.api.event;

/**
 * Government Phase 4 (spec 01, "Battle resolved"): an engagement of a war between AI factions was decided. {@code kind}
 * is battle, siege_won, siege_lost or liberated; {@code settlementId} is set for sieges and liberations;
 * {@code scoreChange} is the change of the war score from the attacker's side.
 */
public class BattleResolvedEvent extends NationsEvent
{
    private final String warId;
    private final String kind;
    private final String settlementId;
    private final double scoreChange;
    private final double score;

    public BattleResolvedEvent(final String warId, final String kind, final String settlementId, final double scoreChange, final double score)
    {
        this.warId = warId;
        this.kind = kind;
        this.settlementId = settlementId;
        this.scoreChange = scoreChange;
        this.score = score;
    }

    public String warId()
    {
        return warId;
    }

    public String kind()
    {
        return kind;
    }

    public String settlementId()
    {
        return settlementId;
    }

    public double scoreChange()
    {
        return scoreChange;
    }

    public double score()
    {
        return score;
    }
}
