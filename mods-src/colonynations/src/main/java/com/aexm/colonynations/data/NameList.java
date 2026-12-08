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
    /** The leaderFirst names that are women's names; the others are men's (capitals design 15.27). */
    public List<String> leaderFemale = new ArrayList<>();
}
