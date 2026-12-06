package com.aexm.colonyrelations.core;

import com.aexm.colonyrelations.api.PartyRef;
import com.aexm.colonyrelations.api.RomanticState;
import com.aexm.colonyrelations.api.Stat;
import com.aexm.colonyrelations.config.RelationsConfig;
import com.aexm.colonyrelations.core.life.Family;
import com.aexm.colonyrelations.core.life.Housing;
import com.aexm.colonyrelations.core.life.LifeEngine;
import com.aexm.colonyrelations.core.life.LifePaths;
import com.aexm.colonyrelations.core.life.Moods;
import com.aexm.colonyrelations.core.romance.Household;
import com.aexm.colonyrelations.core.romance.PlayerMarriage;
import com.aexm.colonyrelations.events.EventDef;
import com.aexm.colonyrelations.events.EventLoader;
import com.aexm.colonyrelations.events.EventService;
import com.aexm.colonyrelations.network.FamilyTreePayload;
import com.aexm.colonyrelations.network.SocialRequestPayload;
import com.aexm.colonyrelations.network.SocialViewPayload;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.api.util.Tuple;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Phase 4 (spec 10), server side: the Town Hall's Social page and the family tree window. Both are built here from
 * the colony's records and sent as finished rows; the client only lays them out and sends back the action of the
 * button that was clicked ({@link SocialRequestPayload}), which is checked again here.
 * <p>
 * Social page, left: couples with their Romance (a bar for the average of both directions, then each number) and
 * whether they share a home; decisions this player can make, with Resolve; what is coming up (weddings, follow-up
 * events, the end of grief). Right: this player's Reputation profile (summed over the server's colonies), happiness
 * from relationship effects grouped by kind, and, for the colony owner, their household and children who need a home.
 */
public final class SocialViews
{
    /** Segments in a text bar. */
    private static final int BAR = 10;
    /** Mood kinds listed on the Social page (the largest first). */
    private static final int MOOD_ROWS = 6;

    private SocialViews()
    {
    }

    // ---- requests ------------------------------------------------------------------------------------------------------

    public static void handle(final ServerPlayer player, final SocialRequestPayload payload)
    {
        final IColony colony = IColonyManager.getInstance().getColonyByDimension(payload.colonyId(),
            ResourceKey.create(Registries.DIMENSION, payload.dimension()));
        if (colony == null || colony.getWorld() == null || colony.getWorld().isClientSide()
            || !colony.getPermissions().hasPermission(player, Action.ACCESS_HUTS))
        {
            return;
        }
        final RelationsService svc = RelationsService.of(colony);
        final String action = payload.action();
        if (action.startsWith("event:"))
        {
            EventService.open(player, colony, number(action.substring(6)));
            return;
        }
        if (action.startsWith("family:"))
        {
            sendFamily(player, svc, action.substring(7));
            return;
        }
        if (action.startsWith("adopt:"))
        {
            adopt(player, svc, number(action.substring(6)));
        }
        sendSocial(player, svc, false);
    }

    private static int number(final String text)
    {
        try
        {
            return Integer.parseInt(text);
        }
        catch (final NumberFormatException e)
        {
            return -1;
        }
    }

    /** The household adopts a child (Social page button and {@code /colonyrelations adopt}); tells the player why not. */
    public static boolean adopt(final ServerPlayer player, final RelationsService svc, final int childId)
    {
        final ICitizenData child = svc.citizen(childId);
        final String name = child == null ? "?" : child.getName();
        if (!player.getUUID().equals(svc.colony().getPermissions().getOwner()))
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.household.not_owner").withStyle(ChatFormatting.RED));
            return false;
        }
        if (child == null || !Family.adoptable(svc).contains(child))
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.household.not_adoptable", name).withStyle(ChatFormatting.RED));
            return false;
        }
        if (Household.home(svc, player.getUUID()) == null)
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.household.no_home").withStyle(ChatFormatting.RED));
            return false;
        }
        if (!Housing.hasFreeBed(Household.home(svc, player.getUUID())))
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.household.full").withStyle(ChatFormatting.RED));
            return false;
        }
        if (!Household.adopt(svc, player.getUUID(), childId))
        {
            player.sendSystemMessage(Component.translatable("colonyrelations.household.not_adoptable", name).withStyle(ChatFormatting.RED));
            return false;
        }
        player.sendSystemMessage(Component.translatable("colonyrelations.household.adopted", name).withStyle(ChatFormatting.GREEN));
        return true;
    }

    // ---- the Social page -----------------------------------------------------------------------------------------------

    public static void sendSocial(final ServerPlayer player, final RelationsService svc, final boolean standalone)
    {
        PacketDistributor.sendToPlayer(player, build(player, svc, standalone));
    }

    public static SocialViewPayload build(final ServerPlayer player, final RelationsService svc, final boolean standalone)
    {
        final List<SocialViewPayload.Row> left = new ArrayList<>();
        couples(svc, left);
        decisions(player, svc, left);
        upcoming(svc, left);

        final List<SocialViewPayload.Row> right = new ArrayList<>();
        reputation(player.getUUID(), right);
        moods(svc, right);
        household(player, svc, right);

        return new SocialViewPayload(svc.colony().getID(), svc.colony().getDimension().location(),
            Component.translatable("colonyrelations.social.title"), left, Component.translatable("colonyrelations.reputation.title"), right,
            standalone);
    }

    private static SocialViewPayload.Row header(final String key)
    {
        return new SocialViewPayload.Row(Component.translatable(key), "", Component.empty(), SocialViewPayload.HEADER);
    }

    private static SocialViewPayload.Row muted(final Component text)
    {
        return new SocialViewPayload.Row(text, "", Component.empty(), SocialViewPayload.MUTED);
    }

    private static SocialViewPayload.Row line(final Component text)
    {
        return new SocialViewPayload.Row(text, "", Component.empty(), SocialViewPayload.NORMAL);
    }

    private static SocialViewPayload.Row button(final Component text, final String action, final String labelKey)
    {
        return new SocialViewPayload.Row(text, action, Component.translatable(labelKey), SocialViewPayload.NORMAL);
    }

    /** A bar of {@value #BAR} segments for 0-100. */
    static String bar(final float value)
    {
        final int filled = Math.max(0, Math.min(BAR, Math.round(value / (100f / BAR))));
        return "■".repeat(filled) + "□".repeat(BAR - filled);
    }

    private static PartyRef c(final RelationsService svc, final int id)
    {
        return PartyRef.citizen(svc.colony().getID(), id);
    }

    /** Couples in this colony: two citizens, or a citizen and a player, who are courting, engaged, married or separated. */
    private static void couples(final RelationsService svc, final List<SocialViewPayload.Row> out)
    {
        out.add(header("colonyrelations.social.couples"));
        int shown = 0;
        for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
        {
            final PartyRef me = c(svc, citizen.getId());
            for (final RelationshipRecord r : svc.book().outgoing(me.key()))
            {
                if (!r.state().exclusive())
                {
                    continue;
                }
                final PartyRef other = PartyRef.fromKey(svc.colony().getID(), r.toKey());
                if (other.isCitizen() && (other.citizenId() <= citizen.getId() || svc.citizen(other.citizenId()) == null))
                {
                    continue;
                }
                final float mine = svc.get(me, other).get(Stat.ROMANCE);
                final float theirs = svc.get(other, me).get(Stat.ROMANCE);
                final MutableComponent text = Component.translatable("colonyrelations.social.couple", citizen.getName(), LifePaths.name(svc, other),
                    Component.translatable(r.state().translationKey()));
                text.append("\n").append(Component.translatable("colonyrelations.social.couple_romance", bar((mine + theirs) / 2f),
                    Math.round(mine), Math.round(theirs)));
                if (other.isCitizen())
                {
                    final ICitizenData partner = svc.citizen(other.citizenId());
                    text.append("\n").append(Component.translatable(Housing.together(citizen, partner)
                        ? "colonyrelations.social.home_together" : "colonyrelations.social.home_apart"));
                }
                out.add(button(text, "family:c:" + citizen.getId(), "colonyrelations.social.family_tree"));
                shown++;
            }
        }
        if (shown == 0)
        {
            out.add(muted(Component.translatable("colonyrelations.social.couples_none")));
        }
    }

    /** Decisions waiting for this player (personal ones and, for the leader, the colony's). */
    private static void decisions(final ServerPlayer player, final RelationsService svc, final List<SocialViewPayload.Row> out)
    {
        out.add(header("colonyrelations.social.events"));
        int shown = 0;
        for (final ColonyBook.Pending pending : svc.book().pending())
        {
            final EventDef def = EventLoader.get(pending.event());
            if (def == null || !EventService.canDecide(player, svc.colony(), pending))
            {
                continue;
            }
            final Component text = Component.translatable("colonyrelations.social.event_line",
                Component.translatable(def.title(), EventService.names(svc, pending)), EventService.timeLeft(svc, pending));
            out.add(button(text, "event:" + pending.uid(), "colonyrelations.social.resolve"));
            shown++;
        }
        if (shown == 0)
        {
            out.add(muted(Component.translatable("colonyrelations.social.events_none")));
        }
    }

    private record Upcoming(long days, Component text)
    {
    }

    /** Weddings, follow-up events and the end of grief, soonest first. */
    private static void upcoming(final RelationsService svc, final List<SocialViewPayload.Row> out)
    {
        out.add(header("colonyrelations.social.upcoming"));
        final long today = svc.today();
        final List<Upcoming> items = new ArrayList<>();
        for (final ColonyBook.Scheduled s : svc.book().scheduled())
        {
            final long days = Math.max(0, s.dueDay() - today);
            final Map<String, PartyRef> roles = com.aexm.colonyrelations.events.Effects.roles(svc.colony().getID(), s.roles());
            final String a = roles.containsKey("a") ? LifePaths.name(svc, roles.get("a")) : "?";
            final String b = roles.containsKey("b") ? LifePaths.name(svc, roles.get("b"))
                : roles.containsKey("player") ? LifePaths.name(svc, roles.get("player")) : "?";
            if ("wedding".equals(s.kind()) || PlayerMarriage.WEDDING.equals(s.kind()))
            {
                items.add(new Upcoming(days, Component.translatable("colonyrelations.social.upcoming_wedding", a, b, days)));
            }
            else if ("event".equals(s.kind()))
            {
                final EventDef def = EventLoader.get(s.data().getOrDefault("event", ""));
                if (def != null)
                {
                    items.add(new Upcoming(days, Component.translatable("colonyrelations.social.upcoming_event",
                        Component.translatable(def.title(), a, b, s.data().getOrDefault("name", "?")), days)));
                }
            }
        }
        final int griefDays = RelationsConfig.lifeTuning().griefDays;
        for (final ICitizenData citizen : svc.colony().getCitizenManager().getCitizens())
        {
            final long since = svc.book().mark(LifeEngine.single("widowed", citizen.getId()), -1);
            if (since >= 0)
            {
                final long days = Math.max(0, griefDays - (today - since));
                items.add(new Upcoming(days, Component.translatable("colonyrelations.social.upcoming_grief", citizen.getName(), days)));
            }
        }
        items.sort(Comparator.comparingLong(Upcoming::days));
        for (final Upcoming item : items)
        {
            out.add(line(item.text()));
        }
        if (items.isEmpty())
        {
            out.add(muted(Component.translatable("colonyrelations.social.upcoming_none")));
        }
    }

    /** Spec 10 "leadership profile bars": each profile's points, as a bar against the largest (at least 10). */
    private static void reputation(final UUID player, final List<SocialViewPayload.Row> out)
    {
        final Map<Reputation.Profile, Integer> points = Reputation.points(player);
        final int scale = Math.max(10, points.values().stream().mapToInt(Integer::intValue).max().orElse(0));
        final Reputation.Profile top = Reputation.top(points);
        out.add(top == null ? muted(Component.translatable("colonyrelations.reputation.none"))
            : line(Component.translatable("colonyrelations.reputation.top", Component.translatable(top.translationKey()))));
        for (final Reputation.Profile profile : Reputation.Profile.values())
        {
            final int n = points.getOrDefault(profile, 0);
            out.add(line(Component.translatable("colonyrelations.reputation.bar", Component.translatable(profile.translationKey()),
                bar(100f * Math.max(0, n) / scale), n)));
        }
    }

    /** Spec 10 "colony happiness from relationship effects": the running happiness effects of this mod, by kind. */
    private static void moods(final RelationsService svc, final List<SocialViewPayload.Row> out)
    {
        out.add(header("colonyrelations.social.happiness"));
        final Map<String, float[]> byMood = new LinkedHashMap<>();
        final Map<String, java.util.Set<Integer>> who = new HashMap<>();
        for (final ColonyBook.Timed t : svc.book().timed())
        {
            if (!Moods.HAPPY.equals(t.kind()) || svc.citizen(t.citizen()) == null)
            {
                continue;
            }
            byMood.computeIfAbsent(t.id(), k -> new float[1])[0] += t.amount();
            who.computeIfAbsent(t.id(), k -> new java.util.HashSet<>()).add(t.citizen());
        }
        final List<Map.Entry<String, float[]>> sorted = new ArrayList<>(byMood.entrySet());
        sorted.sort((x, y) -> Float.compare(Math.abs(y.getValue()[0]), Math.abs(x.getValue()[0])));
        for (int i = 0; i < Math.min(MOOD_ROWS, sorted.size()); i++)
        {
            final Map.Entry<String, float[]> e = sorted.get(i);
            final float total = e.getValue()[0];
            out.add(line(Component.translatable("colonyrelations.social.happiness_line",
                Component.translatable("com.minecolonies.coremod.gui.townhall.happiness.cr_" + e.getKey()), who.get(e.getKey()).size(),
                (total > 0 ? "+" : "") + Math.round(total))));
        }
        if (sorted.isEmpty())
        {
            out.add(muted(Component.translatable("colonyrelations.social.happiness_none")));
        }
    }

    /** The owner's household and the children who need a home (spec 5 and 6). */
    private static void household(final ServerPlayer player, final RelationsService svc, final List<SocialViewPayload.Row> out)
    {
        out.add(header("colonyrelations.social.household_title"));
        if (!player.getUUID().equals(svc.colony().getPermissions().getOwner()))
        {
            out.add(muted(Component.translatable("colonyrelations.social.not_owner")));
            return;
        }
        out.add(line(Household.describe(svc, player.getUUID())));
        out.add(line(Component.translatable("colonyrelations.social.surname", Household.surname(svc, player.getUUID()))));
        out.add(header("colonyrelations.social.adoptable"));
        final List<ICitizenData> kids = Family.adoptable(svc);
        final boolean room = Household.home(svc, player.getUUID()) != null && Housing.hasFreeBed(Household.home(svc, player.getUUID()));
        for (final ICitizenData kid : kids)
        {
            final Component text = Component.literal(kid.getName());
            out.add(room ? button(text, "adopt:" + kid.getId(), "colonyrelations.social.adopt") : line(text));
        }
        if (kids.isEmpty())
        {
            out.add(muted(Component.translatable("colonyrelations.social.adoptable_none")));
        }
        else if (!room)
        {
            out.add(muted(Component.translatable(Household.home(svc, player.getUUID()) == null
                ? "colonyrelations.household.no_home" : "colonyrelations.household.full")));
        }
    }

    // ---- the family tree -----------------------------------------------------------------------------------------------

    /** One person in the tree: a living citizen, or one who died or left (kept by {@link ColonyBook#addDeparted}). */
    private record Person(String ref, int id, String name, String parentA, String parentB, List<Integer> children, List<Integer> siblings,
                          @Nullable ICitizenData living, @Nullable ColonyBook.Departed departed)
    {
        boolean hasParent(final String parent)
        {
            return !parent.isEmpty() && (parent.equals(parentA) || parent.equals(parentB));
        }

        boolean sharesParent(final Person other)
        {
            return other.hasParent(parentA) || other.hasParent(parentB);
        }
    }

    private static Person of(final ICitizenData data)
    {
        final Tuple<String, String> parents = data.getParents();
        return new Person("c:" + data.getId(), data.getId(), data.getName(),
            parents == null || parents.getA() == null ? "" : parents.getA(), parents == null || parents.getB() == null ? "" : parents.getB(),
            List.copyOf(data.getChildren()), List.copyOf(data.getSiblings()), data, null);
    }

    private static Person of(final ColonyBook.Departed d)
    {
        return new Person("d:" + d.id() + ":" + d.day(), d.id(), d.name(), d.parentA(), d.parentB(), d.children(), d.siblings(), null, d);
    }

    @Nullable
    private static Person resolve(final RelationsService svc, final String ref)
    {
        final String[] parts = ref.split(":");
        if (parts.length >= 2 && parts[0].equals("c"))
        {
            final ICitizenData data = svc.citizen(number(parts[1]));
            return data == null ? null : of(data);
        }
        if (parts.length >= 3 && parts[0].equals("d"))
        {
            final int id = number(parts[1]);
            final long day = number(parts[2]);
            final ColonyBook.Departed d = svc.book().departed(id, x -> x.day() == day);
            return d == null ? null : of(d);
        }
        return null;
    }

    public static void sendFamily(final ServerPlayer player, final RelationsService svc, final String ref)
    {
        final FamilyTreePayload tree = family(svc, ref);
        if (tree != null)
        {
            PacketDistributor.sendToPlayer(player, tree);
        }
    }

    @Nullable
    public static FamilyTreePayload family(final RelationsService svc, final String ref)
    {
        final Person p = resolve(svc, ref);
        if (p == null)
        {
            return null;
        }
        final List<FamilyTreePayload.Node> parents = new ArrayList<>();
        for (final String name : new String[] {p.parentA(), p.parentB()})
        {
            if (!name.isEmpty())
            {
                parents.add(byName(svc, name, p));
            }
        }
        final List<FamilyTreePayload.Node> spouse = new ArrayList<>();
        final FamilyTreePayload.Node partner = spouse(svc, p);
        if (partner != null)
        {
            spouse.add(partner);
        }

        final Map<String, FamilyTreePayload.Node> siblings = new LinkedHashMap<>();
        final Map<String, FamilyTreePayload.Node> children = new LinkedHashMap<>();
        for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
        {
            final Person other = of(c);
            if (other.ref().equals(p.ref()))
            {
                continue;
            }
            // Ids are reused (CitizenManager#createAndRegisterCivilianData), so a listed id only counts with a matching parent name.
            if ((p.siblings().contains(c.getId()) || other.siblings().contains(p.id())) && other.sharesParent(p))
            {
                siblings.put(other.ref(), node(svc, other));
            }
            if (other.hasParent(p.name()))
            {
                children.put(other.ref(), node(svc, other));
            }
        }
        for (final ColonyBook.Departed d : svc.book().allDeparted())
        {
            final Person other = of(d);
            if (other.ref().equals(p.ref()))
            {
                continue;
            }
            if ((p.siblings().contains(d.id()) || other.siblings().contains(p.id())) && other.sharesParent(p))
            {
                siblings.put(other.ref(), node(svc, other));
            }
            if (other.hasParent(p.name()))
            {
                children.put(other.ref(), node(svc, other));
            }
        }
        return new FamilyTreePayload(svc.colony().getID(), svc.colony().getDimension().location(), node(svc, p), parents, spouse,
            List.copyOf(siblings.values()), List.copyOf(children.values()));
    }

    private static FamilyTreePayload.Node node(final RelationsService svc, final Person p)
    {
        if (p.living() != null)
        {
            final ICitizenData data = p.living();
            MutableComponent line = data.isChild() ? Component.translatable("colonyrelations.family.child")
                : data.getJob() != null ? Component.translatable(data.getJob().getJobRegistryEntry().getTranslationKey())
                : Component.translatable("colonyrelations.family.adult");
            if (svc.book().mark(Family.adoptedKey(data.getId()), -1) >= 0)
            {
                line = line.append(" · ").append(Component.translatable("colonyrelations.family.adopted"));
            }
            return new FamilyTreePayload.Node(p.ref(), Component.literal(p.name()), line, FamilyTreePayload.LIVING);
        }
        final ColonyBook.Departed d = Objects.requireNonNull(p.departed());
        return new FamilyTreePayload.Node(p.ref(), Component.literal(p.name()),
            Component.translatable(d.left() ? "colonyrelations.family.left" : "colonyrelations.family.died", d.day()),
            d.left() ? FamilyTreePayload.LEFT : FamilyTreePayload.DIED);
    }

    /** A parent named in MineColonies' data: a citizen here, one who died or left, the leader, or just a name. */
    private static FamilyTreePayload.Node byName(final RelationsService svc, final String name, final Person child)
    {
        ICitizenData best = null;
        for (final ICitizenData c : svc.colony().getCitizenManager().getCitizens())
        {
            if (c.getName().equals(name) && (best == null || c.getChildren().contains(child.id())))
            {
                best = c;
            }
        }
        if (best != null)
        {
            return node(svc, of(best));
        }
        final ColonyBook.Departed d = svc.book().departedByName(name);
        if (d != null)
        {
            return node(svc, of(d));
        }
        final UUID owner = svc.colony().getPermissions().getOwner();
        if (owner != null && name.equals(LifePaths.name(svc, PartyRef.player(owner))))
        {
            return new FamilyTreePayload.Node("", Component.literal(name), Component.translatable("colonyrelations.family.player"), FamilyTreePayload.PLAYER);
        }
        return new FamilyTreePayload.Node("", Component.literal(name), Component.translatable("colonyrelations.family.unknown"), FamilyTreePayload.UNKNOWN);
    }

    /** The spouse: a married citizen, else a player married to them, else the late spouse (the most recent). */
    @Nullable
    private static FamilyTreePayload.Node spouse(final RelationsService svc, final Person p)
    {
        if (p.living() != null)
        {
            final PartyRef me = c(svc, p.id());
            for (final RelationshipRecord r : svc.book().outgoing(me.key()))
            {
                if (r.state() != RomanticState.MARRIED && r.state() != RomanticState.SEPARATED)
                {
                    continue;
                }
                final PartyRef other = PartyRef.fromKey(svc.colony().getID(), r.toKey());
                if (other.isCitizen() && svc.citizen(other.citizenId()) != null)
                {
                    return node(svc, of(svc.citizen(other.citizenId())));
                }
                if (other.isPlayer())
                {
                    return new FamilyTreePayload.Node("", Component.literal(LifePaths.name(svc, other)),
                        Component.translatable("colonyrelations.family.player"), FamilyTreePayload.PLAYER);
                }
            }
            final List<ColonyBook.Departed> all = svc.book().allDeparted();
            for (int i = all.size() - 1; i >= 0; i--)
            {
                final ColonyBook.Departed d = all.get(i);
                if (d.partner() == p.id() && d.partnerName().equals(p.name()) && !d.left())
                {
                    return node(svc, of(d));
                }
            }
            return null;
        }
        final ColonyBook.Departed d = Objects.requireNonNull(p.departed());
        if (d.partner() <= 0)
        {
            return null;
        }
        final ICitizenData living = svc.citizen(d.partner());
        if (living != null && living.getName().equals(d.partnerName()))
        {
            return node(svc, of(living));
        }
        final ColonyBook.Departed gone = svc.book().departed(d.partner(), x -> x.name().equals(d.partnerName()));
        return gone == null ? null : node(svc, of(gone));
    }
}
