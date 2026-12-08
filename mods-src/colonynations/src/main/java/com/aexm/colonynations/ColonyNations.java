package com.aexm.colonynations;

import com.aexm.colonynations.api.NationsApi;
import com.aexm.colonynations.command.NationsCommands;
import com.aexm.colonynations.config.NationsConfig;
import com.aexm.colonynations.core.MineColoniesHooks;
import com.aexm.colonynations.core.NationsService;
import com.aexm.colonynations.core.TalkService;
import com.aexm.colonynations.council.CouncilJobs;
import com.aexm.colonynations.data.NationsDataLoader;
import com.aexm.colonynations.network.NationsNetwork;
import com.aexm.colonynations.ui.FactionKeys;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Colony Nations: AI nations of MineColonies settlements, diplomacy, trade and joint projects.
 * <p>
 * Design rule (docs/01-architecture.md): no Mixins into MineColonies, no reflection, no access transformers. Everything
 * goes through MineColonies' public API and event bus, Structurize's public placement API, NeoForge events and
 * datapacks. The only Mixin is the client-only registration of the territory layer in Xaero's World Map (Scott's
 * decision D-T1, docs/territory/risks-and-questions.md; docs/01-architecture.md section 6).
 */
@Mod(ColonyNations.MOD_ID)
public final class ColonyNations
{
    /** Mod id in one place (spec: keep it configurable in one constant). */
    public static final String MOD_ID = "colonynations";
    public static final Logger LOGGER = LogUtils.getLogger();

    public ColonyNations(final IEventBus modBus, final ModContainer container)
    {
        container.registerConfig(ModConfig.Type.SERVER, NationsConfig.SPEC);
        modBus.addListener(ColonyNations::onCommonSetup);
        modBus.addListener(NationsNetwork::register);
        // Government Phase 7 part 3: Colony Relations refuses romance to captive citizens (design section 25.2).
        modBus.addListener(com.aexm.colonynations.integration.RelationsLink::enqueue);
        modBus.addListener(com.aexm.colonynations.integration.FaithLink::enqueue);
        CouncilJobs.register(modBus);
        // Religion (spec 07) Phase 2a: the temple hut and the clergy job (docs/religion/design.md section 4).
        com.aexm.colonynations.clergy.ClergyBuildings.register(modBus);
        com.aexm.colonynations.markethut.MarketBuildings.register(modBus);
        // Capitals (spec 08) Phase 4: the six capital-only huts and their jobs (docs/capitals/design.md section 6).
        com.aexm.colonynations.capitalhut.CapitalHutBuildings.register(modBus);
        // Capitals (spec 08) Phase 5 part 2: the 15 core buildings as huts for players (docs/capitals/design.md section 7).
        com.aexm.colonynations.capitalhut.CoreHutBuildings.register(modBus);
        // Realm Ledger (spec 09) Phase 1: the book, its configs, item and packets (docs/ledger/design.md).
        com.aexm.colonynations.ledger.LedgerModule.init(modBus, container);
        // Settlement and Diplomacy Overhaul (spec 10) Phase 1: regions and provinces (docs/overhaul/design.md section 1).
        com.aexm.colonynations.overhaul.OverhaulModule.init(modBus, container);

        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, NationsService::onServerTick);
        NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class, NationsDataLoader::register);
        NeoForge.EVENT_BUS.addListener(NationsCommands::register);
        // Single-player audit SP-7: a new day spread over ticks is finished before the world is saved at shutdown.
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.server.ServerStoppingEvent.class,
            e -> NationsService.current().ifPresent(NationsService::finishDawn));
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, e -> NationsService.clear());
        NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.level.ChunkEvent.Load.class, com.aexm.colonynations.core.TerritoryService::onChunkLoad);
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.EntityInteract.class, TalkService::onInteract);
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, TalkService::onDamage);
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, TalkService::onDeath);
        NeoForge.EVENT_BUS.addListener(LivingDeathEvent.class, com.aexm.colonynations.core.WarService::onDeath);
        // Expansion border (docs/territory/expansion-border.md): a new Town Hall outside a faction's border is refused.
        // Lowest priority: MineColonies' own right-click check runs first and sets the cancel both ways.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, PlayerInteractEvent.RightClickBlock.class,
            com.aexm.colonynations.core.ExpansionBorderGuard::onRightClick);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent.class,
            com.aexm.colonynations.core.ExpansionBorderGuard::onPlace);
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, com.aexm.colonynations.core.ExpansionBorderGuard::onServerTick);

        if (FMLEnvironment.dist.isClient())
        {
            // Client-only class: the Faction panel key (spec 02 Phase 2). A dedicated server never loads it.
            FactionKeys.init(modBus);
            // Spec 03 Phase 2: how this player's client draws the territory layer (colonynations-client.toml).
            container.registerConfig(ModConfig.Type.CLIENT, com.aexm.colonynations.config.TerritoryClientConfig.SPEC);
        }

        NationsApi.install();
    }

    private static void onCommonSetup(final FMLCommonSetupEvent event)
    {
        event.enqueueWork(MineColoniesHooks::register);
        // Government v2: the six council seats become jobs in the Town Hall (docs/government/ground-truth.md).
        event.enqueueWork(CouncilJobs::attachToTownHall);
    }
}
