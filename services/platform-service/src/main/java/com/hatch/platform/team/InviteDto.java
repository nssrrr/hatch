package com.hatch.platform.team;

import java.time.Instant;
import java.util.UUID;

// A pending invite, as the team sees it. invitedBy is a name. An expired invite stays listed until it's replaced or revoked.
record InviteDto(UUID id, String email, String invitedBy, Instant createdAt, Instant expiresAt, boolean expired) {

    static InviteDto from(Invite invite, String invitedBy, Instant now) {
        return new InviteDto(invite.id(), invite.email(), invitedBy, invite.createdAt(), invite.expiresAt(), invite.isExpired(now));
    }
}
