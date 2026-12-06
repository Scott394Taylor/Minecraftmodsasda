package com.aexm.colonynations.diplomacy;

import com.aexm.colonynations.quest.Quest;

import java.util.ArrayList;
import java.util.List;

/**
 * What one settlement thinks of one player (Scott, 2026-12-05: "the relation of the settlement to the player").
 * Plain data saved as JSON; the rules are in {@link Reputations}.
 */
public final class Reputation
{
    public String settlement;
    public String nation;
    public String player;
    public String playerName;
    /** Starting attitude; admin commands set it. */
    public double base;
    public List<OpinionModifier> modifiers = new ArrayList<>();
    public double trust = 50;
    public long lastTalkDay = -1;
    public long lastQuestDay = -1;
    public Quest quest;
    public int questsDone;
    public int questsFailed;
    /** Encounter ids used recently, newest last, so the same conversation does not come back at once. */
    public List<String> recentEncounters = new ArrayList<>();
    /** Phase 4: what the player traded with this town in person, halving every 15 days (trade/Market). */
    public double tradeVolume;
    public long tradeDay = -1;
}
