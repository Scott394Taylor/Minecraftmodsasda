package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.api.Trait;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntPredicate;

/**
 * Everything Colony Relations stores for one colony (spec section 11): directed records (citizen↔citizen and
 * citizen↔player), each citizen's traits, and each player's daily social-action use. Pure data with a codec,
 * wrapped by {@code ColonyRelationsSavedData} for the world save.
 */
public final class ColonyBook
{
    /** Increase when the layout changes and add a step in {@code ColonyRelationsSavedData#migrate}. */
    public static final int SCHEMA_VERSION = 2;

    /** One player's use of social actions on one citizen, for one in-game day. */
    public record ActionUse(long day, int used)
    {
        public static final Codec<ActionUse> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("day").forGetter(ActionUse::day),
            Codec.INT.fieldOf("used").forGetter(ActionUse::used)
        ).apply(i, ActionUse::new));
    }

    private final Map<String, RelationshipRecord> records = new HashMap<>();
    /** The same records grouped by owner, so "everyone this citizen knows" does not scan the whole colony. */
    private final Map<String, List<RelationshipRecord>> byFrom = new HashMap<>();
    private final Map<Integer, List<Trait>> traits = new HashMap<>();
    private final Map<String, ActionUse> actions = new HashMap<>();

    /**
     * A leader event waiting for an answer (spec section 7). Roles map a role name ("a", "b", ...) to a party key.
     * The deadline is an hour on the colony clock (LifeClock), so a window is a full number of in-game days.
     */
    public record Pending(int uid, String event, Map<String, String> roles, long createdDay, long deadlineHour, Map<String, String> data)
    {
        public static final Codec<Pending> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("uid").forGetter(Pending::uid),
            Codec.STRING.fieldOf("event").forGetter(Pending::event),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("roles", Map.of()).forGetter(Pending::roles),
            Codec.LONG.optionalFieldOf("created", 0L).forGetter(Pending::createdDay),
            Codec.LONG.optionalFieldOf("deadline_hour", 0L).forGetter(Pending::deadlineHour),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("data", Map.of()).forGetter(Pending::data)
        ).apply(i, Pending::new));

        public Pending extendedBy(final long hours)
        {
            return new Pending(uid, event, roles, createdDay, deadlineHour + hours, data);
        }
    }

    /** Something queued for a later day: a follow-up event, delayed effects or a wedding. */
    public record Scheduled(long dueDay, String kind, Map<String, String> roles, Map<String, String> data)
    {
        public static final Codec<Scheduled> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("due").forGetter(Scheduled::dueDay),
            Codec.STRING.fieldOf("kind").forGetter(Scheduled::kind),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("roles", Map.of()).forGetter(Scheduled::roles),
            Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("data", Map.of()).forGetter(Scheduled::data)
        ).apply(i, Scheduled::new));
    }

    /**
     * A timed effect on one citizen that we own and re-apply after a restart: kind "happy" (happiness points),
     * "speed" (work speed percent) or "leave" (day off). {@code taper} fades the amount linearly to zero.
     */
    public record Timed(String kind, int citizen, String id, float amount, long startDay, int days, boolean taper)
    {
        public static final Codec<Timed> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("kind").forGetter(Timed::kind),
            Codec.INT.fieldOf("citizen").forGetter(Timed::citizen),
            Codec.STRING.fieldOf("id").forGetter(Timed::id),
            Codec.FLOAT.optionalFieldOf("amount", 0f).forGetter(Timed::amount),
            Codec.LONG.optionalFieldOf("start", 0L).forGetter(Timed::startDay),
            Codec.INT.optionalFieldOf("days", 1).forGetter(Timed::days),
            Codec.BOOL.optionalFieldOf("taper", false).forGetter(Timed::taper)
        ).apply(i, Timed::new));

        public boolean activeOn(final long day)
        {
            return day >= startDay && day < startDay + days;
        }

        /** Amount on a given day: constant, or fading from full on the first day to zero at the end. */
        public float amountOn(final long day)
        {
            if (!activeOn(day))
            {
                return 0f;
            }
            return taper ? amount * (startDay + days - day) / (float) days : amount;
        }
    }

    /**
     * Phase 4: a citizen who died or left, kept for the family tree (spec 10: "deceased greyed with day of death").
     * MineColonies drops a dead citizen's data, so the name, the day and the family links are copied here first.
     * {@code left} is true for a citizen who moved away (the depart effect) instead of dying.
     */
    public record Departed(int id, String name, long day, boolean female, String parentA, String parentB, List<Integer> children,
                           List<Integer> siblings, int partner, String partnerName, boolean left)
    {
        public static final Codec<Departed> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("id").forGetter(Departed::id),
            Codec.STRING.fieldOf("name").forGetter(Departed::name),
            Codec.LONG.optionalFieldOf("day", 0L).forGetter(Departed::day),
            Codec.BOOL.optionalFieldOf("female", false).forGetter(Departed::female),
            Codec.STRING.optionalFieldOf("parent_a", "").forGetter(Departed::parentA),
            Codec.STRING.optionalFieldOf("parent_b", "").forGetter(Departed::parentB),
            Codec.INT.listOf().optionalFieldOf("children", List.of()).forGetter(Departed::children),
            Codec.INT.listOf().optionalFieldOf("siblings", List.of()).forGetter(Departed::siblings),
            Codec.INT.optionalFieldOf("partner", 0).forGetter(Departed::partner),
            Codec.STRING.optionalFieldOf("partner_name", "").forGetter(Departed::partnerName),
            Codec.BOOL.optionalFieldOf("left", false).forGetter(Departed::left)
        ).apply(i, Departed::new));
    }

    /** At most this many departed citizens are kept per colony (oldest dropped first). */
    public static final int MAX_DEPARTED = 256;

    private final Map<String, Long> marks = new HashMap<>();
    /** Phase 4: short texts (a leader's chosen surname). */
    private final Map<String, String> notes = new HashMap<>();
    /** Departed citizens, oldest first. MineColonies reuses citizen ids (CitizenManager#createAndRegisterCivilianData), so an id can appear twice. */
    private final List<Departed> departed = new ArrayList<>();
    private final List<Pending> pending = new ArrayList<>();
    private final List<Scheduled> scheduled = new ArrayList<>();
    private final List<Timed> timed = new ArrayList<>();

    public static final Codec<ColonyBook> CODEC = RecordCodecBuilder.create(i -> i.group(
        RelationshipRecord.CODEC.listOf().optionalFieldOf("records", List.of()).forGetter(b -> List.copyOf(b.records.values())),
        Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf()).optionalFieldOf("traits", Map.of()).forGetter(ColonyBook::traitsById),
        Codec.unboundedMap(Codec.STRING, ActionUse.CODEC).optionalFieldOf("actions", Map.of()).forGetter(b -> b.actions),
        Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("marks", Map.of()).forGetter(b -> b.marks),
        Pending.CODEC.listOf().optionalFieldOf("pending", List.of()).forGetter(b -> List.copyOf(b.pending)),
        Scheduled.CODEC.listOf().optionalFieldOf("scheduled", List.of()).forGetter(b -> List.copyOf(b.scheduled)),
        Timed.CODEC.listOf().optionalFieldOf("timed", List.of()).forGetter(b -> List.copyOf(b.timed)),
        Departed.CODEC.listOf().optionalFieldOf("departed", List.of()).forGetter(b -> List.copyOf(b.departed)),
        Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("notes", Map.of()).forGetter(b -> b.notes)
    ).apply(i, ColonyBook::decode));

    private static ColonyBook decode(final List<RelationshipRecord> records, final Map<String, List<String>> traits, final Map<String, ActionUse> actions,
        final Map<String, Long> marks, final List<Pending> pending, final List<Scheduled> scheduled, final List<Timed> timed, final List<Departed> departed,
        final Map<String, String> notes)
    {
        final ColonyBook book = new ColonyBook();
        book.marks.putAll(marks);
        book.notes.putAll(notes);
        book.departed.addAll(departed);
        book.pending.addAll(pending);
        book.scheduled.addAll(scheduled);
        book.timed.addAll(timed);
        for (final RelationshipRecord r : records)
        {
            book.index(r);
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
        index(created);
        if (from.startsWith("c:") && to.startsWith("c:"))
        {
            enforceCap(from, maxPerCitizen, isFamily, created);
        }
        return created;
    }

    private void enforceCap(final String from, final int max, final IntPredicate isFamily, final RelationshipRecord keep)
    {
        final List<RelationshipRecord> own = new ArrayList<>();
        for (final RelationshipRecord r : byFrom.getOrDefault(from, List.of()))
        {
            if (r.toKey.startsWith("c:"))
            {
                own.add(r);
            }
        }
        while (own.size() > max)
        {
            RelationshipRecord weakest = null;
            for (final RelationshipRecord r : own)
            {
                // Family and anyone the citizen has (or had) a bond with are never the ones dropped.
                if (r == keep || r.state() != RomanticState.NONE || isFamily.test(citizenId(r.toKey)))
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
            final RelationshipRecord dropped = weakest;
            own.removeIf(r -> r == dropped);
            unindex(dropped);
        }
    }

    private void index(final RelationshipRecord r)
    {
        final RelationshipRecord replaced = records.put(key(r.fromKey, r.toKey), r);
        final List<RelationshipRecord> own = byFrom.computeIfAbsent(r.fromKey, k -> new ArrayList<>());
        if (replaced != null)
        {
            own.removeIf(x -> x == replaced);
        }
        own.add(r);
    }

    private void unindex(final RelationshipRecord r)
    {
        records.remove(key(r.fromKey, r.toKey));
        final List<RelationshipRecord> own = byFrom.get(r.fromKey);
        if (own != null)
        {
            own.removeIf(x -> x == r);
            if (own.isEmpty())
            {
                byFrom.remove(r.fromKey);
            }
        }
    }

    /** Every record this party holds about others (a copy; safe to iterate while records change). */
    public List<RelationshipRecord> outgoing(final String from)
    {
        return new ArrayList<>(byFrom.getOrDefault(from, List.of()));
    }

    /** Every record held about this party, e.g. all citizens' records toward one player. Scans the colony: for occasional use. */
    public List<RelationshipRecord> incoming(final String to)
    {
        final List<RelationshipRecord> out = new ArrayList<>();
        for (final RelationshipRecord r : records.values())
        {
            if (r.toKey.equals(to))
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
        for (final RelationshipRecord r : new ArrayList<>(records.values()))
        {
            if (r.fromKey.equals(party) || r.toKey.equals(party))
            {
                unindex(r);
            }
        }
        if (party.startsWith("c:"))
        {
            final int id = citizenId(party);
            traits.remove(id);
            actions.keySet().removeIf(k -> k.endsWith("|" + id));
            forgetMarks(id);
            timed.removeIf(t -> t.citizen() == id);
            pending.removeIf(p -> p.roles().containsValue(party));
            scheduled.removeIf(q -> q.roles().containsValue(party));
        }
    }

    /** Every citizen id this book holds records or traits for, in order. */
    public Set<Integer> citizensMentioned()
    {
        final Set<Integer> out = new TreeSet<>(traits.keySet());
        for (final RelationshipRecord r : records.values())
        {
            for (final String key : new String[] {r.fromKey, r.toKey})
            {
                if (key.startsWith("c:"))
                {
                    try
                    {
                        out.add(citizenId(key));
                    }
                    catch (final NumberFormatException ignored)
                    {
                        // A corrupt key names nobody.
                    }
                }
            }
        }
        return out;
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

    // ---- life paths and events (schema 2) -----------------------------------------------------------------------------

    public long mark(final String key, final long fallback)
    {
        final Long v = marks.get(key);
        return v == null ? fallback : v;
    }

    public void setMark(final String key, final long value)
    {
        marks.put(key, value);
    }

    public void clearMark(final String key)
    {
        marks.remove(key);
    }

    /** Live view of all marks; callers that change it must mark the save dirty. */
    public Map<String, Long> marks()
    {
        return marks;
    }

    /** Drops every mark that names this citizen (keys are "what|12", "what|3|12" or "what|12>3"). */
    public void forgetMarks(final int citizenId)
    {
        final String id = Integer.toString(citizenId);
        marks.keySet().removeIf(key -> {
            final int bar = key.indexOf('|');
            if (bar < 0)
            {
                return false;
            }
            for (final String part : key.substring(bar + 1).split("[|>]"))
            {
                if (part.equals(id))
                {
                    return true;
                }
            }
            return false;
        });
    }

    public List<Pending> pending()
    {
        return pending;
    }

    // ---- departed citizens (Phase 4, family tree) ---------------------------------------------------------------------

    public void addDeparted(final Departed d)
    {
        departed.add(d);
        while (departed.size() > MAX_DEPARTED)
        {
            departed.remove(0);
        }
    }

    /** The latest departed citizen who had this id and passes the check (ids are reused), or null. */
    @Nullable
    public Departed departed(final int id, final java.util.function.Predicate<Departed> check)
    {
        for (int i = departed.size() - 1; i >= 0; i--)
        {
            final Departed d = departed.get(i);
            if (d.id() == id && check.test(d))
            {
                return d;
            }
        }
        return null;
    }

    @Nullable
    public Departed departedByName(final String name)
    {
        for (int i = departed.size() - 1; i >= 0; i--)
        {
            if (departed.get(i).name().equals(name))
            {
                return departed.get(i);
            }
        }
        return null;
    }

    public List<Departed> allDeparted()
    {
        return departed;
    }

    @Nullable
    public String note(final String key)
    {
        return notes.get(key);
    }

    /** Every note, read-only (Dates reads back the dates kept here). */
    public Map<String, String> notes()
    {
        return java.util.Collections.unmodifiableMap(notes);
    }

    public void setNote(final String key, @Nullable final String value)
    {
        if (value == null || value.isEmpty())
        {
            notes.remove(key);
        }
        else
        {
            notes.put(key, value);
        }
    }

    public List<Scheduled> scheduled()
    {
        return scheduled;
    }

    public List<Timed> timed()
    {
        return timed;
    }
}
