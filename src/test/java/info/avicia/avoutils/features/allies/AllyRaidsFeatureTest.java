package info.avicia.avoutils.features.allies;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import info.avicia.avoutils.features.allies.AllyRaidsFeature.AlliedGuild;
import info.avicia.avoutils.testutil.TextFixtures;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AllyRaidsFeatureTest {

    private static final int GUILD_CHAT_COLOR = 0x55FFFF;
    private static final String RAID = "Steve finished The Nameless Anomaly and claimed 2048x Emeralds, 2x Aspects, "
            + "+2591m Guild Experience, and +110 Seasonal Rating";

    private int partyListRequests;
    /** What reached the backend. */
    private final List<List<String>> sent = new ArrayList<>();

    private final AllyRaidsFeature feature = new AllyRaidsFeature(new AllyRaidReporter.Game() {
        @Override
        public boolean isSelf(String name) {
            return name.equalsIgnoreCase("Steve");
        }

        @Override
        public boolean canReport() {
            return true;
        }

        @Override
        public void requestPartyList() {
            partyListRequests++;
        }

        @Override
        public void send(List<String> party) {
            sent.add(party);
        }
    });

    private static Component guildChat(String text) {
        return TextFixtures.coloredText(text, GUILD_CHAT_COLOR);
    }

    private static JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }

    @Test
    void reportsThePartyOfAGuildRaidThePlayerDidWithOtherGuilds() {
        feature.onSystemChat(guildChat(RAID));
        assertEquals(1, partyListRequests);

        feature.onPartyList(List.of("AllyGuy", "Steve", "AllyGal", "AllyBob"));
        assertEquals(List.of(List.of("AllyGuy", "Steve", "AllyGal", "AllyBob")), sent);
    }

    @Test
    void aRaidThatChatShowsMoreThanOnceIsReportedOnce() {
        feature.onSystemChat(guildChat(RAID));
        feature.onSystemChat(guildChat(RAID));
        assertEquals(1, partyListRequests);
    }

    @Test
    void ignoresChatThatIsntAGuildRaidOfThePlayer() {
        feature.onSystemChat(TextFixtures.coloredText(RAID, 0xFFFFFF));
        feature.onSystemChat(guildChat("Steve: we finished The Nameless Anomaly"));
        feature.onSystemChat(guildChat("Alex finished The Nameless Anomaly and claimed +2591m Guild Experience"));
        feature.onSystemChat(null);
        assertEquals(0, partyListRequests);
    }

    @Test
    void hasNoAlliesUntilTheBackendSentThem() {
        assertEquals(List.of(), feature.allies());
        assertEquals(0, feature.version());
    }

    @Test
    void listsTheAllyLastRaidedWithFirstAndTheOnesNeverRaidedWithByName() {
        feature.onAllies(json("""
                {"type": "guild_allies", "allies": [
                    {"name": "Eden", "tag": "EDN", "added_at": 100, "last_graid_at": null},
                    {"name": "Titans Valor", "tag": "ANO", "added_at": 200, "last_graid_at": 500},
                    {"name": "The Aquarium", "tag": null, "added_at": 300, "last_graid_at": 900},
                    {"name": "avalon", "tag": "AVL", "added_at": 400, "last_graid_at": null}
                ]}"""));

        assertEquals(List.of(
                new AlliedGuild("The Aquarium", null, 300, 900L),
                new AlliedGuild("Titans Valor", "ANO", 200, 500L),
                new AlliedGuild("avalon", "AVL", 400, null),
                new AlliedGuild("Eden", "EDN", 100, null)), feature.allies());
        assertEquals(List.of("The Aquarium", "Titans Valor [ANO]", "avalon [AVL]", "Eden [EDN]"),
                feature.allies().stream().map(AlliedGuild::label).toList());
        assertEquals(1, feature.version());
    }

    @Test
    void everyListFromTheBackendReplacesTheLast() {
        feature.onAllies(json("{\"allies\": [{\"name\": \"Eden\", \"added_at\": 100}]}"));
        feature.onAllies(json("{\"allies\": []}"));

        assertEquals(List.of(), feature.allies());
        assertEquals(2, feature.version());
    }

    @Test
    void forgetsTheListOnDisconnect() {
        feature.onAllies(json("{\"allies\": [{\"name\": \"Eden\", \"added_at\": 100}]}"));
        feature.forgetAllies();

        assertEquals(List.of(), feature.allies());
        assertEquals(2, feature.version());
    }

    @Test
    void keepsTheListWhenAMessageHasNone() {
        feature.onAllies(json("{\"allies\": [{\"name\": \"Eden\", \"added_at\": 100}]}"));
        feature.onAllies(json("{}"));
        feature.onAllies(json("{\"allies\": \"Eden\"}"));
        feature.onAllies(null);

        assertEquals(List.of(new AlliedGuild("Eden", null, 100, null)), feature.allies());
        assertEquals(1, feature.version());
    }

    @Test
    void skipsWhatIsntAnAllyAndReadsTheRestOfAnEntryAsFarAsItGoes() {
        List<AlliedGuild> allies = AllyRaidsFeature.parseAllies(json("""
                {"allies": [
                    "Eden",
                    {"tag": "EDN"},
                    {"name": "  "},
                    {"name": 7},
                    {"name": "Titans Valor", "tag": 7, "added_at": "yesterday", "last_graid_at": "today"}
                ]}"""));

        assertEquals(List.of(new AlliedGuild("Titans Valor", null, 0, null)), allies);
        assertNull(AllyRaidsFeature.parseAllies(json("{\"allies\": {\"name\": \"Eden\"}}")));
    }

    @Test
    void readsNoMoreAlliesThanTheBackendKeeps() {
        StringBuilder entries = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            entries.append(i == 0 ? "" : ",").append("{\"name\": \"Guild ").append((char) ('A' + i)).append("\"}");
        }

        assertEquals(16, AllyRaidsFeature.parseAllies(json("{\"allies\": [" + entries + "]}")).size());
    }
}
