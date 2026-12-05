package com.hatch.simulator.graph;

import com.hatch.simulator.business.Business;
import java.util.List;

// GET /{waba-id}/phone_numbers, shaped like Meta's answer, extra fields and paging included
record PhoneNumbers(List<PhoneNumber> data, Paging paging) {

    static PhoneNumbers of(Business business) {
        PhoneNumber number = new PhoneNumber(business.name(), business.displayPhoneNumber(), business.phoneNumberId(), "GREEN");
        return new PhoneNumbers(List.of(number), new Paging(new Cursors("QVFIUjVz", "QVFIUjVz")));
    }

    record PhoneNumber(String verifiedName, String displayPhoneNumber, String id, String qualityRating) {
    }

    record Paging(Cursors cursors) {
    }

    record Cursors(String before, String after) {
    }
}
