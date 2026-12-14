package info.avicia.avoutils.features.allies;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AllyRaidReporterTest {

    private long now = 1_000_000;
    private boolean canReport = true;
    private int partyListRequests;
    /** What reached the backend. */
    private final List<List<String>> sent = new ArrayList<>();

    private final AllyRaidReporter reporter = new AllyRaidReporter(new AllyRaidReporter.Game() {
        @Override
        public boolean isSelf(String name) {
            return name.equalsIgnoreCase("Me");
        }

        @Override
        public boolean canReport() {
            return canReport;
        }

        @Override
        public void requestPartyList() {
            partyListRequests++;
        }

        @Override
        public void send(List<String> party) {
            sent.add(party);
        }
    }, () -> now);

    @Test
    void sendsThePartyOfARaidDoneWithPlayersOfOtherGuilds() {
        reporter.onRaid(List.of("Me", "GuildMate"));
        assertEquals(1, partyListRequests);
        assertEquals(List.of(), sent);

        reporter.onPartyList(List.of("AllyGuy", "Me", "GuildMate", "AllyGal"));
        assertEquals(List.of(List.of("AllyGuy", "Me", "GuildMate", "AllyGal")), sent);
    }

    @Test
    void aRaidOfFourGuildMembersHasNobodyElseInIt() {
        reporter.onRaid(List.of("Me", "GuildMate", "Alex", "Bob"));
        assertEquals(0, partyListRequests);
    }

    @Test
    void aRaidThePlayerWasntInIsLeftToItsMembers() {
        reporter.onRaid(List.of("GuildMate", "Alex"));
        assertEquals(0, partyListRequests);

        reporter.onPartyList(List.of("Me", "AllyGuy"));
        assertEquals(List.of(), sent);
    }

    @Test
    void asksForNoPartyItCouldntSend() {
        canReport = false;
        reporter.onRaid(List.of("Me"));
        assertEquals(0, partyListRequests);
    }

    @Test
    void doesntSendOnceTheBackendCantBeReached() {
        reporter.onRaid(List.of("Me"));
        canReport = false;
        reporter.onPartyList(List.of("Me", "AllyGuy"));
        assertEquals(List.of(), sent);
    }

    @Test
    void aPartyListNobodyAskedForIsIgnored() {
        reporter.onPartyList(List.of("Me", "AllyGuy"));
        assertEquals(List.of(), sent);
    }

    @Test
    void onePartyListAnswersOneRaid() {
        reporter.onRaid(List.of("Me"));
        reporter.onPartyList(List.of("Me", "AllyGuy"));
        reporter.onPartyList(List.of("Me", "AllyGuy"));
        assertEquals(List.of(List.of("Me", "AllyGuy")), sent);
    }

    @Test
    void anAnswerIsTakenUntilTheWaitIsOver() {
        reporter.onRaid(List.of("Me"));
        now += AllyRaidReporter.PARTY_LIST_WAIT_MS;
        reporter.onPartyList(List.of("Me", "AllyGuy"));
        assertEquals(1, sent.size());

        reporter.onRaid(List.of("Me"));
        now += AllyRaidReporter.PARTY_LIST_WAIT_MS + 1;
        reporter.onPartyList(List.of("Me", "AllyGuy"));
        assertEquals(1, sent.size());
    }

    @Test
    void aPartyOfTheRaidsGuildMembersAloneIsntSent() {
        reporter.onRaid(List.of("Me", "GuildMate"));
        reporter.onPartyList(List.of("me", "guildmate"));
        assertEquals(List.of(), sent);
    }

    @Test
    void aPartyThatCantBeTheRaidsIsntSent() {
        reporter.onRaid(List.of("Me"));
        reporter.onPartyList(List.of("Me", "AllyGuy", "AllyGal", "Alex", "Bob"));

        reporter.onRaid(List.of("Me"));
        reporter.onPartyList(List.of("AllyGuy", "AllyGal"));

        assertEquals(List.of(), sent);
    }

    @Test
    void resetForgetsTheRaidItAskedThePartyFor() {
        reporter.onRaid(List.of("Me"));
        reporter.reset();
        reporter.onPartyList(List.of("Me", "AllyGuy"));
        assertEquals(List.of(), sent);
    }
}
