package info.avicia.avoutils.features.allies;

import info.avicia.avoutils.core.util.WynncraftServerPolicy.Scope;
import info.avicia.avoutils.features.allies.DiplomacyMenu.Ally;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static info.avicia.avoutils.features.allies.DiplomacyMenuTest.menu;
import static org.junit.jupiter.api.Assertions.assertEquals;

class AllySnapshotFeatureTest {

    private static final String TITLE = "§f\uE000 Avicia: Diplomacy";
    private static final List<Ally> TITANS = List.of(new Ally("Titans Valor", "ANO"));

    /** What reached the backend. */
    private final List<List<Ally>> sent = new ArrayList<>();
    private boolean backendReachable = true;
    private final AllySnapshotFeature feature = new AllySnapshotFeature(allies -> {
        if (backendReachable) {
            sent.add(allies);
        }
        return backendReachable;
    });

    @Test
    void sendsTheAlliedGuildsOfTheDiplomacyMenu() {
        feature.onMenuOpened(7, TITLE);
        feature.onMenuItemNames(7, menu("§a§lTitans Valor [ANO]", "§a§lEden [EDN]"));

        assertEquals(List.of(List.of(new Ally("Titans Valor", "ANO"), new Ally("Eden", "EDN"))), sent);
    }

    @Test
    void sendsAnEmptyListWhenTheGuildHasNoAllies() {
        feature.onMenuOpened(7, TITLE);
        feature.onMenuItemNames(7, menu());

        assertEquals(List.of(List.of()), sent);
    }

    @Test
    void waitsUntilTheMenusItemsAreThere() {
        feature.onMenuOpened(7, TITLE);
        assertEquals(List.of(), sent);

        feature.onMenuItemNames(7, List.of());
        assertEquals(List.of(), sent);

        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        assertEquals(List.of(TITANS), sent);
    }

    @Test
    void ignoresOtherMenusAndOtherContainers() {
        feature.onMenuOpened(7, "Avicia: Manage");
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));

        feature.onMenuOpened(8, TITLE);
        feature.onMenuItemNames(0, menu("Titans Valor [ANO]"));
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));

        assertEquals(List.of(), sent);
    }

    @Test
    void sendsOncePerMenuUnlessItsAlliesChange() {
        feature.onMenuOpened(7, TITLE);
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        assertEquals(List.of(TITANS), sent);

        feature.onMenuItemNames(7, menu("Titans Valor [ANO]", "Eden [EDN]"));
        assertEquals(2, sent.size());
        assertEquals(List.of(new Ally("Titans Valor", "ANO"), new Ally("Eden", "EDN")), sent.get(1));
    }

    @Test
    void sendsAgainEachTimeTheMenuIsOpened() {
        feature.onMenuOpened(7, TITLE);
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        feature.onMenuOpened(8, TITLE);
        feature.onMenuItemNames(8, menu("Titans Valor [ANO]"));

        assertEquals(List.of(TITANS, TITANS), sent);
    }

    @Test
    void doesNotSendAMenuItCantRead() {
        feature.onMenuOpened(7, TITLE);
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]", "Loading..."));
        assertEquals(List.of(), sent);

        // Once the menu's items are all allied guilds, they're sent
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        assertEquals(List.of(TITANS), sent);
    }

    @Test
    void triesAgainWithTheNextItemsWhenTheBackendCouldNotBeReached() {
        backendReachable = false;
        feature.onMenuOpened(7, TITLE);
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        assertEquals(List.of(), sent);

        backendReachable = true;
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        assertEquals(List.of(TITANS), sent);
    }

    @Test
    void forgetsTheDiplomacyMenuOnceAnotherMenuOpens() {
        feature.onMenuOpened(7, TITLE);
        feature.onMenuOpened(7, "Avicia: Manage");
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));

        assertEquals(List.of(), sent);
    }

    @Test
    void forgetsTheDiplomacyMenuOffTheMainServer() {
        for (Scope scope : List.of(Scope.BETA, Scope.BLOCKED, Scope.UNKNOWN)) {
            feature.onMenuOpened(7, TITLE);
            feature.onServerScopeChanged(scope);
            feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
            assertEquals(List.of(), sent, scope.name());
        }

        feature.onMenuOpened(7, TITLE);
        feature.onServerScopeChanged(Scope.MAIN);
        feature.onMenuItemNames(7, menu("Titans Valor [ANO]"));
        assertEquals(List.of(TITANS), sent);
    }
}
