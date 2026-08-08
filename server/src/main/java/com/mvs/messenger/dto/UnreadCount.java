package com.mvs.messenger.dto;

/** How many unread messages the caller has from one particular sender. */
public record UnreadCount(Long peerId, long count) {}
