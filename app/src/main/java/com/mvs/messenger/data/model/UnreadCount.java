package com.mvs.messenger.data.model;

/** Number of unread messages from one particular sender. */
public class UnreadCount {

    private Long peerId;
    private long count;

    public Long getPeerId() { return peerId; }
    public long getCount() { return count; }
}
