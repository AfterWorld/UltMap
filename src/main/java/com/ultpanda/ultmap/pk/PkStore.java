package com.ultpanda.ultmap.pk;

import com.google.gson.reflect.TypeToken;
import com.ultpanda.ultmap.data.JsonListStore;
import com.ultpanda.ultmap.share.ChatShare;

import java.util.List;

/** Players you tagged orange or red yourself, saved to config/ultmap/pk/&lt;world&gt;.json. */
public final class PkStore extends JsonListStore<PkStore.Tag> {
    public static final class Tag {
        public String name;
        public String status;

        Tag() {} // for Gson

        Tag(String name, PkRules.Status status) {
            this.name = name;
            this.status = status.name();
        }
    }

    public PkStore() {
        super("pk", new TypeToken<List<Tag>>() {}.getType(),
                t -> ChatShare.validPlayerName(t.name) && PkRules.Status.parse(t.status).flagged());
    }

    public PkRules.Status get(String name) {
        if (name == null) return PkRules.Status.NONE;
        for (Tag t : items) if (t.name.equalsIgnoreCase(name)) return PkRules.Status.parse(t.status);
        return PkRules.Status.NONE;
    }

    /** Cycles none, orange, red, none. */
    public void cycle(String name) {
        PkRules.Status next = get(name).nextTag();
        items.removeIf(t -> t.name.equalsIgnoreCase(name));
        if (next.flagged() && ChatShare.validPlayerName(name)) items.add(new Tag(name, next));
        save();
    }
}
