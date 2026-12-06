package com.aexm.colonynations.data;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * A diplomatic event (data/.../events). Choices carry effects as generic JSON objects
 * ({"type": "opinion", "amount": 10, ...}); the effect engine arrives in Phase 6 and the schema is validated now.
 */
public final class EventDef
{
    public String id;
    /** What starts it: aid_request, border_dispute, refugees, caravan_attacked, ... (docs/03 section B5). */
    public String trigger;
    public double weight = 1.0;
    public int responseDays = 3;
    public String defaultChoice;
    public List<Choice> choices = new ArrayList<>();

    public static final class Choice
    {
        public String id;
        public List<JsonObject> effects = new ArrayList<>();
    }
}
