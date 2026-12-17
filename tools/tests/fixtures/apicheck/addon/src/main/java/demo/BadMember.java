package demo;

import com.minecolonies.api.colony.IFake;
import com.ldtteam.structurize.Thing;

class BadMember
{
    void g(IFake colony)
    {
        colony.inventedMethod();
        IFake.Kind.A.toString();
    }
}
