package com.example.cafftrak;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

// RecyclerView adapter for the container list.
// Same pattern as ProfileAdapter — displays each container's name, NFC status,
// and associated profile count. Edit and delete buttons call back to the fragment.
public class ContainerAdapter extends RecyclerView.Adapter<ContainerAdapter.ContainerViewHolder> {

    // Callback interface — fragment implements this to handle button taps
    public interface OnContainerActionListener {
        void onEditContainer(Container container);
        void onDeleteContainer(Container container);
    }

    private List<Container> containers = new ArrayList<>();
    private final OnContainerActionListener listener;

    public ContainerAdapter(OnContainerActionListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public ContainerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_container, parent, false);
        return new ContainerViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ContainerViewHolder holder, int position) {
        Container container = containers.get(position);

        // Set container name
        holder.tvName.setText(container.getName());

        // Show NFC bind status
        if (container.getNfcUid() != null && !container.getNfcUid().isEmpty()) {
            // Format UID with colons for readability: "A3F2018B" → "A3:F2:01:8B"
            String uid = container.getNfcUid();
            StringBuilder formatted = new StringBuilder();
            for (int i = 0; i < uid.length(); i += 2) {
                if (i > 0) formatted.append(":");
                formatted.append(uid.substring(i, Math.min(i + 2, uid.length())));
            }
            holder.tvNfcStatus.setText("NFC: " + formatted.toString());
        } else {
            holder.tvNfcStatus.setText("NFC: not bound");
        }

        // Edit button — opens ContainerEditDialog
        holder.btnEdit.setOnClickListener(v -> listener.onEditContainer(container));

        // Delete button with callback to fragment
        holder.btnDelete.setVisibility(View.VISIBLE);
        holder.btnDelete.setOnClickListener(v -> listener.onDeleteContainer(container));
    }

    @Override
    public int getItemCount() {
        return containers.size();
    }

    // Called by fragment when LiveData emits a new list
    public void updateContainers(List<Container> newContainers) {
        this.containers = newContainers;
        notifyDataSetChanged();
    }

    // ViewHolder — caches references to the views in each row
    static class ContainerViewHolder extends RecyclerView.ViewHolder {
        TextView tvName;
        TextView tvNfcStatus;
        ImageButton btnEdit;
        ImageButton btnDelete;

        ContainerViewHolder(@NonNull View itemView) {
            super(itemView);
            tvName = itemView.findViewById(R.id.tv_container_name);
            tvNfcStatus = itemView.findViewById(R.id.tv_container_nfc_status);
            btnEdit = itemView.findViewById(R.id.btn_edit_container);
            btnDelete = itemView.findViewById(R.id.btn_delete_container);
        }
    }
}
