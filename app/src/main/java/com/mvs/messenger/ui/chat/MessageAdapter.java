package com.mvs.messenger.ui.chat;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.mvs.messenger.R;
import com.mvs.messenger.data.model.MessageDto;
import com.mvs.messenger.databinding.ItemMessageIncomingBinding;
import com.mvs.messenger.databinding.ItemMessageOutgoingBinding;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Two item types: own messages on the right, the peer's on the left.
 * Text and images share one layout with a toggled ImageView, which keeps the
 * number of view types down and the bind logic in one place.
 */
public class MessageAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int TYPE_OUTGOING = 1;
    private static final int TYPE_INCOMING = 2;

    private final List<MessageDto> items = new ArrayList<>();
    private final long myId;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.US);

    public MessageAdapter(long myId) {
        this.myId = myId;
    }

    public void submit(List<MessageDto> messages) {
        items.clear();
        items.addAll(messages);
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        Long senderId = items.get(position).getSenderId();
        return senderId != null && senderId == myId ? TYPE_OUTGOING : TYPE_INCOMING;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_OUTGOING) {
            return new OutgoingHolder(ItemMessageOutgoingBinding.inflate(inflater, parent, false));
        }
        return new IncomingHolder(ItemMessageIncomingBinding.inflate(inflater, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        MessageDto message = items.get(position);
        String time = timeFormat.format(new Date(message.getSentAt()));

        if (holder instanceof OutgoingHolder out) {
            bind(message, time, out.binding.messageText, out.binding.messageImage, out.binding.timeText);
        } else if (holder instanceof IncomingHolder in) {
            bind(message, time, in.binding.messageText, in.binding.messageImage, in.binding.timeText);
        }
    }

    private void bind(MessageDto message,
                      String time,
                      android.widget.TextView textView,
                      android.widget.ImageView imageView,
                      android.widget.TextView timeView) {

        timeView.setText(time);

        if (message.isUndecryptable()) {
            imageView.setVisibility(View.GONE);
            textView.setVisibility(View.VISIBLE);
            textView.setText(R.string.undecryptable);
            return;
        }

        if (message.isImage() && message.getImage() != null) {
            textView.setVisibility(View.GONE);
            imageView.setVisibility(View.VISIBLE);
            imageView.setImageBitmap(message.getImage());
        } else {
            imageView.setVisibility(View.GONE);
            textView.setVisibility(View.VISIBLE);
            textView.setText(message.getPlaintext());
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class OutgoingHolder extends RecyclerView.ViewHolder {
        final ItemMessageOutgoingBinding binding;
        OutgoingHolder(ItemMessageOutgoingBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    static class IncomingHolder extends RecyclerView.ViewHolder {
        final ItemMessageIncomingBinding binding;
        IncomingHolder(ItemMessageIncomingBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
