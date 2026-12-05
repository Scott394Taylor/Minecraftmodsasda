package com.aexm.colonyminds.data;

import com.aexm.colonyminds.autonomy.AutonomyLevel;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;

/**
 * Per-colony settings, edited by players with MineColonies' {@code Action.MANAGE_HUTS} permission.
 *
 * @param autonomy              ADVISORY, REQUEST or AUTONOMOUS.
 * @param autoBuildingTypes     building registry ids citizens may upgrade on their own (AUTONOMOUS only).
 * @param maxAutoLevel          highest level an autonomous upgrade may reach.
 * @param maxAutoUpgradesPer7Days budget: autonomous upgrades per 7 Minecraft days.
 * @param textDisplay           any of "chat", "bubble", "log".
 */
public record ColonySettings(AutonomyLevel autonomy, List<String> autoBuildingTypes, int maxAutoLevel, int maxAutoUpgradesPer7Days, List<String> textDisplay)
{
    public static final ColonySettings DEFAULT = new ColonySettings(AutonomyLevel.REQUEST, List.of(), 3, 1, List.of("log", "bubble"));

    public static final Codec<ColonySettings> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.xmap(AutonomyLevel::valueOf, AutonomyLevel::name).fieldOf("autonomy").forGetter(ColonySettings::autonomy),
        Codec.STRING.listOf().fieldOf("auto_types").forGetter(ColonySettings::autoBuildingTypes),
        Codec.INT.fieldOf("max_auto_level").forGetter(ColonySettings::maxAutoLevel),
        Codec.INT.fieldOf("max_auto_per_7_days").forGetter(ColonySettings::maxAutoUpgradesPer7Days),
        Codec.STRING.listOf().fieldOf("text_display").forGetter(ColonySettings::textDisplay)
    ).apply(i, ColonySettings::new));
}
