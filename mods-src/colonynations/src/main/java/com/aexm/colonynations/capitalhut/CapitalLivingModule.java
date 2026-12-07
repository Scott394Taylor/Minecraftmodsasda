package com.aexm.colonynations.capitalhut;

import com.aexm.colonynations.capital.CapitalHuts;
import com.minecolonies.core.colony.buildings.modules.LivingBuildingModule;

/**
 * Housing in the Palace and the Envoy Hall (capitals design 5.2, 6.1, 15.10): MineColonies' own living module with the
 * number of residents of {@link CapitalHuts#beds} (Palace 2 x L, Envoy Hall L), as the Tavern's
 * {@code TavernLivingBuildingModule} changes only {@code getModuleMax} ({@code TavernLivingBuildingModule.java:15-18}).
 * MineColonies counts it in the colony's citizen cap ({@code CitizenManager#calculateMaxCitizens},
 * {@code CitizenManager.java:418-453}) and its auto-housing fills it ({@code LivingBuildingModule#onColonyTick}).
 * The building also carries the {@code BED} module, or sleeping residents would find no beds (R-C3).
 */
public class CapitalLivingModule extends LivingBuildingModule
{
    private final String hut;

    public CapitalLivingModule(final String hut)
    {
        this.hut = hut;
    }

    @Override
    public int getModuleMax()
    {
        return CapitalHuts.beds(hut, building.getBuildingLevel());
    }
}
