package com.aexm.colonynations.persist;

import com.aexm.colonynations.quest.Quest;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Short-lived player actions that used to live only in memory and were lost on save and reload (single-player audit
 * SP-4, docs/ledger/single-player-audit.md finding F6; R-O68): war captures under way, open conversations with AI
 * townspeople and a pending outpost "Abandon". Saved with the world as {@link WorldState#pending}; times are game time
 * (overworld ticks), which stands still while the game is closed. Record version 1; the schema stays 2 (an additive
 * field, as {@link WorldState#outposts}).
 */
public final class PendingRecord
{
    public int version = 1;
    /** Captures under way (Government design 20.3), by town (settlement) id. */
    public Map<String, Capture> captures = new LinkedHashMap<>();
    /** Open conversations (core/TalkService), by player UUID. */
    public Map<String, Talk> talks = new LinkedHashMap<>();
    /** A pending outpost "Abandon" waiting for "Confirm" (Outposts design 9.3), by player UUID. */
    public Map<String, Abandon> abandons = new LinkedHashMap<>();

    /** Replaces missing maps (an older save, or a hand-edited file). */
    public void normalize()
    {
        if (captures == null) captures = new LinkedHashMap<>();
        if (talks == null) talks = new LinkedHashMap<>();
        if (abandons == null) abandons = new LinkedHashMap<>();
        captures.values().removeIf(c -> c == null || c.town == null || c.war == null || c.faction == null);
        talks.values().removeIf(t -> t == null || t.settlement == null);
        abandons.values().removeIf(a -> a == null || a.outpost == null);
    }

    /** A capture under way: the town, the war, the player's faction taking it and the seconds held so far. */
    public static final class Capture
    {
        public String town;
        public String war;
        public String faction;
        public double held;

        public Capture()
        {
        }

        public Capture(final String town, final String war, final String faction)
        {
            this.town = town;
            this.war = war;
            this.faction = faction;
        }
    }

    /**
     * An open conversation: its click token, the town, where it started (block), the game time it expires, the
     * encounter shown and a quest on offer.
     */
    public static final class Talk
    {
        public int token;
        public String settlement;
        public int x;
        public int y;
        public int z;
        public long expires;
        public String encounter;
        public Quest offer;

        public Talk()
        {
        }

        public Talk(final int token, final String settlement, final int x, final int y, final int z, final long expires)
        {
            this.token = token;
            this.settlement = settlement;
            this.x = x;
            this.y = y;
            this.z = z;
            this.expires = expires;
        }
    }

    /** A pending "Abandon": the outpost and the game time until which "Confirm" is accepted. */
    public static final class Abandon
    {
        public String outpost;
        public long until;

        public Abandon()
        {
        }

        public Abandon(final String outpost, final long until)
        {
            this.outpost = outpost;
            this.until = until;
        }
    }
}
