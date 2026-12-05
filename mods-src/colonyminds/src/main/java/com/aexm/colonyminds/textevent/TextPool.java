package com.aexm.colonyminds.textevent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A text pool file: {@code data/<ns>/colonyminds/text_pools/<path>.json}. Schema: schemas/text_pool.schema.json.
 *
 * @param format        file format version (1).
 * @param genderSubject whose gender picks a variant: "speaker" or "other".
 * @param entries       lines.
 */
public record TextPool(int format, String genderSubject, List<Entry> entries)
{
    /**
     * One line: either a single translation {@code key}, or {@code variants} with male / female / neutral keys.
     */
    public record Entry(Optional<String> key, Optional<Map<String, String>> variants, double weight)
    {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("key").forGetter(Entry::key),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("variants").forGetter(Entry::variants),
            Codec.DOUBLE.optionalFieldOf("weight", 1.0).forGetter(Entry::weight)
        ).apply(i, Entry::new));

        /** Key for a gender ("male", "female"); falls back to "neutral", then to {@link #key}. */
        public String resolve(final String gender, final boolean genderedVariants)
        {
            if (variants.isPresent())
            {
                final Map<String, String> v = variants.get();
                if (genderedVariants && v.containsKey(gender))
                {
                    return v.get(gender);
                }
                if (v.containsKey("neutral"))
                {
                    return v.get("neutral");
                }
            }
            return key.orElse("");
        }

        /** Stable id used by the no-repeat memory (the neutral or single key). */
        public String identity()
        {
            return variants.map(v -> v.getOrDefault("neutral", v.values().iterator().next())).orElseGet(() -> key.orElse(""));
        }
    }

    public static final Codec<TextPool> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.INT.fieldOf("format").forGetter(TextPool::format),
        Codec.STRING.optionalFieldOf("gender_subject", "speaker").forGetter(TextPool::genderSubject),
        Entry.CODEC.listOf().fieldOf("entries").forGetter(TextPool::entries)
    ).apply(i, TextPool::new));
}
