package com.aexm.colonynations.quest;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.TradeGoodDef;
import com.aexm.colonynations.diplomacy.Reputation;
import com.aexm.colonynations.diplomacy.Reputations;
import com.aexm.colonynations.diplomacy.Standing;
import com.aexm.colonynations.settlement.Resource;
import com.aexm.colonynations.settlement.Settlement;
import com.aexm.colonynations.settlement.Strength;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.ToIntFunction;

/**
 * Material quests (Scott, 2026-12-05: "a quest for a material").
 * <pre>
 *   Supply (Cold and better):
 *     resource = the town's neediest resource if its need is above 0.2, else drawn with weight need + 0.1
 *     good     = one of the trade goods of that resource
 *     amount   = perUnit x (1 + strength / 20), rounded up to a multiple of 8, at most 8 x perUnit
 *     reward   = ceil(basePrice x amount x (1.25 + 0.05 x standing level))   in the currency item
 *     opinion  = +10 (decays over 60 days) and +2 lasting (up to 40), trust: kept promise; due in 5 days
 *   Tribute (Unfriendly and Hostile): pay 4 + strength/5 currency (at most 64), opinion +15 (60 days) and +1
 *     lasting (only up to 0), due in 7 days.
 *   Failing (deadline passed): opinion -6 (30 days), -2 lasting, trust -5.
 *   A new quest from the same town the day after the last one ended.
 * </pre>
 * Worked example (QuestTest): a village of 10 people, average level 2 (strength 15), short of food, Neutral:
 * bread x 32 for ceil(0.25 x 32 x 1.25) = 10 emeralds.
 */
public final class Quests
{
    public static final double DONE_OPINION = 10;
    public static final int DONE_DAYS = 60;
    public static final double FAIL_OPINION = -6;
    public static final int FAIL_DAYS = 30;
    public static final double FAIL_TRUST = 5;
    public static final double TRIBUTE_OPINION = 15;
    /** Lasting reputation (base) per finished quest, per tribute (only up to 0) and per failed quest. */
    public static final double DONE_BASE = 2;
    public static final double TRIBUTE_BASE = 1;
    public static final double FAIL_BASE = -2;
    public static final String REASON_DONE = "colonynations.modifier.quest_done";
    public static final String REASON_FAILED = "colonynations.modifier.quest_failed";
    public static final String REASON_TRIBUTE = "colonynations.modifier.tribute";

    private Quests()
    {
    }

    public static boolean canOffer(final Reputation r, final long day)
    {
        return r.quest == null && (r.lastQuestDay < 0 || day > r.lastQuestDay);
    }

    /** A new quest for this town and standing, or null if the town has nothing to ask (no trade goods loaded). */
    public static Quest offer(final Content content, final Settlement s, final Standing standing, final long day,
                              final SplittableRandom rng, final String currencyItem)
    {
        return offer(content, s, standing, day, rng, currencyItem, item -> 64);
    }

    /**
     * As above; {@code maxStack} gives an item's stack size, and the amount is capped at 4 stacks so that a cake or
     * a honey bottle quest still fits in an inventory (cake: at most 4).
     */
    public static Quest offer(final Content content, final Settlement s, final Standing standing, final long day,
                              final SplittableRandom rng, final String currencyItem, final ToIntFunction<String> maxStack)
    {
        final int strength = Strength.of(s);
        final Quest q = new Quest();
        q.issuedDay = day;
        if (standing.level() <= -2)
        {
            q.kind = Quest.Kind.TRIBUTE;
            q.item = currencyItem;
            q.amount = Math.min(64, 4 + strength / 5);
            q.reward = 0;
            q.opinion = TRIBUTE_OPINION;
            q.dueDay = day + 7;
            return q;
        }
        final Resource resource = pickResource(s, rng);
        final List<TradeGoodDef> goods = new ArrayList<>();
        for (final TradeGoodDef g : content.tradeGoods.values())
        {
            if (resource.id().equals(g.resource) && g.item != null)
            {
                goods.add(g);
            }
        }
        if (goods.isEmpty())
        {
            return null;
        }
        goods.sort((a, b) -> a.item.compareTo(b.item));
        final TradeGoodDef good = goods.get(rng.nextInt(goods.size()));
        final int per = Math.max(1, good.perUnit);
        final int raw = (int) Math.ceil(per * (1 + strength / 20.0));
        q.kind = Quest.Kind.SUPPLY;
        q.item = good.item;
        q.resource = resource.id();
        q.perUnit = per;
        q.amount = Math.min(per * 8, Math.max(8, (int) Math.ceil(raw / 8.0) * 8));
        q.amount = Math.max(1, Math.min(q.amount, 4 * Math.max(1, maxStack.applyAsInt(good.item))));
        q.reward = (int) Math.ceil(good.basePrice * q.amount * (1.25 + 0.05 * standing.level()) - 1e-9);
        q.opinion = DONE_OPINION;
        q.dueDay = day + 5;
        return q;
    }

    static Resource pickResource(final Settlement s, final SplittableRandom rng)
    {
        Resource best = null;
        double bestNeed = 0.2;
        for (final Resource r : Resource.values())
        {
            if (s.need(r) > bestNeed)
            {
                best = r;
                bestNeed = s.need(r);
            }
        }
        if (best != null)
        {
            return best;
        }
        double total = 0;
        for (final Resource r : Resource.values())
        {
            total += s.need(r) + 0.1;
        }
        double roll = rng.nextDouble() * total;
        for (final Resource r : Resource.values())
        {
            roll -= s.need(r) + 0.1;
            if (roll <= 0)
            {
                return r;
            }
        }
        return Resource.FOOD;
    }

    /** The player handed everything over. Adds the goods to the town's stock. */
    public static void complete(final Reputation r, final Settlement s, final long day)
    {
        final Quest q = r.quest;
        if (q == null)
        {
            return;
        }
        if (q.kind == Quest.Kind.TRIBUTE)
        {
            Reputations.add(r, REASON_TRIBUTE, q.opinion, DONE_DAYS, day);
            Reputations.shiftBase(r, TRIBUTE_BASE, 0);
        }
        else
        {
            Reputations.add(r, REASON_DONE, q.opinion, DONE_DAYS, day);
            Reputations.kept(r);
            Reputations.shiftBase(r, DONE_BASE, Reputations.BASE_CAP);
            final Resource res = Resource.byId(q.resource);
            if (res != null && s != null)
            {
                s.setStock(res, s.stock(res) + (double) q.amount / Math.max(1, q.perUnit));
            }
        }
        r.questsDone++;
        r.quest = null;
        r.lastQuestDay = day;
    }

    /** Deadline passed. Returns true if the quest failed now. */
    public static boolean expire(final Reputation r, final long day)
    {
        if (r.quest == null || day < r.quest.dueDay)
        {
            return false;
        }
        Reputations.add(r, REASON_FAILED, FAIL_OPINION, FAIL_DAYS, day);
        Reputations.broken(r, FAIL_TRUST);
        Reputations.shiftBase(r, FAIL_BASE, Reputations.BASE_CAP);
        r.questsFailed++;
        r.quest = null;
        r.lastQuestDay = day;
        return true;
    }
}
