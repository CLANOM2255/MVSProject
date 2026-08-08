package com.mvs.messenger.ui.chat;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.mvs.messenger.R;
import com.mvs.messenger.data.MessageBus;
import com.mvs.messenger.databinding.ActivityChatBinding;

public class ChatActivity extends AppCompatActivity {

    private static final String EXTRA_PEER_ID = "peer_id";
    private static final String EXTRA_PEER_NAME = "peer_name";

    public static Intent intent(Context context, long peerId, String peerName) {
        Intent intent = new Intent(context, ChatActivity.class);
        intent.putExtra(EXTRA_PEER_ID, peerId);
        intent.putExtra(EXTRA_PEER_NAME, peerName);
        return intent;
    }

    private ActivityChatBinding binding;
    private ChatViewModel viewModel;
    private MessageAdapter adapter;

    /**
     * Android Photo Picker: grants access to one chosen image without requesting
     * storage permission at all. Available through the AndroidX backport on every
     * version this app supports.
     */
    private final ActivityResultLauncher<PickVisualMediaRequest> imagePicker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    viewModel.sendImage(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityChatBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        long peerId = getIntent().getLongExtra(EXTRA_PEER_ID, -1);
        String peerName = getIntent().getStringExtra(EXTRA_PEER_NAME);

        binding.peerNameText.setText(peerName);
        binding.avatarText.setText(peerName == null || peerName.isEmpty()
                ? "?"
                : peerName.substring(0, 1).toUpperCase());
        binding.statusText.setText(R.string.status_connecting);

        viewModel = new ViewModelProvider(this).get(ChatViewModel.class);
        adapter = new MessageAdapter(viewModel.getMyId());

        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);   // newest at the bottom
        binding.messagesRecycler.setLayoutManager(layoutManager);
        binding.messagesRecycler.setAdapter(adapter);

        observeViewModel();

        binding.backButton.setOnClickListener(v -> finish());

        binding.sendButton.setOnClickListener(v -> {
            String text = binding.messageInput.getText().toString();
            if (!text.trim().isEmpty()) {
                viewModel.sendText(text);
                binding.messageInput.setText("");
            }
        });

        binding.attachButton.setOnClickListener(v -> imagePicker.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));

        viewModel.start(peerId);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Declaring the conversation open marks it read, clears its badge on
        // every screen and dismisses any pending notification from this person
        MessageBus.getInstance(this).openConversation(viewModel.getPeerId());
    }

    @Override
    protected void onPause() {
        super.onPause();
        MessageBus.getInstance(this).closeConversation(viewModel.getPeerId());
    }

    private void observeViewModel() {
        viewModel.getMessages().observe(this, messages -> {
            adapter.submit(messages);
            if (!messages.isEmpty()) {
                binding.messagesRecycler.scrollToPosition(messages.size() - 1);
            }
        });

        viewModel.getConnected().observe(this, connected -> updateStatus());
        viewModel.getEncrypted().observe(this, encrypted -> updateStatus());

        viewModel.getSending().observe(this, isSending -> {
            binding.attachButton.setEnabled(!isSending);
            binding.sendButton.setEnabled(!isSending);
        });

        viewModel.getErrorRes().observe(this, resId -> {
            if (resId != null) {
                Toast.makeText(this, resId, Toast.LENGTH_LONG).show();
            }
        });

        viewModel.getErrorText().observe(this, message -> {
            if (message != null) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void updateStatus() {
        boolean online = Boolean.TRUE.equals(viewModel.getConnected().getValue());
        boolean secure = Boolean.TRUE.equals(viewModel.getEncrypted().getValue());

        if (!secure) {
            binding.statusText.setText(R.string.status_connecting);
            binding.statusText.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
        } else if (online) {
            binding.statusText.setText(R.string.status_secure);
            binding.statusText.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    R.drawable.ic_lock, 0, 0, 0);
        } else {
            binding.statusText.setText(R.string.status_offline);
            binding.statusText.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
        }
    }
}
