package info.avicia.avoutils.core.party;

import info.avicia.avoutils.AvoUtilsMod;
import info.avicia.avoutils.core.util.PlayerUtil;
import info.avicia.avoutils.core.util.UsernameResolver;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Single chat entry point for in-game party tracking. Parses party chat messages, keeps the
 * current in-game party member list, hides the bot-generated {@code /party list} output, and
 * dispatches parsed party lists to feature listeners.
 */
public class InGamePartyTracker {

    private static final long PARTY_LIST_HIDE_WINDOW_MS = 3000L;
    private static final long MIN_TRIGGER_INTERVAL_MS = 1500L;

    private static final InGamePartyTracker INSTANCE = new InGamePartyTracker();

    private final Set<String> lastPartyListMembers = new LinkedHashSet<>();
    private final List<Consumer<List<String>>> partyListListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<List<String>>> partyListAnswerListeners = new CopyOnWriteArrayList<>();
    private final List<Consumer<String>> memberRemovedListeners = new CopyOnWriteArrayList<>();

    private volatile long hiddenPartyListExpireTime = 0;
    private volatile long lastTriggerTime = 0;
    private volatile boolean pendingPartyListSync = false;
    private volatile boolean inParty = false;

    private InGamePartyTracker() {
    }

    public static InGamePartyTracker getInstance() {
        return INSTANCE;
    }

    /**
     * Process a chat message from a Text component.
     *
     * @return true if the message should be hidden from the chat.
     */
    public boolean onChatMessage(Component message) {
        if (message == null) return false;
        return onChatMessage(message.getString(), message);
    }

    /**
     * Process a chat message from raw text string.
     *
     * @return true if the message should be hidden from the chat.
     */
    public boolean onChatMessage(String text) {
        return onChatMessage(text, null);
    }

    /**
     * Process a chat message with raw text and optional Text component for hover resolution.
     *
     * @return true if the message should be hidden from the chat.
     */
    public boolean onChatMessage(String text, Component message) {
        PartyMessageParser.Result result = PartyMessageParser.parse(text, message);
        if (result == null) {
            return false;
        }

        boolean shouldHide = false;
        long now = System.currentTimeMillis();
        if (now < hiddenPartyListExpireTime) {
            if (result.event() == PartyMessageParser.Event.PARTY_LIST
                    || result.event() == PartyMessageParser.Event.NOT_IN_PARTY) {
                shouldHide = true;
                hiddenPartyListExpireTime = 0;
            }
        }

        switch (result.event()) {
            case NOT_IN_PARTY, KICKED_FROM_PARTY, LEFT_PARTY, DISBANDED -> {
                inParty = false;
                synchronized (lastPartyListMembers) {
                    lastPartyListMembers.clear();
                }
                notifyPartyListListeners();
                return shouldHide;
            }
            case PARTY_LIST -> {
                inParty = true;
                synchronized (lastPartyListMembers) {
                    lastPartyListMembers.clear();
                    lastPartyListMembers.addAll(result.partyListMembers());
                }
                notifyPartyListListeners();
                notifyPartyListAnswerListeners(List.copyOf(result.partyListMembers()));
                return shouldHide;
            }
            case KICK, LEAVE -> {
                inParty = true;
                if (result.player() != null) {
                    AvoUtilsMod.LOGGER.info("[AvoUtils] Member removed ({}): {}", result.event(), result.player());
                    synchronized (lastPartyListMembers) {
                        lastPartyListMembers.removeIf(m -> PlayerUtil.namesEqual(m, result.player()));
                    }
                    if (UsernameResolver.isValid(result.player())) {
                        notifyMemberRemovedListeners(result.player());
                    }
                    notifyPartyListListeners();
                }
                triggerPartyList();
                return shouldHide;
            }
            case JOIN -> {
                inParty = true;
                if (result.player() != null) {
                    AvoUtilsMod.LOGGER.info("[AvoUtils] Member joined: {}", result.player());
                    if (UsernameResolver.isValid(result.player())) {
                        synchronized (lastPartyListMembers) {
                            lastPartyListMembers.add(result.player());
                        }
                        notifyPartyListListeners();
                    }
                }
                triggerPartyList();
                return shouldHide;
            }
        }
        return shouldHide;
    }

    public void triggerPartyList() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.execute(() -> {
            long now = System.currentTimeMillis();
            if (now - lastTriggerTime < MIN_TRIGGER_INTERVAL_MS) {
                pendingPartyListSync = true;
                return;
            }
            sendPartyListCommand(mc, now);
        });
    }

    public void tick(Minecraft mc) {
        if (!pendingPartyListSync || mc == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastTriggerTime >= MIN_TRIGGER_INTERVAL_MS) {
            sendPartyListCommand(mc, now);
        }
    }

    private void sendPartyListCommand(Minecraft mc, long now) {
        pendingPartyListSync = false;
        lastTriggerTime = now;
        if (mc.player != null && mc.player.connection != null) {
            AvoUtilsMod.LOGGER.info("[AvoUtils] Triggering /party list sync");
            hiddenPartyListExpireTime = now + PARTY_LIST_HIDE_WINDOW_MS;
            mc.player.connection.sendCommand("party list");
        }
    }

    public void addPartyListListener(Consumer<List<String>> listener) {
        partyListListeners.add(listener);
    }

    public void removePartyListListener(Consumer<List<String>> listener) {
        partyListListeners.remove(listener);
    }

    /**
     * Listeners for the game's answer to {@code /party list} alone, with the members it names. The party-list
     * listeners are also called when a member joins or leaves.
     */
    public void addPartyListAnswerListener(Consumer<List<String>> listener) {
        partyListAnswerListeners.add(listener);
    }

    public void removePartyListAnswerListener(Consumer<List<String>> listener) {
        partyListAnswerListeners.remove(listener);
    }

    public void addMemberRemovedListener(Consumer<String> listener) {
        memberRemovedListeners.add(listener);
    }

    public void removeMemberRemovedListener(Consumer<String> listener) {
        memberRemovedListeners.remove(listener);
    }

    /**
     * The members from the last parsed {@code /party list} output.
     */
    public Set<String> getLastPartyListMembers() {
        synchronized (lastPartyListMembers) {
            return Set.copyOf(lastPartyListMembers);
        }
    }

    public boolean isInParty() {
        return inParty;
    }

    /**
     * Resets party tracker state on server disconnect or when leaving Wynncraft.
     */
    public void reset() {
        synchronized (lastPartyListMembers) {
            lastPartyListMembers.clear();
        }
        inParty = false;
        hiddenPartyListExpireTime = 0;
        lastTriggerTime = 0;
        pendingPartyListSync = false;
    }

    private void notifyPartyListListeners() {
        List<String> snapshot;
        synchronized (lastPartyListMembers) {
            snapshot = List.copyOf(lastPartyListMembers);
        }
        for (Consumer<List<String>> listener : partyListListeners) {
            try {
                listener.accept(snapshot);
            } catch (Exception e) {
                AvoUtilsMod.LOGGER.error("[AvoUtils] Error in party-list listener", e);
            }
        }
    }

    private void notifyPartyListAnswerListeners(List<String> members) {
        for (Consumer<List<String>> listener : partyListAnswerListeners) {
            try {
                listener.accept(members);
            } catch (Exception e) {
                AvoUtilsMod.LOGGER.error("[AvoUtils] Error in party-list answer listener", e);
            }
        }
    }

    private void notifyMemberRemovedListeners(String player) {
        for (Consumer<String> listener : memberRemovedListeners) {
            try {
                listener.accept(player);
            } catch (Exception e) {
                AvoUtilsMod.LOGGER.error("[AvoUtils] Error in member-removed listener", e);
            }
        }
    }
}
