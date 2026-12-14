package info.avicia.avoutils.features.allies;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * Tells the backend who was in the party when the player finishes a guild raid with players of other guilds. Guild
 * chat only names the guild's own members of a raid, so the party is how the backend learns which allied guilds it
 * was done with.
 */
final class AllyRaidReporter {
    /** A raid's party. When guild chat names fewer players, the others are in other guilds. */
    static final int RAID_PARTY_SIZE = 4;
    /** How long the game's answer to /party list is waited for. */
    static final long PARTY_LIST_WAIT_MS = 10_000;

    interface Game {
        boolean isSelf(String name);

        /** Whether a party can be sent to the backend right now. */
        boolean canReport();

        /** Asks the game who is in the party. The answer comes in through {@link #onPartyList}. */
        void requestPartyList();

        void send(List<String> party);
    }

    private final Game game;
    private final LongSupplier clock;
    /** The guild's members of the raid whose party is being asked for, null when none is. */
    private List<String> raidPlayers;
    private long askedAtMs;

    AllyRaidReporter(Game game, LongSupplier clock) {
        this.game = game;
        this.clock = clock;
    }

    /** Guild chat said that {@code players} finished a guild raid. */
    void onRaid(List<String> players) {
        if (players.size() >= RAID_PARTY_SIZE || players.stream().noneMatch(game::isSelf) || !game.canReport()) {
            return;
        }
        raidPlayers = List.copyOf(players);
        askedAtMs = clock.getAsLong();
        game.requestPartyList();
    }

    /** The game answered /party list with the party's members. */
    void onPartyList(List<String> members) {
        List<String> players = raidPlayers;
        raidPlayers = null;
        if (players == null || clock.getAsLong() - askedAtMs > PARTY_LIST_WAIT_MS) {
            return;
        }
        if (members.size() > RAID_PARTY_SIZE || members.stream().noneMatch(game::isSelf)) {
            return;
        }
        boolean hasOthers = members.stream().anyMatch(member -> players.stream().noneMatch(member::equalsIgnoreCase));
        if (hasOthers && game.canReport()) {
            game.send(List.copyOf(members));
        }
    }

    void reset() {
        raidPlayers = null;
    }
}
