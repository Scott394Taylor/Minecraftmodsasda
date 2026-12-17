package demo;

import com.minecolonies.api.colony.IFake;
import com.minecolonies.api.colony.IFake.Inner;
import com.minecolonies.api.colony.IFake.Kind;
import static com.minecolonies.api.colony.Consts.TICKS;

class Good
{
    int f(IFake colony)
    {
        // colony.notInComment();
        return colony.getBaseId() + colony.getName().length() + TICKS;
    }
}
