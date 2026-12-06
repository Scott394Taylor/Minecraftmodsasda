package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/**
 * How hard one government pushes its borders (data/.../expansion_drive/&lt;government&gt;.json, spec 03 section 2.5;
 * docs/territory/design.md section 4). The file id is the government id. {@code tier} is high, moderate, low_trade or
 * low_consolidating; {@code strength} and {@code reach} multiply the influence strength S and the reach scale lambda
 * of the faction's settlements (game balance). {@code naval}: the faction crosses open water at the ocean rule's naval
 * cost. {@code basis} cites the Historical Basis appendix ({@code basis-<gov> S<n>} or {@code basis-expansion E<n>});
 * {@code unverified} marks a tier that keeps the spec default without a documented source (Rule 1).
 */
public final class ExpansionDriveDef
{
    public String id;
    public String tier = "moderate";
    public double strength = 1.0;
    public double reach = 1.0;
    /**
     * Phase 5 (spec 03 section 2.5, "how many settlements it founds"): multiplies the reach within which a newly
     * founded settlement joins this faction and the most settlements it holds ({@code nation.Founding}). Game balance.
     */
    public double founding = 1.0;
    public boolean naval;
    public List<String> basis = new ArrayList<>();
    public boolean unverified;
}
