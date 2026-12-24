package info.avicia.avoutils.features.guildstorage;

import info.avicia.avoutils.features.guildstorage.GuildStorageFeature.StorageSnapshot;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StorageCountTest {

    private static final StorageSnapshot START = emeralds(100_000);
    private static final long QUIET = StorageCount.SETTLE_MS;

    private final StorageCount count = new StorageCount();

    private static StorageSnapshot emeralds(long emeralds) {
        return new StorageSnapshot(emeralds, 250_000, 30, 120);
    }

    @Test
    void guildChatMovesTheFirstTotal() {
        count.addFromChat(2_048, 2, 0);
        assertNull(count.total());

        count.receiveShared(START, 0);
        count.addFromChat(2_048, 2, 0);
        count.addFromChat(-1_024, 0, 0);

        assertEquals(new StorageSnapshot(101_024, 250_000, 32, 120), count.total());
    }

    @Test
    void storageIsNeverMoreThanFullOrLessThanEmpty() {
        count.readFromMenu(START, 0);

        count.addFromChat(200_000, 200, 0);
        assertEquals(new StorageSnapshot(250_000, 250_000, 120, 120), count.total());

        count.addFromChat(-300_000, -200, 0);
        assertEquals(new StorageSnapshot(0, 250_000, 0, 120), count.total());
    }

    @Test
    void anOlderTotalDoesntUndoNewerRaids() {
        count.receiveShared(START, 0);
        count.addFromChat(2_048, 0, 100);
        count.addFromChat(2_048, 0, 200);

        count.receiveShared(emeralds(102_048), 300); // someone's total after the first raid

        count.settle(300 + QUIET);
        assertEquals(emeralds(104_096), count.total());
    }

    @Test
    void aRaidThatWasInASharedTotalAlreadyIsNotAddedTwice() {
        count.receiveShared(START, 0);

        count.receiveShared(emeralds(102_048), 100); // someone saw the raid's chat line before us
        count.addFromChat(2_048, 0, 200);

        count.settle(200 + QUIET);
        assertEquals(emeralds(102_048), count.total());
    }

    @Test
    void aSharedTotalThatGuildChatDoesntExplainIsTakenOverOnceItsQuiet() {
        count.receiveShared(START, 0);
        count.receiveShared(emeralds(50_000), 1_000);

        count.settle(999 + QUIET);
        assertEquals(START, count.total());
        count.settle(1_000 + QUIET);
        assertEquals(emeralds(50_000), count.total());
    }

    @Test
    void theMenuWinsFromGuildChatAndFromTheOthers() {
        count.receiveShared(START, 0);
        count.readFromMenu(emeralds(50_000), 1_000);
        count.addFromChat(2_048, 0, 2_000);
        count.receiveShared(emeralds(102_048), 2_100);

        count.settle(2_100 + QUIET);
        assertEquals(emeralds(52_048), count.total());
        assertEquals(emeralds(52_048), count.nextToShare(2_100 + QUIET));
    }

    @Test
    void aMenuThatShowsAHandOutBeforeGuildChatDoesIsNotACorrection() {
        count.receiveShared(START, 0);
        count.readFromMenu(emeralds(98_976), 1_000);
        count.addFromChat(-1_024, 0, 1_050);

        count.settle(1_050 + QUIET);
        assertEquals(emeralds(98_976), count.total());
    }

    @Test
    void sharesWhatTheOthersDontHaveYetOnceASecond() {
        count.receiveShared(START, 0);
        assertNull(count.nextToShare(0));

        count.addFromChat(2_048, 0, 100);
        assertEquals(emeralds(102_048), count.nextToShare(100));
        assertNull(count.nextToShare(150));

        count.addFromChat(2_048, 0, 200);
        assertNull(count.nextToShare(200));
        assertEquals(emeralds(104_096), count.nextToShare(1_100));
    }

    @Test
    void sharesNothingWhileItIsUnclearWhoIsRight() {
        count.receiveShared(START, 0);
        count.receiveShared(emeralds(50_000), 100);
        count.addFromChat(2_048, 0, 200);

        assertNull(count.nextToShare(200));
    }

    @Test
    void resetForgetsEverything() {
        count.receiveShared(START, 0);
        count.readFromMenu(emeralds(50_000), 100);

        count.reset();

        assertNull(count.total());
        assertNull(count.nextToShare(QUIET));
        count.receiveShared(START, QUIET);
        assertEquals(START, count.total());
    }

    @Test
    void everyoneEndsUpWithTheRealStorageHoweverTheirMessagesCross() {
        for (int seed = 0; seed < 300; seed++) {
            Guild guild = new Guild(seed);
            guild.playForTwoMinutes();
            guild.pass(15_000);
            guild.assertEveryoneIsRight();

            int sent = guild.messagesSent;
            guild.pass(15_000);
            assertEquals(sent, guild.messagesSent, () -> guild + " keeps sending");
        }
    }

    @Test
    void aMemberWhoMissesGuildChatFollowsTheOthers() {
        for (int seed = 0; seed < 300; seed++) {
            Guild guild = new Guild(seed);
            guild.clients.getFirst().missesChat = true;
            guild.playForTwoMinutes();
            guild.pass(15_000);
            guild.assertEveryoneIsRight();
        }
    }

    @Test
    void oneLookAtTheMenuCorrectsEveryone() {
        for (int seed = 0; seed < 300; seed++) {
            Guild guild = new Guild(seed);
            guild.clients.getFirst().count.reset();
            guild.clients.getFirst().count.receiveShared(emeralds(50_000), guild.now);
            guild.playForTwoMinutes();
            guild.pass(15_000);

            guild.openMenu(guild.clients.getLast());
            guild.pass(15_000);
            guild.assertEveryoneIsRight();
        }
    }

    /**
     * A guild that uses the mod: the game server with the storage, the bot, and the members' clients. Each connection has
     * its own delay, and sometimes a lag spike, so everyone gets the same messages at other moments.
     */
    private static final class Guild {
        private final int seed;
        private final Random random;
        private final PriorityQueue<Message> underway = new PriorityQueue<>(
                Comparator.comparingLong(Message::arrival).thenComparingLong(Message::number));
        private final List<Client> clients = new ArrayList<>();
        private StorageSnapshot storage = START;
        private StorageSnapshot lastAtBot = START;
        private long now = 1_000_000;
        private long messageNumber;
        private int messagesSent;

        private record Message(long arrival, long number, Runnable onArrival) {
        }

        private Guild(int seed) {
            this.seed = seed;
            random = new Random(seed);
            for (int i = 0, members = 2 + random.nextInt(8); i < members; i++) {
                Client client = new Client();
                client.count.receiveShared(START, now);
                clients.add(client);
            }
        }

        /** One direction of a connection: messages don't overtake each other. */
        private final class Connection {
            private final long delay = 20 + random.nextInt(250);
            private long lastArrival;

            void send(Runnable onArrival) {
                long lagSpike = random.nextInt(40) == 0 ? random.nextInt(3_000) : 0;
                lastArrival = Math.max(lastArrival, now + delay + random.nextInt(60) + lagSpike);
                underway.add(new Message(lastArrival, messageNumber++, onArrival));
            }
        }

        private final class Client {
            private final StorageCount count = new StorageCount();
            private final Connection game = new Connection();
            private final Connection toBot = new Connection();
            private final Connection fromBot = new Connection();
            private boolean missesChat;

            void tick() {
                count.settle(now);
                StorageSnapshot total = count.nextToShare(now);
                if (total != null) {
                    messagesSent++;
                    toBot.send(() -> shareWithEveryone(total));
                }
            }
        }

        /** What the bot does: passes a new total on to every client, the sender too. */
        private void shareWithEveryone(StorageSnapshot total) {
            if (total.equals(lastAtBot)) {
                return;
            }
            lastAtBot = total;
            clients.forEach(client -> client.fromBot.send(() -> client.count.receiveShared(total, now)));
        }

        private void changeStorage(long emeralds, long aspects) {
            storage = storage.plus(emeralds, aspects);
            clients.stream().filter(client -> !client.missesChat).forEach(client ->
                    client.game.send(() -> client.count.addFromChat(emeralds, aspects, now)));
        }

        private void openMenu(Client client) {
            StorageSnapshot shown = storage;
            client.game.send(() -> client.count.readFromMenu(shown, now));
        }

        private void playForTwoMinutes() {
            for (long end = now + 120_000; now < end; pass(random.nextInt(8_000))) {
                switch (random.nextInt(8)) {
                    case 0, 1, 2, 3 -> changeStorage(2_048, 2);
                    case 4 -> changeStorage(-1_024, 0);
                    case 5 -> changeStorage(0, -1);
                    case 6 -> handOutInARow(-1_024, 0, 250);
                    default -> handOutInARow(0, -1, 500);
                }
            }
        }

        /** Like a run of the rewards panel, which presses the same key again and again. */
        private void handOutInARow(long emeralds, long aspects, long interval) {
            for (int i = random.nextInt(20); i >= 0; i--) {
                changeStorage(emeralds, aspects);
                pass(interval);
            }
        }

        private void pass(long time) {
            for (long end = now + time; now < end; ) {
                long nextTick = now + 50;
                while (!underway.isEmpty() && underway.peek().arrival() <= nextTick) {
                    Message message = underway.remove();
                    now = Math.max(now, message.arrival());
                    message.onArrival().run();
                }
                now = nextTick;
                clients.forEach(Client::tick);
            }
        }

        private void assertEveryoneIsRight() {
            for (Client client : clients) {
                assertEquals(storage, client.count.total(), () -> this + ", client " + clients.indexOf(client));
            }
        }

        @Override
        public String toString() {
            return "Guild with seed " + seed + " and " + clients.size() + " clients";
        }
    }
}
