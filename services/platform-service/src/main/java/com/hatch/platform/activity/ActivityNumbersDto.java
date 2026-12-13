package com.hatch.platform.activity;

import java.time.LocalDate;

// The dashboard's quick numbers: flows live now, and customer messages and chats the bots finished since `since`
// (the last 7 days in UTC, today included)
public record ActivityNumbersDto(long liveFlows, long messagesReceived, long runsCompleted, LocalDate since) {
}
