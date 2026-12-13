package info.avicia.avoutils.features.partyfinder.api;

import java.util.List;

/**
 * Wrapper for API JSON responses
 */
public class ApiResponse {
    public boolean ok;
    public String error;
    public String message;
    public PartyData party;
    public List<PartyData> parties;
    public ApiData data;

    public static class ApiData {
        public Long partyId;

        /**
         * Creating a party: the in-game party members who got a slot. The backend leaves out the ones who aren't in
         * the guild or an allied guild. Null from a backend that lists them all.
         */
        public List<String> ingameMembers;

        /** Reserving a slot for an in-game party member: true if the backend left them out for that reason. */
        public Boolean excluded;
    }
}
