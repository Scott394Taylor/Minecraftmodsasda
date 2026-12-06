package com.aexm.colonyrelations.core.life;

import java.util.List;

/** The colony as the life-path rules see it; built from MineColonies data in game and from fixtures in tests. */
public interface LifeView
{
    /** One citizen. {@code work} and {@code home} are any stable keys (building positions in game), or null. */
    record Person(int id, boolean child, boolean female, String work, String home)
    {
    }

    List<Person> people();

    /** Parent, child or sibling, in either direction. */
    boolean related(int a, int b);
}
