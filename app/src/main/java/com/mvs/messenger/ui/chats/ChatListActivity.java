package com.mvs.messenger.ui.chats;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.mvs.messenger.R;
import com.mvs.messenger.crypto.CryptoManager;
import com.mvs.messenger.data.MessageBus;
import com.mvs.messenger.data.local.SessionManager;
import com.mvs.messenger.data.model.MessageDto;
import com.mvs.messenger.data.model.UnreadCount;
import com.mvs.messenger.data.model.UserDto;
import com.mvs.messenger.data.repository.AuthRepository;
import com.mvs.messenger.data.repository.MessageRepository;
import com.mvs.messenger.data.repository.UserRepository;
import com.mvs.messenger.databinding.ActivityChatListBinding;
import com.mvs.messenger.ui.auth.WelcomeActivity;
import com.mvs.messenger.ui.chat.ChatActivity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ChatListActivity extends AppCompatActivity implements MessageBus.Listener {

    private ActivityChatListBinding binding;
    private ContactAdapter adapter;
    private MessageBus bus;
    private long myId;

    /**
     * Android 13 turned notifications into a runtime permission. Declining is a
     * normal outcome, not an error: the in-app unread badges convey the same
     * information, so the app keeps working either way.
     */
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    Toast.makeText(this, R.string.notification_permission_rationale,
                            Toast.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        SessionManager session = SessionManager.getInstance(this);
        myId = session.getUserId();

        binding.greetingText.setText(getString(R.string.chats_subtitle_prefix)
                + " " + session.getDisplayName() + " (@" + session.getUsername() + ")");

        adapter = new ContactAdapter(this::openChat);
        binding.contactsRecycler.setLayoutManager(new LinearLayoutManager(this));
        binding.contactsRecycler.setAdapter(adapter);

        binding.logoutButton.setOnClickListener(v -> logout(session));

        bus = MessageBus.getInstance(this);
        bus.start();
        bus.subscribe(this);

        requestNotificationPermissionIfNeeded();
        publishKeyThenLoadContacts();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadUnreadCounts();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        bus.unsubscribe(this);
    }

    private void openChat(UserDto user) {
        startActivity(ChatActivity.intent(this, user.getId(), user.getDisplayName()));
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return;   // implicitly granted before Android 13
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    /**
     * Makes sure the server knows this device's public key.
     *
     * Doing it here rather than only at login matters: the session survives app
     * restarts, so a user who signed in long ago never sees the login screen
     * again. Tying initialisation to a state ("a key must exist") instead of an
     * event ("the user logged in") is what makes this self-healing.
     */
    private void publishKeyThenLoadContacts() {
        String publicKey;
        try {
            publicKey = CryptoManager.getInstance(this).ensureKeyPair(myId);
        } catch (Exception e) {
            Toast.makeText(this, R.string.error_keys, Toast.LENGTH_LONG).show();
            loadContacts();
            return;
        }

        new AuthRepository(this).uploadPublicKey(publicKey, result -> runOnUiThread(() -> {
            if (!result.isSuccess()) {
                Toast.makeText(this, result.getErrorMessage(), Toast.LENGTH_LONG).show();
            }
            loadContacts();
        }));
    }

    private void loadContacts() {
        new UserRepository(this).loadContacts(result -> runOnUiThread(() -> {
            if (!result.isSuccess()) {
                Toast.makeText(this, result.getErrorMessage(), Toast.LENGTH_LONG).show();
                return;
            }

            List<UserDto> contacts = result.getData();
            adapter.submit(contacts);
            binding.emptyText.setVisibility(contacts.isEmpty() ? View.VISIBLE : View.GONE);

            // Hand the names to the bus so notifications can say who wrote
            Map<Long, String> names = new HashMap<>();
            for (UserDto user : contacts) {
                if (user.getId() != null) {
                    names.put(user.getId(), user.getDisplayName());
                }
            }
            bus.rememberPeerNames(names);

            loadUnreadCounts();
        }));
    }

    private void loadUnreadCounts() {
        new MessageRepository(this).loadUnreadCounts(result -> runOnUiThread(() -> {
            if (!result.isSuccess()) {
                return;   // badges are cosmetic, a failure here is not worth a dialog
            }
            Map<Long, Long> counts = new HashMap<>();
            for (UnreadCount item : result.getData()) {
                if (item.getPeerId() != null) {
                    counts.put(item.getPeerId(), item.getCount());
                }
            }
            adapter.setUnreadCounts(counts);
        }));
    }

    // ------------------------------------------------------------------
    //  Live updates
    // ------------------------------------------------------------------

    @Override
    public void onMessage(MessageDto message) {
        boolean incoming = message.getRecipientId() != null && message.getRecipientId() == myId;
        if (!incoming || message.getSenderId() == null) {
            return;
        }

        // A message arriving into the conversation the user is currently reading
        // is not unread. This screen stays alive in the back stack while a chat
        // is open, so without this check it would count messages the user can
        // literally see on screen.
        if (message.getSenderId() == bus.getActivePeer()) {
            return;
        }

        // Bump the badge locally instead of re-querying: the answer is known and
        // a round trip would make the list lag behind the notification
        runOnUiThread(() -> adapter.incrementUnread(message.getSenderId()));
    }

    @Override
    public void onConnectionChanged(boolean connected) {
        // The contact list does not surface link state; the chat screen does
    }

    @Override
    public void onConversationRead(long peerId) {
        runOnUiThread(() -> adapter.clearUnread(peerId));
    }

    private void logout(SessionManager session) {
        MessageBus.shutdown();
        session.clear();

        // Encryption keys are intentionally kept. They identify this account on
        // this device, and erasing them would make every past message — including
        // the user's own — permanently unreadable after a routine sign-out.
        // Reaching them still requires the account password, and the store itself
        // is encrypted under a hardware-backed key.
        // CryptoManager.forgetAccount(userId) exists for a deliberate reset.

        Intent intent = new Intent(this, WelcomeActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }
}
