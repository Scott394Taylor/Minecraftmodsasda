package com.aexm.colonynations.core;

import com.aexm.colonynations.nation.Nation;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Each AI nation owns its colonies through one NeoForge FakePlayer (docs/00-ground-truth.md item 1:
 * {@code IColonyManager#createColony} needs a Player and casts it to ServerPlayer; FakePlayer extends ServerPlayer).
 * The UUID is derived from the nation id, so it is stable across restarts and never collides with a real account
 * (name-based v3 UUID; Mojang accounts use v4).
 */
public final class FakeOwners
{
    private static final String PREFIX = "colonynations:";

    private FakeOwners()
    {
    }

    public static UUID uuid(final String nationId)
    {
        return UUID.nameUUIDFromBytes((PREFIX + nationId).getBytes(StandardCharsets.UTF_8));
    }

    /** Profile names are limited to 16 characters and a plain character set. */
    static String profileName(final Nation nation)
    {
        final String base = nation.name == null ? nation.id : nation.name;
        final String clean = base.replaceAll("[^A-Za-z0-9_]", "");
        final String name = clean.isEmpty() ? "Nation" + nation.id : clean;
        return name.length() > 16 ? name.substring(0, 16) : name;
    }

    public static FakePlayer get(final ServerLevel level, final Nation nation)
    {
        return FakePlayerFactory.get(level, new GameProfile(uuid(nation.id), profileName(nation)));
    }
}
