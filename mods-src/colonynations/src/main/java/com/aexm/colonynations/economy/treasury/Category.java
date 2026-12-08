package com.aexm.colonynations.economy.treasury;

import java.util.Locale;

/**
 * What a transfer was for (docs/economy/design.md section 2.3). The category names the purpose; whether money was
 * created or destroyed is told by the other side being {@link Account#WORLD}, not by the category.
 */
public enum Category
{
    /** Emeralds mined in emerald country (Phase 4b). */
    MINED,
    /** Coin struck by a Mint (Phase 4a). */
    MINTED,
    /** A town purse's daily refill (design 4.3, until Phase 4a). */
    TOWN_INCOME,
    /** Spot trade and contracts, with players or between AI sides. */
    TRADE,
    /** Quest rewards and tribute quests. */
    QUEST,
    /** Event payments to and from players. */
    EVENT,
    TAX,
    WAGES,
    TRIBUTE,
    REPARATIONS,
    RANSOM,
    GIFT,
    PROJECT,
    CHARTER,
    MERCENARIES,
    BRIBE,
    /** Feud compensation between factions (Government institutions). */
    COMPENSATION,
    /** Founding and running outposts (spec 05). */
    OUTPOST,
    /** Armament, council and core-building upkeep (spec 2.2 sinks). */
    UPKEEP,
    CONSTRUCTION,
    /** Hired companies (Merchant Republic). */
    COMPANIES,
    /** Janissary pay, donative and arrears (Sultanate). */
    JANISSARIES,
    /** Arrears paid off at dawn. */
    ARREARS,
    /** Household money lost or hoarded (design 4.1, Phase 4a). */
    ATTRITION,
    /** Arrears older than the write-off limit (design 2.7). */
    WRITTEN_OFF,
    /** Plunder: an intercepted caravan's emeralds. */
    PLUNDER,
    /** Admin commands. */
    ADMIN,
    OTHER,
    /** Tithes, alms, zakat, temple dues and offerings (spec 07 Religion Phase 2b). Saved by id, so it sits after OTHER. */
    RELIGION,
    /** Chunks bought next to a settlement's border (spec 10 design 2.3). Saved by id, so it sits after RELIGION. */
    LAND;

    public String id()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Category of(final String id)
    {
        if (id == null)
        {
            return null;
        }
        for (final Category c : values())
        {
            if (c.id().equals(id))
            {
                return c;
            }
        }
        return null;
    }
}
