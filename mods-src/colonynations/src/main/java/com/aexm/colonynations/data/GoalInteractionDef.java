package com.aexm.colonynations.data;

/**
 * One entry of the goal interaction matrix (data/.../goal_interactions, spec 02 section 4.2; design section 13.5).
 * A faction with goal {@code a} meets another faction that matches {@code target}:
 * <ul>
 *   <li>{@code goal}: the other faction has goal {@code b} (either order: the entry also applies when the first
 *       faction has {@code b} and the other {@code a});</li>
 *   <li>{@code weaker}: the other faction's military strength is at most {@code weakerShare} of this one's;</li>
 *   <li>{@code any}: any other faction;</li>
 *   <li>{@code other_religion}: a faction of another state religion (Religion Phase 5a: the two factions' state religions are known and differ).</li>
 * </ul>
 * {@code kind} is conflict, competition, friction or solution (shown to players). {@code opinionPerDay} drifts the
 * relation's opinion each day (negative for conflict); {@code treatyValue} is added to the value the AI gives every
 * treaty and joint project with that faction. Both are scaled by how central the goals are (primary 1, secondary 0.5).
 */
public final class GoalInteractionDef
{
    public String id;
    public String a;
    public String b;
    public String target = "goal";
    public String kind = "conflict";
    public double opinionPerDay;
    public double treatyValue;
    public double weakerShare = 0.75;
}
