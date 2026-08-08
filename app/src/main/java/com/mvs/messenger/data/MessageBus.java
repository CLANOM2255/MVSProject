package com.mvs.messenger.data;

import android.content.Context;
import android.util.Log;

import com.mvs.messenger.data.local.SessionManager;
import com.mvs.messenger.data.model.MessageDto;
import com.mvs.messenger.data.model.MessageType;
import com.mvs.messenger.data.remote.ChatWebSocketClient;
import com.mvs.messenger.data.repository.MessageRepository;
import com.mvs.messenger.notifications.NotificationHelper;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * The single WebSocket connection for the whole application, and the single
 * owner of "which conversation is being read right now".
 *
 * Why the connection lives here rather than in a chat screen: notifications and
 * unread badges have to work anywhere in the app. Opening a second socket is not
 * an alternative — the server keys sessions by user.
 *
 * Why read state lives here too: the contact list and the chat screen both react
 * to the same inbound message, and both would otherwise decide independently
 * whether it counts as unread. Two sources of truth for one fact is exactly how
 * a badge ends up contradicting the screen the user is looking at.
 */
public class MessageBus implements ChatWebSocketClient.Listener {

    private static final String TAG = "MVS-Bus";

    public interface Listener {
        void onMessage(MessageDto message);
        void onConnectionChanged(boolean connected);
        /** The conversation with this peer has just been read. */
        void onConversationRead(long peerId);
    }

    private static MessageBus instance;

    private final Context appContext;
    private final ChatWebSocketClient socket;
    private final MessageRepository messages;
    private final NotificationHelper notifications;
    private final long myId;

    private final Set<Listener> listeners = new CopyOnWriteArraySet<>();

    /** Display names by user id, so a notification can name the sender. */
    private final Map<Long, String> peerNames = new ConcurrentHashMap<>();

    /** The conversation currently on screen, or -1 when none is. */
    private volatile long activePeerId = -1;

    private boolean started = false;
    private volatile boolean connected = false;

    private MessageBus(Context context) {
        this.appContext = context.getApplicationContext();
        this.socket = new ChatWebSocketClient(appContext);
        this.messages = new MessageRepository(appContext);
        this.notifications = new NotificationHelper(appContext);
        this.myId = SessionManager.getInstance(appContext).getUserId();
        this.socket.setListener(this);
    }

    public static synchronized MessageBus getInstance(Context context) {
        if (instance == null) {
            instance = new MessageBus(context);
        }
        return instance;
    }

    // ------------------------------------------------------------------
    //  Lifecycle
    // ------------------------------------------------------------------

    public synchronized void start() {
        if (started) {
            return;
        }
        started = true;
        notifications.createChannel();
        socket.connect();
        Log.i(TAG, "Bus started");
    }

    /** Called on logout. The singleton is dropped so the next user starts clean. */
    public static synchronized void shutdown() {
        if (instance != null) {
            instance.socket.setListener(null);
            instance.socket.disconnect();
            instance.listeners.clear();
            instance = null;
        }
    }

    public void subscribe(Listener listener) {
        listeners.add(listener);
    }

    public void unsubscribe(Listener listener) {
        listeners.remove(listener);
    }

    public void rememberPeerNames(Map<Long, String> names) {
        peerNames.putAll(names);
    }

    public boolean isConnected() {
        return connected;
    }

    // ------------------------------------------------------------------
    //  Read state
    // ------------------------------------------------------------------

    /**
     * Declares which conversation is on screen. Messages from it are neither
     * announced nor counted, and anything already waiting is marked as read.
     */
    public void openConversation(long peerId) {
        this.activePeerId = peerId;
        notifications.cancelFor(peerId);
        markRead(peerId);
    }

    public void closeConversation(long peerId) {
        if (this.activePeerId == peerId) {
            this.activePeerId = -1;
        }
    }

    public long getActivePeer() {
        return activePeerId;
    }

    /**
     * Marks the conversation read on the server and tells every screen right
     * away, without waiting for the round trip. The local update is what keeps
     * the badge honest: a refetch that raced the write would otherwise bring
     * back a count that is already stale.
     */
    private void markRead(long peerId) {
        messages.markConversationRead(peerId);
        for (Listener listener : listeners) {
            listener.onConversationRead(peerId);
        }
    }

    public boolean send(Long recipientId, String ciphertext, String iv, MessageType type) {
        return socket.send(recipientId, ciphertext, iv, type);
    }

    // ------------------------------------------------------------------
    //  Inbound
    // ------------------------------------------------------------------

    @Override
    public void onMessage(MessageDto message) {
        for (Listener listener : listeners) {
            listener.onMessage(message);
        }

        boolean incoming = message.getRecipientId() != null && message.getRecipientId() == myId;
        if (!incoming || message.getSenderId() == null) {
            return;
        }

        if (message.getSenderId() == activePeerId) {
            // The user is looking at this conversation, so it is read on arrival
            markRead(message.getSenderId());
            return;
        }

        notifications.showNewMessage(
                message.getSenderId(),
                peerNames.get(message.getSenderId()),
                message.getType() == MessageType.IMAGE);
    }

    @Override
    public void onConnectionChanged(boolean isConnected) {
        this.connected = isConnected;
        for (Listener listener : listeners) {
            listener.onConnectionChanged(isConnected);
        }
    }
}
