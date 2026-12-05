package com.aexm.colonyrelations.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

/**
 * {@code data/<ns>/dialogue/<path>.json}: one pool of line fragments (spec section 9).
 * <pre>
 * { "context": "small_talk", "part": "body",            // opener | body | closer | line (whole-line override)
 *   "job_groups": ["builders"], "tiers": ["friend"],     // optional filters; empty = any
 *   "states": [], "moods": ["low"], "times": [], "weathers": [], "traits": [],
 *   "weight": 1, "lines": ["colonyrelations.dlg...."] }
 * </pre>
 * Lines are translation keys; the text lives in {@code assets/colonyrelations/lang/en_us.json}.
 */
public record DialoguePool(String context, String part, List<String> jobGroups, List<String> tiers, List<String> states,
                           List<String> moods, List<String> times, List<String> weathers, List<String> traits, int weight,
                           List<String> lines)
{
    public static final Codec<DialoguePool> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("context").forGetter(DialoguePool::context),
        Codec.STRING.optionalFieldOf("part", "body").forGetter(DialoguePool::part),
        Codec.STRING.listOf().optionalFieldOf("job_groups", List.of()).forGetter(DialoguePool::jobGroups),
        Codec.STRING.listOf().optionalFieldOf("tiers", List.of()).forGetter(DialoguePool::tiers),
        Codec.STRING.listOf().optionalFieldOf("states", List.of()).forGetter(DialoguePool::states),
        Codec.STRING.listOf().optionalFieldOf("moods", List.of()).forGetter(DialoguePool::moods),
        Codec.STRING.listOf().optionalFieldOf("times", List.of()).forGetter(DialoguePool::times),
        Codec.STRING.listOf().optionalFieldOf("weathers", List.of()).forGetter(DialoguePool::weathers),
        Codec.STRING.listOf().optionalFieldOf("traits", List.of()).forGetter(DialoguePool::traits),
        Codec.intRange(1, 100).optionalFieldOf("weight", 1).forGetter(DialoguePool::weight),
        Codec.STRING.listOf().fieldOf("lines").forGetter(DialoguePool::lines)
    ).apply(i, DialoguePool::new));
}
