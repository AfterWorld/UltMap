package com.ultpanda.ultmap.share;

/** Something another player shared in chat, shown in the menu with "Add" and "Ignore". */
public record PendingShare(String from, ShareCodes.Bundle bundle) {
}
