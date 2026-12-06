package com.aexm.colonynations.data;

/**
 * A war goal (data/.../war_goals, spec 01 section 3.4): what a war is fought for. {@code value} (0 to 100) is what
 * winning it is worth to the attacker; {@code minScore} is the war score the winner needs to impose {@code term} in
 * peace. A goal whose mechanics belong to a later module has {@code available = false} and names it in {@code needs}.
 */
public final class WarGoalDef
{
    public String id;
    public double value = 30;
    public double minScore = 25;
    public String term = "white_peace";
    public boolean available = true;
    public String needs;
}
