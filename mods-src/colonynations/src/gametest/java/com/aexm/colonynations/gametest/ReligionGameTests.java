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
import com.aexm.colonynations.core.RealColonies;
import com.aexm.colonynations.core.ReligionService;
import com.aexm.colonynations.core.ReligionViews;
import com.aexm.colonynations.core.TempleViews;
import com.aexm.colonynations.integration.FaithLink;
import com.aexm.colonynations.network.NationsViewPayload;
import com.aexm.colonynations.religion.Rites;
import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.CultureDef;
import com.aexm.colonynations.government.Governments;
import com.aexm.colonynations.nation.Founding;
import com.aexm.colonynations.nation.Nation;
import com.aexm.colonynations.persist.WorldState;
import com.aexm.colonynations.religion.Customs;
import com.aexm.colonynations.religion.Devotion;
import com.aexm.colonynations.religion.Religion;
import com.aexm.colonynations.religion.ReligionDay;
import com.aexm.colonynations.religion.ReligionRecord;
import com.aexm.colonynations.religion.Temples;
import com.aexm.colonynations.settlement.BuildingRecord;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.SettlementState;
import com.aexm.colonynations.settlement.SettlementTier;
import com.aexm.colonynations.worldgen.SitePlanner;
import com.aexm.colonynations.worldgen.TerrainProbe;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.ldtteam.structurize.storage.StructurePacks;
import com.ldtteam.structurize.util.BlockInfo;
import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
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
 *   <li>Phase 2a part 2: an AI town founded with a temple in its record pastes it from the temple pack of its state
 *       religion's form, hires a clergy worker by MineColonies' own auto-hiring and upgrades the temple to level 2 when its
 *       record grows ({@link TempleTown}).</li>
 * </ol>
 * Everything added is removed again, except test 5's village (like the Provision test's). Lines starting with {@code [colonynations-test] religion} in the log tell what happened.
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
            // Phase 2b: the customs' standing Stability (Mass) is added to the share term.
            final double customsStability = st.customs.getOrDefault(ReligionDay.STABILITY, 0.0);
            check(Math.abs(ai.gov.religion.getOrDefault(ReligionDay.STABILITY, 0.0) - (Religion.stabilityTerm(share, Religion.TOLERATION) + customsStability)) < 1e-4,
                "Stability term " + ai.gov.religion + ", customs " + st.customs);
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
            // Phase 2b: B_customs from the customs kept today at the town's devotion before the run (Lent's devotion has no money cost).
            final double customs = Customs.today(svc.content(), "latin_christianity",
                rec.town(TOWN).devotion.getOrDefault("latin_christianity", Devotion.START), state.day, Religion.settings, null).getOrDefault("devotion", 0.0);
            check(ReligionService.run(svc).ran(), "the second daily run did not run");
            final double target = Devotion.target(Devotion.coverage(Devotion.capacity(1, 1), adherents), 1, customs, Devotion.traits(ai));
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

            // Phase 5b part 1 (design 24): every page of the Town Hall's Religion bookmark builds for this colony, the
            // clergy page names the hired priest, and a policy that is not one is refused without a change.
            for (final String page : List.of("rel", "rel:overview", "rel:composition", "rel:customs", "rel:clergy", "rel:policy", "rel:reform",
                "rel:codex"))
            {
                final NationsViewPayload v = ReligionViews.view(svc, colony, ai, page);
                check(v != null && !v.left().isEmpty() && !v.right().isEmpty(), "Religion page " + page + " is empty");
            }
            final String priestName = priest.getName();
            check(ReligionViews.view(svc, colony, ai, "rel:clergy").right().stream().anyMatch(row -> row.text().getString().contains(priestName)),
                "the clergy page does not name " + priestName);
            final String policyBefore = st.policy;
            final NationsViewPayload refused = ReligionViews.view(svc, colony, ai, "rel:setpolicy:no_such_policy");
            check(policyBefore.equals(st.policy) && !refused.status().getString().isEmpty(), "an unknown policy changed " + policyBefore + " to " + st.policy);
            // Phase 5a part 4 (design 23): Colony Relations' questions about faith and officiants, answered for this colony.
            final Map<String, Object> officiant = FaithLink.officiant(Map.of("colony", colony, "rite", Rites.WEDDING, "tradition", "latin_christianity"));
            check(officiant != null && Integer.valueOf(priest.getId()).equals(officiant.get("citizen")), "wedding officiant " + officiant);
            check(FaithLink.officiant(Map.of("colony", colony, "rite", Rites.WEDDING, "tradition", "islam")) == null,
                "an officiant was found for a wedding of a faith the colony's state does not hold");
            check(rec.faiths.get(uuids.get(0)).tradition.equals(FaithLink.faith(java.util.UUID.fromString(uuids.get(0)))), "FaithLink.faith");
            note("Religion pages built (8), clergy page names " + priestName + ", wedding officiant " + officiant.get("name") + " ("
                + officiant.get("title") + "); PASSED");

            // Phase 5b part 2 (design 25): the temple's own tab is registered and its rows name the priest and the five levels.
            check(temple.getModule(ClergyModules.TEMPLE_INFO) != null, "the temple has no info tab module");
            final List<NationsViewPayload.Row> tab = TempleViews.rows(temple);
            check(tab.stream().anyMatch(row -> row.text().getString().contains(priestName)), "the temple tab does not name " + priestName);
            final long levels = tab.stream().filter(row -> row.text().getContents() instanceof TranslatableContents tc
                && "colonynations.temple.level_line".equals(tc.getKey())).count();
            check(levels == Temples.MAX_LEVEL, "the upgrade path has " + levels + " levels");
            note("temple tab: " + tab.size() + " rows; PASSED");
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

    /** Phase 2a part 2: an AI hamlet 3000 blocks east of the other religion tests, far from every colony. */
    private static final int RX = 283_000;
    private static final int RZ = 50_000;
    private static final int FORCE_CHUNKS = 8;

    private enum Stage
    {
        FOUND,
        WAIT_FOUNDED,
        WAIT_CLERGY,
        WAIT_UPGRADE,
        DONE,
        FAILED
    }

    /**
     * An AI town plans, builds and staffs its temple (roadmap 2a, design section 14), step by step over server ticks:
     * <ol>
     *   <li><b>Found</b>: an AI settlement whose record holds only a Town Hall, two residences and a level-1 temple (as the
     *       build planner adds it) is founded through the Materializer. The temple's blueprint comes from the temple pack
     *       of the faction's state religion's form ({@code Materializer.templeBlueprint}); the pasted hut registers as
     *       {@link BuildingTemple} with that pack and path.</li>
     *   <li><b>Clergy</b>: a {@link QuietPlayer} wakes the colony and citizens move in; MineColonies' own auto-hiring
     *       ({@code WorkerBuildingModule#onColonyTick}) makes the first jobless citizen its clergy ({@link JobClergy}), the
     *       only job in the town. The town command's temple line names the title (design 4.2).</li>
     *   <li><b>Upgrade</b>: the record grows to Town Hall 2 and temple 2; {@code Construction} upgrades the real temple with
     *       the level-2 blueprint of the same pack.</li>
     * </ol>
     * The village stays in the test world, like the Provision test's; config, chunks and the watcher are restored.
     */
    private static final class TempleTown implements Runnable
    {
        final ServerLevel level;
        final List<long[]> forced = new ArrayList<>();
        Stage stage = Stage.FOUND;
        long stageStart;
        String failure;
        Settlement town;
        IColony colony;
        ServerPlayer watcher;
        Temples.Blueprint expected;
        int townLifeBefore;
        int newPerRunBefore;

        TempleTown(final ServerLevel level)
        {
            this.level = level;
        }

        void next(final Stage s)
        {
            stage = s;
            stageStart = level.getGameTime();
            note("temple town: stage " + s.name().toLowerCase(Locale.ROOT) + " at tick " + stageStart);
        }

        long waited()
        {
            return level.getGameTime() - stageStart;
        }

        void fail(final String why)
        {
            failure = stage.name().toLowerCase(Locale.ROOT) + ": " + why;
            note("FAILED temple town " + failure);
            stage = Stage.FAILED;
            finish();
        }

        void finish()
        {
            if (townLifeBefore > 0)
            {
                NationsConfig.TOWN_LIFE_INTERVAL.set(townLifeBefore);
                NationsConfig.NEW_CITIZENS_PER_RUN.set(newPerRunBefore);
                townLifeBefore = 0;
            }
            if (colony != null && watcher != null)
            {
                colony.getPackageManager().removeImportantColonyPlayer(watcher);
            }
            for (final long[] c : forced)
            {
                level.setChunkForced((int) c[0], (int) c[1], false);
            }
            forced.clear();
            NationsGameTests.undrive(this);
        }

        @Override
        public void run()
        {
            try
            {
                step();
            }
            catch (final RuntimeException e)
            {
                ColonyNations.LOGGER.error("[colonynations-test] religion temple town step {} threw", stage, e);
                fail(e instanceof GameTestAssertException ? e.getMessage() : e.toString());
            }
        }

        private BuildingTemple temple()
        {
            for (final IBuilding b : colony.getServerBuildingManager().getBuildings().values())
            {
                if (b instanceof BuildingTemple t)
                {
                    return t;
                }
            }
            return null;
        }

        private void step()
        {
            final NationsService svc = NationsService.of(level.getServer());
            switch (stage)
            {
                case FOUND -> {
                    final GameRules rules = level.getGameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    IMinecoloniesAPI.getInstance().getConfig().getServer().enableColonyRaids.set(false);
                    check(Religion.settings.enabled(), "Religion is off in the config");
                    final int cx = RX >> 4;
                    final int cz = RZ >> 4;
                    for (int dx = -FORCE_CHUNKS; dx <= FORCE_CHUNKS; dx++)
                    {
                        for (int dz = -FORCE_CHUNKS; dz <= FORCE_CHUNKS; dz++)
                        {
                            level.setChunkForced(cx + dx, cz + dz, true);
                            level.getChunk(cx + dx, cz + dz);
                            forced.add(new long[] {cx + dx, cz + dz});
                        }
                    }
                    final Content content = svc.content();
                    final int y = TerrainProbe.baseHeight(level, RX, RZ);
                    town = Founding.found(svc.state(), content, new SitePlanner.Site(RX >> 10, RZ >> 10, RX, RZ, 53L), level.dimension().location().toString(),
                        y, TerrainProbe.biomeTags(level, RX, y, RZ), NationsConfig.foundingSettings());
                    check(town != null, "no culture fits the test biome");
                    Founding.applyTemplate(town, content, SettlementTier.HAMLET);
                    // Only the temple offers a job, so the first jobless citizen is hired there.
                    town.buildings.clear();
                    town.buildings.add(new BuildingRecord("townhall", 1));
                    town.buildings.add(new BuildingRecord("residence", 1));
                    town.buildings.add(new BuildingRecord("residence", 1));
                    town.buildings.add(new BuildingRecord(Temples.TYPE, 1));
                    town.population = 3;
                    town.stylePack = "Caledonia"; // pinned like the Provision test's village
                    final Nation n = svc.state().nation(town.nation);
                    check(n != null, "the settlement has no faction");
                    final String form = Temples.formFor(content, svc.state().religion, n.id, n.government);
                    check(form != null, "government " + n.government + " has no temple form");
                    expected = Temples.blueprint(form, n.culture, 1);
                    svc.markDirty();
                    final String r = svc.materializer().forceStart(svc, town, svc.ticks());
                    note("temple town = " + town.name + " (" + town.id + "), " + n.government + ", culture " + n.culture + ", form " + form + " from "
                        + expected.pack() + " " + expected.path() + ", forceStart: " + r);
                    check("started".equals(r), "founding did not start: " + r);
                    next(Stage.WAIT_FOUNDED);
                }
                case WAIT_FOUNDED -> {
                    if (town.state != SettlementState.REAL)
                    {
                        check(waited() <= 20000, "not founded after 20000 ticks, state " + town.state + ", blocked " + town.blockedReason);
                        return;
                    }
                    colony = RealColonies.colony(town);
                    check(colony != null, "no colony");
                    final BuildingRecord rec = town.buildings.stream().filter(b -> Temples.TYPE.equals(b.type)).findFirst().orElse(null);
                    check(rec != null && rec.placed, "the temple record was not placed: " + town.buildings.stream().filter(b -> !b.placed).map(b -> b.type).toList());
                    final BuildingTemple temple = temple();
                    check(temple != null, "no BuildingTemple in the colony");
                    check(temple.getBuildingLevel() == 1, "temple level " + temple.getBuildingLevel());
                    check(expected.pack().equals(temple.getStructurePack()), "temple pack " + temple.getStructurePack() + ", expected " + expected.pack());
                    check(expected.path().equals(temple.getBlueprintPath()), "temple path " + temple.getBlueprintPath() + ", expected " + expected.path());
                    note("temple town founded as colony " + colony.getID() + ": temple at " + temple.getPosition() + " from " + temple.getStructurePack() + " "
                        + temple.getBlueprintPath());
                    townLifeBefore = NationsConfig.TOWN_LIFE_INTERVAL.get();
                    newPerRunBefore = NationsConfig.NEW_CITIZENS_PER_RUN.get();
                    NationsConfig.TOWN_LIFE_INTERVAL.set(200);
                    NationsConfig.NEW_CITIZENS_PER_RUN.set(10);
                    watcher = QuietPlayer.create(level, "CNTemple" + colony.getID());
                    colony.getPackageManager().addImportantColonyPlayer(watcher);
                    next(Stage.WAIT_CLERGY);
                }
                case WAIT_CLERGY -> {
                    final BuildingTemple temple = temple();
                    check(temple != null, "the temple is gone");
                    final WorkerBuildingModule work = temple.getModule(ClergyModules.CLERGY_WORK);
                    check(work != null, "no clergy work module");
                    final List<ICitizenData> clergy = work.getAssignedCitizen();
                    if (clergy.isEmpty() || !(clergy.get(0).getJob() instanceof JobClergy))
                    {
                        if (waited() % 2000 == 0)
                        {
                            note("temple town waiting for clergy: active " + colony.isActive() + ", citizens " + colony.getCitizenManager().getCurrentCitizenCount()
                                + ", jobless " + (colony.getCitizenManager().getJoblessCitizen() != null));
                        }
                        check(waited() <= 24000, "no clergy after 24000 ticks: citizens " + colony.getCitizenManager().getCurrentCitizenCount()
                            + ", active " + colony.isActive());
                        return;
                    }
                    final List<ReligionService.TempleView> views = ReligionService.templeViews(svc, town);
                    check(views.size() == 1 && views.get(0).clergy().size() == 1, "town command temple lines " + views.size());
                    note("temple town hired " + clergy.get(0).getName() + " as clergy: " + views.get(0).clergy().get(0).getString());
                    for (final BuildingRecord b : town.buildings)
                    {
                        if ("townhall".equals(b.type) || Temples.TYPE.equals(b.type))
                        {
                            b.level = 2;
                        }
                    }
                    svc.markDirty();
                    next(Stage.WAIT_UPGRADE);
                }
                case WAIT_UPGRADE -> {
                    final BuildingTemple temple = temple();
                    check(temple != null, "the temple is gone");
                    if (temple.getBuildingLevel() < 2)
                    {
                        if (waited() % 2000 == 0)
                        {
                            note("temple town waiting for the upgrade: construction " + svc.construction().describe() + ", hall "
                                + (colony.getServerBuildingManager().getTownHall() == null ? "-" : colony.getServerBuildingManager().getTownHall().getBuildingLevel())
                                + ", temple " + temple.getBuildingLevel());
                        }
                        check(waited() <= 30000, "temple not upgraded after 30000 ticks: construction " + svc.construction().describe() + ", temple "
                            + temple.getBuildingLevel());
                        return;
                    }
                    final String path2 = Temples.path(expected.form(), 2);
                    check(expected.pack().equals(temple.getStructurePack()) && path2.equals(temple.getBlueprintPath()),
                        "upgraded temple from " + temple.getStructurePack() + " " + temple.getBlueprintPath() + ", expected " + path2);
                    note("temple town upgraded its temple to level 2 from " + temple.getBlueprintPath() + "; PASSED");
                    stage = Stage.DONE;
                    finish();
                }
                default -> {
                }
            }
        }
    }

    @GameTest(template = "empty", timeoutTicks = 90000, batch = "colonynations_religion")
    public static void anAiTownBuildsAndStaffsItsTemple(final GameTestHelper helper)
    {
        final ServerLevel level = helper.getLevel();
        final TempleTown sc = new TempleTown(level);
        NationsGameTests.drive(sc);
        level.getServer().tickRateManager().requestGameToSprint(90000);
        helper.succeedWhen(() -> {
            if (sc.stage == Stage.FAILED)
            {
                throw new GameTestAssertException(sc.failure);
            }
            if (sc.stage != Stage.DONE)
            {
                throw new GameTestAssertException("waiting: " + sc.stage);
            }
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
