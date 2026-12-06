package com.ultpanda.ultmap.party;

import com.google.gson.reflect.TypeToken;
import com.ultpanda.ultmap.data.JsonListStore;
import com.ultpanda.ultmap.share.ChatShare;

import java.util.List;

/** Players you added to your party by hand, saved to config/ultmap/party/&lt;world&gt;.json. */
public final class PartyStore extends JsonListStore<String> {
    public PartyStore() {
        super("party", new TypeToken<List<String>>() {}.getType(), ChatShare::validPlayerName);
    }

    public boolean has(String name) {
        for (String n : items) if (n.equalsIgnoreCase(name)) return true;
        return false;
    }

    public void toggle(String name) {
        for (String n : items) {
            if (n.equalsIgnoreCase(name)) {
                remove(n);
                return;
            }
        }
        if (ChatShare.validPlayerName(name)) add(name);
    }
}
