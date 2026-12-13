package info.avicia.avoutils.features.partyfinder.handler;

import info.avicia.avoutils.core.util.PlayerUtil;
import info.avicia.avoutils.features.partyfinder.api.ApiResponse;
import info.avicia.avoutils.features.partyfinder.api.PartyData;
import info.avicia.avoutils.features.partyfinder.api.PartyFinderClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PartyFinderPartySyncerTest {

    private PartyFinderClient apiClient;
    private PartyFinderPartySyncer syncer;

    @BeforeEach
    void setUp() {
        apiClient = mock(PartyFinderClient.class);
        syncer = new PartyFinderPartySyncer(apiClient);
    }

    @AfterEach
    void tearDown() {
        syncer.unregister();
    }

    @SuppressWarnings("unchecked")
    private Set<String> getKnownDiscordMembers() throws Exception {
        Field field = PartyFinderPartySyncer.class.getDeclaredField("knownDiscordMembers");
        field.setAccessible(true);
        return (Set<String>) field.get(syncer);
    }

    @SuppressWarnings("unchecked")
    private Set<String> getInGameSeenMembers() throws Exception {
        Field field = PartyFinderPartySyncer.class.getDeclaredField("inGameSeenMembers");
        field.setAccessible(true);
        return (Set<String>) field.get(syncer);
    }

    private void invokeOnPartyListParsed(List<String> members) throws Exception {
        Method method = PartyFinderPartySyncer.class.getDeclaredMethod("onPartyListParsed", List.class);
        method.setAccessible(true);
        method.invoke(syncer, members);
    }

    @Test
    void addKnownMembersIgnoresReservedPlaceholdersAndNulls() throws Exception {
        syncer.addKnownMembers(List.of("Alice", "<RESERVED>", "<reserved>", "<Reserved>", "   ", "<SLOT_1>", "Bob"));

        Set<String> known = getKnownDiscordMembers();
        assertEquals(3, known.size());
        assertTrue(known.contains("alice"));
        assertTrue(known.contains("bob"));
        assertTrue(known.contains("<slot_1>"));
        assertFalse(known.contains("<reserved>"));
    }

    @Test
    void onPartyListParsedSkipsWhenTrackedPartyIdNegative() throws Exception {
        // Tracked party ID is -1 (no active party tracked)
        assertEquals(-1, syncer.getTrackedPartyId());

        invokeOnPartyListParsed(List.of("Leader", "Alice"));

        // Verify no API calls are made
        verify(apiClient, never()).listParties();
        verify(apiClient, never()).reserveIngame(anyLong(), anyString());
        verify(apiClient, never()).kickMember(anyLong(), anyString());
    }

    @Test
    void onPartyListParsedNeverAutoKicksReservedPlaceholder() throws Exception {
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {

            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Alice")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
            playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();

            syncer.trackParty(999L, List.of());
            syncer.addKnownMembers(List.of("Alice", "<RESERVED>"));

            // In-game list only has Leader (Alice is not in-game yet, <RESERVED> is not in-game)
            invokeOnPartyListParsed(List.of("Leader"));

            // Verify <RESERVED> was NEVER kicked
            verify(apiClient, never()).kickMember(anyLong(), eq("<RESERVED>"));
            verify(apiClient, never()).kickMember(anyLong(), eq("<reserved>"));
            // Verify pending Discord member Alice is also NOT kicked
            verify(apiClient, never()).kickMember(anyLong(), eq("Alice"));
            verify(apiClient, never()).kickMember(anyLong(), eq("alice"));
        }
    }

    @Test
    void onPartyListParsedAutoKicksInGameMemberWhoLeaves() throws Exception {
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {

            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
            playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();

            syncer.trackParty(999L, List.of());
            ApiResponse okResp = new ApiResponse();
            okResp.ok = true;
            when(apiClient.reserveIngame(anyLong(), anyString())).thenReturn(CompletableFuture.completedFuture(okResp));
            when(apiClient.kickMember(anyLong(), anyString())).thenReturn(CompletableFuture.completedFuture(okResp));

            // Bob was seen in the party
            invokeOnPartyListParsed(List.of("Leader", "Bob"));

            // Bob left in-game party, now only Leader
            invokeOnPartyListParsed(List.of("Leader"));

            // Verify Bob was kicked because he was an in-game member who is no longer in the party
            verify(apiClient).kickMember(999L, "bob");
        }
    }

    @Test
    void onPartyListParsedWithEmptyMembersDoesNotAutoKick() throws Exception {
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {

            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
            playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();

            syncer.trackParty(999L, List.of());
            ApiResponse okResp = new ApiResponse();
            okResp.ok = true;
            when(apiClient.reserveIngame(anyLong(), anyString())).thenReturn(CompletableFuture.completedFuture(okResp));

            // Bob was seen in the party
            invokeOnPartyListParsed(List.of("Leader", "Bob"));

            // Dispatch empty member list (e.g. not in party or left party)
            invokeOnPartyListParsed(List.of());

            // Verify no kicks were issued
            verify(apiClient, never()).kickMember(anyLong(), anyString());
        }
    }

    @Test
    void onPartyListParsedKickingMemberRollsBackOnFailure() throws Exception {
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {

            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
            playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();

            syncer.trackParty(999L, List.of());
            ApiResponse okResp = new ApiResponse();
            okResp.ok = true;
            when(apiClient.reserveIngame(anyLong(), anyString())).thenReturn(CompletableFuture.completedFuture(okResp));

            ApiResponse failResp = new ApiResponse();
            failResp.ok = false;
            when(apiClient.kickMember(anyLong(), anyString())).thenReturn(CompletableFuture.completedFuture(failResp));

            // Bob was seen in the party
            invokeOnPartyListParsed(List.of("Leader", "Bob"));

            // Bob left in-game party
            invokeOnPartyListParsed(List.of("Leader"));

            // Verify kick was attempted
            verify(apiClient).kickMember(999L, "bob");

            // Verify inGameSeenMembers was restored on failure
            Set<String> seen = getInGameSeenMembers();
            assertTrue(seen.contains("bob"));
        }
    }

    @Test
    void trackPartySeedsPreExistingInGameMembersForAutoKick() throws Exception {
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {

            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
            playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();

            ApiResponse okResp = new ApiResponse();
            okResp.ok = true;
            when(apiClient.kickMember(anyLong(), anyString())).thenReturn(CompletableFuture.completedFuture(okResp));

            // Party created while Bob was already in the in-game party
            syncer.trackParty(999L, List.of("Bob"));

            // Bob is kicked in-game, leaving only Leader in /party list
            invokeOnPartyListParsed(List.of("Leader"));

            verify(apiClient).kickMember(999L, "bob");
        }
    }

    @Test
    void onMemberRemovedKicksMemberInTwoPersonPartyAndDeduplicatesInFlightKick() throws Exception {
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {

            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
            playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();

            CompletableFuture<ApiResponse> pendingKick = new CompletableFuture<>();
            when(apiClient.kickMember(anyLong(), anyString())).thenReturn(pendingKick);

            syncer.trackParty(999L, List.of("Bob"));

            // Explicit kick chat message arrives (works even for a 2-person party)
            syncer.onMemberRemoved("Bob");
            // Concurrent /party list arrives before kick completes
            invokeOnPartyListParsed(List.of("Leader"));

            verify(apiClient, times(1)).kickMember(999L, "Bob");
            verify(apiClient, never()).kickMember(999L, "bob");

            ApiResponse okResp = new ApiResponse();
            okResp.ok = true;
            pendingKick.complete(okResp);
        }
    }

    @Test
    void updateTrackedPartyIdPreservesTrackedMembersAcrossActivityEdits() throws Exception {
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {

            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
            playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();

            ApiResponse okResp = new ApiResponse();
            okResp.ok = true;
            when(apiClient.kickMember(anyLong(), anyString())).thenReturn(CompletableFuture.completedFuture(okResp));

            syncer.trackParty(100L, List.of("Bob"));
            syncer.updateTrackedPartyId(200L);

            invokeOnPartyListParsed(List.of("Leader"));

            verify(apiClient).kickMember(200L, "bob");
        }
    }

    @Test
    void syncFromOwnedPartyReconcilesDiscordLeaves() throws Exception {
        try (MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Alice")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.isSelf("Bob")).thenReturn(false);
            playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();

            syncer.trackParty(500L, List.of("Alice", "Bob"));
            assertTrue(getKnownDiscordMembers().contains("alice"));

            // Alice left on Discord; updated snapshot only has Leader and Bob
            PartyData updated = new PartyData();
            updated.partyId = 500L;
            updated.leaderName = "Leader";
            updated.members = new LinkedHashMap<>();
            PartyData.MemberData leader = new PartyData.MemberData();
            leader.name = "Leader";
            PartyData.MemberData bob = new PartyData.MemberData();
            bob.name = "Bob";
            updated.members.put("user:1", leader);
            updated.members.put("user:2", bob);

            syncer.syncFromOwnedParty(updated);

            assertFalse(getKnownDiscordMembers().contains("alice"));
            assertFalse(getInGameSeenMembers().contains("alice"));
            assertTrue(getKnownDiscordMembers().contains("bob"));
        }
    }

    private static ApiResponse response(boolean ok, Boolean excluded) {
        ApiResponse resp = new ApiResponse();
        resp.ok = ok;
        if (excluded != null) {
            resp.data = new ApiResponse.ApiData();
            resp.data.excluded = excluded;
        }
        return resp;
    }

    /** Leads party 999 as "Leader", with every other name being someone else, on a clock the test moves. */
    private void leadParty(long[] now, MockedStatic<PlayerUtil> playerUtilStatic) {
        playerUtilStatic.when(() -> PlayerUtil.isSelf(anyString())).thenReturn(false);
        playerUtilStatic.when(() -> PlayerUtil.isSelf("Leader")).thenReturn(true);
        playerUtilStatic.when(() -> PlayerUtil.normalizeName(anyString())).thenCallRealMethod();
        playerUtilStatic.when(() -> PlayerUtil.namesEqual(anyString(), anyString())).thenCallRealMethod();
        syncer.unregister();
        syncer = new PartyFinderPartySyncer(apiClient, () -> now[0]);
        syncer.trackParty(999L, List.of());
    }

    @Test
    void aMemberTheBackendLeftOutIsNotTrackedAndNotOfferedAgainForAWhile() throws Exception {
        long[] now = {1_000_000L};
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {
            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            leadParty(now, playerUtilStatic);
            when(apiClient.reserveIngame(anyLong(), anyString()))
                    .thenReturn(CompletableFuture.completedFuture(response(true, true)));

            // Random isn't in the guild or an allied guild: the backend answers ok, but left them out
            invokeOnPartyListParsed(List.of("Leader", "Random"));
            verify(apiClient, times(1)).reserveIngame(999L, "Random");
            assertFalse(getKnownDiscordMembers().contains("random"));
            assertFalse(getInGameSeenMembers().contains("random"));

            // The next /party list doesn't offer them again
            now[0] += PartyFinderPartySyncer.EXCLUDED_RECHECK_MS - 1;
            invokeOnPartyListParsed(List.of("Leader", "Random"));
            verify(apiClient, times(1)).reserveIngame(999L, "Random");

            // They aren't in the listing, so there's nothing to remove when they leave in game
            syncer.onMemberRemoved("Random");
            invokeOnPartyListParsed(List.of("Leader"));
            verify(apiClient, never()).kickMember(anyLong(), anyString());

            // After a while the backend is asked again: they may have joined the guild since
            now[0] += 1;
            invokeOnPartyListParsed(List.of("Leader", "Random"));
            verify(apiClient, times(2)).reserveIngame(999L, "Random");
        }
    }

    @Test
    void aMemberTheBackendCouldNotAddIsOfferedAgainOnTheNextPartyList() throws Exception {
        long[] now = {1_000_000L};
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {
            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            leadParty(now, playerUtilStatic);
            // E.g. their guild couldn't be looked up, which is an error and not a member left out
            when(apiClient.reserveIngame(anyLong(), anyString()))
                    .thenReturn(CompletableFuture.completedFuture(response(false, null)))
                    .thenReturn(CompletableFuture.failedFuture(new RuntimeException("timeout")))
                    .thenReturn(CompletableFuture.completedFuture(response(true, null)));

            invokeOnPartyListParsed(List.of("Leader", "Bob"));
            assertFalse(getKnownDiscordMembers().contains("bob"));
            invokeOnPartyListParsed(List.of("Leader", "Bob"));
            assertFalse(getKnownDiscordMembers().contains("bob"));
            invokeOnPartyListParsed(List.of("Leader", "Bob"));

            verify(apiClient, times(3)).reserveIngame(999L, "Bob");
            assertTrue(getKnownDiscordMembers().contains("bob"));
            assertTrue(getInGameSeenMembers().contains("bob"));
        }
    }

    @Test
    void aMemberWhoGotASlotIsNotTakenForOneLeftOut() throws Exception {
        long[] now = {1_000_000L};
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {
            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            leadParty(now, playerUtilStatic);
            // A reserved slot's data has the party, and "already in the party" has no data at all
            when(apiClient.reserveIngame(anyLong(), anyString()))
                    .thenReturn(CompletableFuture.completedFuture(response(true, false)))
                    .thenReturn(CompletableFuture.completedFuture(response(true, null)));
            when(apiClient.kickMember(anyLong(), anyString()))
                    .thenReturn(CompletableFuture.completedFuture(response(true, null)));

            invokeOnPartyListParsed(List.of("Leader", "Alice", "Bob"));
            assertTrue(getKnownDiscordMembers().containsAll(Set.of("alice", "bob")));

            invokeOnPartyListParsed(List.of("Leader"));
            verify(apiClient).kickMember(999L, "alice");
            verify(apiClient).kickMember(999L, "bob");
        }
    }

    @Test
    void whoWasLeftOutIsForgottenWithTheParty() throws Exception {
        long[] now = {1_000_000L};
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {
            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            leadParty(now, playerUtilStatic);
            when(apiClient.reserveIngame(anyLong(), anyString()))
                    .thenReturn(CompletableFuture.completedFuture(response(true, true)));

            invokeOnPartyListParsed(List.of("Leader", "Random"));
            verify(apiClient, times(1)).reserveIngame(999L, "Random");

            // A new party asks about its in-game members anew
            syncer.clearTracking();
            syncer.trackParty(1000L, List.of());
            invokeOnPartyListParsed(List.of("Leader", "Random"));
            verify(apiClient, times(1)).reserveIngame(1000L, "Random");
        }
    }

    @Test
    void aLeftOutMemberTheLeaderListsAnywayIsTrackedLikeAnyOther() throws Exception {
        long[] now = {1_000_000L};
        try (MockedStatic<Minecraft> mcStatic = mockStatic(Minecraft.class);
             MockedStatic<PlayerUtil> playerUtilStatic = mockStatic(PlayerUtil.class)) {
            mcStatic.when(Minecraft::getInstance).thenReturn(null);
            leadParty(now, playerUtilStatic);
            when(apiClient.reserveIngame(anyLong(), anyString()))
                    .thenReturn(CompletableFuture.completedFuture(response(true, true)));
            when(apiClient.kickMember(anyLong(), anyString()))
                    .thenReturn(CompletableFuture.completedFuture(response(true, null)));

            invokeOnPartyListParsed(List.of("Leader", "Random"));

            // The leader reserves a slot for Random by name: now the listing has them
            PartyData updated = new PartyData();
            updated.partyId = 999L;
            updated.leaderName = "Leader";
            updated.members = new LinkedHashMap<>();
            PartyData.MemberData random = new PartyData.MemberData();
            random.name = "Random";
            updated.members.put("reserved:1", random);
            syncer.syncFromOwnedParty(updated);
            invokeOnPartyListParsed(List.of("Leader", "Random"));
            verify(apiClient, times(1)).reserveIngame(999L, "Random");

            // So leaving the in-game party takes them off the listing again
            invokeOnPartyListParsed(List.of("Leader"));
            verify(apiClient).kickMember(999L, "random");
        }
    }
}

