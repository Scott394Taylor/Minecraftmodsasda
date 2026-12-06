package com.aexm.colonynations.api.event;

/**
 * Government Phase 4 (spec 01, "Battle resolved"): an engagement of a war was decided. {@code kind} is battle,
 * siege_won, siege_lost or liberated; Phase 5 adds raid and raid_ended, Phase 5 part 2 objective_taken, objective_held
 * and captured. {@code settlementId} is the settlement of sieges, liberations, raids and captures, and the joint
 * project's id for objective_taken and objective_held (null for a battle); {@code scoreChange} is the change of the war
 * score from the attacker's side.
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
