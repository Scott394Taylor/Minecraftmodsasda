package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A personality trait (data/.../personalities). Each nation has two. {@code values} weigh treaty factor tags
 * (trade, peace, security, knowledge, prestige, faith, expansion, independence) in proposal evaluation;
 * {@code needs} weigh the build planner's needs (food, housing, defense, production, prestige).
 */
public final class PersonalityDef
{
    public String id;
    public Map<String, Double> values = new LinkedHashMap<>();
    public Map<String, Double> needs = new LinkedHashMap<>();
    public List<String> likes = new ArrayList<>();
    public List<String> dislikes = new ArrayList<>();
}
