package com.aexm.colonyminds.textevent;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A text event file: {@code data/<ns>/colonyminds/text_events/<path>.json}. Schema: schemas/text_event.schema.json.
 */
public record TextEventDefinition(
    int format,
    String category,
    Trigger trigger,
    Participants participants,
    Conditions conditions,
    int weight,
    int cooldownTicks,
    int pairCooldownTicks,
    List<String> textPools,
    Optional<List<String>> display,
    Effects effects)
{
    public record Trigger(String type, Optional<String> to)
    {
        public static final Codec<Trigger> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("type").forGetter(Trigger::type),
            Codec.STRING.optionalFieldOf("to").forGetter(Trigger::to)
        ).apply(i, Trigger::new));
    }

    public record Participants(String other)
    {
        public static final Participants NONE = new Participants("none");
        public static final Codec<Participants> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("other", "none").forGetter(Participants::other)
        ).apply(i, Participants::new));
    }

    public record Range(Optional<Double> min, Optional<Double> max)
    {
        public static final Codec<Range> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("min").forGetter(Range::min),
            Codec.DOUBLE.optionalFieldOf("max").forGetter(Range::max)
        ).apply(i, Range::new));

        public boolean test(final double v)
        {
            return min.map(m -> v >= m).orElse(true) && max.map(m -> v <= m).orElse(true);
        }
    }

    public record TraitCondition(List<String> allOf, List<String> anyOf, List<String> noneOf)
    {
        public static final Codec<TraitCondition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("all_of", List.of()).forGetter(TraitCondition::allOf),
            Codec.STRING.listOf().optionalFieldOf("any_of", List.of()).forGetter(TraitCondition::anyOf),
            Codec.STRING.listOf().optionalFieldOf("none_of", List.of()).forGetter(TraitCondition::noneOf)
        ).apply(i, TraitCondition::new));
    }

    public record CitizenCondition(
        Optional<List<String>> job,
        Optional<List<String>> jobGroup,
        String gender,
        String ageGroup,
        Optional<TraitCondition> traits,
        Optional<Range> happiness)
    {
        public static final CitizenCondition ANY = new CitizenCondition(Optional.empty(), Optional.empty(), "any", "any", Optional.empty(), Optional.empty());
        public static final Codec<CitizenCondition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("job").forGetter(CitizenCondition::job),
            Codec.STRING.listOf().optionalFieldOf("job_group").forGetter(CitizenCondition::jobGroup),
            Codec.STRING.optionalFieldOf("gender", "any").forGetter(CitizenCondition::gender),
            Codec.STRING.optionalFieldOf("age_group", "any").forGetter(CitizenCondition::ageGroup),
            TraitCondition.CODEC.optionalFieldOf("traits").forGetter(CitizenCondition::traits),
            Range.CODEC.optionalFieldOf("happiness").forGetter(CitizenCondition::happiness)
        ).apply(i, CitizenCondition::new));
    }

    public record PairCondition(Optional<List<String>> state, Map<String, Range> values)
    {
        public static final PairCondition ANY = new PairCondition(Optional.empty(), Map.of());
        public static final Codec<PairCondition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("state").forGetter(PairCondition::state),
            Codec.unboundedMap(Codec.STRING, Range.CODEC).optionalFieldOf("values", Map.of()).forGetter(PairCondition::values)
        ).apply(i, PairCondition::new));
    }

    public record WorldCondition(Optional<List<String>> timeOfDay, Optional<List<String>> weather)
    {
        public static final WorldCondition ANY = new WorldCondition(Optional.empty(), Optional.empty());
        public static final Codec<WorldCondition> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.listOf().optionalFieldOf("time_of_day").forGetter(WorldCondition::timeOfDay),
            Codec.STRING.listOf().optionalFieldOf("weather").forGetter(WorldCondition::weather)
        ).apply(i, WorldCondition::new));
    }

    public record Conditions(CitizenCondition speaker, CitizenCondition other, PairCondition pair, WorldCondition world)
    {
        public static final Conditions ANY = new Conditions(CitizenCondition.ANY, CitizenCondition.ANY, PairCondition.ANY, WorldCondition.ANY);
        public static final Codec<Conditions> CODEC = RecordCodecBuilder.create(i -> i.group(
            CitizenCondition.CODEC.optionalFieldOf("speaker", CitizenCondition.ANY).forGetter(Conditions::speaker),
            CitizenCondition.CODEC.optionalFieldOf("other", CitizenCondition.ANY).forGetter(Conditions::other),
            PairCondition.CODEC.optionalFieldOf("pair", PairCondition.ANY).forGetter(Conditions::pair),
            WorldCondition.CODEC.optionalFieldOf("world", WorldCondition.ANY).forGetter(Conditions::world)
        ).apply(i, Conditions::new));
    }

    public record HappinessEffect(String id, double value, int days)
    {
        public static final Codec<HappinessEffect> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("id").forGetter(HappinessEffect::id),
            Codec.DOUBLE.fieldOf("value").forGetter(HappinessEffect::value),
            Codec.INT.optionalFieldOf("days", 1).forGetter(HappinessEffect::days)
        ).apply(i, HappinessEffect::new));
    }

    public record Effects(Map<String, Double> relationship, Optional<HappinessEffect> happiness, List<String> satisfies)
    {
        public static final Effects NONE = new Effects(Map.of(), Optional.empty(), List.of());
        public static final Codec<Effects> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("relationship", Map.of()).forGetter(Effects::relationship),
            HappinessEffect.CODEC.optionalFieldOf("happiness").forGetter(Effects::happiness),
            Codec.STRING.listOf().optionalFieldOf("satisfies", List.of()).forGetter(Effects::satisfies)
        ).apply(i, Effects::new));
    }

    public static final Codec<TextEventDefinition> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.INT.fieldOf("format").forGetter(TextEventDefinition::format),
        Codec.STRING.fieldOf("category").forGetter(TextEventDefinition::category),
        Trigger.CODEC.fieldOf("trigger").forGetter(TextEventDefinition::trigger),
        Participants.CODEC.optionalFieldOf("participants", Participants.NONE).forGetter(TextEventDefinition::participants),
        Conditions.CODEC.optionalFieldOf("conditions", Conditions.ANY).forGetter(TextEventDefinition::conditions),
        Codec.INT.optionalFieldOf("weight", 10).forGetter(TextEventDefinition::weight),
        Codec.INT.optionalFieldOf("cooldown_ticks", 6000).forGetter(TextEventDefinition::cooldownTicks),
        Codec.INT.optionalFieldOf("pair_cooldown_ticks", 0).forGetter(TextEventDefinition::pairCooldownTicks),
        Codec.STRING.listOf().fieldOf("text_pools").forGetter(TextEventDefinition::textPools),
        Codec.STRING.listOf().optionalFieldOf("display").forGetter(TextEventDefinition::display),
        Effects.CODEC.optionalFieldOf("effects", Effects.NONE).forGetter(TextEventDefinition::effects)
    ).apply(i, TextEventDefinition::new));
}
