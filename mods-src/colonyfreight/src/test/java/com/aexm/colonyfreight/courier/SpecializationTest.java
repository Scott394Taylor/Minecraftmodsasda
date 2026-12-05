package com.aexm.colonyfreight.courier;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The Dispatch tab's role button cycles through the roles a player can pick and skips Stocker / Depot Keeper. */
class SpecializationTest
{
    @Test
    void roleButtonCyclesSelectableRoles()
    {
        assertEquals(Specialization.RUNNER, Specialization.GENERALIST.nextSelectable());
        assertEquals(Specialization.HAULER, Specialization.RUNNER.nextSelectable());
        assertEquals(Specialization.COLLECTOR, Specialization.HAULER.nextSelectable());
        assertEquals(Specialization.GENERALIST, Specialization.COLLECTOR.nextSelectable());
        assertEquals(Specialization.GENERALIST, Specialization.STOCKER.nextSelectable());
    }

    @Test
    void parseUsesRoleKeys()
    {
        for (final Specialization s : Specialization.values())
        {
            assertEquals(s, Specialization.parse(s.key()));
        }
        assertNull(Specialization.parse("courier_lodge"));
    }
}
