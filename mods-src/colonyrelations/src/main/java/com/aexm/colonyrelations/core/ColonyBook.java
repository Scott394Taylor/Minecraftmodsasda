package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Everything Colony Relations stores for one colony (spec section 11): directed records (citizen↔citizen and
 * citizen↔player), each citizen's traits, and each player's daily social-action use. Pure data with a codec,
 * wrapped by {@code ColonyRelationsSavedData} for the world save.
 */
public final class ColonyBook
{
    /** Increase when the layout changes and add a step in {@code ColonyRelationsSavedData#migrate}. */
    public static final int SCHEMA_VERSION = 1;

    /** One player's use of social actions on one citizen, for one in-game day. */
    public record ActionUse(long day, int used)
    {
        public static final Codec<ActionUse> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("day").forGetter(ActionUse::day),
            Codec.INT.fieldOf("used").forGetter(ActionUse::used)
        ).apply(i, ActionUse::new));
    }

    private final Map<String, RelationshipRecord> records = new HashMap<>();
    private final Map<Integer, List<Trait>> traits = new HashMap<>();
    private final Map<String, ActionUse> actions = new HashMap<>();

    public static final Codec<ColonyBook> CODEC = RecordCodecBuilder.create(i -> i.group(
        RelationshipRecord.CODEC.listOf().optionalFieldOf("records", List.of()).forGetter(b -> List.copyOf(b.records.values())),
        Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf()).optionalFieldOf("traits", Map.of()).forGetter(ColonyBook::traitsById),
        Codec.unboundedMap(Codec.STRING, ActionUse.CODEC).optionalFieldOf("actions", Map.of()).forGetter(b -> b.actions)
    ).apply(i, ColonyBook::decode));

    private static ColonyBook decode(final List<RelationshipRecord> records, final Map<String, List<String>> traits, final Map<String, ActionUse> actions)
    {
        final ColonyBook book = new ColonyBook();
        for (final RelationshipRecord r : records)
        {
            book.records.put(key(r.fromKey, r.toKey), r);
        }
        traits.forEach((id, list) -> {
            try
            {
                final List<Trait> parsed = new ArrayList<>();
                for (final String t : list)
                {
                    final Trait trait = Trait.byId(t);
                    if (trait != null)
                    {
                        parsed.add(trait);
                    }
                }
                if (!parsed.isEmpty())
                {
                    book.traits.put(Integer.parseInt(id), List.copyOf(parsed));
                }
            }
            catch (final NumberFormatException ignored)
            {
                // A corrupt key is skipped; the citizen just rolls new traits.
            }
        });
        book.actions.putAll(actions);
        return book;
    }

    private Map<String, List<String>> traitsById()
    {
        final Map<String, List<String>> out = new HashMap<>();
        traits.forEach((id, list) -> out.put(Integer.toString(id), list.stream().map(Trait::id).toList()));
        return out;
    }

    static String key(final String from, final String to)
    {
        return from + ">" + to;
    }

    // ---- records -------------------------------------------------------------------------------------------------

    @Nullable
    public RelationshipRecord find(final String from, final String to)
    {
        return records.get(key(from, to));
    }

    /**
     * Returns the record, creating it if needed. For citizen-owned records toward other citizens, at most
     * {@code maxPerCitizen} are kept: the lowest-familiarity record that is not family is dropped (spec section 11).
     *
     * @param isFamily tells whether a citizen id is family of the owner (never dropped).
     */
    public RelationshipRecord getOrCreate(final String from, final String to, final long today, final int maxPerCitizen, final IntPredicate isFamily)
    {
        final RelationshipRecord existing = records.get(key(from, to));
        if (existing != null)
        {
            return existing;
        }
        final RelationshipRecord created = new RelationshipRecord(from, to, today);
        records.put(key(from, to), created);
        if (from.startsWith("c:") && to.startsWith("c:"))
        {
            enforceCap(from, maxPerCitizen, isFamily, created);
        }
        return created;
    }

    private void enforceCap(final String from, final int max, final IntPredicate isFamily, final RelationshipRecord keep)
    {
        final List<RelationshipRecord> own = new ArrayList<>();
        for (final RelationshipRecord r : records.values())
        {
            if (r.fromKey.equals(from) && r.toKey.startsWith("c:"))
            {
                own.add(r);
            }
        }
        while (own.size() > max)
        {
            RelationshipRecord weakest = null;
            for (final RelationshipRecord r : own)
            {
                if (r == keep || isFamily.test(citizenId(r.toKey)))
                {
                    continue;
                }
                if (weakest == null || r.get(Stat.FAMILIARITY) < weakest.get(Stat.FAMILIARITY))
                {
                    weakest = r;
                }
            }
            if (weakest == null)
            {
                return;
            }
            own.remove(weakest);
            records.remove(key(weakest.fromKey, weakest.toKey));
        }
    }

    public List<RelationshipRecord> outgoing(final String from)
    {
        final List<RelationshipRecord> out = new ArrayList<>();
        for (final RelationshipRecord r : records.values())
        {
            if (r.fromKey.equals(from))
            {
                out.add(r);
            }
        }
        return out;
    }

    public int size()
    {
        return records.size();
    }

    /** Drops every record and trait that involves this party (citizen removed from the colony). */
    public void forget(final String party)
    {
        records.values().removeIf(r -> r.fromKey.equals(party) || r.toKey.equals(party));
        if (party.startsWith("c:"))
        {
            final int id = citizenId(party);
            traits.remove(id);
            actions.keySet().removeIf(k -> k.endsWith("|" + id));
        }
    }

    public static int citizenId(final String key)
    {
        return key.startsWith("c:") ? Integer.parseInt(key.substring(2)) : -1;
    }

    // ---- traits --------------------------------------------------------------------------------------------------

    @Nullable
    public List<Trait> traits(final int citizenId)
    {
        return traits.get(citizenId);
    }

    public void setTraits(final int citizenId, final List<Trait> list)
    {
        traits.put(citizenId, List.copyOf(list));
    }

    // ---- daily actions -------------------------------------------------------------------------------------------

    public int actionsUsed(final String playerKey, final int citizenId, final long today)
    {
        final ActionUse use = actions.get(playerKey + "|" + citizenId);
        return use == null || use.day() != today ? 0 : use.used();
    }

    public void useAction(final String playerKey, final int citizenId, final long today)
    {
        actions.put(playerKey + "|" + citizenId, new ActionUse(today, actionsUsed(playerKey, citizenId, today) + 1));
        actions.values().removeIf(u -> today - u.day() > 1);
    }
}
