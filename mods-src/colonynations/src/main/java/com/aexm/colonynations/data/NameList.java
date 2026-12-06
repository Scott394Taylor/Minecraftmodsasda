package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/** Names for one culture (data/.../name_lists). */
public final class NameList
{
    public String id;
    public List<String> settlementPrefixes = new ArrayList<>();
    public List<String> settlementSuffixes = new ArrayList<>();
    public List<String> nationForms = new ArrayList<>();
    public List<String> leaderFirst = new ArrayList<>();
    public List<String> leaderLast = new ArrayList<>();
}
