package com.aexm.colonynations.sim;

import com.aexm.colonynations.settlement.SettlementTier;

import java.util.ArrayList;
import java.util.List;

/** What happened to one settlement in one simulated day, for events, the ledger and the soak test. */
public final class DayReport
{
    public SettlementTier tierBefore;
    public SettlementTier tierAfter;
    public int populationBefore;
    public int populationAfter;
    public String completedBuilding;
    public int completedLevel;
    public String startedBuilding;
    public boolean famine;
    public boolean abandoned;
    public final List<String> notes = new ArrayList<>();

    public boolean tierChanged()
    {
        return tierBefore != tierAfter;
    }
}
