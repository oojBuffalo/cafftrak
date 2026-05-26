// Maps the Profile object fields to the corresponding views in item_profile.xml
// ProfileAdapter — display. Takes profile data and puts it into the row template.
// Tells the fragment when buttons are tapped (edit and delete)

package com.example.cafftrak;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ProfileAdapter extends RecyclerView.Adapter<ProfileAdapter.ProfileViewHolder> {

    // Current list of profiles to display
    private List<Profile> profiles = new ArrayList<>();

    // Listener interface — the fragment implements this to handle button clicks
    private final OnProfileActionListener listener;

    // Callback interface for edit and delete actions
    // Implement in the ProfilesFragement.java file
    public interface OnProfileActionListener {
        void onEditProfile(Profile profile);
        void onDeleteProfile(Profile profile);
    }

    // Constructor — takes the listener so we can notify the fragment on button clicks
    public ProfileAdapter(OnProfileActionListener listener) {
        this.listener = listener;
    }

    // Called by RecyclerView to create a new empty row from the XML template
    @NonNull
    @Override
    public ProfileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_profile, parent, false);
        return new ProfileViewHolder(view);
    }

    // Called by RecyclerView to fill in a row with data at a given position
    @Override
    public void onBindViewHolder(@NonNull ProfileViewHolder holder, int position) {
        Profile profile = profiles.get(position);

        // Set the profile name
        holder.tvName.setText(profile.getName());

        // Set the caffeine concentration text
        holder.tvCaffeine.setText(profile.getCaffeineMgPerMl() + " mg/mL");

        // Set the color swatch to the profile's LED color
        GradientDrawable swatch = new GradientDrawable();
        swatch.setShape(GradientDrawable.RECTANGLE);
        swatch.setCornerRadius(8);
        swatch.setColor(profile.getColorRgb() | 0xFF000000);  // ensure full opacity
        holder.viewColorSwatch.setBackground(swatch);

        // Edit button — opens the edit dialog
        holder.btnEdit.setOnClickListener(v -> listener.onEditProfile(profile));

        // Delete button — hidden for Water profile (id == 1), shown for all others
        // New — checking name
        if (profile.getName().equals("Water")) {
            holder.btnDelete.setVisibility(View.GONE);
        } else {
            holder.btnDelete.setVisibility(View.VISIBLE);
            holder.btnDelete.setOnClickListener(v -> listener.onDeleteProfile(profile));
        }
    }

    // Returns total number of profiles in the list
    @Override
    public int getItemCount() {
        return profiles.size();
    }

    // Called by the fragment to update the list when LiveData emits new data
    public void updateProfiles(List<Profile> newProfiles) {
        this.profiles = newProfiles;
        notifyDataSetChanged();
    }

    // Holds references to the views in each row so we don't call findViewById repeatedly
    static class ProfileViewHolder extends RecyclerView.ViewHolder {
        View viewColorSwatch;
        TextView tvName;
        TextView tvCaffeine;
        ImageButton btnEdit;
        ImageButton btnDelete;

        ProfileViewHolder(@NonNull View itemView) {
            super(itemView);
            viewColorSwatch = itemView.findViewById(R.id.view_color_swatch);
            tvName = itemView.findViewById(R.id.tv_profile_name);
            tvCaffeine = itemView.findViewById(R.id.tv_profile_caffeine);
            btnEdit = itemView.findViewById(R.id.btn_edit);
            btnDelete = itemView.findViewById(R.id.btn_delete);
        }
    }
}
