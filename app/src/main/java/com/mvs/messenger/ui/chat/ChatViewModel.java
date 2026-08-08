package com.mvs.messenger.ui.chat;

import android.app.Application;
import android.content.ContentResolver;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.mvs.messenger.R;
import com.mvs.messenger.crypto.CryptoManager;
import com.mvs.messenger.crypto.EncryptedPayload;
import com.mvs.messenger.crypto.ImageCodec;
import com.mvs.messenger.data.MessageBus;
import com.mvs.messenger.data.local.SessionManager;
import com.mvs.messenger.data.model.MessageDto;
import com.mvs.messenger.data.model.MessageType;
import com.mvs.messenger.data.repository.MessageRepository;
import com.mvs.messenger.data.repository.UserRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * State of a single conversation.
 *
 * Start-up order is deliberate and must not be reshuffled:
 *   1. fetch the peer's public key
 *   2. derive the shared key via ECDH
 *   3. only then load history
 *
 * Otherwise inbound messages would arrive with nothing to decrypt them.
 *
 * The connection itself is not owned here — it belongs to MessageBus, which
 * lives for the whole app. This screen is one of its subscribers.
 */
public class ChatViewModel extends AndroidViewModel implements MessageBus.Listener {

    private static final String TAG = "MVS-Chat";

    private final MessageRepository messageRepository;
    private final UserRepository userRepository;
    private final MessageBus bus;
    private final CryptoManager crypto;
    private final long myId;

    /** Image work is CPU and memory heavy — never on the main thread. */
    private final ExecutorService imageExecutor = Executors.newSingleThreadExecutor();

    private long peerId = -1;

    private final List<MessageDto> messages = new ArrayList<>();
    private final MutableLiveData<List<MessageDto>> messagesLive = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Boolean> connected = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> encrypted = new MutableLiveData<>(false);
    private final MutableLiveData<Boolean> sending = new MutableLiveData<>(false);
    private final MutableLiveData<Integer> errorRes = new MutableLiveData<>();
    private final MutableLiveData<String> errorText = new MutableLiveData<>();

    public ChatViewModel(@NonNull Application application) {
        super(application);
        this.messageRepository = new MessageRepository(application);
        this.userRepository = new UserRepository(application);
        this.bus = MessageBus.getInstance(application);
        this.crypto = CryptoManager.getInstance(application);
        this.myId = SessionManager.getInstance(application).getUserId();

        // Idempotent: the chat can be entered straight from a notification on a
        // cold start, when the contact list has not run yet
        this.bus.start();
        this.connected.setValue(bus.isConnected());
        this.bus.subscribe(this);
    }

    public LiveData<List<MessageDto>> getMessages() { return messagesLive; }
    public LiveData<Boolean> getConnected() { return connected; }
    public LiveData<Boolean> getEncrypted() { return encrypted; }
    public LiveData<Boolean> getSending() { return sending; }
    public LiveData<Integer> getErrorRes() { return errorRes; }
    public LiveData<String> getErrorText() { return errorText; }

    public long getMyId() { return myId; }
    public long getPeerId() { return peerId; }

    public void start(long peerId) {
        if (this.peerId == peerId) {
            return;   // the Activity was recreated, this ViewModel is already live
        }
        this.peerId = peerId;

        userRepository.loadPublicKey(peerId, result -> {
            if (!result.isSuccess()) {
                errorText.postValue(result.getErrorMessage());
                return;
            }

            String peerPublicKey = result.getData().getPublicKey();

            if (peerPublicKey == null || peerPublicKey.isEmpty()) {
                errorRes.postValue(R.string.error_no_peer_key);
                return;
            }

            try {
                crypto.openSession(myId, peerId, peerPublicKey);
                encrypted.postValue(true);
            } catch (Exception e) {
                Log.e(TAG, "Key agreement failed", e);
                errorRes.postValue(R.string.error_key_agreement);
                return;
            }

            loadHistory();
        });
    }

    private void loadHistory() {
        messageRepository.loadHistory(peerId, result -> {
            if (!result.isSuccess()) {
                errorText.postValue(result.getErrorMessage());
                return;
            }
            // Decrypting a long history can involve image decoding, so it runs
            // off the main thread
            imageExecutor.execute(() -> {
                List<MessageDto> decrypted = new ArrayList<>();
                for (MessageDto dto : result.getData()) {
                    decryptInPlace(dto);
                    decrypted.add(dto);
                }
                messages.clear();
                messages.addAll(decrypted);
                messagesLive.postValue(new ArrayList<>(messages));
            });
        });
    }

    // ------------------------------------------------------------------
    //  Sending
    // ------------------------------------------------------------------

    public void sendText(String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        if (!crypto.hasSession(peerId)) {
            errorRes.setValue(R.string.error_not_encrypted_yet);
            return;
        }

        try {
            // Past this point the plaintext no longer exists: the network and
            // the database only ever see ciphertext
            EncryptedPayload payload = crypto.encrypt(peerId, trimmed);

            if (!bus.send(peerId, payload.getCiphertext(), payload.getIv(), MessageType.TEXT)) {
                errorRes.setValue(R.string.error_not_connected);
            }
        } catch (Exception e) {
            Log.e(TAG, "Encryption failed", e);
            errorRes.setValue(R.string.error_encrypt_failed);
        }
    }

    /**
     * Compresses, encrypts and sends an image.
     *
     * The picture is protected by exactly the same session key as text: it is
     * turned into a Base64 string, handed to the same encrypt call and pushed
     * through the same socket. One pipeline means no path where an unencrypted
     * file exists on the server.
     */
    public void sendImage(Uri uri) {
        if (!crypto.hasSession(peerId)) {
            errorRes.setValue(R.string.error_not_encrypted_yet);
            return;
        }

        sending.setValue(true);
        ContentResolver resolver = getApplication().getContentResolver();

        imageExecutor.execute(() -> {
            try {
                String base64 = ImageCodec.encodeToBase64(resolver, uri);
                EncryptedPayload payload = crypto.encrypt(peerId, base64);

                boolean sent = bus.send(
                        peerId, payload.getCiphertext(), payload.getIv(), MessageType.IMAGE);

                sending.postValue(false);
                if (!sent) {
                    errorRes.postValue(R.string.error_not_connected);
                }
            } catch (ImageCodec.TooLargeException e) {
                sending.postValue(false);
                errorRes.postValue(R.string.error_image_too_large);
            } catch (Exception e) {
                Log.e(TAG, "Could not send the image", e);
                sending.postValue(false);
                errorRes.postValue(R.string.error_image_read);
            }
        });
    }

    // ------------------------------------------------------------------
    //  Receiving
    // ------------------------------------------------------------------

    @Override
    public void onMessage(MessageDto message) {
        boolean belongsHere =
                (message.getSenderId() == myId && message.getRecipientId() == peerId) ||
                (message.getSenderId() == peerId && message.getRecipientId() == myId);

        if (!belongsHere) {
            return;   // one socket serves the whole app, so filter by conversation
        }

        for (MessageDto existing : messages) {
            if (existing.getId() != null && existing.getId().equals(message.getId())) {
                return;   // the server echoes to the sender; ignore the duplicate
            }
        }

        imageExecutor.execute(() -> {
            decryptInPlace(message);
            messages.add(message);
            messagesLive.postValue(new ArrayList<>(messages));
        });
    }

    /**
     * Decryption happens here, on the device, right before display.
     * Neither the server nor the database ever holds the readable form.
     */
    private void decryptInPlace(MessageDto dto) {
        String plaintext = crypto.decryptOrNull(peerId, dto.getCiphertext(), dto.getIv());

        if (plaintext == null) {
            dto.setUndecryptable(true);
            return;
        }

        if (dto.isImage()) {
            dto.setImage(ImageCodec.decodeFromBase64(plaintext));
            dto.setUndecryptable(dto.getImage() == null);
        } else {
            dto.setPlaintext(plaintext);
        }
    }

    @Override
    public void onConnectionChanged(boolean isConnected) {
        connected.postValue(isConnected);
    }

    @Override
    public void onConversationRead(long readPeerId) {
        // Read state is owned by MessageBus; this screen has nothing to update
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        // Only unsubscribe: the connection outlives this screen
        bus.unsubscribe(this);
        imageExecutor.shutdown();
    }
}
