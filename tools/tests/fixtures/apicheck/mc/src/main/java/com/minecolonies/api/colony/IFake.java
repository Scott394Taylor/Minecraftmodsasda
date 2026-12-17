package com.minecolonies.api.colony;

/** Fake fixture, not MineColonies code. */
public interface IFake extends IFakeBase
{
    String getName();

    enum Kind { A, B }

    class Inner
    {
        public void run() {}
    }
}
