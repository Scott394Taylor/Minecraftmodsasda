package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/**
 * A climate (data/.../climates, spec 01 section 1.1). A settlement's climate is the climate with the lowest
 * {@code priority} that has one of its biome tags; the climate with no tags is the fallback (Temperate).
 */
public final class ClimateDef
{
    public String id;
    public int priority = 100;
    public List<String> tags = new ArrayList<>();
}
