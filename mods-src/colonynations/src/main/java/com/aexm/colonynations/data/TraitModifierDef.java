package com.aexm.colonynations.data;

/**
 * Balance of Power trait modifiers (spec 04 "Datapack: trait_modifiers/"; docs/power/design.md section 10.3). One file
 * per leader or government trait, named by the trait id. Phase 2 reads {@code perception}: how much a leader with this
 * trait misjudges rivals' power (+0.2 = sees them 20% stronger than its intelligence says). Phase 3 adds strategy
 * shifts. Leader traits are fictional (spec 01 section 1.4), so these numbers are game design, not historical claims.
 */
public final class TraitModifierDef
{
    public String id;
    /** "leader" or "government": which trait list {@link #id} belongs to. */
    public String kind = "leader";
    /** Bias on perceived power of rivals (not allies): estimate x (1 + perception). */
    public double perception;

    public void repair()
    {
        if (kind == null) kind = "leader";
    }
}
