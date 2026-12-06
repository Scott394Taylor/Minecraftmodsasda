package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/**
 * A casus belli (data/.../casus_belli, spec 01 section 3.4; Government Phase 4, design section 18): a grievance one
 * faction holds against another. It lasts {@code days}, justifies the listed war goals, and its {@code justification}
 * (0 to 1) scales how much a war fought on it is worth. {@code sources} say what creates it (see design 18.1).
 */
public final class CasusBelliDef
{
    public String id;
    public int days = 90;
    public double justification = 0.5;
    public List<String> goals = new ArrayList<>();
    public List<String> sources = new ArrayList<>();
}
