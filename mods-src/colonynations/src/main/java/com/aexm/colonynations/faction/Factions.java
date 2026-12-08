package com.aexm.colonynations.faction;

import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.nation.NationKind;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Faction membership, holdings and the capital rule (spec 02 section 1, spec 08 section 1.3; docs/factions/design.md).
 * Pure logic on {@link WorldState}: no Minecraft classes, so it is unit-tested. Every change is returned as a
 * {@link Change} so {@code core/FactionService} can post the matching events and write colony ranks.
 * <p>
 * A faction is a {@link Nation} (spec 00: "Faction replaces nation"). The Java class keeps its old name so saves and
 * the public API stay compatible; player-facing text says "faction".
 */
public final class Factions
{
    public static final int HISTORY_CAP = 64;

    /**
     * Single-player audit SP-1 (docs/ledger/single-player-audit.md): features for several real players in one world
     * (invitations, joining, leaving, members' colony ranks). Set from {@code factions.multiplayer} by the server each tick;
     * false by default, so a faction has one owner.
     */
    public static volatile boolean multiplayer;

    /** What changed. {@code faction} is the faction id; {@code other} a settlement or faction id; {@code who} a player. */
    public record Change(Type type, String faction, String other, String who)
    {
    }

    public enum Type
    {
        FOUNDED,
        ENDED,
        MEMBER_JOINED,
        MEMBER_LEFT,
        SETTLEMENT_JOINED,
        SETTLEMENT_LEFT,
        CAPITAL_CHANGED
    }

    /** Result of a player's request (invite, accept, leave). */
    public enum Outcome
    {
        OK,
        NOT_A_MEMBER,
        NOT_ALLOWED,
        ALREADY_MEMBER,
        NO_INVITE,
        INVITE_EXPIRED,
        IN_OTHER_FACTION,
        SOVEREIGN_MUST_STAY,
        SOLE_MEMBER,
        ALREADY_LEAVING,
        NOT_LEAVING
    }

    private Factions()
    {
    }

    // ------------------------------------------------------------------------------------------------ queries

    /** The faction a player belongs to (spec 02 open decision: one faction per player), or null. */
    public static Nation factionOf(final WorldState state, final String uuid)
    {
        if (uuid == null)
        {
            return null;
        }
        for (final Nation n : state.nations.values())
        {
            if (!n.ended() && n.members.containsKey(uuid))
            {
                return n;
            }
        }
        return null;
    }

    public static FactionRank rankOf(final Nation n, final String uuid)
    {
        return n == null || uuid == null ? null : n.members.get(uuid);
    }

    /** The faction's Sovereign, or null (AI factions have none). */
    public static String sovereign(final Nation n)
    {
        for (final Map.Entry<String, FactionRank> e : n.members.entrySet())
        {
            if (e.getValue() == FactionRank.SOVEREIGN)
            {
                return e.getKey();
            }
        }
        return null;
    }

    /** Settlements of the faction that still stand (not ruins). */
    public static List<Settlement> holdings(final WorldState state, final Nation n)
    {
        final List<Settlement> out = new ArrayList<>();
        for (final String id : n.settlements)
        {
            final Settlement s = state.settlement(id);
            if (s != null && s.state != SettlementState.RUIN)
            {
                out.add(s);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------ identity

    public static void record(final Nation n, final long day, final String type, final String a, final String b)
    {
        n.history.add(new FactionEvent(day, type, a, b));
        while (n.history.size() > HISTORY_CAP)
        {
            n.history.remove(0);
        }
    }

    /**
     * A colour from the faction id (golden-ratio hue steps, so factions founded one after another differ):
     * hue = frac(h * 0.618033988749895) where h is the id's hash, saturation 0.65, brightness 0.90.
     */
    public static int colorFor(final String id)
    {
        final double h = ((id == null ? 0 : id.hashCode()) & 0x7fffffff) * 0.618033988749895;
        return hsbToRgb((float) (h - Math.floor(h)), 0.65f, 0.90f);
    }

    /** Blocks around a faction's capital within which another faction's colour counts as "nearby" (spec 03). */
    public static final int COLOR_RADIUS = 2000;
    /** Smallest hue distance (a twelfth of the colour wheel, 30 degrees) a new faction keeps from nearby ones. */
    public static final double MIN_HUE_GAP = 1.0 / 12.0;

    /**
     * Spec 03 open decision "faction colour: chosen at founding, with collision avoidance against nearby factions"
     * (docs/territory/design.md section 8.5). Starts at {@link #colorFor}'s hue and steps by the golden ratio (at most
     * 24 steps) until the hue is at least {@link #MIN_HUE_GAP} from every faction whose capital lies within
     * {@link #COLOR_RADIUS} blocks in the same dimension; if none is, takes the step with the widest gap. With no faction
     * nearby this is exactly {@link #colorFor}, so existing colours do not change.
     */
    public static int colorAvoiding(final WorldState state, final Nation n)
    {
        final Settlement home = state.settlement(n.capital);
        final List<Double> near = new ArrayList<>();
        if (home != null)
        {
            for (final Nation o : state.nations.values())
            {
                if (o == n || o.ended() || o.color < 0)
                {
                    continue;
                }
                final Settlement c = state.settlement(o.capital);
                if (c != null && home.dimension.equals(c.dimension)
                    && (long) (c.x - home.x) * (c.x - home.x) + (long) (c.z - home.z) * (c.z - home.z) <= (long) COLOR_RADIUS * COLOR_RADIUS)
                {
                    near.add(hueOf(o.color));
                }
            }
        }
        final double h = ((n.id == null ? 0 : n.id.hashCode()) & 0x7fffffff) * 0.618033988749895;
        double best = h - Math.floor(h);
        double bestGap = -1;
        for (int k = 0; k < 24; k++)
        {
            final double hue = frac(h + k * 0.618033988749895);
            double gap = 1;
            for (final double o : near)
            {
                final double d = Math.abs(hue - o);
                gap = Math.min(gap, Math.min(d, 1 - d));
            }
            if (gap >= MIN_HUE_GAP)
            {
                return hsbToRgb((float) hue, 0.65f, 0.90f);
            }
            if (gap > bestGap)
            {
                bestGap = gap;
                best = hue;
            }
        }
        return hsbToRgb((float) best, 0.65f, 0.90f);
    }

    private static double frac(final double v)
    {
        return v - Math.floor(v);
    }

    /** Hue (0 to 1) of a 0xRRGGBB colour (the inverse of the hue step in {@link #hsbToRgb}). */
    static double hueOf(final int rgb)
    {
        final double r = ((rgb >> 16) & 0xFF) / 255.0;
        final double g = ((rgb >> 8) & 0xFF) / 255.0;
        final double b = (rgb & 0xFF) / 255.0;
        final double max = Math.max(r, Math.max(g, b));
        final double min = Math.min(r, Math.min(g, b));
        final double d = max - min;
        if (d <= 0)
        {
            return 0;
        }
        final double hue;
        if (max == r)
        {
            hue = ((g - b) / d) / 6.0;
        }
        else if (max == g)
        {
            hue = ((b - r) / d + 2) / 6.0;
        }
        else
        {
            hue = ((r - g) / d + 4) / 6.0;
        }
        return frac(hue);
    }

    /** HSB to 0xRRGGBB (the same formula as {@code java.awt.Color.HSBtoRGB}, without AWT). */
    static int hsbToRgb(final float hue, final float sat, final float bri)
    {
        int r;
        int g;
        int b;
        final float h = (hue - (float) Math.floor(hue)) * 6.0f;
        final float f = h - (float) Math.floor(h);
        final float p = bri * (1.0f - sat);
        final float q = bri * (1.0f - sat * f);
        final float t = bri * (1.0f - (sat * (1.0f - f)));
        switch ((int) h)
        {
            case 0 -> { r = (int) (bri * 255 + 0.5f); g = (int) (t * 255 + 0.5f); b = (int) (p * 255 + 0.5f); }
            case 1 -> { r = (int) (q * 255 + 0.5f); g = (int) (bri * 255 + 0.5f); b = (int) (p * 255 + 0.5f); }
            case 2 -> { r = (int) (p * 255 + 0.5f); g = (int) (bri * 255 + 0.5f); b = (int) (t * 255 + 0.5f); }
            case 3 -> { r = (int) (p * 255 + 0.5f); g = (int) (q * 255 + 0.5f); b = (int) (bri * 255 + 0.5f); }
            case 4 -> { r = (int) (t * 255 + 0.5f); g = (int) (p * 255 + 0.5f); b = (int) (bri * 255 + 0.5f); }
            default -> { r = (int) (bri * 255 + 0.5f); g = (int) (p * 255 + 0.5f); b = (int) (q * 255 + 0.5f); }
        }
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Fills what older saves lack (idempotent; runs when the world loads and every day): a colour, a "founded" line,
     * the owner as Sovereign of a player faction, and each player settlement's owner.
     */
    public static void ensureDefaults(final WorldState state)
    {
        for (final Nation n : state.nations.values())
        {
            if (n.members == null) n.members = new LinkedHashMap<>();
            if (n.invites == null) n.invites = new LinkedHashMap<>();
            if (n.leaving == null) n.leaving = new LinkedHashMap<>();
            if (n.history == null) n.history = new ArrayList<>();
            if (n.color < 0)
            {
                n.color = colorAvoiding(state, n);
            }
            if (n.history.isEmpty())
            {
                record(n, n.foundedDay, FactionEvent.FOUNDED, n.name, null);
            }
            if (!n.isAi() && n.ownerUuid != null && n.members.isEmpty() && !n.ended())
            {
                n.members.put(n.ownerUuid, FactionRank.SOVEREIGN);
            }
            for (final String id : n.settlements)
            {
                final Settlement s = state.settlement(id);
                if (s != null && s.playerOwned && s.ownerUuid == null)
                {
                    s.ownerUuid = n.ownerUuid;
                }
                if (s != null && s.grantedRanks == null)
                {
                    s.grantedRanks = new LinkedHashMap<>();
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ membership

    /** Lords own at least one standing settlement of the faction; other non-Sovereign members are Members. */
    public static void refreshLords(final WorldState state, final Nation n)
    {
        for (final Map.Entry<String, FactionRank> e : n.members.entrySet())
        {
            if (e.getValue() == FactionRank.SOVEREIGN)
            {
                continue;
            }
            boolean owns = false;
            for (final Settlement s : holdings(state, n))
            {
                owns |= e.getKey().equals(s.ownerUuid);
            }
            e.setValue(owns ? FactionRank.LORD : FactionRank.MEMBER);
        }
    }

    /** The Sovereign or a Lord invites a player (spec 02 section 1.2). */
    public static Outcome invite(final WorldState state, final Nation n, final String inviter, final String invitee, final long day)
    {
        final FactionRank r = rankOf(n, inviter);
        if (r == null)
        {
            return Outcome.NOT_A_MEMBER;
        }
        if (r == FactionRank.MEMBER)
        {
            return Outcome.NOT_ALLOWED;
        }
        if (n.members.containsKey(invitee))
        {
            return Outcome.ALREADY_MEMBER;
        }
        n.invites.put(invitee, day);
        return Outcome.OK;
    }

    /**
     * A player accepts an invitation. A player who is the only member of their own faction brings its settlements
     * along and that faction ends; a player in a faction with other members must leave it first.
     */
    public static Outcome accept(final WorldState state, final Nation n, final String uuid, final long day, final int inviteDays,
                                 final List<Change> changes)
    {
        final Long invited = n.invites.get(uuid);
        if (invited == null)
        {
            return Outcome.NO_INVITE;
        }
        if (day - invited > inviteDays)
        {
            n.invites.remove(uuid);
            return Outcome.INVITE_EXPIRED;
        }
        final Nation old = factionOf(state, uuid);
        if (old == n)
        {
            n.invites.remove(uuid);
            return Outcome.ALREADY_MEMBER;
        }
        if (old != null && old.members.size() > 1)
        {
            return Outcome.IN_OTHER_FACTION;
        }
        n.invites.remove(uuid);
        if (old != null)
        {
            for (final String id : List.copyOf(old.settlements))
            {
                moveSettlement(state, old, n, id, day, changes);
            }
            old.members.clear();
            old.leaving.clear();
            end(old, day, changes);
        }
        n.members.put(uuid, FactionRank.MEMBER);
        refreshLords(state, n);
        record(n, day, FactionEvent.JOINED, uuid, null);
        changes.add(new Change(Type.MEMBER_JOINED, n.id, null, uuid));
        return Outcome.OK;
    }

    /** A member asks to leave; they go with their settlements once the cooldown has passed ({@link #dailyLeaves}). */
    public static Outcome requestLeave(final WorldState state, final String uuid, final long day)
    {
        final Nation n = factionOf(state, uuid);
        if (n == null)
        {
            return Outcome.NOT_A_MEMBER;
        }
        if (n.members.size() == 1)
        {
            return Outcome.SOLE_MEMBER;
        }
        if (n.members.get(uuid) == FactionRank.SOVEREIGN)
        {
            return Outcome.SOVEREIGN_MUST_STAY;
        }
        if (n.leaving.containsKey(uuid))
        {
            return Outcome.ALREADY_LEAVING;
        }
        n.leaving.put(uuid, day);
        return Outcome.OK;
    }

    public static Outcome cancelLeave(final WorldState state, final String uuid)
    {
        final Nation n = factionOf(state, uuid);
        if (n == null)
        {
            return Outcome.NOT_A_MEMBER;
        }
        return n.leaving.remove(uuid) == null ? Outcome.NOT_LEAVING : Outcome.OK;
    }

    /**
     * Completes leaves whose cooldown has passed. The leaver takes every standing settlement they own into a new
     * faction of their own (they become its Sovereign); the faction left loses {@code stabilityPenalty} Stability
     * (spec 02 section 1.2).
     */
    public static List<Change> dailyLeaves(final WorldState state, final long day, final int cooldownDays, final double stabilityPenalty)
    {
        final List<Change> changes = new ArrayList<>();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (n.ended() || n.leaving.isEmpty())
            {
                continue;
            }
            for (final Map.Entry<String, Long> e : List.copyOf(n.leaving.entrySet()))
            {
                if (day - e.getValue() < cooldownDays)
                {
                    continue;
                }
                final String uuid = e.getKey();
                n.leaving.remove(uuid);
                n.members.remove(uuid);
                record(n, day, FactionEvent.LEFT, uuid, null);
                changes.add(new Change(Type.MEMBER_LEFT, n.id, null, uuid));
                if (n.gov != null)
                {
                    n.gov.stability = Math.max(0, Math.min(100, n.gov.stability - stabilityPenalty));
                }
                final List<Settlement> owned = new ArrayList<>();
                for (final Settlement s : holdings(state, n))
                {
                    if (uuid.equals(s.ownerUuid))
                    {
                        owned.add(s);
                    }
                }
                if (!owned.isEmpty())
                {
                    final Nation fresh = newPlayerFaction(state, owned.get(0), uuid, day, changes);
                    for (final Settlement s : owned)
                    {
                        if (!s.id.equals(owned.get(0).id))
                        {
                            moveSettlement(state, n, fresh, s.id, day, changes);
                        }
                        else
                        {
                            n.settlements.remove(s.id);
                            record(n, day, FactionEvent.LOST, s.name, fresh.id);
                            changes.add(new Change(Type.SETTLEMENT_LEFT, n.id, s.id, uuid));
                        }
                    }
                }
                refreshLords(state, n);
            }
        }
        return changes;
    }

    /** A new player faction around {@code first}, with {@code uuid} as Sovereign; {@code first} joins it. */
    public static Nation newPlayerFaction(final WorldState state, final Settlement first, final String uuid, final long day,
                                          final List<Change> changes)
    {
        final Nation n = new Nation();
        n.id = state.newId("n");
        n.kind = NationKind.PLAYER;
        n.name = first.name;
        n.ownerUuid = uuid;
        n.capital = first.id;
        n.foundedDay = day;
        if (uuid != null)
        {
            n.members.put(uuid, FactionRank.SOVEREIGN);
        }
        state.nations.put(n.id, n);
        first.nation = n.id;
        n.settlements.add(first.id);
        n.color = colorAvoiding(state, n);
        record(n, day, FactionEvent.FOUNDED, n.name, null);
        changes.add(new Change(Type.FOUNDED, n.id, null, uuid));
        changes.add(new Change(Type.SETTLEMENT_JOINED, n.id, first.id, uuid));
        return n;
    }

    /** Moves a settlement between factions (membership changes and grouping). */
    public static void moveSettlement(final WorldState state, final Nation from, final Nation to, final String id, final long day,
                                      final List<Change> changes)
    {
        final Settlement s = state.settlement(id);
        from.settlements.remove(id);
        if (s == null)
        {
            return;
        }
        s.nation = to.id;
        if (!to.settlements.contains(id))
        {
            to.settlements.add(id);
        }
        record(from, day, FactionEvent.LOST, s.name, to.id);
        record(to, day, FactionEvent.GAINED, s.name, from.id);
        changes.add(new Change(Type.SETTLEMENT_LEFT, from.id, id, s.ownerUuid));
        changes.add(new Change(Type.SETTLEMENT_JOINED, to.id, id, s.ownerUuid));
    }

    /**
     * A settlement is gone for good (its colony was deleted; the record is already out of the state). If it was the
     * capital, spec 08 section 1.3 picks the next one with {@code s} as the old capital; with none left the faction
     * ends.
     */
    public static void loseSettlement(final WorldState state, final Nation n, final Settlement s, final long day, final List<Change> changes)
    {
        n.settlements.remove(s.id);
        record(n, day, FactionEvent.LOST, s.name, null);
        changes.add(new Change(Type.SETTLEMENT_LEFT, n.id, s.id, s.ownerUuid));
        if (s.id.equals(n.capital) && !n.ended())
        {
            final Settlement next = nextCapital(state, n, s);
            if (next == null)
            {
                end(n, day, changes);
            }
            else
            {
                n.capital = next.id;
                record(n, day, FactionEvent.CAPITAL, next.name, s.name);
                changes.add(new Change(Type.CAPITAL_CHANGED, n.id, next.id, s.id));
            }
        }
        refreshLords(state, n);
    }

    /**
     * Spec 02 section 1.2, "a player's colonies now form one faction": a player who is Sovereign of more than one
     * faction (older saves made one per colony) keeps the oldest; the others' settlements move into it and they end.
     */
    public static List<Change> groupPlayerFactions(final WorldState state, final long day)
    {
        final List<Change> changes = new ArrayList<>();
        final Map<String, Nation> keep = new LinkedHashMap<>();
        final List<Nation> sorted = new ArrayList<>(state.nations.values());
        sorted.sort(Comparator.comparingLong((Nation n) -> n.foundedDay).thenComparing(n -> n.id));
        for (final Nation n : sorted)
        {
            if (n.isAi() || n.ended())
            {
                continue;
            }
            final String sov = sovereign(n);
            if (sov == null)
            {
                continue;
            }
            final Nation first = keep.putIfAbsent(sov, n);
            if (first == null)
            {
                continue;
            }
            for (final String id : List.copyOf(n.settlements))
            {
                moveSettlement(state, n, first, id, day, changes);
            }
            for (final Map.Entry<String, FactionRank> m : n.members.entrySet())
            {
                if (!first.members.containsKey(m.getKey()))
                {
                    first.members.put(m.getKey(), FactionRank.MEMBER);
                    changes.add(new Change(Type.MEMBER_JOINED, first.id, null, m.getKey()));
                }
            }
            n.members.clear();
            n.leaving.clear();
            end(n, day, changes);
            refreshLords(state, first);
        }
        return changes;
    }

    // ------------------------------------------------------------------------------------------------ capital

    /**
     * Spec 08 section 1.3: when the capital is lost (gone, a ruin, or no longer the faction's), capital status moves
     * at once to the next available settlement; with none left the faction ends.
     */
    public static List<Change> checkCapitals(final WorldState state, final long day)
    {
        final List<Change> changes = new ArrayList<>();
        for (final Nation n : List.copyOf(state.nations.values()))
        {
            if (n.ended())
            {
                continue;
            }
            final Settlement cap = state.settlement(n.capital);
            final boolean held = cap != null && n.settlements.contains(cap.id) && cap.state != SettlementState.RUIN && n.id.equals(cap.nation);
            // Capitals (spec 08, docs/capitals/design.md 4.2): a capital an enemy occupies in a running war is lost
            // ("captured"), but only to a settlement of the faction that is not occupied itself; false with the module off.
            final boolean occupied = held && com.aexm.colonynations.capital.Capitals.lostToOccupation(state, cap);
            // Capitals Q-C6 (Scott 2026-12-08, design 4.2): a capital an enemy took is the capital again once freed in that war.
            final Settlement freed = com.aexm.colonynations.capital.Capitals.liberatedCapital(state, n);
            if (freed != null)
            {
                final String was = n.capital;
                n.capital = freed.id;
                record(n, day, FactionEvent.CAPITAL, freed.name, cap == null ? null : cap.name);
                changes.add(new Change(Type.CAPITAL_CHANGED, n.id, freed.id, was));
                continue;
            }
            if (held && !occupied)
            {
                continue;
            }
            final Settlement next = nextCapital(state, n, cap);
            if (occupied && (next == null || com.aexm.colonynations.capital.Capitals.lostToOccupation(state, next)))
            {
                continue;
            }
            if (next == null)
            {
                end(n, day, changes);
                continue;
            }
            if (occupied)
            {
                com.aexm.colonynations.capital.Capitals.noteOccupied(state, n, cap, day);
            }
            final String old = n.capital;
            n.capital = next.id;
            record(n, day, FactionEvent.CAPITAL, next.name, cap == null ? null : cap.name);
            changes.add(new Change(Type.CAPITAL_CHANGED, n.id, next.id, old));
        }
        return changes;
    }

    /**
     * Spec 10 (docs/overhaul/design.md 3.4, agreed with the Capitals and Outposts threads): settlements {@link #nextCapital}
     * tries first among the free full ones, or null (every other case, and with the overhaul's site tiers off). Set each
     * tick by the overhaul ({@code TierCapService}), cleared at server stop. Must be pure and cheap: no chunk, no colony.
     */
    public static volatile java.util.function.BiPredicate<WorldState, Settlement> preferredCapital;

    /**
     * Spec 08 section 1.3 order (docs/capitals/design.md 4.3, D-C8): highest tier, then highest population, then highest
     * connectivity (spec 02's network, last measured; -1 = never measured ranks lowest), then the shortest cost distance
     * to the old capital (computed only for candidates still tied; {@code Capitals.costDistance}, straight chunks x the
     * cheapest terrain cost as fallback), then the oldest settlement, then id. Outposts (spec 05) are passed over while
     * the faction still holds a full settlement (docs/outposts/design.md section 10.5, D-O19). Settlements an enemy
     * occupies in a running war come after all free ones (Capitals, design 4.2). Spec 10 (docs/overhaul/design.md 3.4):
     * while {@link #preferredCapital} is set, the free full settlements it accepts (the faction's held province capitals)
     * are tried first, in the same order; then the four groups as before.
     */
    public static Settlement nextCapital(final WorldState state, final Nation n, final Settlement old)
    {
        final List<Settlement> full = new ArrayList<>();
        final List<Settlement> outposts = new ArrayList<>();
        for (final Settlement s : holdings(state, n))
        {
            if (!n.id.equals(s.nation) || (old != null && s.id.equals(old.id)))
            {
                continue;
            }
            if (com.aexm.colonynations.outpost.Outposts.isOutpost(s))
            {
                outposts.add(s);
                continue;
            }
            full.add(s);
        }
        // Capitals (spec 08, design 4.2): settlements an enemy occupies come after the free ones (none with the module off).
        final List<Settlement> heldFull = com.aexm.colonynations.capital.Capitals.occupiedOnes(state, full);
        final List<Settlement> heldOutposts = com.aexm.colonynations.capital.Capitals.occupiedOnes(state, outposts);
        full.removeAll(heldFull);
        outposts.removeAll(heldOutposts);
        // Spec 10 (overhaul design 3.4): a held province capital first, among the free full settlements only.
        final java.util.function.BiPredicate<WorldState, Settlement> preferred = preferredCapital;
        if (preferred != null)
        {
            final List<Settlement> first = new ArrayList<>();
            for (final Settlement s : full)
            {
                if (preferred.test(state, s))
                {
                    first.add(s);
                }
            }
            final Settlement best = com.aexm.colonynations.capital.Capitals.best(first, old);
            if (best != null)
            {
                return best;
            }
        }
        for (final List<Settlement> group : List.of(full, outposts, heldFull, heldOutposts))
        {
            final Settlement best = com.aexm.colonynations.capital.Capitals.best(group, old);
            if (best != null)
            {
                return best;
            }
        }
        return null;
    }

    /** The faction ends: kept on record (relations and history stay), no longer acts or appears as a live faction. */
    static void end(final Nation n, final long day, final List<Change> changes)
    {
        if (n.ended())
        {
            return;
        }
        n.endedDay = day;
        // The capital id is kept: older code reads a nation's capital without a null check, and the record shows
        // where the faction last ruled from.
        n.invites.clear();
        record(n, day, FactionEvent.ENDED, n.name, null);
        changes.add(new Change(Type.ENDED, n.id, null, null));
    }
}
