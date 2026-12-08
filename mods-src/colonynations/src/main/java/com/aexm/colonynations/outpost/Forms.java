package com.aexm.colonynations.outpost;

import com.aexm.colonynations.data.Content;
import com.aexm.colonynations.data.OutpostFormDef;
import com.aexm.colonynations.data.OutpostRulesDef;
import com.aexm.colonynations.util.MathUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Outposts Phase 5b (spec 05 section 2 and s5; docs/outposts/design.md 12.1 and 13): the codex of a government's outpost
 * form, as lines the server turns into rows (Government page "Outposts", Outpost window). Each line is a lang key with
 * its arguments; the form's name, fit, sources and note come from Historical Basis section 18, the effect lines are game
 * effects and say so.
 */
public final class Forms
{
    private Forms()
    {
    }

    /** One codex line: a lang key, its arguments (lang keys themselves when {@code argsAreKeys}), shown as a warning or not. */
    public record Line(String key, List<String> args, boolean argsAreKeys, boolean warn)
    {
        static Line plain(final String key, final String... args)
        {
            return new Line(key, List.of(args), false, false);
        }
    }

    public static final String HEADER = "colonynations.outpost.form.header";

    /** The source labels of a form, "O1, O3, O4" (Historical Basis section 18), or "" when it cites none. */
    public static String sources(final OutpostFormDef f)
    {
        final List<String> out = new ArrayList<>();
        for (final String b : f.basis)
        {
            final int sp = b.indexOf(' ');
            out.add(sp < 0 ? b : b.substring(sp + 1));
        }
        return String.join(", ", out);
    }

    /**
     * The codex lines for {@code government} (null or unknown: the generic game form): form and fit, sources, the note
     * (only for a government with its own form file), a warning when it allows no outposts, then one line per game effect
     * (or "none").
     */
    public static List<Line> codex(final Content content, final String government)
    {
        final OutpostFormDef f = content.outpostForm(government);
        final OutpostRulesDef rules = content.outpostRules();
        final List<Line> out = new ArrayList<>();
        out.add(new Line("colonynations.outpost.form.line",
            List.of("colonynations.outpost.form." + f.form, "colonynations.outpost.fit." + f.fit), true, false));
        final String src = sources(f);
        out.add(src.isEmpty() ? Line.plain("colonynations.outpost.form.sources_none") : Line.plain("colonynations.outpost.form.sources", src));
        if (government != null && content.outpostForms.containsKey(government))
        {
            out.add(Line.plain("colonynations.outpost.form." + government + ".note"));
        }
        if (!f.allowsOutposts)
        {
            out.add(new Line("colonynations.outpost.form.not_allowed", List.of(), false, true));
        }
        final int before = out.size();
        for (final String b : f.buildings)
        {
            out.add(Line.plain("colonynations.outpost.form.effect.building." + b));
        }
        final OutpostFormDef.Bonus x = f.bonus;
        if (x.garrison != 1.0)
        {
            out.add(Line.plain("colonynations.outpost.form.effect.garrison", num(x.garrison)));
        }
        if (x.sendCap > 0)
        {
            out.add(Line.plain("colonynations.outpost.form.effect.sendCap", num(x.sendCap), num(rules.supply.sendCap)));
        }
        if (x.link != 1.0)
        {
            out.add(Line.plain("colonynations.outpost.form.effect.link", num(x.link)));
        }
        if (x.coastal)
        {
            out.add(Line.plain("colonynations.outpost.form.effect.coastal", num(rules.sites.inlandFactor)));
        }
        if (x.staging != 1.0)
        {
            out.add(Line.plain("colonynations.outpost.form.effect.staging", num(rules.effects.stagingChunks * x.staging),
                num(rules.effects.stagingChunks)));
        }
        if (out.size() == before)
        {
            out.add(Line.plain("colonynations.outpost.form.effect.none"));
        }
        return out;
    }

    /** A number as the codex shows it: up to 2 decimals, no trailing zeros. */
    static String num(final double v)
    {
        final double r = MathUtil.round2(v);
        return r == Math.rint(r) ? String.valueOf((long) r) : String.valueOf(r);
    }
}
