package com.aexm.colonynations.gametest;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.api.INationsApi;
import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.clergy.BuildingTemple;
import com.aexm.colonynations.clergy.ClergyBuildings;
import com.aexm.colonynations.clergy.ClergyModules;
import com.aexm.colonynations.clergy.JobClergy;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.FakeOwners;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.ReligionService;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Devotion;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionDay;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Religion (spec 07) Phase 1 in-game tests (docs/religion/design.md section 11.2; batch {@code colonynations_religion}):
 * <ol>
 *   <li>Spec test 5 "no deity entity": Colony Nations registers no entity type, and no entity in the level is of its
 *       namespace or carries a deity's name. Festivals (Phase 2b) will run before the same check.</li>
 *   <li>Spec test 6 "codex has no scripture text": every religion and codex value in the shipped lang file, read from the
 *       mod's own resources, has no chapter-and-verse reference and no quotation of more than 12 words (the Java twin of
 *       the validator's {@code religion_checks}).</li>
 *   <li>The daily run on the real server: an AI Mining Free Town with a simulated capital and a real colony of six
 *       citizens gets Latin Christianity, a Utraquist share in both towns, faiths for the real citizens, the Stability term
 *       and the API answers. Phase 2a: a temple hut placed in that colony as the build tool places it registers as
 *       {@link BuildingTemple}, a citizen is hired as clergy ({@link JobClergy}), and the next run counts the temple and
 *       moves the state religion's devotion towards the higher target (design 3.2).</li>
 *   <li>Phase 2a: all 55 temple blueprints (11 form-and-theme pairs x 5 levels) load from the jar's five packs through
 *       Structurize, each with the temple hut and its block entity data at the primary offset.</li>
 * </ol>
 * Everything added is removed again. Lines starting with {@code [colonynations-test] religion} in the log tell what happened.
 */
@GameTestHolder(ColonyNations.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReligionGameTests
{
    private static final int X = 280_000;
    private static final int Z = 50_000;
    private static final String AI = "cnr_ai";
    private static final String CAPITAL = AI + "_cap";
    private static final String TOWN = AI + "_real";
    /** Deity names and words a festival or a mod might put on an entity (spec 07: no deity is ever an entity). */
    private static final Set<String> DEITY_WORDS = Set.of("god", "goddess", "deity", "odin", "thor", "freyr", "amun", "osiris", "isis", "ra",
        "inti", "viracocha", "zeus", "athena", "apollo", "allah", "christ", "jesus", "buddha", "amaterasu", "kukulkan", "itzamna");

    private ReligionGameTests()
    {
    }

    private static void note(final String line)
    {
        ColonyNations.LOGGER.info("[colonynations-test] religion: {}", line);
    }

    private static void check(final boolean ok, final String what)
    {
        if (!ok)
        {
            note("FAILED " + what);
            throw new GameTestAssertException(what);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "colonynations_religion")
    public static void noDeityEntityAndNoScriptureText(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        for (final ResourceLocation id : BuiltInRegistries.ENTITY_TYPE.keySet())
        {
            check(!ColonyNations.MOD_ID.equals(id.getNamespace()), "Colony Nations registers an entity type: " + id);
        }
        int named = 0;
        for (final Entity e : level.getAllEntities())
        {
            if (e == null)
            {
                continue;
            }
            check(!ColonyNations.MOD_ID.equals(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace()), "an entity of Colony Nations' namespace");
            if (e.hasCustomName() && e.getCustomName() != null)
            {
                named++;
                for (final String w : e.getCustomName().getString().toLowerCase(Locale.ROOT).split("[^\\p{L}]+"))
                {
                    check(!DEITY_WORDS.contains(w), "an entity named like a deity: " + e.getCustomName().getString());
                }
            }
        }
        note("no Colony Nations entity type; " + named + " named entities checked");

        final JsonObject lang;
        try (InputStream in = ColonyNations.class.getResourceAsStream("/assets/colonynations/lang/en_us.json"))
        {
            check(in != null, "en_us.json not found in the mod's resources");
            lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        catch (final java.io.IOException e)
        {
            throw new GameTestAssertException("en_us.json not readable: " + e);
        }
        final Pattern verse = Pattern.compile("\\b\\d{1,3}:\\d{1,3}\\b");
        final Pattern quote = Pattern.compile("[\"“‘]([^\"“”‘’]+)[\"”’]");
        int seen = 0;
        for (final String key : lang.keySet())
        {
            if (!key.startsWith("colonynations.religion.") && !key.startsWith("colonynations.codex.religion."))
            {
                continue;
            }
            seen++;
            final String text = lang.get(key).getAsString();
            check(!verse.matcher(text).find(), key + ": a chapter-and-verse reference");
            final Matcher q = quote.matcher(text);
            while (q.find())
            {
                check(q.group(1).trim().split("\\s+").length <= 12, key + ": a quotation of more than 12 words");
            }
        }
        final Content content = NationsService.of(level.getServer()).content();
        check(content.traditions.size() == 9, "9 traditions expected, loaded " + content.traditions.size());
        for (final var t : content.traditions.values())
        {
            check(lang.has(t.codex), t.id + ": no codex text");
        }
        note(seen + " religion lang values checked, no scripture; PASSED");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200, batch = "colonynations_religion")
    public static void theDailyRunCountsARealColony(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final NationsService svc = NationsService.of(level.getServer());
        check(NationsConfig.loaded() && NationsConfig.ENABLED.get() && Religion.settings.enabled(), "Colony Nations or religion.enabled is off");
        final WorldState state = svc.state();
        final Content content = svc.content();
        final long nextId = state.nextId;
        final List<long[]> forced = new ArrayList<>();
        IColony colony = null;
        try
        {
            final Nation ai = new Nation();
            ai.id = AI;
            ai.name = "Religion Test Town";
            ai.culture = "northfolk";
            ai.government = "mining_free_town";
            ai.leaderName = "Ruler of " + AI;
            final CultureDef c = content.cultures.get(ai.culture);
            Governments.setUp(ai, content, c, "temperate", content.nameLists.get(c.names), 13L, state.day, true);
            ai.personalities = new ArrayList<>();
            ai.gov.traits.clear();
            ai.gov.leaderTraits.clear();
            final Settlement cap = settlement(level, ai, CAPITAL, X + 400, 20, SettlementState.ABSTRACT);
            ai.capital = cap.id;
            state.nations.put(ai.id, ai);

            final int cx = X >> 4;
            final int cz = Z >> 4;
            for (int dx = -2; dx <= 2; dx++)
            {
                for (int dz = -2; dz <= 2; dz++)
                {
                    level.setChunkForced(cx + dx, cz + dz, true);
                    level.getChunk(cx + dx, cz + dz);
                    forced.add(new long[] {cx + dx, cz + dz});
                }
            }
            final BlockPos centre = new BlockPos(X, TerrainProbe.baseHeight(level, X, Z), Z);
            colony = IColonyManager.getInstance().createColony(level, centre, FakeOwners.get(level, ai), "Religion Test Colony", "Caledonia");
            check(colony != null, "the colony was not created");
            final Settlement real = settlement(level, ai, TOWN, X, 6, SettlementState.REAL);
            real.colonyId = colony.getID();
            final List<String> uuids = new ArrayList<>();
            for (int i = 0; i < 6; i++)
            {
                final ICitizenData d = colony.getCitizenManager().spawnOrCreateCivilian((ICitizenData) null, level, new ArrayList<>(List.of(centre.above())), true);
                check(d != null, "citizen " + i + " was not created");
                uuids.add(d.getUUID().toString());
            }

            final ReligionDay.Result r = ReligionService.run(svc);
            check(r.ran(), "the daily run did not run");
            final ReligionRecord rec = state.religion;
            final ReligionRecord.State st = rec.state(AI);
            check(st != null && "latin_christianity".equals(st.religion), "state religion " + (st == null ? null : st.religion));
            check(Religion.TOLERATION.equals(st.policy), "policy " + st.policy);
            check(Map.of("latin_christianity", 14, "utraquism", 6).equals(rec.town(CAPITAL).counts), "capital " + rec.town(CAPITAL).counts);
            int counted = 0;
            for (final String u : uuids)
            {
                final ReligionRecord.Faith f = rec.faiths.get(u);
                check(f != null, "no faith for citizen " + u);
                check(Set.of("latin_christianity", "utraquism").contains(f.tradition), "citizen tradition " + f.tradition);
                check(TOWN.equals(f.settlement), "citizen counted in " + f.settlement);
                counted++;
            }
            final ReligionRecord.Town town = rec.town(TOWN);
            check(town.real && town.people == 6, "real town " + town.people + " people, real " + town.real);
            final int latin = town.counts.getOrDefault("latin_christianity", 0) + 14;
            final double share = latin / 26.0;
            check(Math.abs(st.share - share) < 1e-9, "share " + st.share + " vs " + share);
            check(Math.abs(ai.gov.religion.getOrDefault(ReligionDay.STABILITY, 0.0) - Religion.stabilityTerm(share, Religion.TOLERATION)) < 1e-9,
                "Stability term " + ai.gov.religion);
            final INationsApi api = NationsApi.get().orElseThrow();
            check("latin_christianity".equals(api.stateReligion(AI).orElse(null)), "API state religion");
            check(api.religiousComposition(TOWN).equals(town.counts), "API composition");
            check(api.citizenFaith(java.util.UUID.fromString(uuids.get(0))).isPresent(), "API citizen faith");
            check(api.factionReligiousComposition(AI).values().stream().mapToInt(Integer::intValue).sum() == 26, "API faction composition");
            note("Mining Free Town: capital " + rec.town(CAPITAL).counts + ", real colony " + town.counts + " (" + counted + " citizens), share "
                + String.format(Locale.ROOT, "%.3f", st.share) + ", Stability term " + ai.gov.religion.get(ReligionDay.STABILITY) + "; PASSED");

            // Phase 2a: a temple, placed as MineColonies' build tool places a hut, hires one clergy worker at level 1.
            final int tx = X + 6;
            final int tz = Z + 6;
            final BlockPos hutPos = new BlockPos(tx, TerrainProbe.baseHeight(level, tx, tz), tz);
            final var block = ClergyBuildings.TEMPLE_BLOCK.get();
            final BlockState bs = block.defaultBlockState();
            level.setBlock(hutPos, bs, 3);
            block.onBlockPlacedByBuildTool(level, hutPos, bs, FakeOwners.get(level, ai), new ItemStack(block), RotationMirror.NONE,
                Temples.PACK_NAMES.get("valeborn"), Temples.path("parish_church", 1));
            final IBuilding temple = colony.getServerBuildingManager().getBuilding(hutPos);
            check(temple instanceof BuildingTemple, "the temple hut registered as " + (temple == null ? null : temple.getClass().getName()));
            check(Temples.TYPE.equals(temple.getBuildingType().getRegistryName().getPath()), "building type " + temple.getBuildingType().getRegistryName());
            temple.setBuildingLevel(1);
            final WorkerBuildingModule work = temple.getModule(ClergyModules.CLERGY_WORK);
            check(work != null && work.getModuleMax() == 1, "clergy slots at level 1: " + (work == null ? null : work.getModuleMax()));
            ICitizenData priest = null;
            for (final ICitizenData d : colony.getCitizenManager().getCitizens())
            {
                if (d.getJob() == null && !d.isChild())
                {
                    priest = d;
                    break;
                }
            }
            check(priest != null, "no unemployed adult to hire");
            check(work.assignCitizen(priest), "the temple did not hire " + priest.getName());
            check(priest.getJob() instanceof JobClergy, "the hired citizen's job is " + priest.getJob());
            final List<ReligionDay.Temple> built = ReligionService.temples(state).get(TOWN);
            check(built != null && built.equals(List.of(new ReligionDay.Temple(1, 1))), "temples read from the colony: " + built);

            // Next run: the state religion's adherents move towards T = 20 + 35 c + 3 L with c = min(1, 12 / A), L = 1.
            int adherents = 0;
            final Map<String, Double> before = new LinkedHashMap<>();
            for (final String u : uuids)
            {
                final ReligionRecord.Faith f = rec.faiths.get(u);
                before.put(u, f.devotion);
                if ("latin_christianity".equals(f.tradition) && !f.captive)
                {
                    adherents++;
                }
            }
            check(ReligionService.run(svc).ran(), "the second daily run did not run");
            final double target = Devotion.target(Devotion.coverage(Devotion.capacity(1, 1), adherents), 1, 0, Devotion.traits(ai));
            for (final String u : uuids)
            {
                final ReligionRecord.Faith f = rec.faiths.get(u);
                final double want = "latin_christianity".equals(f.tradition)
                    ? Devotion.step(before.get(u), target, Religion.settings.devotionRate())
                    : Devotion.step(before.get(u), Devotion.target(0, 0, 0, 0), Religion.settings.devotionRate());
                check(Math.abs(f.devotion - want) < 1e-9, "devotion of " + f.tradition + " citizen " + f.devotion + " vs " + want);
            }
            note("temple level 1 with " + priest.getName() + " as clergy: " + adherents + " Latin adherents, target "
                + String.format(Locale.ROOT, "%.2f", target) + "; PASSED");
        }
        finally
        {
            if (colony != null)
            {
                try
                {
                    for (final ICitizenData d : List.copyOf(colony.getCitizenManager().getCitizens()))
                    {
                        d.getEntity().ifPresent(e -> e.remove(Entity.RemovalReason.DISCARDED));
                        colony.getCitizenManager().removeCivilian(d);
                        state.religion.faiths.remove(d.getUUID().toString());
                    }
                    IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                }
                catch (final RuntimeException e)
                {
                    ColonyNations.LOGGER.warn("[colonynations-test] religion: could not delete colony: {}", e.toString());
                }
            }
            state.settlements.remove(CAPITAL);
            state.settlements.remove(TOWN);
            state.nations.remove(AI);
            state.religion.states.remove(AI);
            state.religion.towns.remove(CAPITAL);
            state.religion.towns.remove(TOWN);
            state.ledgers.remove(AI);
            state.nextId = nextId;
            for (final long[] f : forced)
            {
                level.setChunkForced((int) f[0], (int) f[1], false);
            }
            svc.markDirty();
        }
        helper.succeed();
    }

    /** Phase 2a: every temple blueprint loads from the jar's packs with the temple hut at its primary offset. */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "colonynations_religion")
    public static void templeBlueprintsLoadWithTheHut(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final Map<String, CompletableFuture<Blueprint>> futures = new LinkedHashMap<>();
        final String[] failure = {null};
        helper.succeedWhen(() -> {
            if (failure[0] != null)
            {
                throw new GameTestAssertException(failure[0]);
            }
            if (futures.isEmpty())
            {
                for (final String theme : Temples.PACK_NAMES.keySet())
                {
                    if (!StructurePacks.hasPack(Temples.PACK_NAMES.get(theme)))
                    {
                        throw new GameTestAssertException("waiting for pack " + Temples.PACK_NAMES.get(theme));
                    }
                }
                for (final Map.Entry<String, List<String>> e : Temples.FORM_THEMES.entrySet())
                {
                    for (final String theme : e.getValue())
                    {
                        for (int l = 1; l <= Temples.MAX_LEVEL; l++)
                        {
                            final Temples.Blueprint b = Temples.blueprint(e.getKey(), theme, l);
                            futures.put(b.pack() + " | " + b.path(), StructurePacks.getBlueprintFuture(b.pack(), b.path(), level.registryAccess()));
                        }
                    }
                }
            }
            for (final CompletableFuture<Blueprint> f : futures.values())
            {
                if (!f.isDone())
                {
                    throw new GameTestAssertException("waiting for blueprints");
                }
            }
            for (final Map.Entry<String, CompletableFuture<Blueprint>> e : futures.entrySet())
            {
                final Blueprint bp = e.getValue().getNow(null);
                if (bp == null)
                {
                    failure[0] = e.getKey() + " did not load";
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
                final BlockInfo info = bp.getBlockInfoAsMap().get(bp.getPrimaryBlockOffset());
                if (info == null || info.getState().getBlock() != ClergyBuildings.TEMPLE_BLOCK.get() || !info.hasTileEntityData())
                {
                    failure[0] = e.getKey() + ": primary block " + (info == null ? null : info.getState()) + ", block entity data "
                        + (info != null && info.hasTileEntityData());
                    note("FAILED " + failure[0]);
                    throw new GameTestAssertException(failure[0]);
                }
            }
            if (futures.size() != 55)
            {
                failure[0] = futures.size() + " temple blueprints, 55 expected";
                throw new GameTestAssertException(failure[0]);
            }
            note(futures.size() + " temple blueprints loaded from " + Temples.PACK_NAMES.size() + " packs, hut at each primary offset; PASSED");
        });
    }

    private static Settlement settlement(final ServerLevel level, final Nation n, final String id, final int x, final int population,
                                         final SettlementState st)
    {
        final Settlement s = new Settlement();
        s.id = id;
        s.nation = n.id;
        s.name = id;
        s.dimension = level.dimension().location().toString();
        s.x = x;
        s.z = Z;
        s.population = population;
        s.state = st;
        s.buildings.add(new BuildingRecord("townhall", 1));
        n.settlements.add(s.id);
        NationsService.of(level.getServer()).state().settlements.put(s.id, s);
        return s;
    }
}
