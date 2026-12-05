package com.hatch.connector.meta;

import com.fasterxml.jackson.annotation.JsonProperty;

// One phone number of a WhatsApp Business Account, as Meta's Graph API describes it
public record MetaPhoneNumber(String id, @JsonProperty("display_phone_number") String displayPhoneNumber, @JsonProperty("verified_name") String verifiedName) {
}
