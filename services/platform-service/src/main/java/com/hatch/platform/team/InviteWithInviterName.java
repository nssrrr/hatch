package com.hatch.platform.team;

// An invite as the list query reads it, with the inviter's name joined in
public record InviteWithInviterName(Invite invite, String invitedBy) {
}
