package com.hatch.connector.template;

// A business account whose templates Meta wouldn't share on a sync, with Meta's reason. The page names it by its number.
record RefusedBusinessAccount(String wabaId, String reason) {
}
