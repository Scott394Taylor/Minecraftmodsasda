package com.aexm.colonyminds.textevent;

import com.aexm.colonyminds.api.relationship.RelationshipDimension;
import com.aexm.colonyminds.api.relationship.RelationshipValues;
import com.aexm.colonyminds.data.ColonyData;
import com.aexm.colonyminds.relationship.BuiltinStates;
import com.aexm.colonyminds.relationship.RelationshipGraph;
import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Evaluates the "conditions" block of a text event.
 */
public final class TextConditions
{
    private TextConditions()
    {
    }

    public static boolean matches(final TextEventDefinition.Conditions c, final ICitizenData speaker, @Nullable final ICitizenData other,
        final ColonyData data, final Level level)
    {
        if (!citizen(c.speaker(), speaker, data))
        {
            return false;
        }
        if (other != null && !citizen(c.other(), other, data))
        {
            return false;
        }
        if (other != null && !pair(c.pair(), speaker, other, data))
        {
            return false;
        }
        return world(c.world(), level);
    }

    private static boolean citizen(final TextEventDefinition.CitizenCondition c, final ICitizenData citizen, final ColonyData data)
    {
        if (!"any".equals(c.gender()) && !c.gender().equals(citizen.isFemale() ? "female" : "male"))
        {
            return false;
        }
        if (!"any".equals(c.ageGroup()) && !c.ageGroup().equals(citizen.isChild() ? "child" : "adult"))
        {
            return false;
        }
        if (c.job().isPresent())
        {
            final String job = citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getKey().toString();
            if (!c.job().get().contains(job))
            {
                return false;
            }
        }
        if (c.jobGroup().isPresent() && !c.jobGroup().get().contains(JobGroups.groupOf(citizen)))
        {
            return false;
        }
        if (c.happiness().isPresent() && !c.happiness().get().test(citizen.getCitizenHappinessHandler().getHappiness(citizen.getColony(), citizen)))
        {
            return false;
        }
        if (c.traits().isPresent())
        {
            final TextEventDefinition.TraitCondition t = c.traits().get();
            for (final String s : t.allOf())
            {
                if (!TextEventService.hasTrait(data, citizen, s))
                {
                    return false;
                }
            }
            if (!t.anyOf().isEmpty() && t.anyOf().stream().noneMatch(s -> TextEventService.hasTrait(data, citizen, s)))
            {
                return false;
            }
            for (final String s : t.noneOf())
            {
                if (TextEventService.hasTrait(data, citizen, s))
                {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean pair(final TextEventDefinition.PairCondition c, final ICitizenData a, final ICitizenData b, final ColonyData data)
    {
        final RelationshipGraph.Edge edge = TextEventService.edge(data, a, b);
        final ResourceLocation state = edge == null ? BuiltinStates.STRANGER.id() : edge.state;
        final RelationshipValues values = edge == null ? RelationshipValues.ZERO : edge.values;
        if (c.state().isPresent())
        {
            final List<String> wanted = c.state().get();
            if (!wanted.contains(state.getPath()) && !wanted.contains(state.toString()))
            {
                return false;
            }
        }
        for (final Map.Entry<String, TextEventDefinition.Range> e : c.values().entrySet())
        {
            final RelationshipDimension d;
            try
            {
                d = RelationshipDimension.valueOf(e.getKey().toUpperCase(Locale.ROOT));
            }
            catch (final IllegalArgumentException ex)
            {
                return false;
            }
            if (!e.getValue().test(values.get(d)))
            {
                return false;
            }
        }
        return true;
    }

    private static boolean world(final TextEventDefinition.WorldCondition c, final Level level)
    {
        if (c.timeOfDay().isPresent() && !c.timeOfDay().get().contains(timeOfDay(level.getDayTime() % 24000L)))
        {
            return false;
        }
        if (c.weather().isPresent())
        {
            final String weather = level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear";
            return c.weather().get().contains(weather);
        }
        return true;
    }

    /** morning 0–3999, day 4000–10999, evening 11000–13999, night 14000–23999. */
    public static String timeOfDay(final long t)
    {
        if (t < 4000)
        {
            return "morning";
        }
        if (t < 11000)
        {
            return "day";
        }
        if (t < 14000)
        {
            return "evening";
        }
        return "night";
    }
}
