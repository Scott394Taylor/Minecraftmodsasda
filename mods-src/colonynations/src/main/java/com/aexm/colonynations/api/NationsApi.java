package com.aexm.colonynations.api;

import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.diplomacy.Relations;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.settlement.Settlement;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Holder and implementation of {@link INationsApi}. */
public final class NationsApi implements INationsApi
{
    private static final NationsApi INSTANCE = new NationsApi();
    private static volatile boolean installed;

    private NationsApi()
    {
    }

    public static void install()
    {
        installed = true;
    }

    /** The API, or empty if Colony Nations has not finished constructing. */
    public static Optional<INationsApi> get()
    {
        return installed ? Optional.of(INSTANCE) : Optional.empty();
    }

    private static Optional<WorldState> state()
    {
        return NationsService.current().map(NationsService::state);
    }

    @Override
    public Optional<NationInfo> factionOfPlayer(final java.util.UUID player)
    {
        return state().map(s -> com.aexm.colonynations.faction.Factions.factionOf(s, player == null ? null : player.toString()))
            .map(NationsApi::info);
    }

    @Override
    public java.util.Map<java.util.UUID, String> factionMembers(final String factionId)
    {
        final java.util.Map<java.util.UUID, String> out = new java.util.LinkedHashMap<>();
        state().map(s -> s.nation(factionId)).ifPresent(n -> n.members.forEach((k, v) -> {
            try
            {
                out.put(java.util.UUID.fromString(k), v.name());
            }
            catch (final IllegalArgumentException ignored)
            {
                // not a player UUID; skip
            }
        }));
        return out;
    }

    @Override
    public boolean factionEnded(final String factionId)
    {
        return state().map(s -> s.nation(factionId)).map(n -> n.ended()).orElse(false);
    }

    @Override
    public Optional<Double> connectivity(final String settlementId)
    {
        return state().map(s -> s.settlement(settlementId)).filter(t -> t.nation != null && t.connectivity >= 0).map(t -> t.connectivity);
    }

    @Override
    public boolean cutOff(final String settlementId)
    {
        return state().map(s -> s.settlement(settlementId)).map(t -> t.cutOff).orElse(false);
    }

    @Override
    public Optional<String> settlementRole(final String settlementId)
    {
        return state().map(s -> s.settlement(settlementId)).map(t -> t.role);
    }

    @Override
    public List<String> outposts(final String factionId)
    {
        return state().map(s -> {
            final com.aexm.colonynations.nation.Nation n = s.nation(factionId);
            return n == null ? List.<String>of()
                : com.aexm.colonynations.outpost.Outposts.outposts(s, n).stream().map(t -> t.id).toList();
        }).orElse(List.of());
    }

    @Override
    public Optional<String> capital(final String factionId)
    {
        return state().map(s -> s.nation(factionId)).filter(n -> n.capital != null && !n.ended()).map(n -> n.capital);
    }

    @Override
    public Optional<CapitalInfo> capitalInfo(final String factionId)
    {
        return state().flatMap(s -> {
            final com.aexm.colonynations.nation.Nation n = s.nation(factionId);
            if (n == null || n.capital == null || n.ended())
            {
                return Optional.empty();
            }
            final com.aexm.colonynations.capital.CapitalRecord r = s.capitals.get(n.id);
            if (r == null)
            {
                return Optional.of(new CapitalInfo(n.capital, com.aexm.colonynations.capital.Capitals.CONFIRMED, 0, n.foundedDay,
                    com.aexm.colonynations.capital.Capitals.FOUNDED));
            }
            final com.aexm.colonynations.capital.CapitalRecord.Entry last = r.last();
            return Optional.of(new CapitalInfo(n.capital, r.selection, r.changesLeft, r.designatedDay, last == null ? null : last.cause));
        });
    }

    @Override
    public Optional<String> stateReligion(final String factionId)
    {
        if (!com.aexm.colonynations.religion.Religion.settings.enabled())
        {
            return Optional.empty();
        }
        return state().map(s -> s.religion.state(factionId)).map(st -> st.religion);
    }

    @Override
    public java.util.Map<String, Integer> religiousComposition(final String settlementId)
    {
        if (!com.aexm.colonynations.religion.Religion.settings.enabled())
        {
            return java.util.Map.of();
        }
        return state().map(s -> s.religion.town(settlementId)).map(t -> java.util.Map.copyOf(t.counts)).orElse(java.util.Map.of());
    }

    @Override
    public java.util.Map<String, Integer> factionReligiousComposition(final String factionId)
    {
        if (!com.aexm.colonynations.religion.Religion.settings.enabled())
        {
            return java.util.Map.of();
        }
        return state().map(s -> {
            final com.aexm.colonynations.nation.Nation n = s.nation(factionId);
            final java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
            if (n != null)
            {
                for (final com.aexm.colonynations.settlement.Settlement t : com.aexm.colonynations.faction.Factions.holdings(s, n))
                {
                    final com.aexm.colonynations.religion.ReligionRecord.Town town = s.religion.town(t.id);
                    if (town != null)
                    {
                        town.counts.forEach((k, v) -> out.merge(k, v, Integer::sum));
                    }
                }
            }
            return java.util.Map.copyOf(out);
        }).orElse(java.util.Map.of());
    }

    @Override
    public java.util.Map<String, Double> devotion(final String settlementId)
    {
        if (!com.aexm.colonynations.religion.Religion.settings.enabled())
        {
            return java.util.Map.of();
        }
        return state().map(s -> s.religion.town(settlementId)).map(t -> java.util.Map.copyOf(t.devotion)).orElse(java.util.Map.of());
    }

    @Override
    public Optional<FaithInfo> citizenFaith(final java.util.UUID citizen)
    {
        if (citizen == null || !com.aexm.colonynations.religion.Religion.settings.enabled())
        {
            return Optional.empty();
        }
        return state().map(s -> s.religion.faiths.get(citizen.toString()))
            .map(f -> new FaithInfo(f.tradition, f.devotion, f.sinceDay, f.settlement, f.captive));
    }

    @Override
    public Optional<OutpostInfo> outpost(final String settlementId)
    {
        return state().flatMap(s -> {
            final com.aexm.colonynations.settlement.Settlement t = s.settlement(settlementId);
            final com.aexm.colonynations.outpost.OutpostRecord r = com.aexm.colonynations.outpost.Outposts.record(s, t);
            if (!com.aexm.colonynations.outpost.Outposts.isOutpost(t) || r == null)
            {
                return Optional.empty();
            }
            final com.aexm.colonynations.outpost.Outposts.Settings set = com.aexm.colonynations.outpost.Outposts.settings;
            return Optional.of(new OutpostInfo(t.id, t.nation, r.parent, com.aexm.colonynations.outpost.Outposts.huts(s, t), set.buildingCap(),
                t.population, set.populationCap(), r.foundedDay, r.heldSince, r.purpose));
        });
    }

    @Override
    public boolean isOutpost(final String settlementId)
    {
        return state().map(s -> com.aexm.colonynations.outpost.Outposts.isOutpost(s.settlement(settlementId))).orElse(false);
    }

    @Override
    public List<String> goals(final String factionId)
    {
        return state().map(s -> s.nation(factionId)).map(n -> {
            final List<String> out = new java.util.ArrayList<>();
            if (n.goal != null)
            {
                out.add(n.goal);
                if (n.goal2 != null)
                {
                    out.add(n.goal2);
                }
            }
            return List.copyOf(out);
        }).orElse(List.of());
    }

    @Override
    public List<NationInfo> nations()
    {
        return state().map(s -> s.nations.values().stream().map(NationsApi::info).toList()).orElse(List.of());
    }

    @Override
    public Optional<NationInfo> nation(final String nationId)
    {
        return state().map(s -> s.nation(nationId)).map(NationsApi::info);
    }

    @Override
    public Optional<NationInfo> nationOfColony(final String dimension, final int colonyId)
    {
        return state().flatMap(s -> findColony(s, dimension, colonyId).map(st -> s.nation(st.nation))).map(NationsApi::info);
    }

    @Override
    public Optional<SettlementInfo> settlementOfColony(final String dimension, final int colonyId)
    {
        return state().flatMap(s -> findColony(s, dimension, colonyId)).map(NationsApi::info);
    }

    @Override
    public List<SettlementInfo> settlements(final String nationId)
    {
        return state().map(s -> {
            final Nation n = s.nation(nationId);
            if (n == null)
            {
                return List.<SettlementInfo>of();
            }
            final List<SettlementInfo> out = new ArrayList<>();
            for (final String id : n.settlements)
            {
                final Settlement st = s.settlement(id);
                if (st != null)
                {
                    out.add(info(st));
                }
            }
            return List.copyOf(out);
        }).orElse(List.of());
    }

    @Override
    public Optional<Double> opinion(final String nationA, final String nationB)
    {
        return state().flatMap(s -> Optional.ofNullable(s.relation(nationA, nationB)).map(r -> Relations.opinion(r, s.day)));
    }

    @Override
    public Optional<String> standing(final String nationA, final String nationB)
    {
        return state().flatMap(s -> Optional.ofNullable(s.relation(nationA, nationB)).map(r -> Relations.standing(r, s.day).id()));
    }

    @Override
    public List<String> activeTreaties(final String nationA, final String nationB)
    {
        return state().map(s -> s.treaties.stream().filter(t -> t.between(nationA, nationB) && (t.expiresDay < 0 || t.expiresDay > s.day))
            .map(t -> t.type).toList()).orElse(List.of());
    }

    @Override
    public List<ProjectInfo> projects(final String nationA, final String nationB)
    {
        return state().map(s -> com.aexm.colonynations.project.Projects.between(s, nationA, nationB).stream()
            .map(p -> new ProjectInfo(p.id, p.type, p.a, p.b, p.stage.name().toLowerCase(java.util.Locale.ROOT), p.condition)).toList())
            .orElse(List.of());
    }

    @Override
    public double projectDefense(final String dimension, final int colonyId)
    {
        return state().map(s -> {
            final com.aexm.colonynations.data.Content content = com.aexm.colonynations.data.NationsDataLoader.content();
            double sum = 0;
            for (final com.aexm.colonynations.project.JointProject p : s.projects)
            {
                final com.aexm.colonynations.data.ProjectDef def = content.projects.get(p.type);
                if (def == null || !com.aexm.colonynations.project.Projects.active(p))
                {
                    continue;
                }
                final var b = com.aexm.colonynations.project.Projects.benefit(def, "defense");
                final Settlement town = p.town == null ? null : s.settlement(p.town);
                final boolean funder = p.colonyId == colonyId && dimension.equals(p.dimension)
                    && com.aexm.colonynations.project.Projects.serves(s, p, p.a);
                final boolean builtWith = town != null && town.colonyId == colonyId && dimension.equals(town.dimension)
                    && com.aexm.colonynations.project.Projects.serves(s, p, p.b);
                if (funder || builtWith)
                {
                    sum += com.aexm.colonynations.project.Projects.number(b, "amount", 0);
                }
            }
            return sum;
        }).orElse(0.0);
    }

    private static Optional<com.aexm.colonynations.territory.TerritoryMap> territory(final String dimension)
    {
        return com.aexm.colonynations.core.NationsService.current().map(svc -> svc.territory().dim(dimension)).map(d -> d.engine.map);
    }

    @Override
    public Optional<String> territoryOwner(final String dimension, final int chunkX, final int chunkZ)
    {
        return territory(dimension).map(m -> m.ownerAt(chunkX, chunkZ));
    }

    @Override
    public boolean territoryContested(final String dimension, final int chunkX, final int chunkZ)
    {
        return territory(dimension).map(m -> m.contested(chunkX, chunkZ)).orElse(false);
    }

    @Override
    public int territorySize(final String factionId, final String dimension)
    {
        return territory(dimension).map(m -> m.chunksOf(factionId).size()).orElse(0);
    }

    private static Adjacency adjacencyOf(final com.aexm.colonynations.core.TerritoryAdjacency.View v)
    {
        return new Adjacency(v.counts().border(), v.counts().aContested(), v.counts().bContested(), v.capitalDistance(), v.outposts(),
            v.crossingsPerDay(), v.proximity());
    }

    @Override
    public Optional<Adjacency> territoryAdjacency(final String factionA, final String factionB)
    {
        if (factionA == null || factionB == null || factionA.equals(factionB) || !com.aexm.colonynations.config.NationsConfig.territory())
        {
            return Optional.empty();
        }
        return com.aexm.colonynations.core.NationsService.current().map(svc -> adjacencyOf(svc.territory().adjacency().view(factionA, factionB)));
    }

    @Override
    public java.util.Map<String, Adjacency> territoryNeighbours(final String factionId)
    {
        final java.util.Map<String, Adjacency> out = new java.util.LinkedHashMap<>();
        if (factionId == null || !com.aexm.colonynations.config.NationsConfig.territory())
        {
            return out;
        }
        com.aexm.colonynations.core.NationsService.current().ifPresent(svc -> svc.territory().adjacency().neighbours(factionId)
            .forEach((k, v) -> out.put(k, adjacencyOf(v))));
        return out;
    }

    @Override
    public Optional<PowerInfo> balanceOfPower(final String factionId)
    {
        if (factionId == null)
        {
            return Optional.empty();
        }
        return com.aexm.colonynations.core.NationsService.current().map(svc -> powerInfo(svc, factionId, svc.state().power.get(factionId)));
    }

    @Override
    public Optional<TreasuryInfo> treasury(final String factionId)
    {
        return NationsService.current().flatMap(svc -> {
            final Nation n = factionId == null ? null : svc.state().nation(factionId);
            return n == null ? Optional.empty()
                : Optional.of(com.aexm.colonynations.economy.EconomyQueries.treasury(svc.state(), n, svc.state().day));
        });
    }

    @Override
    public Optional<MoneySupplyInfo> moneySupply()
    {
        return NationsService.current().map(svc -> com.aexm.colonynations.economy.EconomyQueries.moneySupply(svc.state(), svc.state().day));
    }

    @Override
    public String transfer(final String from, final String to, final double amount, final String category, final String note)
    {
        return NationsService.current().map(svc -> {
            final var r = com.aexm.colonynations.economy.EconomyQueries.transfer(svc.state(), from, to, amount, category, note, svc.state().day);
            if (r == com.aexm.colonynations.economy.treasury.MoneyLedger.Result.OK)
            {
                svc.markDirty();
            }
            return r.name();
        }).orElse(com.aexm.colonynations.economy.treasury.MoneyLedger.Result.INVALID.name());
    }

    @Override
    public List<PowerInfo> powerRanking()
    {
        final List<PowerInfo> out = new java.util.ArrayList<>();
        com.aexm.colonynations.core.NationsService.current().ifPresent(svc -> svc.state().power.forEach((id, r) -> out.add(powerInfo(svc, id, r))));
        out.removeIf(java.util.Objects::isNull);
        out.sort(java.util.Comparator.comparingInt(PowerInfo::rank));
        return out;
    }

    @Override
    public void registerPowerInput(final com.aexm.colonynations.power.PowerInputs.Provider provider)
    {
        com.aexm.colonynations.core.PowerService.register(provider);
    }

    @Override
    public Optional<PowerEstimate> perceivedPower(final String observerFactionId, final String targetFactionId)
    {
        if (targetFactionId == null)
        {
            return Optional.empty();
        }
        return com.aexm.colonynations.core.NationsService.current().map(svc -> estimateInfo(svc.power().estimate(observerFactionId, targetFactionId)));
    }

    @Override
    public Optional<ThreatInfo> threat(final String observerFactionId, final String sourceFactionId)
    {
        if (observerFactionId == null || sourceFactionId == null)
        {
            return Optional.empty();
        }
        return com.aexm.colonynations.core.NationsService.current().map(svc -> threatInfo(svc.power().threatNow(observerFactionId, sourceFactionId)));
    }

    @Override
    public List<ThreatInfo> threats(final String observerFactionId)
    {
        final List<ThreatInfo> out = new java.util.ArrayList<>();
        if (observerFactionId != null)
        {
            com.aexm.colonynations.core.NationsService.current().ifPresent(svc ->
                com.aexm.colonynations.power.threat.ThreatDay.of(svc.state(), observerFactionId).forEach(r -> out.add(threatInfo(r))));
        }
        return out;
    }

    @Override
    public void registerIntelligenceSource(final String id, final java.util.function.BiPredicate<String, String> hasSpy)
    {
        com.aexm.colonynations.core.PowerService.registerSpies(id, hasSpy);
    }

    @Override
    public Optional<StrategyInfo> strategy(final String observerFactionId, final String targetFactionId)
    {
        if (observerFactionId == null || targetFactionId == null)
        {
            return Optional.empty();
        }
        return com.aexm.colonynations.core.NationsService.current().map(svc -> strategyInfo(svc.state().strategies.get(
            com.aexm.colonynations.power.strategy.StrategyRecord.key(observerFactionId, targetFactionId))));
    }

    @Override
    public List<StrategyInfo> strategies(final String observerFactionId)
    {
        final List<StrategyInfo> out = new java.util.ArrayList<>();
        if (observerFactionId != null)
        {
            com.aexm.colonynations.core.NationsService.current().ifPresent(svc ->
                com.aexm.colonynations.power.strategy.StrategyDay.of(svc.state(), observerFactionId).forEach(r -> out.add(strategyInfo(r))));
        }
        return out;
    }

    @Override
    public List<StrategyInfo> strategiesToward(final String targetFactionId)
    {
        final List<StrategyInfo> out = new java.util.ArrayList<>();
        if (targetFactionId != null)
        {
            com.aexm.colonynations.core.NationsService.current().ifPresent(svc ->
                com.aexm.colonynations.power.strategy.StrategyDay.toward(svc.state(), targetFactionId).forEach(r -> out.add(strategyInfo(r))));
        }
        return out;
    }

    @Override
    public List<CoalitionInfo> coalitions()
    {
        final List<CoalitionInfo> out = new java.util.ArrayList<>();
        com.aexm.colonynations.core.NationsService.current().ifPresent(svc -> {
            for (final com.aexm.colonynations.power.strategy.Coalition c : svc.state().coalitions)
            {
                out.add(new CoalitionInfo(c.id, c.target, List.copyOf(c.members), c.formedDay));
            }
        });
        return out;
    }

    @Override
    public java.util.Map<String, Double> strategyStance(final String factionId)
    {
        if (factionId == null || !com.aexm.colonynations.power.strategy.StrategyEffects.enabled)
        {
            return java.util.Map.of();
        }
        return com.aexm.colonynations.core.NationsService.current().map(svc -> {
            final com.aexm.colonynations.nation.Nation n = svc.state().nation(factionId);
            return n == null || n.gov == null || n.gov.stance == null ? java.util.Map.<String, Double>of() : java.util.Map.copyOf(n.gov.stance);
        }).orElse(java.util.Map.of());
    }

    static StrategyInfo strategyInfo(final com.aexm.colonynations.power.strategy.StrategyRecord r)
    {
        if (r == null)
        {
            return null;
        }
        return new StrategyInfo(r.observer, r.target, r.strategy, r.sinceDay, r.day, r.score, r.threat, r.threatPair, r.protector,
            java.util.Map.copyOf(r.scores));
    }

    static PowerEstimate estimateInfo(final com.aexm.colonynations.power.perception.Estimate e)
    {
        if (e == null)
        {
            return null;
        }
        return new PowerEstimate(e.observer(), e.target(), e.intel().id(), e.band(), e.bias(), e.exact(), e.day(), e.bop().mid(), e.bop().low(),
            e.bop().high(), e.military().mid(), e.military().low(), e.military().high(), e.diplomacy().mid(), e.diplomacy().low(),
            e.diplomacy().high(), e.economics().mid(), e.economics().low(), e.economics().high());
    }

    static ThreatInfo threatInfo(final com.aexm.colonynations.power.threat.ThreatRecord r)
    {
        if (r == null)
        {
            return null;
        }
        return new ThreatInfo(r.observer, r.source, r.day, r.threat, r.level, r.power, r.proximity, r.offense, r.intent, r.intel, r.perceivedBop,
            List.copyOf(r.reasons));
    }

    static PowerInfo powerInfo(final com.aexm.colonynations.core.NationsService svc, final String id, final com.aexm.colonynations.power.PowerRecord r)
    {
        if (r == null || r.day < 0)
        {
            return null;
        }
        final com.aexm.colonynations.data.BopWeightsDef.Trend t = svc.content().bopWeights().trend;
        return new PowerInfo(id, r.day, r.bop, r.rank, r.of, r.military, r.militaryLatent, r.militaryMobilized, r.diplomacy, r.diplomacyLatent,
            r.diplomacyMobilized, r.economics, r.economicsLatent, r.economicsMobilized, r.trend(t.days), r.trendDays(t.days),
            r.trendId(t.days, t.threshold));
    }

    static Optional<Settlement> findColony(final WorldState s, final String dimension, final int colonyId)
    {
        return s.settlements.values().stream().filter(st -> st.colonyId == colonyId && dimension.equals(st.dimension)).findFirst();
    }

    static NationInfo info(final Nation n)
    {
        return n == null ? null : new NationInfo(n.id, n.name, n.isAi(), n.culture, n.government, List.copyOf(n.personalities), n.capital,
            List.copyOf(n.settlements), n.ownerUuid);
    }

    static SettlementInfo info(final Settlement s)
    {
        return new SettlementInfo(s.id, s.nation, s.name, s.tier.id(), s.state.name().toLowerCase(java.util.Locale.ROOT), s.dimension, s.x, s.y, s.z,
            s.colonyId, s.population, s.playerOwned);
    }
}
