package com.aexm.colonynations.faction;

/**
 * One line of a faction's history (spec 02 section 1.1, "History: founding day, key events, lost and gained
 * settlements"). {@code a} and {@code b} hold ids or names depending on the type; the UI turns them into text with
 * the translation key {@code colonynations.faction.history.<type>}.
 */
public final class FactionEvent
{
    public static final String FOUNDED = "founded";
    public static final String ENDED = "ended";
    public static final String JOINED = "joined";
    public static final String LEFT = "left";
    public static final String GAINED = "gained";
    public static final String LOST = "lost";
    public static final String CAPITAL = "capital";
    /** Phase 3 (network): a settlement lost or regained its link to the capital; a road was built or cut. */
    public static final String CUT_OFF = "cut_off";
    public static final String RECONNECTED = "reconnected";
    public static final String ROAD_BUILT = "road_built";
    public static final String ROAD_CUT = "road_cut";
    /** Phase 4: new goals ({@code a} primary goal id, {@code b} secondary goal id). */
    public static final String GOAL = "goal";
    /** Phase 4: a settlement joined because the faction pursues expansion ({@code a} settlement, {@code b} goal id). */
    public static final String EXPANDED = "expanded";
    /** Phase 4: a raid (a bad incident made likelier by a raiding goal) on a weaker faction; a = its name, b = goal id. */
    public static final String RAIDED = "raided";
    /** Government Phase 2: a = the new leader's name, b = succession outcome id. */
    public static final String SUCCESSION = "succession";
    /** Government Phase 2: a = policy id, b = "adopted", "repealed" or "rejected". */
    public static final String POLICY = "policy";
    /** Government Phase 2: a = the heir's name, b = null. */
    public static final String HEIR = "heir";
    /** Government Phase 3: the council's focus changed; a = ministry, b = reason (famine, food, housing, threat, ...). */
    public static final String COUNCIL = "council";
    /** Government Phase 4: a war began (a = the enemy's name, b = casus belli id or "none"). */
    public static final String WAR = "war";
    /** Government Phase 4: a war ended (a = the enemy's name, b = peace term id). */
    public static final String PEACE = "peace";
    /** Government Phase 4: an ultimatum was met without war (a = the other faction's name, b = peace term id). */
    public static final String ULTIMATUM = "ultimatum";
    /**
     * Government Phase 6: unrest, a reform or a rising (a = the government concerned, b = {@code Reforms.Kind} id:
     * unrest, proposed, rejected, transition, reformed, abandoned, rising, faded, revolution, coup).
     */
    public static final String GOVERNMENT = "government";
    /** Government Phase 6 part 2: a government event and the answer (a = event id, b = choice id). */
    public static final String GOV_EVENT = "gov_event";

    /**
     * Government Phase 7 (design section 23): captives. a = the other faction's name ("-" for a revolt), b = "kind:count"
     * with kind ransomed, released, freed, exchanged or revolt.
     */
    public static final String CAPTIVES = "captives";

    /**
     * Government Phase 7 part 2 (design section 24): the Sultanate's institutions. a = levy, donative or revolt;
     * b = "levied:n", "skipped:0", "paid:emeralds" or "short:emeralds".
     */
    public static final String SULTANATE = "sultanate";

    /**
     * Government Phase 7 part 3c (design section 27): an institution acted. a = institution id (royal_progress,
     * council_of_ten, cattle_wealth) or "compensation"; b = the other town's or faction's name, or null.
     */
    public static final String INSTITUTION = "institution";

    /** Outposts (spec 05): an outpost was founded. a = the outpost's name, b = its parent's name. */
    public static final String OUTPOST = "outpost";

    /** Outposts Phase 5a (design 9.3): an outpost was abandoned. a = its name, b = why (abandoned, surrendered, unpaid). */
    public static final String OUTPOST_ABANDONED = "outpost_abandoned";

    /** Outposts Phase 5a (design 9.4): an outpost was chartered into a full settlement. a = its name. */
    public static final String OUTPOST_CHARTERED = "outpost_chartered";

    /**
     * Religion Phase 5a (spec 07, docs/religion/design.md section 21): the state religion. a = tradition id, b = proposed,
     * rejected, reformed, converted or abandoned.
     */
    public static final String RELIGION = "religion";

    /**
     * Spec 10 (docs/overhaul/design.md 4.2): a settlement left the faction as a Free City. a = settlement name, b = the
     * Free City's faction name.
     */
    public static final String FREE_CITY = "free_city";

    public long day;
    public String type;
    public String a;
    public String b;

    public FactionEvent()
    {
    }

    public FactionEvent(final long day, final String type, final String a, final String b)
    {
        this.day = day;
        this.type = type;
        this.a = a;
        this.b = b;
    }
}
