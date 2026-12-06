package com.aexm.colonyrelations.core;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Spec section 2: children can never be in a romantic pair, whatever the settings. */
class RomanceGateTest
{
    private static final boolean[] BOOLS = {false, true};

    @Test
    void childrenNeverPassWhateverTheSettings()
    {
        final RomanceGate.Party[] adults = {RomanceGate.Party.ofPlayer(), RomanceGate.Party.ofCitizen(false, true), RomanceGate.Party.ofCitizen(false, false)};
        final RomanceGate.Party[] children = {RomanceGate.Party.ofCitizen(true, true), RomanceGate.Party.ofCitizen(true, false)};
        for (final boolean romance : BOOLS)
        {
            for (final boolean player : BOOLS)
            {
                for (final RomanceGate.Pool pool : RomanceGate.Pool.values())
                {
                    final RomanceGate.Settings s = new RomanceGate.Settings(romance, player, pool);
                    for (final boolean related : BOOLS)
                    {
                        for (final RomanceGate.Party child : children)
                        {
                            for (final RomanceGate.Party other : adults)
                            {
                                assertFalse(RomanceGate.canRomance(child, other, related, s));
                                assertFalse(RomanceGate.canRomance(other, child, related, s));
                            }
                            for (final RomanceGate.Party other : children)
                            {
                                assertFalse(RomanceGate.canRomance(child, other, related, s));
                            }
                        }
                    }
                }
            }
        }
    }

    /** Colony Nations' war captives (its spec 01 section 1.5): an unfree citizen never passes, whatever the settings. */
    @Test
    void unfreeCitizensNeverPassWhateverTheSettings()
    {
        final RomanceGate.Party[] free = {RomanceGate.Party.ofPlayer(), RomanceGate.Party.ofCitizen(false, true), RomanceGate.Party.ofCitizen(false, false)};
        final RomanceGate.Party[] unfree = {RomanceGate.Party.ofCitizen(false, true, true), RomanceGate.Party.ofCitizen(false, false, true)};
        for (final boolean romance : BOOLS)
        {
            for (final boolean player : BOOLS)
            {
                for (final RomanceGate.Pool pool : RomanceGate.Pool.values())
                {
                    final RomanceGate.Settings s = new RomanceGate.Settings(romance, player, pool);
                    for (final RomanceGate.Party captive : unfree)
                    {
                        for (final RomanceGate.Party other : free)
                        {
                            assertFalse(RomanceGate.canRomance(captive, other, false, s));
                            assertFalse(RomanceGate.canRomance(other, captive, false, s));
                        }
                        for (final RomanceGate.Party other : unfree)
                        {
                            assertFalse(RomanceGate.canRomance(captive, other, false, s));
                        }
                    }
                }
            }
        }
        // The same two adults pass once neither is unfree.
        assertTrue(RomanceGate.canRomance(RomanceGate.Party.ofCitizen(false, true, false), RomanceGate.Party.ofCitizen(false, false, false), false,
            RomanceGate.Settings.DEFAULT));
    }

    @Test
    void adultCitizensCanRomanceUnlessRelatedOrDisabled()
    {
        final RomanceGate.Party a = RomanceGate.Party.ofCitizen(false, true);
        final RomanceGate.Party b = RomanceGate.Party.ofCitizen(false, false);
        assertTrue(RomanceGate.canRomance(a, b, false, RomanceGate.Settings.DEFAULT));
        assertFalse(RomanceGate.canRomance(a, b, true, RomanceGate.Settings.DEFAULT));
        assertFalse(RomanceGate.canRomance(a, b, false, new RomanceGate.Settings(false, true, RomanceGate.Pool.ADULT_ANY)));
    }

    @Test
    void playerPoolAndSwitch()
    {
        final RomanceGate.Party p = RomanceGate.Party.ofPlayer();
        final RomanceGate.Party woman = RomanceGate.Party.ofCitizen(false, true);
        final RomanceGate.Party man = RomanceGate.Party.ofCitizen(false, false);
        assertTrue(RomanceGate.canRomance(p, woman, false, RomanceGate.Settings.DEFAULT));
        assertFalse(RomanceGate.canRomance(p, man, false, RomanceGate.Settings.DEFAULT));
        final RomanceGate.Settings male = new RomanceGate.Settings(true, true, RomanceGate.Pool.ADULT_MALE);
        assertTrue(RomanceGate.canRomance(man, p, false, male));
        assertFalse(RomanceGate.canRomance(woman, p, false, male));
        final RomanceGate.Settings any = new RomanceGate.Settings(true, true, RomanceGate.Pool.ADULT_ANY);
        assertTrue(RomanceGate.canRomance(p, man, false, any));
        assertTrue(RomanceGate.canRomance(p, woman, false, any));
        assertFalse(RomanceGate.canRomance(p, woman, false, new RomanceGate.Settings(true, false, RomanceGate.Pool.ADULT_ANY)));
        assertFalse(RomanceGate.canRomance(p, RomanceGate.Party.ofPlayer(), false, any));
    }
}
