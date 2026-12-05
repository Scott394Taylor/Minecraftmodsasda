package com.aexm.colonyfreight.dispatch;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DispatcherProfileTest
{
    @Test
    void docsWorkedExamples()
    {
        assertEquals(new DispatcherProfile(182, 3, 12), DispatcherProfile.fromSkills(12, 8));
        assertEquals(new DispatcherProfile(110, 7, 28), DispatcherProfile.fromSkills(60, 40));
    }

    @Test
    void clampsToRange()
    {
        assertEquals(200, DispatcherProfile.fromSkills(0, 0).intervalTicks());
        assertEquals(22, DispatcherProfile.fromSkills(99, 99).intervalTicks());
        assertEquals(22, DispatcherProfile.fromSkills(500, 500).intervalTicks());
        assertEquals(11, DispatcherProfile.fromSkills(99, 99).managedCouriers());
    }
}
