/**
 * Factions module 04, Balance of Power (spec {@code docs/specs/factions/04_Balance_of_Power_Prompt.md};
 * {@code docs/power/design.md}). Pure: no Minecraft classes, so every formula is unit tested. The server side is
 * {@code core/PowerService} (reads MineColonies guards, runs {@link com.aexm.colonynations.power.PowerDay} each dawn).
 * <p>
 * Spec package map: {@code power} = this package; {@code perception}, {@code threat}, {@code strategy} = later phases;
 * {@code api} = {@code api/INationsApi} and {@code api/event}; {@code ui} = {@code core/FactionPanelService};
 * {@code net} = the panel's existing payloads; {@code data} = {@code data/BopWeightsDef}; {@code config} =
 * {@code config/NationsConfig} section {@code power}; {@code command} = {@code command/PowerCommands}.
 */
package com.aexm.colonynations.power;
