package com.aexm.colonynations.ui;

import com.aexm.colonynations.ColonyNations;
import com.aexm.colonynations.capital.LeaderLook;
import com.minecolonies.api.client.render.modeltype.CitizenModel;
import com.minecolonies.api.client.render.modeltype.IModelType;
import com.minecolonies.api.client.render.modeltype.ModModelTypes;
import com.minecolonies.api.client.render.modeltype.registry.IModelTypeRegistry;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * The AI faction leaders' looks as MineColonies citizen model types, client only (capitals design 15.27).
 * <p>
 * MineColonies looks a citizen's model up by id on the client ({@code RenderBipedCitizen#setupMainModelFrom},
 * {@code core/client/render/RenderBipedCitizen.java:82-99} at tag v1.21.1-1.1.1420) in {@link IModelTypeRegistry}, a map
 * that {@code ModModelTypeInitializer#init} fills with its own ids each time the citizen renderer is built and never
 * clears ({@code core/client/render/modeltype/registry/ModelTypeRegistry.java}), so every look is registered once at
 * client setup, all of them, whatever the server config says: the server may send any of them, and an unknown id
 * would leave the renderer without a model.
 * <p>
 * A look draws the plain player-shaped citizen model MineColonies uses for custom skins ({@code ModModelTypes.CUSTOM},
 * {@code CitizenModel} on {@code ModelLayers.PLAYER}, {@code apiimp/initializer/ModModelTypeInitializer.java:26}) for
 * both sexes, so the skins use the vanilla 64 x 64 player layout; the female skins are drawn that way.
 */
@EventBusSubscriber(modid = ColonyNations.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class LeaderModelTypes
{
    private LeaderModelTypes()
    {
    }

    @SubscribeEvent
    public static void onClientSetup(final FMLClientSetupEvent event)
    {
        event.enqueueWork(LeaderModelTypes::registerAll);
    }

    static void registerAll()
    {
        final IModelTypeRegistry registry = IModelTypeRegistry.getInstance();
        int count = 0;
        for (final String culture : LeaderLook.CULTURES)
        {
            for (final String government : LeaderLook.GOVERNMENTS)
            {
                final String path = LeaderLook.path(culture, government);
                registry.register(new Look(ResourceLocation.fromNamespaceAndPath(LeaderLook.NAMESPACE, path), path));
                count++;
            }
        }
        ColonyNations.LOGGER.info("[colonynations] registered {} faction leader looks", count);
    }

    /** One leader look: the player-shaped model with the look's skin in the citizen's sex and skin tone. */
    static final class Look implements IModelType
    {
        private final ResourceLocation name;
        private final String path;

        Look(final ResourceLocation name, final String path)
        {
            this.name = name;
            this.path = path;
        }

        @Override
        public ResourceLocation getName()
        {
            return name;
        }

        @Override
        public ResourceLocation getTexture(final AbstractEntityCitizen citizen)
        {
            final String tone = citizen.getEntityData().get(AbstractEntityCitizen.DATA_TEXTURE_SUFFIX);
            return ResourceLocation.fromNamespaceAndPath(LeaderLook.NAMESPACE, LeaderLook.texture(path, citizen.isFemale(), tone));
        }

        @Override
        public CitizenModel<AbstractEntityCitizen> getMaleModel()
        {
            return model();
        }

        @Override
        public CitizenModel<AbstractEntityCitizen> getFemaleModel()
        {
            return model();
        }

        /** The custom-skin model; before MineColonies built it (never while rendering), the aristocrat's. */
        private static CitizenModel<AbstractEntityCitizen> model()
        {
            final IModelType custom = ModModelTypes.CUSTOM;
            if (custom != null && custom.getMaleModel() != null)
            {
                return custom.getMaleModel();
            }
            final IModelType aristocrat = IModelTypeRegistry.getInstance().getModelType(ModModelTypes.ARISTOCRAT_ID);
            return aristocrat == null ? null : aristocrat.getMaleModel();
        }
    }
}
