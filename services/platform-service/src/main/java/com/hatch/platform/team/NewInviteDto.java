package com.hatch.platform.team;

// The answer to Invite. The token is only ever shown here: Hatch keeps just its hash. The app builds the link from it.
record NewInviteDto(InviteDto invite, String token) {
}
