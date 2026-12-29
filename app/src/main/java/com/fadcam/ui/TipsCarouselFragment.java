package com.fadcam.ui;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.fadcam.R;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

/** Tips, one at a time: swipe or use the arrows; the last one's arrow says it is done. */
public class TipsCarouselFragment extends BottomSheetDialogFragment {

    public static TipsCarouselFragment newInstance() { return new TipsCarouselFragment(); }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle saved) {
        return inflater.inflate(R.layout.fragment_tips_carousel, parent, false);
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle saved) {
        super.onViewCreated(v, saved);
        String[] tips = getResources().getStringArray(R.array.tips_joycreator);
        ViewPager2 pages = v.findViewById(R.id.tips_viewpager);
        pages.setAdapter(new Tips(tips));
        button(v, R.id.btn_close_tips, R.string.close, this::dismiss);
        View before = button(v, R.id.btn_previous_tip, R.string.previous, () -> pages.setCurrentItem(pages.getCurrentItem() - 1, true));
        button(v, R.id.btn_next_tip, R.string.next, () -> {
            if (pages.getCurrentItem() < tips.length - 1) pages.setCurrentItem(pages.getCurrentItem() + 1, true);
            else dismiss();
        });
        TextView nextWord = v.findViewById(R.id.btn_next_label);
        LinearLayout dots = v.findViewById(R.id.dots_indicator);
        for (int i = 0; i < tips.length; i++) {
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(12, 12);
            at.setMargins(4, 0, 4, 0);
            dots.addView(new View(requireContext()), at);
        }
        ViewPager2.OnPageChangeCallback shown = new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int now) {
                for (int i = 0; i < tips.length; i++) dots.getChildAt(i).setBackgroundResource(i == now ? R.drawable.dot_active : R.drawable.dot_inactive);
                before.setEnabled(now > 0);
                before.setAlpha(now > 0 ? 1 : 0.3f);
                nextWord.setText(now < tips.length - 1 ? R.string.next : R.string.done);
            }
        };
        pages.registerOnPageChangeCallback(shown);
        shown.onPageSelected(0);
    }

    private static View button(View v, int id, int name, Runnable what) {
        View b = v.findViewById(id);
        TooltipCompat.setTooltipText(b, v.getContext().getString(name));
        b.setOnClickListener(x -> what.run());
        return b;
    }

    private static final class Tips extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final String[] tips;

        Tips(String[] tips) { this.tips = tips; }

        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return new RecyclerView.ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_tip_card, parent, false)) { };
        }

        /** A tip may bring its own count, "1/11 | Hold a card ...". */
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder card, int i) {
            int cut = tips[i].indexOf(" | ");
            ((TextView) card.itemView.findViewById(R.id.tip_counter)).setText(cut < 0 ? i + 1 + "/" + tips.length : tips[i].substring(0, cut));
            ((TextView) card.itemView.findViewById(R.id.tip_content)).setText(cut < 0 ? tips[i] : tips[i].substring(cut + 3));
        }

        @Override public int getItemCount() { return tips.length; }
    }
}
