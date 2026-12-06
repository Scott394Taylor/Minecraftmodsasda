package com.aexm.colonynations.power;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Raw inputs of the Power Index (docs/power/design.md section 2): per faction, one number per {@link Key}. Each key is
 * normalized 0..100 across all factions by {@link PowerIndex}; the allies input is not given here but computed there
 * from {@link Link}s, because it needs the other factions' pillars.
 */
public final class PowerInputs
{
    private PowerInputs()
    {
    }

    /** One input: its pillar, whether it is latent (what the faction could field) or mobilized (what it fields now). */
    public record Key(Pillar pillar, boolean latent, String id)
    {
        public String name()
        {
            return pillar.id() + "." + (latent ? "latent" : "mobilized") + "." + id;
        }

        public static Key parse(final String name)
        {
            final String[] p = name.split("\\.", 3);
            if (p.length != 3 || Pillar.byId(p[0]) == null)
            {
                return null;
            }
            return new Key(Pillar.byId(p[0]), "latent".equals(p[1]), p[2]);
        }
    }

    public static final Key LEVY = new Key(Pillar.MILITARY, true, "levy");
    public static final Key HOST = new Key(Pillar.MILITARY, false, "host");
    public static final Key INFLUENCE = new Key(Pillar.DIPLOMACY, true, "influence");
    public static final Key TRUST = new Key(Pillar.DIPLOMACY, true, "trust");
    public static final Key ALLIES = new Key(Pillar.DIPLOMACY, false, "allies");
    public static final Key POPULATION = new Key(Pillar.ECONOMICS, true, "population");
    public static final Key TERRITORY = new Key(Pillar.ECONOMICS, true, "territory");
    public static final Key CONNECTIVITY = new Key(Pillar.ECONOMICS, true, "connectivity");
    public static final Key FUNDS = new Key(Pillar.ECONOMICS, false, "funds");
    public static final Key INCOME = new Key(Pillar.ECONOMICS, false, "income");
    public static final Key PRODUCTION = new Key(Pillar.ECONOMICS, false, "production");
    public static final Key TRADE = new Key(Pillar.ECONOMICS, false, "trade");

    /** All raw inputs of one faction. */
    public static final class Faction
    {
        public final String id;
        public final Map<Key, Double> values = new LinkedHashMap<>();

        public Faction(final String id)
        {
            this.id = id;
        }

        public Faction put(final Key key, final double value)
        {
            values.put(key, Double.isFinite(value) ? value : 0.0);
            return this;
        }

        public double get(final Key key)
        {
            return values.getOrDefault(key, 0.0);
        }
    }

    /** Treaty strength between two factions (the strongest treaty in force between them, 0..1). */
    public record Link(String a, String b, double weight)
    {
    }

    /**
     * Another mod's input (spec 04 Public API "register pillar input providers"), added as one more key of its pillar
     * and half. Called once per faction each dawn on the server thread; a provider that throws counts 0 for that faction.
     */
    public interface Provider
    {
        /** Short id, unique per provider (the key becomes {@code <pillar>.<latent|mobilized>.ext_<id>}). */
        String id();

        Pillar pillar();

        boolean latent();

        double value(String factionId);
    }
}
