package com.hatch.platform.team;

// The token from an invite link. It travels in the body, never the URL, so it stays out of logs (decisions.md, 2026-12-13).
record InviteTokenRequest(String token) {
}
