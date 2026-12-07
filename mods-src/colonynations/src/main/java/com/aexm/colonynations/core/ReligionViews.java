package com.aexm.colonynations.core;

import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.data.CustomDef;
import com.aexm.colonynations.data.TraditionDef;
import com.aexm.colonynations.faction.Factions;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.network.NationsViewPayload.Row;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Conquests;
import com.aexm.colonynations.religion.Customs;
import com.aexm.colonynations.religion.HolyWars;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionPolicies;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Rites;
import com.aexm.colonynations.religion.StateReligions;
import com.aexm.colonynations.settlement.Settlement;
import com.minecolonies.api.colony.IColony;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Religion Phase 5b part 1 (spec 07 section 6, "Town Hall -> Religion tab"; docs/religion/design.md sections 10.2 and
 * 24): the Town Hall's Religion page, built on the server like the Government page ({@code GovernmentService}); the
 * client window ({@code ui/WindowReligion}) only lays the rows out and sends back the action of a clicked button. The
 * page is served through {@code DiplomacyService#view}, which has already checked that the player manages the colony.
 * <p>
 * Pages ("rel" opens the overview): rel:overview, rel:composition, rel:customs, rel:clergy, rel:policy, rel:reform,
 * rel:codex. Actions: rel:setpolicy:&lt;policy&gt; (put a policy toward other religions to the leader or council, as
 * the command {@code religion policy} does), rel:convert:&lt;tradition&gt; (propose a change of state religion, as
 * {@code religion reform} does). Both go through {@link ReligionService}, which re-checks everything.
 */
public final class ReligionViews
{
    public static final String PREFIX = "rel";
    private static final int BAR = 10;

    private ReligionViews()
    {
    }

    public static boolean isAction(final String action)
    {
        return action != null && (action.equals(PREFIX) || action.startsWith(PREFIX + ":"));
    }

    /** The page for {@code request}; {@code self} is the colony's faction. */
    public static NationsViewPayload view(final NationsService svc, final IColony colony, final Nation self, final String request)
    {
        final Component leftTitle = Component.translatable("colonynations.rel.left_title");
        if (!NationsConfig.loaded() || !NationsConfig.ENABLED.get() || !Religion.settings.enabled())
        {
            final Component off = Component.translatable("colonynations.command.religion.off");
            return new NationsViewPayload(colony.getID(), leftTitle, List.of(Row.line(off)), Component.empty(), List.of(), off);
        }
        final String[] q = request.split(":");
        String page = q.length > 1 ? q[1] : "overview";
        Component status = Component.empty();
        if ("setpolicy".equals(page))
        {
            status = setPolicy(svc, self, q.length > 2 ? q[2] : "");
            page = "policy";
        }
        else if ("convert".equals(page))
        {
            status = convert(svc, self, q.length > 2 ? q[2] : "");
            page = "reform";
        }
        final WorldState state = svc.state();
        final ReligionRecord.State st = state.religion == null ? null : state.religion.state(self.id);
        final List<Row> right = new ArrayList<>();
        final Component title;
        switch (page)
        {
            case "composition" -> {
                title = Component.translatable("colonynations.rel.menu.composition");
                composition(svc, self, right);
            }
            case "customs" -> {
                title = Component.translatable("colonynations.rel.menu.customs");
                customs(svc, st, right);
            }
            case "clergy" -> {
                title = Component.translatable("colonynations.rel.menu.clergy");
                clergy(svc, colony, self, st, right);
            }
            case "policy" -> {
                title = Component.translatable("colonynations.rel.menu.policy");
                policy(svc, self, st, right);
            }
            case "reform" -> {
                title = Component.translatable("colonynations.rel.menu.reform");
                reform(svc, self, st, right);
            }
            case "codex" -> {
                title = Component.translatable("colonynations.rel.menu.codex");
                codex(svc, self, st, right);
            }
            default -> {
                title = Component.translatable("colonynations.rel.menu.overview");
                overview(svc, self, st, right);
            }
        }
        return new NationsViewPayload(colony.getID(), leftTitle, menu(st), title, cut(right), status);
    }

    private static List<Row> menu(final ReligionRecord.State st)
    {
        final Component open = Component.translatable("colonynations.gov.open");
        final List<Row> left = new ArrayList<>();
        left.add(new Row(Component.translatable("colonynations.rel.menu.overview"), "rel:overview", open, NationsViewPayload.HEADER));
        left.add(Row.button(Component.translatable("colonynations.rel.menu.composition"), "rel:composition", open));
        left.add(Row.button(Component.translatable("colonynations.rel.menu.customs"), "rel:customs", open));
        left.add(Row.button(Component.translatable("colonynations.rel.menu.clergy"), "rel:clergy", open));
        left.add(Row.button(Component.translatable("colonynations.rel.menu.policy"), "rel:policy", open));
        final boolean pending = st != null && st.reformTo != null;
        left.add(new Row(Component.translatable(pending ? "colonynations.rel.menu.reform_running" : "colonynations.rel.menu.reform"), "rel:reform",
            open, pending ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        left.add(Row.button(Component.translatable("colonynations.rel.menu.codex"), "rel:codex", open));
        return left;
    }

    // ---- pages ---------------------------------------------------------------------------------------------------

    private static void overview(final NationsService svc, final Nation self, final ReligionRecord.State st, final List<Row> rows)
    {
        if (st == null || st.religion == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.none"), NationsViewPayload.WARN));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.rel.state", ReligionService.name(svc, st.religion),
            ReligionService.type(svc, st.religion)), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.rel.share_devotion", pct(st.share), r0(st.devotion))));
        rows.add(Row.line(Component.translatable("colonynations.rel.policy_now", policyName(st.policy))));
        rows.add(Row.line(st.today.isEmpty() ? Component.translatable("colonynations.rel.today_none")
            : Component.translatable("colonynations.rel.today", customNames(svc, st.today))));
        final double stability = self.gov == null ? 0 : self.gov.religion.getOrDefault(com.aexm.colonynations.religion.ReligionDay.STABILITY, 0.0);
        rows.add(Row.line(Component.translatable("colonynations.rel.stability", signed(stability)),
            stability < 0 ? NationsViewPayload.WARN : NationsViewPayload.PLAIN));
        if (st.reformTo != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.reform_running", ReligionService.name(svc, st.reformTo), st.reformEnd),
                NationsViewPayload.WARN));
        }
        if (st.pilgrimageTo != null)
        {
            final Settlement centre = svc.state().settlements.get(st.pilgrimageTo);
            rows.add(Row.line(Component.translatable("colonynations.rel.pilgrimage_to", centre == null ? st.pilgrimageTo : centre.name)));
        }
        final int holyWars = HolyWars.of(svc.state(), self.id, svc.state().day).size();
        if (holyWars > 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.holy_wars", holyWars), NationsViewPayload.WARN));
        }
    }

    /** Each holding: its people and a bar per faith, largest first (spec 07 section 6: "Composition chart"). */
    private static void composition(final NationsService svc, final Nation self, final List<Row> rows)
    {
        final WorldState state = svc.state();
        boolean any = false;
        for (final Settlement s : Factions.holdings(state, self))
        {
            final ReligionRecord.Town town = state.religion == null ? null : state.religion.town(s.id);
            if (town == null || town.counts.isEmpty())
            {
                continue;
            }
            any = true;
            final int total = town.counts.values().stream().mapToInt(Integer::intValue).sum();
            rows.add(Row.line(Component.translatable("colonynations.rel.town", s.name, total), NationsViewPayload.HEADER));
            town.counts.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
                .forEach(e -> {
                    final double share = total <= 0 ? 0 : e.getValue() / (double) total;
                    rows.add(Row.line(Component.literal(bar(share) + " ").append(Component.translatable("colonynations.rel.share_line",
                        pct(share), ReligionService.name(svc, e.getKey()), e.getValue(),
                        r0(town.devotion.getOrDefault(e.getKey(), 0.0))))));
                });
        }
        if (!any)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.no_counts")));
        }
    }

    /** The customs the state religion keeps, today's and when each next falls (spec 07 section 6). */
    private static void customs(final NationsService svc, final ReligionRecord.State st, final List<Row> rows)
    {
        if (st == null || st.religion == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.none"), NationsViewPayload.WARN));
            return;
        }
        if (!Customs.on(Religion.settings))
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.customs_off")));
            return;
        }
        final long day = svc.state().day;
        final int year = Religion.settings.yearDays();
        for (final CustomDef c : Customs.kept(svc.content(), st.religion))
        {
            final long next = nextDay(c, day, year);
            final Component when = st.today.contains(c.id) ? Component.translatable("colonynations.rel.custom_today")
                : next < 0 ? Component.translatable("colonynations.rel.custom_never")
                : Component.translatable("colonynations.rel.custom_in", next - day);
            rows.add(Row.line(Component.translatable(c.name).append(" - ").append(when),
                st.today.contains(c.id) ? NationsViewPayload.GOOD : NationsViewPayload.HEADER));
            if (c.desc != null)
            {
                rows.add(Row.line(Component.translatable(c.desc)));
            }
        }
    }

    /** This colony's temples and clergy, the faction's missions and congregations (spec 07 section 6). */
    private static void clergy(final NationsService svc, final IColony colony, final Nation self, final ReligionRecord.State st, final List<Row> rows)
    {
        final WorldState state = svc.state();
        final Settlement here = settlementOf(state, colony);
        final List<ReligionService.TempleView> temples = here == null ? List.of() : ReligionService.templeViews(svc, here);
        if (temples.isEmpty())
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.no_temple")));
        }
        for (final ReligionService.TempleView t : temples)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.temple", t.level()), NationsViewPayload.HEADER));
            if (t.clergy().isEmpty())
            {
                rows.add(Row.line(Component.translatable("colonynations.rel.no_clergy"), NationsViewPayload.WARN));
            }
            t.clergy().forEach(c -> rows.add(Row.line(c)));
        }
        final TraditionDef t = st == null || st.religion == null ? null : svc.content().traditions.get(st.religion);
        if (t != null)
        {
            final List<Component> rites = new ArrayList<>();
            for (final String rite : Rites.ALL)
            {
                if (Rites.officiates(t, self.government, rite))
                {
                    rites.add(Component.translatable("colonynations.rel.rite." + rite));
                }
            }
            rows.add(Row.line(rites.isEmpty() ? Component.translatable("colonynations.rel.rites_none")
                : Component.translatable("colonynations.rel.rites", join(rites))));
        }
        final long day = state.day;
        int missions = 0;
        if (state.religion != null)
        {
            for (final ReligionRecord.Mission m : state.religion.missions)
            {
                if (self.id.equals(m.faction) && m.end > day)
                {
                    if (missions++ == 0)
                    {
                        rows.add(Row.line(Component.translatable("colonynations.rel.missions"), NationsViewPayload.HEADER));
                    }
                    final Settlement target = state.settlements.get(m.target);
                    rows.add(Row.line(Component.translatable("colonynations.rel.mission_line", target == null ? m.target : target.name, m.end)));
                }
            }
            int congregations = 0;
            for (final ReligionRecord.Congregation g : state.religion.congregations)
            {
                if (self.id.equals(g.faction))
                {
                    if (congregations++ == 0)
                    {
                        rows.add(Row.line(Component.translatable("colonynations.rel.congregations"), NationsViewPayload.HEADER));
                    }
                    final Settlement where = state.settlements.get(g.settlement);
                    final ReligionRecord.Town town = state.religion.town(g.settlement);
                    rows.add(Row.line(Component.translatable("colonynations.rel.congregation_line", where == null ? g.settlement : where.name,
                        town == null ? 0 : town.counts.getOrDefault(g.tradition, 0))));
                }
            }
        }
        if (missions == 0)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.no_missions")));
        }
    }

    /** The policy toward other religions, the cost and who decides, and the allowed ones (design 6.3, 19.4). */
    private static void policy(final NationsService svc, final Nation self, final ReligionRecord.State st, final List<Row> rows)
    {
        final String now = st == null || st.policy == null ? Religion.TOLERATION : st.policy;
        rows.add(Row.line(Component.translatable("colonynations.rel.policy_now", policyName(now)), NationsViewPayload.HEADER));
        rows.add(Row.line(Component.translatable("colonynations.rel.policy_cost", r0(Conquests.settings.policyInfluence()),
            decider(ReligionPolicies.approval(svc.content(), self)))));
        if (st != null && st.policyCooldown > svc.state().day)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.cooldown", st.policyCooldown), NationsViewPayload.WARN));
        }
        final Component choose = Component.translatable("colonynations.rel.choose");
        for (final String p : ReligionPolicies.allowed(self.government))
        {
            if (p.equals(now))
            {
                rows.add(Row.line(policyName(p), NationsViewPayload.GOOD));
            }
            else
            {
                rows.add(Row.button(policyName(p), "rel:setpolicy:" + p, choose));
            }
        }
    }

    /** The player's change of state religion (design 9.4, 21.2): the cost, who decides, and the traditions to choose. */
    private static void reform(final NationsService svc, final Nation self, final ReligionRecord.State st, final List<Row> rows)
    {
        final String now = st == null ? null : st.religion;
        rows.add(Row.line(Component.translatable("colonynations.rel.state", ReligionService.name(svc, now), ReligionService.type(svc, now)),
            NationsViewPayload.HEADER));
        if (!StateReligions.settings.reform())
        {
            rows.add(Row.line(Component.translatable("colonynations.religion.reform.fail.off", ReligionService.name(svc, now), Component.empty())));
            return;
        }
        rows.add(Row.line(Component.translatable("colonynations.rel.reform_cost", r0(StateReligions.settings.reformInfluence()),
            decider(StateReligions.approval(svc.content(), self)), StateReligions.TRANSITION_DAYS)));
        final long day = svc.state().day;
        if (st != null && st.reformTo != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.reform_running", ReligionService.name(svc, st.reformTo), st.reformEnd),
                NationsViewPayload.WARN));
            return;
        }
        if (st != null && st.reformCooldown > day)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.cooldown", st.reformCooldown), NationsViewPayload.WARN));
        }
        final Component choose = Component.translatable("colonynations.rel.propose");
        svc.content().traditions.keySet().stream().sorted().forEach(id -> {
            if (!id.equals(now))
            {
                rows.add(Row.button(Component.translatable("colonynations.rel.convert_to", ReligionService.name(svc, id), ReligionService.type(svc, id)),
                    "rel:convert:" + id, choose));
            }
        });
    }

    /** The codex entry: description with its sources (spec 07 section 6; never scripture, design 11.3). */
    private static void codex(final NationsService svc, final Nation self, final ReligionRecord.State st, final List<Row> rows)
    {
        final TraditionDef t = st == null || st.religion == null ? null : svc.content().traditions.get(st.religion);
        if (t == null)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.none"), NationsViewPayload.WARN));
            return;
        }
        rows.add(Row.line(ReligionService.name(svc, st.religion), NationsViewPayload.HEADER));
        final TraditionDef.Role clergy = t.clergyFor(self.government);
        if (clergy != null && clergy.title != null)
        {
            rows.add(Row.line(Component.translatable("colonynations.rel.clergy_title", Component.translatable(clergy.title))));
        }
        if (t.codex != null)
        {
            // One row: the client (WindowNations#fit) continues long text on the next rows, in the player's language.
            rows.add(Row.line(Component.translatable(t.codex)));
        }
        rows.add(Row.line(Component.translatable("colonynations.rel.sources", t.basis == null ? "-" : t.basis), NationsViewPayload.HEADER));
    }

    // ---- actions ---------------------------------------------------------------------------------------------------

    private static Component setPolicy(final NationsService svc, final Nation self, final String p)
    {
        final ReligionPolicies.Result r = ReligionService.policy(svc, self, p);
        final Component name = ReligionPolicies.ALL.contains(p) ? policyName(p) : Component.literal(p);
        if (r.failure() != null)
        {
            return Component.translatable("colonynations.religion.policy_change.fail." + r.failure().id(), DiplomacyService.name(self), name);
        }
        return Component.translatable("colonynations.religion.policy_change." + r.outcome().id(), DiplomacyService.name(self), name, r0(100 * r.approval()));
    }

    private static Component convert(final NationsService svc, final Nation self, final String tradition)
    {
        final StateReligions.Result r = ReligionService.reform(svc, self, tradition);
        final Component name = svc.content().traditions.containsKey(tradition) ? ReligionService.name(svc, tradition) : Component.literal(tradition);
        if (r.failure() != null)
        {
            return Component.translatable("colonynations.religion.reform.fail." + r.failure().id(), DiplomacyService.name(self), name);
        }
        return Component.translatable("colonynations.religion.reform." + r.outcome().id(), DiplomacyService.name(self), name, r0(100 * r.approval()),
            StateReligions.TRANSITION_DAYS);
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------

    /** The first day from {@code day} on that the custom is kept, or -1 within a year. */
    static long nextDay(final CustomDef c, final long day, final int yearDays)
    {
        for (long d = day; d <= day + Math.max(1, yearDays); d++)
        {
            if (Customs.active(c, d, yearDays))
            {
                return d;
            }
        }
        return -1;
    }

    private static Settlement settlementOf(final WorldState state, final IColony colony)
    {
        final String dim = colony.getDimension().location().toString();
        for (final Settlement s : state.settlements.values())
        {
            if (s.colonyId == colony.getID() && dim.equals(s.dimension))
            {
                return s;
            }
        }
        return null;
    }

    private static Component policyName(final String p)
    {
        return Component.translatable("colonynations.religion.policy." + (p == null ? Religion.TOLERATION : p));
    }

    private static Component decider(final double approval)
    {
        return approval >= 1 ? Component.translatable("colonynations.gov.policies.decree")
            : Component.translatable("colonynations.gov.policies.vote", r0(approval * 100));
    }

    private static Component customNames(final NationsService svc, final List<String> ids)
    {
        final List<Component> names = new ArrayList<>();
        for (final String id : ids)
        {
            final CustomDef c = svc.content().customs.get(id);
            names.add(c == null || c.name == null ? Component.literal(id) : Component.translatable(c.name));
        }
        return join(names);
    }

    private static MutableComponent join(final List<Component> parts)
    {
        final MutableComponent out = Component.empty();
        for (int i = 0; i < parts.size(); i++)
        {
            out.append(i == 0 ? Component.empty() : Component.literal(", ")).append(parts.get(i));
        }
        return out;
    }

    static String bar(final double share)
    {
        final int full = (int) Math.round(Math.max(0, Math.min(1, share)) * BAR);
        return "█".repeat(full) + "░".repeat(BAR - full);
    }

    private static String pct(final double share)
    {
        return String.format(Locale.ROOT, "%.0f%%", 100 * share);
    }

    private static String r0(final double v)
    {
        return String.format(Locale.ROOT, "%.0f", v);
    }

    private static String signed(final double v)
    {
        return String.format(Locale.ROOT, "%+.1f", v);
    }

    private static List<Row> cut(final List<Row> rows)
    {
        return rows.size() <= NationsViewPayload.MAX_ROWS ? rows : rows.subList(0, NationsViewPayload.MAX_ROWS);
    }
}
