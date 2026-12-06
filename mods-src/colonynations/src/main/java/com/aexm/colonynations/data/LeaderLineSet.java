package com.aexm.colonynations.data;

import java.util.ArrayList;
import java.util.List;

/**
 * Leader dialogue lines (data/.../leader_lines; spec 01 section 5.3; docs/government/design.md section 17): one file
 * per government type ({@code government} set) and one per leader trait ({@code trait} set, the trait-flavoured
 * variants). The text is in the lang file under {@code colonynations.leader_line.<file id>.<line id>}.
 * <p>
 * A line that names a government's institution lists it in {@code institutions}, and {@code basis} gives that
 * institution's Historical Basis section ("basis-&lt;government&gt; S&lt;n&gt;"); Content drops a line whose
 * institution is not in its government's data or whose basis does not match (spec 00 Rule 1).
 */
public final class LeaderLineSet
{
    public String id;
    public String government;
    public String trait;
    public List<Line> lines = new ArrayList<>();

    public static final class Line
    {
        public String id;
        /** greeting, accept, refuse, demand, threaten, war, peace. */
        public String context;
        /** Greetings only: hostile, neutral or warm. */
        public String band;
        public List<String> institutions = new ArrayList<>();
        public List<String> basis = new ArrayList<>();
    }

    /** The lang key of a line of this set. */
    public String key(final Line l)
    {
        return "colonynations.leader_line." + id + "." + l.id;
    }
}
