package com.aexm.colonyminds.data;

import net.minecraft.network.chat.Component;
import com.aexm.colonyminds.autonomy.Need;
import com.aexm.colonyminds.autonomy.Trait;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything Colony Minds knows about one citizen. Saved in {@link ColonyMindsSavedData}, never in MineColonies' NBT.
 */
public final class CitizenMind
{
    public static final int MAX_DECISIONS = 20;
    public static final int MAX_LOG_LINES = 20;

    public enum Goal
    {
        NONE, MASTER_CRAFT, BETTER_HOME, CLOSE_FRIENDS, LEAD_WORKPLACE, QUIET_LIFE
    }

    /**
     * One explained decision (docs B5).
     *
     * @param gameTime   when.
     * @param type       e.g. "activity", "job_change", "upgrade".
     * @param outcome    e.g. "visit_friend", "requested", "approved".
     * @param reasonKey  translation key.
     * @param reasonArgs plain-text arguments for the key.
     * @param score      utility or decision score.
     */
    public record DecisionRecord(long gameTime, String type, String outcome, String reasonKey, List<String> reasonArgs, float score)
    {
        public static final Codec<DecisionRecord> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("t").forGetter(DecisionRecord::gameTime),
            Codec.STRING.fieldOf("type").forGetter(DecisionRecord::type),
            Codec.STRING.fieldOf("outcome").forGetter(DecisionRecord::outcome),
            Codec.STRING.fieldOf("reason").forGetter(DecisionRecord::reasonKey),
            Codec.STRING.listOf().fieldOf("args").forGetter(DecisionRecord::reasonArgs),
            Codec.FLOAT.fieldOf("score").forGetter(DecisionRecord::score)
        ).apply(i, DecisionRecord::new));
    }

    public final Map<Trait, Float> traits = new EnumMap<>(Trait.class);
    public final Map<String, Float> jobAffinity = new HashMap<>();
    public Goal goal = Goal.NONE;
    public final Map<Need, Float> needs = new EnumMap<>(Need.class);
    public final Deque<DecisionRecord> decisions = new ArrayDeque<>();
    /** Translation keys of recent lines (saved), shown as a fallback when {@link #recentLog} is empty after a restart. */
    public final Deque<String> recentLines = new ArrayDeque<>();
    /** Fully resolved recent lines for the Mind tab. Memory only: not saved, so it is empty after a restart. */
    public final transient Deque<Component> recentLog = new ArrayDeque<>();
    public long lastSocialTick;
    public boolean wasChild;

    public void addDecision(final DecisionRecord record)
    {
        decisions.addLast(record);
        while (decisions.size() > MAX_DECISIONS)
        {
            decisions.removeFirst();
        }
    }

    public static final Codec<CitizenMind> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.unboundedMap(Codec.STRING.xmap(Trait::valueOf, Trait::name), Codec.FLOAT).fieldOf("traits").forGetter(m -> m.traits),
        Codec.unboundedMap(Codec.STRING, Codec.FLOAT).fieldOf("affinity").forGetter(m -> m.jobAffinity),
        Codec.STRING.xmap(Goal::valueOf, Goal::name).fieldOf("goal").forGetter(m -> m.goal),
        Codec.unboundedMap(Codec.STRING.xmap(Need::valueOf, Need::name), Codec.FLOAT).fieldOf("needs").forGetter(m -> m.needs),
        DecisionRecord.CODEC.listOf().fieldOf("decisions").forGetter(m -> new ArrayList<>(m.decisions)),
        Codec.STRING.listOf().fieldOf("lines").forGetter(m -> new ArrayList<>(m.recentLines)),
        Codec.LONG.fieldOf("social").forGetter(m -> m.lastSocialTick),
        Codec.BOOL.fieldOf("child").forGetter(m -> m.wasChild)
    ).apply(i, (traits, affinity, goal, needs, decisions, lines, social, child) -> {
        final CitizenMind m = new CitizenMind();
        m.traits.putAll(traits);
        m.jobAffinity.putAll(affinity);
        m.goal = goal;
        m.needs.putAll(needs);
        m.decisions.addAll(decisions);
        m.recentLines.addAll(lines);
        m.lastSocialTick = social;
        m.wasChild = child;
        return m;
    }));
}
