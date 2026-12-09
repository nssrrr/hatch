package com.hatch.simulator.graph;

import com.hatch.simulator.business.Template;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.springframework.web.util.UriComponentsBuilder;

// GET /{waba-id}/message_templates, shaped like Meta's answer: one page of templates with its cursors, and "next" only
// when another page follows. Like Meta's, the cursors are opaque strings; here they hold the position in the list.
record MessageTemplates(List<Template> data, Paging paging) {

    static final int DEFAULT_LIMIT = 25;
    private static final String CURSOR_PREFIX = "position:";

    static MessageTemplates page(List<Template> all, String after, int limit, UriComponentsBuilder thisRequest) {
        if (limit < 1) throw GraphException.invalidParameter("(#100) Param limit must be a positive integer");
        int from = positionAfter(after);
        int to = Math.min(from + limit, all.size());
        List<Template> page = all.subList(Math.min(from, to), to);
        String next = to < all.size() ? thisRequest.replaceQueryParam("after", cursorFor(to)).toUriString() : null;
        return new MessageTemplates(page, new Paging(new Cursors(cursorFor(from), cursorFor(to)), next));
    }

    private static int positionAfter(String cursor) {
        if (cursor == null) return 0;
        String decoded = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        if (!decoded.startsWith(CURSOR_PREFIX)) throw GraphException.invalidParameter("(#100) Invalid cursor: " + cursor);
        return Integer.parseInt(decoded.substring(CURSOR_PREFIX.length()));
    }

    private static String cursorFor(int position) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString((CURSOR_PREFIX + position).getBytes(StandardCharsets.UTF_8));
    }

    record Paging(Cursors cursors, String next) {
    }

    record Cursors(String before, String after) {
    }
}
