package com.aexm.colonyrelations.content;

import com.aexm.colonyrelations.api.Trait;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

import java.util.Collection;
import java.util.List;

/**
 * {@code data/<ns>/gift_tastes/<name>.json}: which items a trait loves, likes or dislikes (spec section 4 "gift bias").
 * Entries are item ids or {@code #tag} ids. {@code "trait": "default"} applies to everyone.
 */
public record GiftTaste(String trait, List<String> loved, List<String> liked, List<String> disliked)
{
    public enum Taste
    {
        LOVED(8, "gift_loved"),
        LIKED(4, "gift_liked"),
        NEUTRAL(1, "gift_liked"),
        DISLIKED(-4, "gift_disliked");

        /** Base affinity change (spec section 6). */
        public final int affinity;
        /** Dialogue context for the reply. */
        public final String context;

        Taste(final int affinity, final String context)
        {
            this.affinity = affinity;
            this.context = context;
        }
    }

    public static final Codec<GiftTaste> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("trait").forGetter(GiftTaste::trait),
        Codec.STRING.listOf().optionalFieldOf("loved", List.of()).forGetter(GiftTaste::loved),
        Codec.STRING.listOf().optionalFieldOf("liked", List.of()).forGetter(GiftTaste::liked),
        Codec.STRING.listOf().optionalFieldOf("disliked", List.of()).forGetter(GiftTaste::disliked)
    ).apply(i, GiftTaste::new));

    /**
     * How a citizen with these traits feels about the item. Loved by any trait wins; then liked by any trait (a trait
     * that likes it outweighs one that dislikes it); then disliked; otherwise neutral.
     */
    public static Taste tasteOf(final Collection<Trait> traits, final ItemStack stack)
    {
        boolean liked = false;
        boolean disliked = false;
        for (final GiftTaste taste : DataLoader.GIFT_TASTES.entries().values())
        {
            final Trait t = Trait.byId(taste.trait());
            if (!"default".equals(taste.trait()) && (t == null || !traits.contains(t)))
            {
                continue;
            }
            if (matches(taste.loved(), stack))
            {
                return Taste.LOVED;
            }
            liked |= matches(taste.liked(), stack);
            disliked |= matches(taste.disliked(), stack);
        }
        if (liked)
        {
            return Taste.LIKED;
        }
        return disliked ? Taste.DISLIKED : Taste.NEUTRAL;
    }

    private static boolean matches(final List<String> entries, final ItemStack stack)
    {
        for (final String entry : entries)
        {
            if (entry.startsWith("#"))
            {
                final ResourceLocation tag = ResourceLocation.tryParse(entry.substring(1));
                if (tag != null && stack.is(TagKey.create(Registries.ITEM, tag)))
                {
                    return true;
                }
            }
            else
            {
                final ResourceLocation id = ResourceLocation.tryParse(entry);
                if (id != null && id.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())))
                {
                    return true;
                }
            }
        }
        return false;
    }
}
