package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/** Buildings a new settlement starts with, per starting tier (data/.../settlement_templates). */
public final class SettlementTemplate
{
    public String tier;
    public int population = 4;
    public List<Entry> buildings = new ArrayList<>();

    public static final class Entry
    {
        public String type;
        public int level = 1;
        public int count = 1;
    }
}
